package mihon.feature.media.ui.detail

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.ui.player.PlayerActivity
import kotlinx.coroutines.flow.map
import mihon.feature.media.core.MediaStream
import mihon.feature.media.runtime.MediaOptions
import mihon.feature.media.runtime.MediaSourceHost
import mihon.feature.media.runtime.MediaSourceManager
import mihon.feature.media.tracking.MediaTrackingManager
import mihon.feature.media.tracking.TrackingTexts
import mihon.feature.media.ui.MediaPreferences
import shiori.domain.media.model.Media
import shiori.domain.media.model.MediaEpisode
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
    private val sources: MediaSourceManager,
    private val preferences: MediaPreferences,
    private val basePreferences: BasePreferences,
    private val tracking: MediaTrackingManager,
    private val appContext: Context,
) {

    fun mediaKey(media: Media) = "${media.sourceId}|${media.url}"

    private suspend fun host(sourceId: Long): MediaSourceHost {
        sources.start()
        return sources.source(sourceId) ?: throw MediaSourceMissingException(sourceId)
    }

    /** The streams of one episode for the source picker, with the title's sub/dub preference. */
    suspend fun streams(media: Media, episode: MediaEpisode): List<MediaStream> {
        val category = preferences.preferredCategory(mediaKey(media)).get().ifBlank { null }
        return host(media.sourceId).getVideoSources(episode.url, MediaOptions(category = category))
    }

    suspend fun play(context: Context, media: Media, episodeId: Long? = null, chosen: MediaStream? = null) {
        val host = host(media.sourceId)
        val key = mediaKey(media)
        val episodes = episodeRepository.getByMediaId(media.id)
        if (episodes.isEmpty()) throw IllegalStateException("No episodes")
        val externalIds = mediaRepository.getExternalIdsByMediaIds(listOf(media.id))[media.id].orEmpty()
        val malId = externalIds.firstOrNull { it.provider == "mal" }?.externalId?.toIntOrNull()
        val imdbId = externalIds.firstOrNull { it.provider == "imdb" }?.externalId?.takeIf { it.startsWith("tt") }
        val label = preferences.rememberedLabel(key)
        val subtitleLanguage = preferences.subtitleLanguage(key)
        val audioLanguage = preferences.audioLanguage(key)
        val session = MediaPlayback.session(
            media = media,
            episodes = episodes,
            startEpisodeId = episodeId,
            repository = episodeRepository,
            resolve = { url, category -> host.getVideoSources(url, MediaOptions(category = category)) },
            category = preferences.preferredCategory(key).get().ifBlank { null },
            rememberedLabel = chosen?.label ?: label.get(),
            malId = malId,
            incognito = basePreferences.incognitoMode.get(),
            chosen = chosen,
            onStreamChosen = { stream -> stream.label?.let(label::set) },
            imdbId = imdbId,
            memory = TrackMemory(
                subtitle = subtitleLanguage.get(),
                audio = audioLanguage.get(),
                onSubtitle = subtitleLanguage::set,
                onAudio = audioLanguage::set,
            ),
            onEpisodeWatched = { tracking.launch { episodeWatched(media, it.episodeNumber, it.seasonNumber) } },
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
