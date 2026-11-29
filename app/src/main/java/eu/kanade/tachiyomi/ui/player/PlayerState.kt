package eu.kanade.tachiyomi.ui.player

import androidx.compose.runtime.Immutable
import mihon.feature.media.core.MediaStream
import mihon.feature.media.core.SkipSegment
import mihon.feature.media.core.StreamKind
import mihon.feature.media.core.SubtitleRef

/** Same names as the iOS `PlayerPhase`. */
enum class PlayerPhase {
    IDLE,

    /** Asking the source for streams. */
    RESOLVING,

    /** A stream is loading (first start, failover, quality or source switch). */
    LOADING,
    PLAYING,
    PAUSED,

    /** Playing, but waiting for data. */
    BUFFERING,
    ENDED,

    /** Nothing could be played: [PlayerState.deadEnd] says why. */
    FAILED,
}

enum class PlayerFit { FIT, FILL, STRETCH }

/** A variant the engine can lock to. [height] null is Auto. */
@Immutable
data class QualityOption(val height: Int?, val label: String, val bitrate: Int = 0)

@Immutable
data class AudioOption(val id: String, val label: String, val language: String?)

/** An external subtitle track. Index -1 in [PlayerState.selectedSubtitle] means off. */
@Immutable
data class SubtitleOption(val ref: SubtitleRef, val label: String)

@Immutable
data class ResumePrompt(val positionMs: Long)

/** "Next episode" pill near the end, then the "Up next in N" card once the episode ends with autoplay on. */
@Immutable
data class UpNext(
    val episode: PlayerEpisode,
    /** Seconds left before autoplay, or null while it is only the pill. */
    val countdown: Int? = null,
)

/** Transient messages; the UI words them. */
sealed interface PlayerToast {
    data class TryingNext(val label: String) : PlayerToast

    data class Skipped(val type: mihon.feature.media.core.SkipType) : PlayerToast

    data object SubtitleFailed : PlayerToast

    data object NoOtherKind : PlayerToast
}

@Immutable
data class DeadEnd(val message: String, val triedCount: Int)

/**
 * Everything the player UI draws, published at most about once a second; the seek bar watches
 * [PlayerViewModel.position] for the smooth value. Field names match the iOS model.
 */
@Immutable
data class PlayerState(
    val title: String = "",
    val episode: PlayerEpisode? = null,
    val episodes: List<PlayerEpisode> = emptyList(),
    val phase: PlayerPhase = PlayerPhase.IDLE,

    val streams: List<MediaStream> = emptyList(),
    val activeStream: MediaStream? = null,
    val triedStreams: Set<String> = emptySet(),
    val kind: StreamKind? = null,
    val availableKinds: List<StreamKind> = emptyList(),

    val qualities: List<QualityOption> = emptyList(),
    /** Locked height, or null for Auto. */
    val selectedQuality: Int? = null,
    /** Height Auto is currently playing, for the "Auto (720p)" label. */
    val playingHeight: Int? = null,
    val audioTracks: List<AudioOption> = emptyList(),
    val selectedAudio: String? = null,

    val subtitles: List<SubtitleOption> = emptyList(),
    val selectedSubtitle: Int = -1,
    val subtitleDelayMs: Long = 0,
    val subtitleLoading: Boolean = false,

    val skipSegments: List<SkipSegment> = emptyList(),
    val skipPill: SkipSegment? = null,
    val upNext: UpNext? = null,
    val resumePrompt: ResumePrompt? = null,
    val deadEnd: DeadEnd? = null,
    /** A short message, cleared after a few seconds. */
    val toast: PlayerToast? = null,

    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val rate: Float = 1f,
    /** Long-press 2× is held. */
    val boosting: Boolean = false,
    val fit: PlayerFit = PlayerFit.FIT,
    val zoom: Float = 1f,
    val locked: Boolean = false,
    val inPip: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
) {
    val hasPrevious: Boolean get() = episode != null && episodes.indexOfFirst { it.id == episode.id } > 0
    val isPlaying: Boolean get() = phase == PlayerPhase.PLAYING || phase == PlayerPhase.BUFFERING
    val isLoading: Boolean
        get() = phase == PlayerPhase.RESOLVING || phase == PlayerPhase.LOADING || phase == PlayerPhase.BUFFERING
}

/** The fast-changing values, sampled about four times a second, for the seek bar and subtitle overlay. */
@Immutable
data class PlayerPosition(val positionMs: Long = 0, val durationMs: Long = 0, val bufferedMs: Long = 0)
