package eu.kanade.tachiyomi.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.feature.media.core.CueIndex
import mihon.feature.media.core.EpisodeCandidate
import mihon.feature.media.core.MediaLanguage
import mihon.feature.media.core.MediaStream
import mihon.feature.media.core.NextEpisodeRule
import mihon.feature.media.core.SkipLogic
import mihon.feature.media.core.SkipSegment
import mihon.feature.media.core.SkipType
import mihon.feature.media.core.StreamKind
import mihon.feature.media.core.StreamPreferences
import mihon.feature.media.core.StreamRanker
import mihon.feature.media.core.SubtitleCue
import mihon.feature.media.core.SubtitleParser
import mihon.feature.media.core.WatchProgressPolicy
import tachiyomi.core.common.util.system.logcat
import kotlin.math.abs

/**
 * The player's brain, shared in behaviour with the iOS `PlayerModel`: stream ranking and failover, resume, progress
 * and watched writes, skip segments, up next, subtitles, quality/audio/source/kind switching.
 */
class PlayerViewModel(
    private val session: PlaybackSession,
    val engine: PlayerEngine,
    private var settings: PlayerSettings,
    private val subtitleFetcher: SubtitleFetcher,
    private val skipTimes: suspend (malId: Int, episode: Int, durationMs: Long) -> List<SkipSegment> =
        { _, _, _ -> emptyList() },
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PlayerState(title = session.title, episodes = session.episodes, fit = settings.defaultFit),
    )
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _position = MutableStateFlow(PlayerPosition())

    /** Sampled every [TICK_MS]; only the seek bar and subtitle overlay watch it. */
    val position: StateFlow<PlayerPosition> = _position.asStateFlow()

    private val _cues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val cues: StateFlow<List<SubtitleCue>> = _cues.asStateFlow()

    val doubleTapSeconds: Int get() = settings.doubleTapSeconds

    private var episode: PlayerEpisode = session.startEpisode

    /** Bumped on every stream load; work from an older load checks it and stops. */
    private var loadGeneration = 0
    private var readyThisLoad = false
    private var playedThisEpisode = false
    private var ranked: List<MediaStream> = emptyList()
    private val tried = mutableSetOf<String>()
    private var kind: StreamKind? = session.preferredKind
    private var pickedLabel: String? = session.rememberedLabel
    private var loadStartMs = 0L

    /** Resume target not yet reached; blocks auto-skip and progress writes until playback gets there. */
    private var pendingResumeMs: Long? = null

    private var watchedFired = false
    private var historyFired = false
    private var upNextDismissed = false
    private val firedSkipStarts = mutableSetOf<Long>()
    private var aniSkipFetchedFor: String? = null
    private var aniSkipSegments: List<SkipSegment> = emptyList()
    private var tracksSeenThisLoad = false

    private var lastGoodMs = 0L
    private var lastGoodAt = 0L
    private var lastSavedMs = -1L
    private var lastSaveAt = 0L
    private var userSeeked = false
    private var lastPublishAt = 0L

    private var cueIndex: CueIndex? = null
    private var subtitleChoice: String? = null
    private var subtitlesOff = false

    private var resolveJob: Job? = null
    private var watchdogJob: Job? = null
    private var resumeJob: Job? = null
    private var upNextJob: Job? = null
    private var subtitleJob: Job? = null
    private var toastJob: Job? = null
    private var resumePillJob: Job? = null
    private val tickJob: Job

    init {
        engine.listener = ::onEngineEvent
        open(episode, keepPositionMs = null)
        tickJob = viewModelScope.launch {
            while (isActive) {
                delay(TICK_MS)
                tick()
            }
        }
    }

    // region Actions

    /** Settings changed in the player's More sheet or in Settings while playing. */
    fun updateSettings(settings: PlayerSettings) {
        this.settings = settings
    }

    fun togglePlay() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun play() {
        if (_state.value.phase == PlayerPhase.FAILED) return retry()
        engine.play()
    }

    /** The engine's pause event writes the progress. */
    fun pause() = engine.pause()

    fun seekTo(positionMs: Long) {
        val duration = engine.position().durationMs
        val target = if (duration > 0) positionMs.coerceIn(0, duration) else positionMs.coerceAtLeast(0)
        pendingResumeMs = null
        engine.seekTo(target)
        userSeeked = true
        _position.update { it.copy(positionMs = target) }
        _state.update { it.copy(positionMs = target, resumePrompt = null) }
        saveProgress(force = true)
    }

    fun seekBy(deltaMs: Long) = seekTo(engine.position().positionMs + deltaMs)

    fun setRate(rate: Float) {
        engine.setSpeed(rate)
        _state.update { it.copy(rate = rate, boosting = false) }
    }

    /** Long-press 2×: held while [on], then the chosen rate comes back. */
    fun holdBoost(on: Boolean) {
        engine.setSpeed(if (on) PlayerGestures.LONG_PRESS_SPEED else _state.value.rate)
        _state.update { it.copy(boosting = on) }
    }

    fun selectQuality(height: Int?) {
        engine.selectQuality(height)
        _state.update { it.copy(selectedQuality = height) }
    }

    fun selectAudio(id: String?) {
        engine.selectAudio(id)
        _state.update { it.copy(selectedAudio = id) }
    }

    fun selectSubtitle(index: Int) {
        val options = _state.value.subtitles
        subtitlesOff = index !in options.indices
        subtitleChoice = options.getOrNull(index)?.label
        loadSubtitle(index)
    }

    fun setSubtitleDelay(delayMs: Long) {
        _state.update { it.copy(subtitleDelayMs = delayMs) }
        refreshCues(engine.position().positionMs)
    }

    /** Plays another stream of this episode from the current position. */
    fun selectStream(stream: MediaStream) {
        pickedLabel = stream.label
        tried.clear()
        playStream(stream, currentPositionForSwitch())
    }

    /** Sub/dub switch: asks the source again (URLs expire) and continues at the current position. */
    fun switchKind(newKind: StreamKind) {
        if (newKind == kind) return
        kind = newKind
        open(episode, keepPositionMs = currentPositionForSwitch())
    }

    fun playEpisode(target: PlayerEpisode) {
        if (target.id == episode.id && _state.value.phase != PlayerPhase.FAILED) return
        open(target, keepPositionMs = null)
    }

    fun next() {
        nextEpisode(skipFiller = false)?.let(::playEpisode)
    }

    fun previous() {
        val ordered = orderedEpisodes()
        val index = ordered.indexOfFirst { it.id == episode.id }
        ordered.getOrNull(index - 1)?.let(::playEpisode)
    }

    fun skipSegment(segment: SkipSegment) {
        firedSkipStarts += segment.startMs
        seekTo(segment.endMs)
        _state.update { it.copy(skipPill = null) }
    }

    fun playUpNext() {
        val target = _state.value.upNext?.episode ?: return
        upNextJob?.cancel()
        playEpisode(target)
    }

    fun cancelUpNext() {
        upNextJob?.cancel()
        upNextDismissed = true
        _state.update { it.copy(upNext = null) }
    }

    fun startOver() {
        resumePillJob?.cancel()
        seekTo(0)
        _state.update { it.copy(resumePrompt = null) }
    }

    fun dismissResume() {
        resumePillJob?.cancel()
        _state.update { it.copy(resumePrompt = null) }
    }

    fun setFit(fit: PlayerFit) = _state.update { it.copy(fit = fit, zoom = 1f) }

    fun cycleFit() = setFit(PlayerFit.entries[(_state.value.fit.ordinal + 1) % PlayerFit.entries.size])

    fun setZoom(zoom: Float) = _state.update { it.copy(zoom = PlayerGestures.clampZoom(zoom)) }

    fun setLocked(locked: Boolean) = _state.update { it.copy(locked = locked) }

    /** "Try again" on the dead-end card: re-resolves and goes through every stream once more. */
    fun retry() {
        open(episode, keepPositionMs = currentPositionForSwitch().takeIf { it > 0 })
    }

    fun onPipChanged(inPip: Boolean) {
        _state.update { it.copy(inPip = inPip) }
        saveProgress(force = true)
    }

    /** The activity left the screen (not into PiP). */
    fun onStop() {
        saveProgress(force = true)
    }

    // endregion

    // region Loading and failover

    private fun open(target: PlayerEpisode, keepPositionMs: Long?) {
        val sameEpisode = target.id == episode.id && _state.value.episode != null
        if (!sameEpisode) {
            saveProgress(force = true)
            watchedFired = false
            historyFired = false
            playedThisEpisode = false
            upNextDismissed = false
            firedSkipStarts.clear()
            aniSkipSegments = emptyList()
            aniSkipFetchedFor = null
            lastSavedMs = -1L
        }
        episode = target
        resolveJob?.cancel()
        upNextJob?.cancel()
        cancelLoadJobs()
        loadGeneration++
        readyThisLoad = false
        engine.stop()
        _position.value = PlayerPosition()
        _state.update {
            it.copy(
                episode = target,
                phase = PlayerPhase.RESOLVING,
                deadEnd = null,
                upNext = null,
                skipPill = null,
                skipSegments = if (sameEpisode) it.skipSegments else emptyList(),
                resumePrompt = if (sameEpisode) it.resumePrompt else null,
                positionMs = keepPositionMs ?: 0,
                durationMs = if (sameEpisode) it.durationMs else target.durationMs,
            )
        }
        resolveJob = viewModelScope.launch {
            val streams = try {
                session.resolve(target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Player: resolving ${target.id} failed" }
                return@launch fail(e.message ?: e::class.simpleName.orEmpty())
            }
            ranked = StreamRanker.rank(
                streams,
                StreamPreferences(
                    kind = kind,
                    rememberedLabel = pickedLabel,
                    quality = settings.defaultQuality,
                    supportsMkv = engine.supportsMkv,
                ),
            ).filter { it.supported }.map { it.stream }
            tried.clear()
            val kinds = streams.map { it.kind }.filter { it != StreamKind.UNKNOWN }.distinct()
            if (kind != null && kind !in kinds && kinds.isNotEmpty() && sameEpisode) toast(PlayerToast.NoOtherKind)
            _state.update {
                it.copy(streams = ranked, triedStreams = emptySet(), availableKinds = kinds)
            }
            val first = ranked.firstOrNull() ?: return@launch fail(NO_STREAMS)
            val start = keepPositionMs ?: resumeTarget(target)
            playStream(first, start)
        }
    }

    private fun resumeTarget(target: PlayerEpisode): Long {
        if (settings.resumeBehaviour == ResumeBehaviour.START_OVER) return 0
        val position = WatchProgressPolicy.resumePosition(
            savedMs = target.positionMs,
            durationMs = target.durationMs,
            threshold = settings.watchedThreshold,
        )
        if (position > 0 && settings.resumeBehaviour == ResumeBehaviour.RESUME_WITH_PILL) {
            _state.update { it.copy(resumePrompt = ResumePrompt(position)) }
            resumePillJob?.cancel()
            resumePillJob = viewModelScope.launch {
                delay(RESUME_PILL_MS)
                _state.update { it.copy(resumePrompt = null) }
            }
        }
        return position
    }

    private fun playStream(stream: MediaStream, startMs: Long) {
        cancelLoadJobs()
        val generation = ++loadGeneration
        readyThisLoad = false
        tracksSeenThisLoad = false
        loadStartMs = startMs
        tried += stream.url
        pendingResumeMs = startMs.takeIf { it > 0 }
        lastGoodMs = startMs
        lastGoodAt = clock()
        _state.update {
            it.copy(
                activeStream = stream,
                kind = stream.kind.takeIf { kind -> kind != StreamKind.UNKNOWN } ?: it.kind,
                triedStreams = tried.toSet(),
                phase = PlayerPhase.LOADING,
                qualities = emptyList(),
                selectedQuality = null,
                playingHeight = null,
                audioTracks = emptyList(),
                selectedAudio = null,
                deadEnd = null,
            )
        }
        engine.setSpeed(_state.value.rate)
        val number = episode.number.let { if (it == Math.floor(it)) it.toLong().toString() else it.toString() }
        engine.describe(session.title, listOfNotNull("E$number", episode.title).joinToString(" · "), episode.still)
        engine.load(stream, startMs)
        setupSubtitles(stream)
        updateSkipSegments(stream, engine.position().durationMs)
        watchdogJob = viewModelScope.launch {
            delay(START_TIMEOUT_MS)
            if (generation == loadGeneration && !readyThisLoad) failover(TIMED_OUT)
        }
        if (startMs > 0) {
            resumeJob = viewModelScope.launch { verifyResume(generation, startMs) }
        }
    }

    /**
     * Some hosts ignore the start position or drop a seek issued before the duration is known; keep re-seeking until
     * playback is near the target.
     */
    private suspend fun verifyResume(generation: Int, targetMs: Long) {
        repeat(RESUME_VERIFY_TRIES) {
            delay(RESUME_VERIFY_INTERVAL_MS)
            if (generation != loadGeneration || pendingResumeMs != targetMs) return
            val now = engine.position()
            if (abs(now.positionMs - targetMs) <= RESUME_TOLERANCE_MS) {
                pendingResumeMs = null
                return
            }
            if (now.durationMs > 0 && targetMs < now.durationMs) engine.seekTo(targetMs)
        }
        if (generation == loadGeneration) pendingResumeMs = null
    }

    private fun failover(reason: String) {
        val resumeAt = if (readyThisLoad) engine.position().positionMs else loadStartMs
        val next = ranked.firstOrNull { it.url !in tried }
        if (next == null) {
            fail(reason)
            return
        }
        logcat(LogPriority.INFO) {
            "Player: ${_state.value.activeStream?.label} failed ($reason), trying ${next.label}"
        }
        toast(PlayerToast.TryingNext(next.label ?: next.quality ?: ""))
        playStream(next, resumeAt)
    }

    private fun fail(reason: String) {
        cancelLoadJobs()
        engine.stop()
        _state.update {
            it.copy(phase = PlayerPhase.FAILED, deadEnd = DeadEnd(reason, tried.size), triedStreams = tried.toSet())
        }
    }

    private fun cancelLoadJobs() {
        watchdogJob?.cancel()
        resumeJob?.cancel()
        subtitleJob?.cancel()
    }

    private fun currentPositionForSwitch(): Long =
        pendingResumeMs ?: engine.position().positionMs.takeIf { readyThisLoad } ?: _state.value.positionMs

    // endregion

    // region Engine events

    private fun onEngineEvent(event: EngineEvent) {
        when (event) {
            EngineEvent.Ready -> {
                readyThisLoad = true
                playedThisEpisode = true
                watchdogJob?.cancel()
                _state.update {
                    it.copy(phase = if (engine.isPlaying()) PlayerPhase.PLAYING else PlayerPhase.PAUSED)
                }
                _state.value.activeStream?.let { session.onStreamChosen(episode, it) }
                if (!historyFired && !session.incognito) {
                    historyFired = true
                    val target = episode
                    viewModelScope.launch { session.onHistory(target) }
                }
            }
            is EngineEvent.Buffering -> {
                if (!readyThisLoad) return
                val phase = _state.value.phase
                if (event.buffering && phase != PlayerPhase.ENDED) {
                    _state.update { it.copy(phase = PlayerPhase.BUFFERING) }
                } else if (!event.buffering && phase == PlayerPhase.BUFFERING) {
                    _state.update {
                        it.copy(phase = if (engine.isPlaying()) PlayerPhase.PLAYING else PlayerPhase.PAUSED)
                    }
                }
            }
            is EngineEvent.PlayingChanged -> {
                if (!readyThisLoad) return
                val phase = _state.value.phase
                if (event.playing) {
                    _state.update { it.copy(phase = PlayerPhase.PLAYING) }
                } else if (phase == PlayerPhase.PLAYING) {
                    _state.update { it.copy(phase = PlayerPhase.PAUSED) }
                    saveProgress(force = true)
                }
            }
            EngineEvent.Ended -> onEnded()
            is EngineEvent.Error -> {
                logcat(LogPriority.WARN) { "Player: engine error ${event.message}" }
                failover(event.message)
            }
            is EngineEvent.Tracks -> onTracks(event)
            is EngineEvent.VideoSize -> _state.update {
                it.copy(videoWidth = event.width, videoHeight = event.height, playingHeight = event.height)
            }
        }
    }

    private fun onTracks(event: EngineEvent.Tracks) {
        _state.update {
            it.copy(qualities = event.qualities, audioTracks = event.audio, selectedAudio = event.selectedAudio)
        }
        if (!tracksSeenThisLoad && event.qualities.isNotEmpty()) {
            tracksSeenThisLoad = true
            val preferred = settings.defaultQuality ?: return
            val closest = event.qualities.mapNotNull { it.height }
                .minWithOrNull(compareBy<Int> { abs(it - preferred) }.thenByDescending { it })
            if (closest != null) selectQuality(closest)
        }
    }

    private fun onEnded() {
        val duration = engine.position().durationMs
        _state.update { it.copy(phase = PlayerPhase.ENDED, positionMs = duration) }
        checkWatched(duration, duration)
        saveProgress(force = true)
        val next = nextEpisode(skipFiller = settings.skipFiller)
        if (next == null || !settings.autoplay || upNextDismissed) {
            _state.update { it.copy(upNext = null) }
            return
        }
        upNextJob?.cancel()
        upNextJob = viewModelScope.launch {
            for (left in UP_NEXT_COUNTDOWN downTo 1) {
                _state.update { it.copy(upNext = UpNext(next, countdown = left)) }
                delay(1_000)
            }
            playEpisode(next)
        }
    }

    // endregion

    // region Tick

    private fun tick() {
        val now = engine.position()
        _position.value = now
        refreshCues(now.positionMs)
        if (!readyThisLoad) return
        val position = now.positionMs
        val duration = now.durationMs

        pendingResumeMs?.let { if (abs(position - it) <= RESUME_TOLERANCE_MS) pendingResumeMs = null }

        if (duration > 0) maybeFetchAniSkip(duration)

        val segments = _state.value.skipSegments
        val resumePending = pendingResumeMs != null
        SkipLogic.autoSkipAt(position, segments, settings.skipToggles, firedSkipStarts, resumePending)?.let {
            firedSkipStarts += it.startMs
            engine.seekTo(it.endMs)
            userSeeked = true
            toast(PlayerToast.Skipped(it.type))
        }
        val pill = SkipLogic.pillSegment(position, segments, settings.skipToggles, firedSkipStarts, resumePending)

        checkWatched(position, duration)
        val upNext = upNextPill(position, duration)

        val clockNow = clock()
        val current = _state.value
        val publish = clockNow - lastPublishAt >= PUBLISH_MS
        if (publish || pill != current.skipPill || (current.upNext?.countdown == null && upNext != current.upNext)) {
            if (publish) lastPublishAt = clockNow
            _state.update {
                it.copy(
                    positionMs = if (publish) position else it.positionMs,
                    durationMs = if (duration > 0) duration else it.durationMs,
                    skipPill = pill,
                    upNext = if (it.upNext?.countdown != null) it.upNext else upNext,
                )
            }
        }

        if (engine.isPlaying() && clockNow - lastSaveAt >= PROGRESS_INTERVAL_MS) saveProgress(force = false)
    }

    private fun upNextPill(position: Long, duration: Long): UpNext? {
        if (upNextDismissed || duration <= 0 || duration - position > UP_NEXT_PILL_MS) return null
        return nextEpisode(skipFiller = settings.skipFiller)?.let { UpNext(it) }
    }

    private fun checkWatched(position: Long, duration: Long) {
        if (watchedFired || session.incognito) return
        val endingStart = _state.value.skipSegments.firstOrNull { SkipLogic.isEnding(it.type) }?.startMs
        if (!WatchProgressPolicy.isWatched(position, duration, endingStart, settings.watchedThreshold)) return
        watchedFired = true
        saveProgress(force = true)
        val target = episode
        updateEpisode(target.id) { it.copy(seen = true) }
        viewModelScope.launch { session.onWatched(target) }
    }

    private fun refreshCues(positionMs: Long) {
        val index = cueIndex
        _cues.value = index?.active(positionMs, _state.value.subtitleDelayMs).orEmpty()
    }

    // endregion

    // region Progress

    private fun saveProgress(force: Boolean) {
        if (session.incognito || !readyThisLoad || pendingResumeMs != null) return
        val now = engine.position()
        if (now.durationMs <= 0 && now.positionMs <= 0) return
        val clockNow = clock()
        if (!force && clockNow - lastSaveAt < PROGRESS_INTERVAL_MS) return
        if (now.positionMs == lastSavedMs) return
        val elapsed = clockNow - lastGoodAt
        if (!WatchProgressPolicy.shouldPersist(now.positionMs, lastGoodMs, elapsed, now.durationMs, userSeeked)) {
            return
        }
        userSeeked = false
        lastGoodMs = now.positionMs
        lastGoodAt = clockNow
        lastSavedMs = now.positionMs
        lastSaveAt = clockNow
        val target = episode
        updateEpisode(target.id) { it.copy(positionMs = now.positionMs, durationMs = now.durationMs) }
        viewModelScope.launch { session.onProgress(target, now.positionMs, now.durationMs) }
    }

    private fun updateEpisode(id: String, transform: (PlayerEpisode) -> PlayerEpisode) {
        _state.update { state ->
            state.copy(
                episodes = state.episodes.map { if (it.id == id) transform(it) else it },
                episode = state.episode?.let { if (it.id == id) transform(it) else it },
            )
        }
        if (episode.id == id) episode = transform(episode)
    }

    // endregion

    // region Subtitles and skips

    private fun setupSubtitles(stream: MediaStream) {
        val options = stream.subtitles.map { ref ->
            SubtitleOption(ref, ref.label.ifBlank { MediaLanguage.displayName(ref.lang) })
        }
        val index = when {
            options.isEmpty() || subtitlesOff -> -1
            subtitleChoice != null -> options.indexOfFirst { it.label == subtitleChoice }
                .takeIf { it >= 0 } ?: defaultSubtitle(options, stream)
            else -> defaultSubtitle(options, stream)
        }
        _state.update { it.copy(subtitles = options) }
        loadSubtitle(index)
    }

    private fun defaultSubtitle(options: List<SubtitleOption>, stream: MediaStream): Int {
        if (stream.kind == StreamKind.DUB) return -1
        val english = options.indexOfFirst {
            MediaLanguage.matches(it.ref.lang, "en") || it.label.contains("english", ignoreCase = true)
        }
        return if (english >= 0) english else 0
    }

    private fun loadSubtitle(index: Int) {
        subtitleJob?.cancel()
        val option = _state.value.subtitles.getOrNull(index)
        if (option == null) {
            cueIndex = null
            _cues.value = emptyList()
            _state.update { it.copy(selectedSubtitle = -1, subtitleLoading = false) }
            return
        }
        val headers = _state.value.activeStream?.headers.orEmpty()
        _state.update { it.copy(selectedSubtitle = index, subtitleLoading = true) }
        subtitleJob = viewModelScope.launch {
            try {
                val document = SubtitleParser.parse(subtitleFetcher.fetch(option.ref, headers))
                cueIndex = CueIndex(document.cues)
                refreshCues(engine.position().positionMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Player: subtitle ${option.ref.url} failed" }
                cueIndex = null
                _cues.value = emptyList()
                toast(PlayerToast.SubtitleFailed)
            }
            _state.update { it.copy(subtitleLoading = false) }
        }
    }

    private fun maybeFetchAniSkip(durationMs: Long) {
        val malId = session.malId ?: return
        if (aniSkipFetchedFor == episode.id) return
        aniSkipFetchedFor = episode.id
        val number = episode.number
        if (number <= 0 || number != Math.floor(number)) return
        val target = episode
        viewModelScope.launch {
            val segments = try {
                skipTimes(malId, number.toInt(), durationMs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (target.id != episode.id) return@launch
            aniSkipSegments = segments
            _state.value.activeStream?.let { updateSkipSegments(it, durationMs) }
        }
    }

    /** The source's own segments win; AniSkip fills in types the source didn't report. */
    private fun updateSkipSegments(stream: MediaStream, durationMs: Long) {
        val own = stream.skips
        val ownCategories = own.map { skipCategory(it.type) }.toSet()
        val extra = aniSkipSegments.filter { skipCategory(it.type) !in ownCategories }
        _state.update { it.copy(skipSegments = SkipLogic.sanitize(own + extra, durationMs)) }
    }

    private fun skipCategory(type: SkipType): Int = when {
        type == SkipType.RECAP -> 2
        SkipLogic.isEnding(type) -> 1
        else -> 0
    }

    // endregion

    private fun orderedEpisodes(): List<PlayerEpisode> = _state.value.episodes.sortedBy { it.number }

    private fun nextEpisode(skipFiller: Boolean): PlayerEpisode? {
        val episodes = _state.value.episodes
        val next = NextEpisodeRule.next(
            episode.id,
            episodes.map { EpisodeCandidate(it.id, it.number, filler = it.filler) },
            skipFiller,
        ) ?: return null
        return episodes.firstOrNull { it.id == next.id }
    }

    private fun toast(toast: PlayerToast) {
        toastJob?.cancel()
        _state.update { it.copy(toast = toast) }
        toastJob = viewModelScope.launch {
            delay(TOAST_MS)
            _state.update { it.copy(toast = null) }
        }
    }

    /** Saves progress and stops all work. Called when the view model is cleared; tests call it directly. */
    fun release() {
        saveProgress(force = true)
        tickJob.cancel()
        resolveJob?.cancel()
        upNextJob?.cancel()
        cancelLoadJobs()
        engine.listener = null
    }

    override fun onCleared() {
        release()
        engine.release()
    }

    class Factory(
        private val create: () -> PlayerViewModel,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }

    companion object {
        const val TICK_MS = 250L
        const val PUBLISH_MS = 1_000L
        const val PROGRESS_INTERVAL_MS = 10_000L

        /** A stream that isn't ready by then is treated as dead and the next one is tried. */
        const val START_TIMEOUT_MS = 20_000L
        const val RESUME_VERIFY_TRIES = 16
        const val RESUME_VERIFY_INTERVAL_MS = 750L
        const val RESUME_TOLERANCE_MS = 8_000L
        const val RESUME_PILL_MS = 6_000L
        const val UP_NEXT_PILL_MS = 75_000L
        const val UP_NEXT_COUNTDOWN = 5
        const val TOAST_MS = 2_500L

        const val NO_STREAMS = "No streams"
        const val TIMED_OUT = "Timed out"
    }
}
