package mihon.feature.media.ui.detail

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import mihon.feature.media.core.StreamKind
import mihon.feature.media.core.SubDubChoice
import mihon.feature.media.runtime.MediaDetail
import mihon.feature.media.runtime.MediaSourceInfo
import mihon.feature.media.stremio.StremioRef
import mihon.feature.media.ui.recents.MediaUpdates
import shiori.domain.media.model.Media
import shiori.domain.media.model.MediaEpisode
import shiori.domain.media.model.MediaExternalId
import shiori.domain.media.model.MediaKind
import shiori.domain.media.model.MediaSources
import shiori.domain.media.repository.MediaEpisodeRepository
import shiori.domain.media.repository.MediaRepository
import mihon.feature.media.runtime.MediaEpisode as RemoteEpisode

/** Writes what a source returned into the media database, keeping the user's progress. */
@Inject
@SingleIn(AppScope::class)
class MediaSync(
    private val mediaRepository: MediaRepository,
    private val episodeRepository: MediaEpisodeRepository,
) {

    /**
     * Inserts or refreshes the entry and its episodes. [favorite] null keeps the stored value.
     * @return the stored entry.
     */
    suspend fun store(
        sourceId: Long,
        url: String,
        detail: MediaDetail,
        info: MediaSourceInfo?,
        episodes: List<RemoteEpisode>,
        favorite: Boolean? = null,
        now: Long = System.currentTimeMillis(),
    ): Media {
        val existing = mediaRepository.getByUrlAndSourceId(url, sourceId)
        val base = existing ?: Media.create(sourceId, url, detail.item.title.ifBlank { url })
        val updated = base.copy(
            kind = kindOf(info, detail.item.type),
            title = detail.item.title.ifBlank { base.title },
            description = detail.description ?: base.description,
            genre = detail.genres.ifEmpty { detail.item.genres }.ifEmpty { base.genre },
            thumbnailUrl = detail.item.cover ?: base.thumbnailUrl,
            backgroundUrl = detail.raw.string("banner") ?: detail.raw.string("backdrop") ?: base.backgroundUrl,
            year = detail.item.year ?: base.year,
            favorite = favorite ?: base.favorite,
            dateAdded = if (favorite == true && !base.favorite) now else base.dateAdded,
            initialized = true,
            lastUpdate = now,
        )
        val media = if (existing == null) {
            updated.copy(id = mediaRepository.insert(updated))
        } else {
            mediaRepository.update(updated)
            updated
        }
        syncEpisodes(media.id, episodes, now)
        listOfNotNull(
            detail.malId?.let { "mal" to it.toString() },
            detail.anilistId?.let { "anilist" to it.toString() },
            detail.tmdbId?.let { "tmdb" to it.toString() },
            detail.raw.string("imdbId")?.let { "imdb" to it },
            StremioRef.parse(url)?.takeIf { sourceId == MediaSources.STREMIO_ID }
                ?.let { MediaExternalId.STREMIO_PREFIX + it.type to it.id },
        ).forEach { (provider, id) -> mediaRepository.upsertExternalId(MediaExternalId(media.id, provider, id)) }
        return media
    }

    /** @return the episodes that are new for the user: none on a title's first sync. */
    suspend fun syncEpisodes(
        mediaId: Long,
        remote: List<RemoteEpisode>,
        now: Long = System.currentTimeMillis(),
    ): List<MediaEpisode> {
        val stored = episodeRepository.getByMediaId(mediaId)
        val diff = diff(mediaId, stored, remote, now)
        if (diff.inserts.isNotEmpty()) episodeRepository.insert(diff.inserts)
        diff.updates.forEach { episodeRepository.update(it) }
        diff.progress.forEach { episodeRepository.updateProgress(it.id, it.seen, it.positionMs, it.durationMs) }
        if (diff.deletes.isNotEmpty()) episodeRepository.delete(diff.deletes)
        return MediaUpdates.newInserts(stored, diff.inserts)
    }

    data class Diff(
        val inserts: List<MediaEpisode>,
        val updates: List<MediaEpisode>,
        /** Duplicate rows (same episode under a sub and a dub address) folded into the kept one. */
        val deletes: List<Long> = emptyList(),
        /** Kept rows that took over a deleted duplicate's progress. */
        val progress: List<MediaEpisode> = emptyList(),
    )

    companion object {

        /** The episode's identity whatever sub/dub kind its address carries (`anikoto://dub/1/2` = `…/sub/1/2`). */
        fun episodeKey(url: String): String = SubDubChoice.episodeUrl(url, StreamKind.SUB)

        /** New episodes by sub/dub-agnostic address and refreshed metadata for known ones; progress is never lost. */
        fun diff(mediaId: Long, stored: List<MediaEpisode>, remote: List<RemoteEpisode>, now: Long): Diff {
            // Stored duplicates of one episode: keep the one with the most progress, fold the others into it.
            val deletes = mutableListOf<Long>()
            val progress = mutableListOf<MediaEpisode>()
            val byKey = stored.groupBy { episodeKey(it.url) }.mapValues { (_, rows) ->
                if (rows.size == 1) return@mapValues rows[0]
                val keep = rows.maxWith(compareBy<MediaEpisode>({ it.seen }, { it.positionMs }, { -it.id }))
                deletes += rows.filter { it.id != keep.id }.map { it.id }
                val seen = rows.any { it.seen }
                if (seen != keep.seen) {
                    val merged = keep.copy(seen = seen)
                    progress += merged
                    merged
                } else {
                    keep
                }
            }
            val inserts = mutableListOf<MediaEpisode>()
            val updates = mutableListOf<MediaEpisode>()
            remote.distinctBy { episodeKey(it.url) }.forEachIndexed { index, episode ->
                val fresh = fromRemote(mediaId, episode, index, now)
                val known = byKey[episodeKey(episode.url)]
                if (known == null) {
                    inserts += fresh
                } else {
                    val merged = known.copy(
                        name = fresh.name,
                        episodeNumber = fresh.episodeNumber,
                        seasonNumber = fresh.seasonNumber,
                        sourceOrder = fresh.sourceOrder,
                        filler = fresh.filler || known.filler,
                        previewUrl = fresh.previewUrl ?: known.previewUrl,
                        durationMs = known.durationMs.takeIf { it > 0 } ?: fresh.durationMs,
                    )
                    if (merged != known) updates += merged
                }
            }
            return Diff(inserts, updates, deletes, progress)
        }

        fun fromRemote(mediaId: Long, episode: RemoteEpisode, index: Int, now: Long) =
            MediaEpisode.create(episode.url, episode.title.orEmpty()).copy(
                mediaId = mediaId,
                episodeNumber = episode.number,
                seasonNumber = seasonOf(episode) ?: -1.0,
                sourceOrder = index.toLong(),
                dateFetch = now,
                filler = isFiller(episode),
                durationMs = durationMsOf(episode),
                previewUrl = episode.thumbnail,
            )

        fun seasonOf(episode: RemoteEpisode): Double? = (episode.raw["season"] as? JsonPrimitive)?.doubleOrNull

        fun isFiller(episode: RemoteEpisode): Boolean =
            (episode.raw["filler"] as? JsonPrimitive)?.booleanOrNull
                ?: (episode.raw["isFiller"] as? JsonPrimitive)?.booleanOrNull
                ?: false

        /** `duration` in seconds (or milliseconds when it is clearly too large for seconds). */
        fun durationMsOf(episode: RemoteEpisode): Long {
            val value = (episode.raw["duration"] as? JsonPrimitive)?.doubleOrNull ?: return 0
            return if (value > 100_000) value.toLong() else (value * 1000).toLong()
        }

        /** Anime sources make anime; anything else is a show unless the item says it is a movie. */
        fun kindOf(info: MediaSourceInfo?, itemType: String?): MediaKind {
            val types = info?.type.orEmpty().map { it.lowercase() }
            if (types.isEmpty() || "anime" in types) return MediaKind.ANIME
            return if (itemType?.lowercase() == "movie") MediaKind.MOVIE else MediaKind.TV
        }
    }
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
