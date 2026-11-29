package eu.kanade.tachiyomi.ui.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import mihon.feature.media.core.MediaStream
import mihon.feature.media.core.SkipSegment
import mihon.feature.media.core.SkipType
import mihon.feature.media.core.StreamKind
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private lateinit var engine: FakeEngine
    private val viewModels = mutableListOf<PlayerViewModel>()

    private val episodes = listOf(
        PlayerEpisode("e1", 1.0, durationMs = MINUTES_24),
        PlayerEpisode("e2", 2.0, durationMs = MINUTES_24),
        PlayerEpisode("e3", 3.0, durationMs = MINUTES_24),
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine = FakeEngine()
    }

    @AfterEach
    fun tearDown() {
        viewModels.forEach { it.release() }
        Dispatchers.resetMain()
    }

    private fun stream(label: String, kind: StreamKind = StreamKind.SUB, quality: String = "1080p") =
        MediaStream(url = "https://cdn.example/$label/${kind.raw}.m3u8", quality = quality, label = label, kind = kind)

    private fun viewModel(
        episodes: List<PlayerEpisode> = this.episodes,
        start: String = "e1",
        settings: PlayerSettings = PlayerSettings(),
        resolve: suspend (PlayerEpisode) -> List<MediaStream> = { listOf(stream("A"), stream("B")) },
        onProgress: (PlayerEpisode, Long, Long) -> Unit = { _, _, _ -> },
        onWatched: (PlayerEpisode) -> Unit = {},
        skips: List<SkipSegment> = emptyList(),
        malId: Int? = null,
    ): PlayerViewModel {
        val session = PlaybackSession(
            mediaId = "m",
            title = "Show",
            kind = PlayerMediaKind.ANIME,
            episodes = episodes,
            startEpisodeId = start,
            resolve = resolve,
            onProgress = { e, p, d -> onProgress(e, p, d) },
            onWatched = { onWatched(it) },
            malId = malId,
        )
        return PlayerViewModel(
            session = session,
            engine = engine,
            settings = settings,
            subtitleFetcher = { _, _ -> ByteArray(0) },
            skipTimes = { _, _, _ -> skips },
            clock = { dispatcher.scheduler.currentTime },
        ).also { viewModels += it }
    }

    private fun advance(ms: Long) {
        dispatcher.scheduler.advanceTimeBy(ms)
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun `fails over in rank order then dead-ends`() {
        val vm = viewModel(resolve = { listOf(stream("A"), stream("B"), stream("C")) })
        scope.runCurrent()
        assertEquals("A", engine.loaded.last().first.label)

        engine.emit(EngineEvent.Error("HTTP 403"))
        assertEquals("B", engine.loaded.last().first.label)

        // B never becomes ready: the watchdog moves on.
        advance(PlayerViewModel.START_TIMEOUT_MS + 1)
        assertEquals("C", engine.loaded.last().first.label)

        engine.emit(EngineEvent.Error("HTTP 404"))
        val state = vm.state.value
        assertEquals(PlayerPhase.FAILED, state.phase)
        assertEquals(3, state.deadEnd?.triedCount)
        assertEquals(listOf("A", "B", "C"), engine.loaded.map { it.first.label })
    }

    @Test
    fun `failover keeps the start position`() {
        viewModel(episodes = listOf(PlayerEpisode("e1", 1.0, positionMs = 300_000, durationMs = MINUTES_24)))
        scope.runCurrent()
        assertEquals(300_000L, engine.loaded.last().second)
        engine.emit(EngineEvent.Error("HTTP 403"))
        assertEquals(300_000L, engine.loaded.last().second)
    }

    @Test
    fun `verifies resume when the host ignores the start position`() {
        val vm = viewModel(episodes = listOf(PlayerEpisode("e1", 1.0, positionMs = 600_000, durationMs = MINUTES_24)))
        engine.ignoreStart = true
        scope.runCurrent()
        assertEquals(ResumePrompt(600_000), vm.state.value.resumePrompt)
        engine.ready()
        assertEquals(0L, engine.positionMs)

        advance(PlayerViewModel.RESUME_VERIFY_INTERVAL_MS + 1)
        assertEquals(listOf(600_000L), engine.seeks)
        assertEquals(600_000L, engine.positionMs)

        // Reached: no more seeks.
        advance(PlayerViewModel.RESUME_VERIFY_INTERVAL_MS * 4)
        assertEquals(1, engine.seeks.size)
    }

    @Test
    fun `start over seeks to zero and drops the pill`() {
        val vm = viewModel(episodes = listOf(PlayerEpisode("e1", 1.0, positionMs = 600_000, durationMs = MINUTES_24)))
        scope.runCurrent()
        engine.ready()
        vm.startOver()
        assertEquals(0L, engine.positionMs)
        assertNull(vm.state.value.resumePrompt)
    }

    @Test
    fun `positions under the floor are not resumed`() {
        val vm = viewModel(episodes = listOf(PlayerEpisode("e1", 1.0, positionMs = 20_000, durationMs = MINUTES_24)))
        scope.runCurrent()
        assertEquals(0L, engine.loaded.last().second)
        assertNull(vm.state.value.resumePrompt)
    }

    @Test
    fun `up next counts down and can be cancelled`() {
        val vm = viewModel()
        scope.runCurrent()
        engine.ready()
        engine.positionMs = MINUTES_24 - 60_000
        advance(PlayerViewModel.TICK_MS)
        assertEquals("e2", vm.state.value.upNext?.episode?.id)
        assertNull(vm.state.value.upNext?.countdown)

        engine.positionMs = MINUTES_24
        engine.emit(EngineEvent.Ended)
        advance(1)
        assertEquals(5, vm.state.value.upNext?.countdown)
        advance(2_000)
        assertEquals(3, vm.state.value.upNext?.countdown)

        vm.cancelUpNext()
        advance(10_000)
        assertNull(vm.state.value.upNext)
        assertEquals("e1", vm.state.value.episode?.id)
        assertEquals(1, engine.loaded.size)
    }

    @Test
    fun `up next autoplays after the countdown`() {
        val vm = viewModel()
        scope.runCurrent()
        engine.ready()
        engine.positionMs = MINUTES_24
        engine.emit(EngineEvent.Ended)
        advance(PlayerViewModel.UP_NEXT_COUNTDOWN * 1_000L + 1)
        assertEquals("e2", vm.state.value.episode?.id)
        assertEquals(2, engine.loaded.size)
    }

    @Test
    fun `no autoplay when the setting is off`() {
        val vm = viewModel(settings = PlayerSettings(autoplay = false))
        scope.runCurrent()
        engine.ready()
        engine.emit(EngineEvent.Ended)
        advance(10_000)
        assertEquals("e1", vm.state.value.episode?.id)
    }

    @Test
    fun `sub dub switch re-resolves and keeps the position`() {
        var resolves = 0
        val vm = viewModel(
            resolve = {
                resolves++
                listOf(stream("A", StreamKind.SUB), stream("A", StreamKind.DUB))
            },
        )
        scope.runCurrent()
        engine.ready()
        engine.positionMs = 421_000
        assertEquals(StreamKind.SUB, vm.state.value.activeStream?.kind)

        vm.switchKind(StreamKind.DUB)
        scope.runCurrent()
        assertEquals(2, resolves)
        assertEquals(StreamKind.DUB, engine.loaded.last().first.kind)
        assertEquals(421_000L, engine.loaded.last().second)
        assertEquals(listOf(StreamKind.SUB, StreamKind.DUB), vm.state.value.availableKinds)
    }

    @Test
    fun `source switch keeps the position`() {
        val vm = viewModel()
        scope.runCurrent()
        engine.ready()
        engine.positionMs = 90_000
        vm.selectStream(vm.state.value.streams[1])
        assertEquals("B", engine.loaded.last().first.label)
        assertEquals(90_000L, engine.loaded.last().second)
    }

    @Test
    fun `watched fires once`() {
        val watched = mutableListOf<String>()
        val vm = viewModel(onWatched = { watched += it.id })
        scope.runCurrent()
        engine.ready()
        engine.positionMs = (MINUTES_24 * 0.91).toLong()
        advance(PlayerViewModel.TICK_MS)
        engine.positionMs += 5_000
        advance(PlayerViewModel.TICK_MS * 4)
        engine.emit(EngineEvent.Ended)
        advance(1)
        assertEquals(listOf("e1"), watched)
        assertTrue(vm.state.value.episodes.first { it.id == "e1" }.seen)
    }

    @Test
    fun `watched counts from the ending segment`() {
        val watched = mutableListOf<String>()
        viewModel(
            onWatched = { watched += it.id },
            resolve = {
                listOf(stream("A").copy(skips = listOf(SkipSegment(SkipType.ED, 1_300_000, 1_390_000))))
            },
        )
        scope.runCurrent()
        engine.ready()
        engine.positionMs = 1_300_500
        advance(PlayerViewModel.TICK_MS)
        assertEquals(listOf("e1"), watched)
    }

    @Test
    fun `progress is throttled and written on pause`() {
        val writes = mutableListOf<Long>()
        val vm = viewModel(onProgress = { _, p, _ -> writes += p })
        scope.runCurrent()
        engine.ready()
        for (i in 1..80) {
            engine.positionMs += PlayerViewModel.TICK_MS
            advance(PlayerViewModel.TICK_MS)
        }
        // 20 s of playback: one write per 10 s.
        assertEquals(2, writes.size)
        engine.positionMs += 3_000
        vm.pause()
        advance(1)
        assertEquals(3, writes.size)
        assertEquals(engine.positionMs, writes.last())
        // Same position again: not written twice.
        vm.onStop()
        advance(1)
        assertEquals(3, writes.size)
    }

    @Test
    fun `auto-skips enabled segments once and offers a pill for the rest`() {
        val vm = viewModel(
            settings = PlayerSettings(skipToggles = mihon.feature.media.core.SkipToggles(op = true)),
            resolve = {
                listOf(
                    stream("A").copy(
                        skips = listOf(
                            SkipSegment(SkipType.OP, 60_000, 150_000),
                            SkipSegment(SkipType.ED, 1_300_000, 1_390_000),
                        ),
                    ),
                )
            },
        )
        scope.runCurrent()
        engine.ready()
        engine.positionMs = 61_000
        advance(PlayerViewModel.TICK_MS)
        assertEquals(150_000L, engine.positionMs)

        vm.seekTo(70_000)
        advance(PlayerViewModel.TICK_MS)
        assertEquals(70_000L, engine.positionMs)
        assertEquals(SkipType.OP, vm.state.value.skipPill?.type)

        engine.positionMs = 1_310_000
        advance(PlayerViewModel.TICK_MS)
        assertEquals(SkipType.ED, vm.state.value.skipPill?.type)
    }

    @Test
    fun `aniskip fills in when the source has no segments`() {
        val vm = viewModel(malId = 1, skips = listOf(SkipSegment(SkipType.OP, 10_000, 100_000)))
        scope.runCurrent()
        engine.ready()
        advance(PlayerViewModel.TICK_MS * 2)
        assertEquals(listOf(SkipSegment(SkipType.OP, 10_000, 100_000)), vm.state.value.skipSegments)
    }

    @Test
    fun `next and previous follow the episode order`() {
        val vm = viewModel(start = "e2")
        scope.runCurrent()
        assertTrue(vm.state.value.hasPrevious)
        vm.previous()
        scope.runCurrent()
        assertEquals("e1", vm.state.value.episode?.id)
        vm.next()
        scope.runCurrent()
        assertEquals("e2", vm.state.value.episode?.id)
    }

    @Test
    fun `resolver failure dead-ends and retry resolves again`() {
        var calls = 0
        val vm = viewModel(
            resolve = {
                calls++
                if (calls == 1) error("offline") else listOf(stream("A"))
            },
        )
        scope.runCurrent()
        assertEquals(PlayerPhase.FAILED, vm.state.value.phase)
        assertNotNull(vm.state.value.deadEnd)
        vm.retry()
        scope.runCurrent()
        assertEquals(PlayerPhase.LOADING, vm.state.value.phase)
        engine.ready()
        assertEquals(PlayerPhase.PLAYING, vm.state.value.phase)
    }

    private class FakeEngine : PlayerEngine {
        override val supportsMkv = true
        override var listener: ((EngineEvent) -> Unit)? = null
        val loaded = mutableListOf<Pair<MediaStream, Long>>()
        val seeks = mutableListOf<Long>()
        var positionMs = 0L
        var durationMs = 0L
        var playing = false
        var ignoreStart = false

        override fun load(stream: MediaStream, startPositionMs: Long) {
            loaded += stream to startPositionMs
            positionMs = if (ignoreStart) 0 else startPositionMs
            durationMs = 0
            playing = false
        }

        fun ready(duration: Long = MINUTES_24) {
            durationMs = duration
            playing = true
            emit(EngineEvent.Ready)
            emit(EngineEvent.PlayingChanged(true))
        }

        fun emit(event: EngineEvent) {
            listener?.invoke(event)
        }

        override fun play() {
            playing = true
            emit(EngineEvent.PlayingChanged(true))
        }

        override fun pause() {
            playing = false
            emit(EngineEvent.PlayingChanged(false))
        }

        override fun seekTo(positionMs: Long) {
            seeks += positionMs
            this.positionMs = positionMs
        }

        override fun setSpeed(speed: Float) = Unit
        override fun selectQuality(height: Int?) = Unit
        override fun selectAudio(id: String?) = Unit
        override fun position() = PlayerPosition(positionMs, durationMs, positionMs)
        override fun isPlaying() = playing
        override fun stop() {
            playing = false
        }

        override fun release() = Unit
    }

    companion object {
        const val MINUTES_24 = 24 * 60_000L
    }
}
