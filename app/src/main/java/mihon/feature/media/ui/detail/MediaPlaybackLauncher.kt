package mihon.feature.media.ui.detail

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.ui.player.PlaybackEvent
import eu.kanade.tachiyomi.ui.player.PlayerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.map
import mihon.domain.source.health.SourceOperation
import mihon.feature.media.core.MediaStream
import mihon.feature.media.core.StreamOffer
import mihon.feature.media.core.SubDubChoice
import mihon.feature.media.download.MediaDownloads
import mihon.feature.media.runtime.MediaOptions
import mihon.feature.media.stremio.AnimeStremioBridge
import mihon.feature.media.tracking.MediaTrackingManager
import mihon.feature.media.tracking.TrackingPlayerHooks
import mihon.feature.media.tracking.TrackingTexts
import mihon.feature.media.ui.MediaPreferences
import mihon.feature.sourcehealth.SourceHealthMonitor
import shiori.domain.media.model.Media
import shiori.domain.media.model.MediaEpisode
import shiori.domain.media.model.MediaKind
import shiori.domain.media.model.MediaSources
import shiori.domain.media.repository.MediaEpisodeRepository
import shiori.domain.media.repository.MediaRepository

/** The source this entry came from is not installed (any more). */
class MediaSourceMissingException(val sourceId: Long) : Exception("Media source $sourceId is not installed")

