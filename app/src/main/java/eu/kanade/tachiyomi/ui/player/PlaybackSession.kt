package eu.kanade.tachiyomi.ui.player

import mihon.feature.media.core.MediaStream
import mihon.feature.media.core.StreamKind
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class PlayerMediaKind { ANIME, TV, MOVIE }

/**
 * One episode as the player sees it. [id] is the caller's key (the `media_episode` id as a string, a Stremio id...).
 * [number] is relative to the AniList/MAL entry, which is what AniSkip and trackers get. Positions in milliseconds.
 */
data class PlayerEpisode(
    val id: String,
    val number: Double,
    val title: String? = null,
    val still: String? = null,
    val season: Int? = null,
    val filler: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val seen: Boolean = false,
)

/**
 * What a caller hands the player. Hooks run on the player's scope; they should be quick or switch dispatcher
 * themselves. Nothing here is written when [incognito] is set.
 *
 * - [resolve] returns the streams for an episode (the source's `getVideoSources`). It is called again for a sub/dub
 *   switch and for "Try again", since stream URLs often expire.
 * - [onProgress] gets throttled position writes (every 10 s while playing, and on pause, seek, stop, PiP change,
 *   episode change and the watched threshold).
 * - [onWatched] fires once per episode when [mihon.feature.media.core.WatchProgressPolicy.isWatched] first holds.
 * - [onHistory] fires once per episode when it first starts playing.
 * - [onStreamChosen] lets the caller remember the label and kind the user ends up on for this title.
 */
class PlaybackSession(
    val mediaId: String,
    val title: String,
    val kind: PlayerMediaKind,
    val episodes: List<PlayerEpisode>,
    val startEpisodeId: String,
    val resolve: suspend (PlayerEpisode) -> List<MediaStream>,
    val onProgress: suspend (episode: PlayerEpisode, positionMs: Long, durationMs: Long) -> Unit = { _, _, _ -> },
    val onWatched: suspend (PlayerEpisode) -> Unit = {},
    val onHistory: suspend (PlayerEpisode) -> Unit = {},
    val onStreamChosen: (PlayerEpisode, MediaStream) -> Unit = { _, _ -> },
    val malId: Int? = null,
    val preferredKind: StreamKind? = null,
    val rememberedLabel: String? = null,
    val incognito: Boolean = false,
) {
    val startEpisode: PlayerEpisode
        get() = episodes.firstOrNull { it.id == startEpisodeId } ?: episodes.first()
}

/**
 * Hands a [PlaybackSession] (which holds lambdas, so it can't go in an Intent) to [PlayerActivity]. The intent
 * carries only the key. A session lost to process death means the activity finishes, which is what the caller's
 * screen expects anyway.
 */
object PlaybackSessionHolder {
    const val EXTRA_KEY = "eu.kanade.tachiyomi.ui.player.SESSION"

    private val sessions = ConcurrentHashMap<String, PlaybackSession>()

    fun put(session: PlaybackSession): String = UUID.randomUUID().toString().also { sessions[it] = session }

    fun get(key: String?): PlaybackSession? = key?.let { sessions[it] }

    fun remove(key: String?) {
        key?.let { sessions.remove(it) }
    }
}
