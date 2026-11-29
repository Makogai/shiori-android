package mihon.feature.media.tracking

import eu.kanade.tachiyomi.data.track.anime.AnimeListEntry
import eu.kanade.tachiyomi.data.track.anime.AnimeSearchResult
import eu.kanade.tachiyomi.data.track.anime.AnimeStatus
import eu.kanade.tachiyomi.data.track.anime.AnimeTrackerApi
import eu.kanade.tachiyomi.data.track.anime.AnimeTrackerAuthException
import eu.kanade.tachiyomi.data.track.anime.AnimeTrackerErrors
import eu.kanade.tachiyomi.data.track.anime.AnimeTrackers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import shiori.domain.media.model.Media
import shiori.domain.media.model.MediaExternalId
import shiori.domain.media.model.MediaKind
import shiori.domain.media.model.MediaTrack
import shiori.domain.media.repository.MediaEpisodeRepository
import shiori.domain.media.repository.MediaRepository
import shiori.domain.media.repository.MediaTrackRepository
import tachiyomi.core.common.util.system.logcat

/**
 * Anime list tracking on AniList, MAL and Kitsu: binding, episode updates from the player, the offline queue,
 * two-way pulls, scores and the notices with Undo. Records live in `media_track`, apart from manga tracking.
 */
class MediaTrackingManager(
    private val trackers: AnimeTrackerProvider,
    private val tracks: MediaTrackRepository,
    private val mediaRepository: MediaRepository,
    private val episodes: MediaEpisodeRepository,
    private val store: TrackSyncStore,
    private val settings: TrackingSettings,
    private val ids: TrackingIdResolver,
    private val scores: PersonalScoreStore,
    private val scheduler: RetryScheduler,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val noticeMillis: Long = NOTICE_MS,
) {
    private val _notice = MutableStateFlow<TrackingNotice?>(null)

    /** The latest notice; non-persistent ones clear themselves. */
    val notice: StateFlow<TrackingNotice?> = _notice.asStateFlow()

    private val _revision = MutableStateFlow(0L)

    /** Bumps on every local track or sync state change, so screens reload. */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private val storeLock = Mutex()
    private var noticeIds = 0L

    /** Runs [block] on the app scope, so closing the player or a screen doesn't cut a tracker update short. */
    fun launch(block: suspend MediaTrackingManager.() -> Unit) {
        scope.launch { block() }
    }

    fun api(trackerId: Long): AnimeTrackerApi? = trackers.all().firstOrNull { it.trackerId == trackerId }

    fun loggedIn(): List<AnimeTrackerApi> = trackers.all().filter { it.isLoggedIn }

    suspend fun rows(mediaId: Long): List<TrackRow> = tracks.getByMediaId(mediaId)
        .sortedBy { ORDER.indexOf(it.trackerId).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
        .map { TrackRow(it, api(it.trackerId), store.meta(it.mediaId, it.trackerId) ?: SyncMeta()) }

    suspend fun badges(mediaIds: List<Long>): Map<Long, TrackBadge> {
        if (mediaIds.isEmpty()) return emptyMap()
        val meta = store.allMeta()
        return tracks.getByMediaIds(mediaIds).mapNotNull { (mediaId, list) ->
            val first = list.minByOrNull { ORDER.indexOf(it.trackerId).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
                ?: return@mapNotNull null
            val failed = list.any { meta[TrackSyncStore.key(mediaId, it.trackerId)]?.state == SyncState.FAILED }
            mediaId to TrackBadge(AnimeTrackers.initial(first.trackerId), AnimeStatus.from(first.status), failed)
        }.toMap()
    }

    /** The trackers to offer "Track on …?" before the first play, or empty when it shouldn't ask. */
    suspend fun firstPlayPrompt(media: Media): List<AnimeTrackerApi> {
        if (settings.mode == TrackingUpdateMode.NEVER || settings.incognito || settings.wasPrompted(media.id) ||
            media.kind != MediaKind.ANIME
        ) {
            return emptyList()
        }
        if (tracks.getByMediaId(media.id).isNotEmpty()) return emptyList()
        return loggedIn()
    }

    fun markPrompted(mediaId: Long) = settings.setPrompted(mediaId)

    sealed interface BindResult {
        data class Bound(val track: MediaTrack) : BindResult
        data object NeedsSearch : BindResult
        data class Failed(val error: Throwable) : BindResult
    }

    /** Binds by the entry's MAL / AniList / Kitsu id (from the source or ani.zip); without one the user searches. */
    suspend fun autoBind(media: Media, api: AnimeTrackerApi): BindResult {
        val remoteId = resolve(media).ids[api.trackerId] ?: return BindResult.NeedsSearch
        return bind(media, api, remoteId, media.title, totalEpisodes = 0, remoteUrl = "")
    }

    suspend fun search(api: AnimeTrackerApi, query: String): List<AnimeSearchResult> = api.search(query)

    suspend fun bind(media: Media, api: AnimeTrackerApi, result: AnimeSearchResult): BindResult {
        return bind(media, api, result.remoteId, result.title, result.totalEpisodes, result.remoteUrl)
    }

    private suspend fun bind(
        media: Media,
        api: AnimeTrackerApi,
        remoteId: Long,
        title: String,
        totalEpisodes: Int,
        remoteUrl: String,
    ): BindResult = try {
        mediaRepository.upsertExternalId(
            MediaExternalId(media.id, AnimeTrackers.provider(api.trackerId), remoteId.toString()),
        )
        val remote = api.getEntry(remoteId)
        val blank = MediaTrack(
            id = -1,
            mediaId = media.id,
            trackerId = api.trackerId,
            remoteId = remoteId,
            libraryId = null,
            title = title,
            lastEpisodeSeen = 0.0,
            totalEpisodes = totalEpisodes.toLong(),
            status = AnimeStatus.PLAN_TO_WATCH.value,
            score = 0.0,
            remoteUrl = remoteUrl,
            startDate = 0,
            finishDate = 0,
            private = false,
        )
        val track = if (remote != null) {
            adoptRemote(media, TrackingRules.fromRemote(blank, remote))
        } else {
            val progress = TrackingRules.localProgress(episodes.getByMediaId(media.id), resolve(media).mapper)
            val now = clock()
            val local = blank.copy(
                lastEpisodeSeen = progress.toDouble(),
                status = if (progress > 0) AnimeStatus.WATCHING.value else AnimeStatus.PLAN_TO_WATCH.value,
                startDate = if (progress > 0) now else 0,
                score = TrackingRules.trackScore(scores.get(MediaTrackKeys.scoreKey(media))),
            )
            writeLocal(local, now)
            push(local)
            tracks.getByMediaId(media.id).first { it.trackerId == api.trackerId }
        }
        BindResult.Bound(track)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Anime tracking: bind to ${api.name} failed" }
        BindResult.Failed(e)
    }

    private suspend fun adoptRemote(media: Media, track: MediaTrack): MediaTrack {
        tracks.upsert(track)
        store.setMeta(track.mediaId, track.trackerId, SyncMeta(SyncState.SYNCED, clock()))
        TrackingRules.personalScore(track.score)?.let { scores.set(MediaTrackKeys.scoreKey(media), it) }
        bump()
        return track
    }

    /** Links [media] to an entry from the user's imported list, taking the list's state as it is. */
    suspend fun linkFromList(media: Media, api: AnimeTrackerApi, entry: AnimeListEntry): MediaTrack {
        mediaRepository.upsertExternalId(
            MediaExternalId(media.id, AnimeTrackers.provider(api.trackerId), entry.remoteId.toString()),
        )
        return adoptRemote(media, TrackingRules.fromRemote(blankTrack(media, api, entry), entry))
    }

    /** Removes the link here and, when [remote] is set, the entry from the tracker's list. */
    suspend fun unbind(media: Media, trackerId: Long, remote: Boolean) {
        val track = tracks.getByMediaId(media.id).firstOrNull { it.trackerId == trackerId } ?: return
        if (remote) {
            try {
                api(trackerId)?.delete(track)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Anime tracking: remove from tracker failed" }
            }
        }
        tracks.delete(media.id, trackerId)
        store.setMeta(media.id, trackerId, null)
        storeLock.withLock { store.setQueue(TrackingRetryQueue.remove(store.queue(), media.id, trackerId)) }
        bump()
    }

    /** The player's watched hook. Respects incognito and the Always / Ask / Never setting. */
    suspend fun episodeWatched(media: Media, number: Double, season: Double) {
        if (settings.incognito || settings.mode == TrackingUpdateMode.NEVER || media.kind != MediaKind.ANIME) return
        val bound = tracks.getByMediaId(media.id)
        if (bound.isEmpty()) return
        val episode = TrackingRules.trackerEpisode(number, season, resolve(media).mapper) ?: return
        val now = clock()
        val changes = bound.mapNotNull { old -> TrackingRules.onEpisodeWatched(old, episode, now)?.let { old to it } }
        if (changes.isEmpty()) return
        if (settings.mode == TrackingUpdateMode.ASK) {
            show(
                TrackingNotice(
                    id = ++noticeIds,
                    kind = TrackingNotice.Kind.ASK,
                    mediaId = media.id,
                    trackerNames = changes.map { name(it.first.trackerId) },
                    episode = episode,
                    previous = changes.map { it.first },
                    pending = changes.map { it.second },
                ),
            )
            return
        }
        apply(media.id, changes, episode)
    }

    /** Ask mode's "Update". */
    suspend fun confirm(notice: TrackingNotice) {
        if (_notice.value?.id == notice.id) _notice.value = null
        apply(notice.mediaId, notice.previous.zip(notice.pending), notice.episode)
    }

    /** Puts each tracker's previous entry back, here and remotely. */
    suspend fun undo(notice: TrackingNotice) {
        if (_notice.value?.id == notice.id) _notice.value = null
        val now = clock()
        notice.previous.forEach { previous ->
            writeLocal(previous, now)
            push(previous)
        }
    }

    fun dismiss(notice: TrackingNotice) {
        _notice.update { if (it?.id == notice.id) null else it }
    }

    private suspend fun apply(mediaId: Long, changes: List<Pair<MediaTrack, MediaTrack>>, episode: Int?) {
        val now = clock()
        changes.forEach { (_, new) -> writeLocal(new, now) }
        val results = coroutineScope {
            changes.map { (_, new) -> async { new.trackerId to push(new) } }.awaitAll()
        }
        val kind = when {
            results.any { it.second == SyncState.FAILED && store.meta(mediaId, it.first)?.authError == true } ->
                TrackingNotice.Kind.AUTH
            results.any { it.second == SyncState.FAILED } -> TrackingNotice.Kind.FAILED
            results.any { it.second == SyncState.QUEUED } -> TrackingNotice.Kind.QUEUED
            else -> TrackingNotice.Kind.UPDATED
        }
        val names = when (kind) {
            TrackingNotice.Kind.FAILED, TrackingNotice.Kind.AUTH ->
                results.filter { it.second == SyncState.FAILED }.map { name(it.first) }
            else -> results.map { name(it.first) }
        }
        show(
            TrackingNotice(
                id = ++noticeIds,
                kind = kind,
                mediaId = mediaId,
                trackerNames = names,
                episode = episode,
                previous = changes.map { it.first },
            ),
        )
    }

    /** A change made in the tracking sheet: status, episode, dates or privacy. */
    suspend fun edit(mediaId: Long, trackerId: Long, transform: (MediaTrack) -> MediaTrack) {
        val track = tracks.getByMediaId(mediaId).firstOrNull { it.trackerId == trackerId } ?: return
        val updated = transform(track)
        if (updated == track) return
        writeLocal(updated, clock())
        push(updated)
    }

    /** Sets the personal score and sends it to every bound tracker. */
    suspend fun setScore(media: Media, personal: Int?) {
        scores.set(MediaTrackKeys.scoreKey(media), personal)
        val score = TrackingRules.trackScore(personal)
        val now = clock()
        tracks.getByMediaId(media.id).filter { it.score != score }.forEach { track ->
            val updated = track.copy(score = score)
            writeLocal(updated, now)
            push(updated)
        }
    }

    fun personalScore(media: Media): Int? = scores.get(MediaTrackKeys.scoreKey(media))

    /** "Retry" on a failed or queued entry. */
    suspend fun retry(mediaId: Long, trackerId: Long) {
        val track = tracks.getByMediaId(mediaId).firstOrNull { it.trackerId == trackerId } ?: return
        push(track)
    }

    /** "Retry" on a failure notice: every unsynced tracker of the entry. */
    suspend fun retryFailed(notice: TrackingNotice) {
        dismiss(notice)
        tracks.getByMediaId(notice.mediaId)
            .filter {
                store.meta(it.mediaId, it.trackerId)?.state.let { s ->
                    s == SyncState.FAILED ||
                        s == SyncState.QUEUED
                }
            }
            .forEach { push(it) }
    }

    /** Runs a notice's action: Undo, Retry or Ask mode's Update. */
    suspend fun act(notice: TrackingNotice) = when (notice.kind) {
        TrackingNotice.Kind.UPDATED, TrackingNotice.Kind.QUEUED -> undo(notice)
        TrackingNotice.Kind.FAILED -> retryFailed(notice)
        TrackingNotice.Kind.ASK -> confirm(notice)
        TrackingNotice.Kind.AUTH -> dismiss(notice)
    }

    /** Sends [track] now; on a network error it waits in the queue. */
    private suspend fun push(track: MediaTrack): SyncState {
        val api = api(track.trackerId)
        val meta = store.meta(track.mediaId, track.trackerId) ?: SyncMeta(localUpdatedAt = clock())
        if (api == null || !api.isLoggedIn) {
            setMeta(track, meta.copy(state = SyncState.FAILED, authError = true))
            return SyncState.FAILED
        }
        setMeta(track, meta.copy(state = SyncState.SYNCING, authError = false))
        return try {
            val saved = api.save(track)
            if (saved.libraryId != null && saved.libraryId != track.libraryId) {
                tracks.upsert(track.copy(libraryId = saved.libraryId))
            }
            storeLock.withLock {
                store.setQueue(TrackingRetryQueue.remove(store.queue(), track.mediaId, track.trackerId))
            }
            setMeta(track, meta.copy(state = SyncState.SYNCED, authError = false))
            SyncState.SYNCED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Anime tracking: ${api.name} update failed" }
            when {
                AnimeTrackerErrors.isAuth(e) -> {
                    setMeta(track, meta.copy(state = SyncState.FAILED, authError = true))
                    SyncState.FAILED
                }
                AnimeTrackerErrors.isPermanent(e) -> {
                    setMeta(track, meta.copy(state = SyncState.FAILED))
                    SyncState.FAILED
                }
                else -> {
                    val queue = storeLock.withLock {
                        TrackingRetryQueue.enqueue(store.queue(), track.mediaId, track.trackerId, clock())
                            .also(store::setQueue)
                    }
                    setMeta(track, meta.copy(state = SyncState.QUEUED))
                    TrackingRetryQueue.nextWake(queue)?.let(scheduler::schedule)
                    SyncState.QUEUED
                }
            }
        }
    }

    /**
     * Sends what is due in the offline queue.
     * @return when the queue next needs a run, or null when it is empty.
     */
    suspend fun drainQueue(): Long? {
        val now = clock()
        val due = storeLock.withLock { TrackingRetryQueue.due(store.queue(), now) }
        for (item in due) {
            val track = tracks.getByMediaId(item.mediaId).firstOrNull { it.trackerId == item.trackerId }
            val api = api(item.trackerId)
            if (track == null || api == null) {
                storeLock.withLock {
                    store.setQueue(TrackingRetryQueue.remove(store.queue(), item.mediaId, item.trackerId))
                }
                continue
            }
            val meta = store.meta(item.mediaId, item.trackerId) ?: SyncMeta()
            try {
                if (!api.isLoggedIn) throw AnimeTrackerAuthException(api.name)
                val saved = api.save(track)
                if (saved.libraryId != null && saved.libraryId != track.libraryId) {
                    tracks.upsert(track.copy(libraryId = saved.libraryId))
                }
                storeLock.withLock {
                    store.setQueue(TrackingRetryQueue.remove(store.queue(), item.mediaId, item.trackerId))
                }
                setMeta(track, meta.copy(state = SyncState.SYNCED, authError = false))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val auth = AnimeTrackerErrors.isAuth(e)
                val failure = storeLock.withLock {
                    TrackingRetryQueue.failed(store.queue(), item, clock()).also { store.setQueue(it.items) }
                }
                if (auth || failure.exhausted || AnimeTrackerErrors.isPermanent(e)) {
                    storeLock.withLock {
                        store.setQueue(TrackingRetryQueue.remove(store.queue(), item.mediaId, item.trackerId))
                    }
                    setMeta(track, meta.copy(state = SyncState.FAILED, authError = auth))
                }
            }
        }
        return storeLock.withLock { TrackingRetryQueue.nextWake(store.queue()) }
    }

    /**
     * Two-way sync on opening the detail page: links entries already on the user's lists, takes or sends changes by
     * "newer wins", and reports when a tracker is ahead of what was watched here.
     */
    suspend fun pull(media: Media, linkExisting: Boolean): CatchUp? {
        if (linkExisting) linkExisting(media)
        val bound = tracks.getByMediaId(media.id)
        if (bound.isEmpty()) return null
        bound.forEach { track -> pullOne(media, track) }
        return catchUp(media)
    }

    /** The periodic refresh: pulls every library entry with a tracker, without prompts. */
    suspend fun pullLibrary() {
        val favorites = mediaRepository.getFavorites()
        val byMedia = tracks.getByMediaIds(favorites.map { it.id })
        favorites.forEach { media ->
            byMedia[media.id].orEmpty().forEach { pullOne(media, it) }
        }
    }

    private suspend fun linkExisting(media: Media) {
        val linked = tracks.getByMediaId(media.id).map { it.trackerId }.toSet()
        val missing = loggedIn().filter { it.trackerId !in linked }
        if (missing.isEmpty()) return
        val resolved = resolve(media)
        missing.forEach { api ->
            val remoteId = resolved.ids[api.trackerId] ?: return@forEach
            val remote = runCatching { api.getEntry(remoteId) }.getOrNull() ?: return@forEach
            adoptRemote(media, TrackingRules.fromRemote(blankTrack(media, api, remote), remote))
        }
    }

    private suspend fun pullOne(media: Media, track: MediaTrack) {
        val api = api(track.trackerId)?.takeIf { it.isLoggedIn } ?: return
        val meta = store.meta(track.mediaId, track.trackerId) ?: SyncMeta()
        val remote: AnimeListEntry = try {
            api.getEntry(track.remoteId) ?: return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (AnimeTrackerErrors.isAuth(e)) setMeta(track, meta.copy(state = SyncState.FAILED, authError = true))
            return
        }
        val pending = meta.state != SyncState.SYNCED
        when (val merge = TrackingRules.merge(track, remote, pending, meta.localUpdatedAt)) {
            TrackingRules.Merge.Same -> Unit
            TrackingRules.Merge.PushLocal -> push(track)
            is TrackingRules.Merge.TakeRemote -> {
                storeLock.withLock {
                    store.setQueue(TrackingRetryQueue.remove(store.queue(), track.mediaId, track.trackerId))
                }
                adoptRemote(media, merge.track)
            }
        }
    }

    private suspend fun catchUp(media: Media): CatchUp? {
        val bound = tracks.getByMediaId(media.id)
        val ahead = bound.maxByOrNull { it.lastEpisodeSeen } ?: return null
        val remoteProgress = ahead.lastEpisodeSeen.toInt()
        if (remoteProgress <= settings.declinedCatchUp(media.id)) return null
        val local = episodes.getByMediaId(media.id)
        val mapper = resolve(media).mapper
        if (remoteProgress <= TrackingRules.localProgress(local, mapper)) return null
        val toMark = TrackingRules.catchUpEpisodes(local, remoteProgress, mapper)
        if (toMark.isEmpty()) return null
        return CatchUp(media.id, name(ahead.trackerId), remoteProgress, toMark.map { it.id })
    }

    /** Marks the catch-up's episodes watched here. */
    suspend fun applyCatchUp(catchUp: CatchUp) {
        val byId = episodes.getByMediaId(catchUp.mediaId).associateBy { it.id }
        catchUp.episodeIds.mapNotNull(byId::get).forEach {
            episodes.updateProgress(it.id, true, it.positionMs, it.durationMs)
        }
    }

    fun declineCatchUp(catchUp: CatchUp) = settings.setDeclinedCatchUp(catchUp.mediaId, catchUp.remoteProgress)

    private fun blankTrack(media: Media, api: AnimeTrackerApi, remote: AnimeListEntry) = MediaTrack(
        id = -1,
        mediaId = media.id,
        trackerId = api.trackerId,
        remoteId = remote.remoteId,
        libraryId = remote.libraryId,
        title = remote.title,
        lastEpisodeSeen = 0.0,
        totalEpisodes = 0,
        status = remote.status.value,
        score = 0.0,
        remoteUrl = remote.remoteUrl,
        startDate = 0,
        finishDate = 0,
        private = false,
    )

    private suspend fun resolve(media: Media): ResolvedIds = try {
        ids.resolve(media)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Anime tracking: id lookup failed" }
        ResolvedIds(emptyMap(), null)
    }

    private suspend fun writeLocal(track: MediaTrack, now: Long) {
        tracks.upsert(track)
        val meta = store.meta(track.mediaId, track.trackerId) ?: SyncMeta()
        store.setMeta(track.mediaId, track.trackerId, meta.copy(state = SyncState.SYNCING, localUpdatedAt = now))
        bump()
    }

    private fun setMeta(track: MediaTrack, meta: SyncMeta) {
        store.setMeta(track.mediaId, track.trackerId, meta)
        bump()
    }

    private fun bump() = _revision.update { it + 1 }

    private fun name(trackerId: Long) = api(trackerId)?.name ?: AnimeTrackers.initial(trackerId)

    private fun show(notice: TrackingNotice) {
        _notice.value = notice
        if (!notice.persistent) {
            scope.launch {
                delay(noticeMillis)
                _notice.update { if (it?.id == notice.id) null else it }
            }
        }
    }

    companion object {
        const val NOTICE_MS = 6_000L

        /** Chips, sheets and poster dots list trackers in this order. */
        val ORDER = listOf(AnimeTrackers.ANILIST, AnimeTrackers.MAL, AnimeTrackers.KITSU)
    }
}