/** Starts the player for a stored entry: from the library, Recents or the detail page. */
@Inject
@SingleIn(AppScope::class)
class MediaPlaybackLauncher(
    private val mediaRepository: MediaRepository,
    private val episodeRepository: MediaEpisodeRepository,
    private val providers: MediaProviders,
    private val showInfo: MediaShowInfo,
    private val preferences: MediaPreferences,
    private val basePreferences: BasePreferences,
    private val tracking: MediaTrackingManager,
    private val appContext: Context,
    private val downloads: MediaDownloads,
    private val health: SourceHealthMonitor,
) {

    fun mediaKey(media: Media) = "${media.sourceId}|${media.url}"

    /**
     * What the source picker lists for one episode, with the title's sub/dub preference. Anime also gets the streams
     * of Stremio add-ons that serve anime by Kitsu, MAL or IMDb id, when any is installed.
     */
    suspend fun offer(media: Media, episode: MediaEpisode): StreamOffer = coroutineScope {
        val category = preferences.preferredCategory(mediaKey(media)).get().ifBlank { null }
        val bridged = async {
            if (media.kind != MediaKind.ANIME) return@async StreamOffer.EMPTY
            // Extra streams only: a failing lookup must not cost the source's own list.
            try {
                animeAddonOffer(media, episode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                StreamOffer.EMPTY
            }
        }
        providers.require(media.sourceId).offer(episode.url, MediaOptions(category = category)) + bridged.await()
    }

    private suspend fun animeAddonOffer(media: Media, episode: MediaEpisode): StreamOffer {
        val number =
            episode.episodeNumber.takeIf { it >= 1 && it == Math.floor(it) }?.toInt() ?: return StreamOffer.EMPTY
        val ids = mediaRepository.getExternalIdsByMediaIds(listOf(media.id))[media.id].orEmpty()
            .associate { it.provider to it.externalId }
        val anilist = ids["anilist"]?.toLongOrNull()
        val mal = ids["mal"]?.toLongOrNull()
        if (anilist == null && mal == null) return StreamOffer.EMPTY
        val json = showInfo.aniZipJson(anilist, mal) ?: return StreamOffer.EMPTY
        val bridge = AnimeStremioBridge.parse(json) ?: return StreamOffer.EMPTY
        val refs = AnimeStremioBridge.videoRefs(bridge, number, movie = media.kind == MediaKind.MOVIE)
        if (refs.isEmpty() || !providers.stremio.hasStreams(refs)) return StreamOffer.EMPTY
        return providers.stremio.offer(refs)
    }

    /** A JS source's stream lookups feed its source health; Stremio add-ons record their own. */
    private suspend fun streamsWithHealth(sourceId: Long, block: suspend () -> List<MediaStream>): List<MediaStream> {
        if (sourceId == MediaSources.STREMIO_ID) return block()
        return try {
            block().also {
                health.record(sourceId, SourceOperation.Pages, if (it.isEmpty()) NoStreamsException() else null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            health.record(sourceId, SourceOperation.Pages, e)
            throw e
        }
    }

    private class NoStreamsException : Exception("No streams")

    suspend fun play(
        context: Context,
        media: Media,
        episodeId: Long? = null,
        chosen: MediaStream? = null,
        offersSubAndDub: Boolean = false,
    ) {
        val host = providers.require(media.sourceId)
        val key = mediaKey(media)
        val category = preferences.preferredCategory(key)
        // A sub or dub server picked in the source sheet becomes the title's choice.
        chosen?.takeIf { media.kind == MediaKind.ANIME && !SubDubChoice.isMultiAudio(it) }
            ?.let { SubDubChoice.category(SubDubChoice.effectiveKind(it)) }
            ?.let(category::set)
        val episodes = episodeRepository.getByMediaId(media.id)
        if (episodes.isEmpty()) throw IllegalStateException("No episodes")
        val externalIds = mediaRepository.getExternalIdsByMediaIds(listOf(media.id))[media.id].orEmpty()
        val malId = externalIds.firstOrNull { it.provider == "mal" }?.externalId?.toIntOrNull()
        val imdbId = externalIds.firstOrNull { it.provider == "imdb" }?.externalId?.takeIf { it.startsWith("tt") }
        val label = preferences.rememberedLabel(key)
        val hooks = TrackingPlayerHooks(tracking, media)
        val subtitleLanguage = preferences.subtitleLanguage(key)
        val audioLanguage = preferences.audioLanguage(key)
        val session = MediaPlayback.session(
            media = media,
            episodes = episodes,
            startEpisodeId = episodeId,
            repository = episodeRepository,
            resolve = { url, category ->
                streamsWithHealth(media.sourceId) { host.getVideoSources(url, MediaOptions(category = category)) }
            },
            downloaded = { downloads.downloadedStream(it) },
            fallback = { url, _ ->
                val episode = episodes.firstOrNull { it.url == url }
                if (episode == null ||
                    media.kind != MediaKind.ANIME
                ) {
                    emptyList()
                } else {
                    animeAddonOffer(media, episode).streams
                }
            },
            category = category.get().ifBlank { null },
            offersSubAndDub = offersSubAndDub && media.kind == MediaKind.ANIME,
            onKindChosen = { kind -> SubDubChoice.category(kind)?.let(category::set) },
            rememberedLabel = chosen?.label ?: label.get(),
            malId = malId,
            incognito = basePreferences.incognitoMode.get(),
            chosen = chosen,
            onStreamChosen = { stream -> stream.label?.takeIf { stream.downloadId == null }?.let(label::set) },
            imdbId = imdbId,
            memory = TrackMemory(
                subtitle = subtitleLanguage.get(),
                audio = audioLanguage.get(),
                onSubtitle = subtitleLanguage::set,
                onAudio = audioLanguage::set,
            ),
            onEpisodeWatched = {
                downloads.onWatched(it.id)
                hooks.onWatched(it.id.toString(), it.episodeNumber, it.seasonNumber)
            },
            onPlayback = { episode, event, position, duration ->
                when (event) {
                    PlaybackEvent.PLAY -> downloads.flushWatched(playing = episode.id)
                    PlaybackEvent.CLOSE -> downloads.flushWatched()
                    PlaybackEvent.PAUSE -> Unit
                }
                hooks.onPlayback(
                    episode.id.toString(),
                    episode.episodeNumber,
                    episode.seasonNumber,
                    event,
                    position,
                    duration,
                )
            },
            notices = tracking.notice.map { notice ->
                notice?.takeIf { it.mediaId == media.id }?.let { TrackingTexts.playerNotice(appContext, it) }
            },
            onNoticeAction = { shown ->
                tracking.notice.value?.takeIf { it.id == shown.id }?.let { tracking.launch { act(it) } }
            },
            onNoticeDismiss = { shown -> tracking.notice.value?.takeIf { it.id == shown.id }?.let(tracking::dismiss) },
        )
        context.startActivity(PlayerActivity.newIntent(context, session))
    }
}
