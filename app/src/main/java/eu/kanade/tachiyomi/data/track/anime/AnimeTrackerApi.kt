package eu.kanade.tachiyomi.data.track.anime

import eu.kanade.tachiyomi.data.track.myanimelist.MALTokenExpired
import eu.kanade.tachiyomi.network.HttpException
import shiori.domain.media.model.MediaTrack
import java.io.IOException

/**
 * An anime list status as stored in `media_track.status`, shared with the iOS app and backups. The values match the
 * manga trackers' reading statuses so a tracker's own mapping reads the same either way.
 */
enum class AnimeStatus(val value: Long) {
    WATCHING(1),
    COMPLETED(2),
    ON_HOLD(3),
    DROPPED(4),
    PLAN_TO_WATCH(5),
    REWATCHING(6),
    ;

    companion object {
        fun from(value: Long): AnimeStatus? = entries.firstOrNull { it.value == value }
    }
}

/**
 * The user's list entry on a tracker. [score] is on the 0–10 scale `media_track.score` uses, [updatedAt] and the
 * dates are epoch milliseconds (0 when unknown).
 */
data class AnimeListEntry(
    val remoteId: Long,
    val libraryId: Long?,
    val title: String,
    val status: AnimeStatus,
    val progress: Int,
    val totalEpisodes: Int,
    val score: Double,
    val startDate: Long,
    val finishDate: Long,
    val updatedAt: Long,
    val private: Boolean,
    val remoteUrl: String,
    /** Extra titles and the other service's id, used when importing the list. */
    val altTitles: List<String> = emptyList(),
    val malId: Long? = null,
    val cover: String? = null,
    val year: Int? = null,
)

data class AnimeSearchResult(
    val remoteId: Long,
    val title: String,
    val altTitles: List<String>,
    val cover: String?,
    val totalEpisodes: Int,
    val year: Int?,
    val format: String?,
    val remoteUrl: String,
    val malId: Long? = null,
)

/** One anime tracker on the same login as its manga tracker. */
interface AnimeTrackerApi {
    val trackerId: Long
    val name: String
    val isLoggedIn: Boolean

    /** Whether [list] can import the user's whole anime list. */
    val canImport: Boolean get() = false

    suspend fun search(query: String): List<AnimeSearchResult>

    /** The user's entry for [remoteId], or null when it is not on their list. */
    suspend fun getEntry(remoteId: Long): AnimeListEntry?

    /** Creates or updates the entry from [track]; returns the track with the remote library id and update time. */
    suspend fun save(track: MediaTrack): SavedEntry

    suspend fun delete(track: MediaTrack)

    suspend fun list(): List<AnimeListEntry> = emptyList()
}

data class SavedEntry(val libraryId: Long?, val updatedAt: Long)

/** The tracker refused the login; the user has to log in again in Settings → Tracking. */
class AnimeTrackerAuthException(message: String) : IOException(message)

object AnimeTrackerErrors {
    fun isAuth(e: Throwable): Boolean = e is AnimeTrackerAuthException ||
        (e is HttpException && e.code == 401) ||
        e is MALTokenExpired ||
        e.message?.contains("Not authenticated", ignoreCase = true) == true ||
        e.message?.contains("Token expired", ignoreCase = true) == true

    /** Errors a retry can't fix: a bad request or a missing title. */
    fun isPermanent(e: Throwable): Boolean = e is HttpException && e.code in 400..499 && e.code != 401 &&
        e.code != 408 && e.code != 429
}

/** The tracker short names the chips and poster dots show. */
object AnimeTrackers {
    const val MAL = 1L
    const val ANILIST = 2L
    const val KITSU = 3L

    fun initial(trackerId: Long): String = when (trackerId) {
        MAL -> "MAL"
        ANILIST -> "AL"
        KITSU -> "K"
        else -> "?"
    }

    /** The provider name in `media_external_id`. */
    fun provider(trackerId: Long): String = when (trackerId) {
        MAL -> "mal"
        ANILIST -> "anilist"
        KITSU -> "kitsu"
        else -> trackerId.toString()
    }
}
