package mihon.feature.media.ui.recents

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.ui.player.OkHttpMediaHttp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.feature.media.core.AniListAiring
import mihon.feature.media.core.NextAiring
import mihon.feature.media.ui.MediaMode
import mihon.feature.media.update.MediaUpdateJob
import shiori.domain.media.repository.MediaEpisodeRepository
import shiori.domain.media.repository.MediaRepository

/** Recents › Updates in a media mode: new episodes by day, then AniList's upcoming ones. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MediaUpdatesViewModel(
    private val context: Context,
    private val mediaRepository: MediaRepository,
    private val episodeRepository: MediaEpisodeRepository,
    network: NetworkHelper,
) : ViewModel() {

    data class State(
        val loading: Boolean = true,
        val groups: List<Pair<UpdateBucket, List<MediaUpdateItem>>> = emptyList(),
        val upcoming: List<UpcomingItem> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val refreshing: StateFlow<Boolean> = MediaUpdateJob.isRunning(context)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val airing = AniListAiring(OkHttpMediaHttp(network.client))

    init {
        viewModelScope.launch {
            // Reload when a run finishes.
            refreshing.collect { running -> if (!running) refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val media = mediaRepository.getFavorites()
            val ids = media.map { it.id }
            val groups = MediaUpdates.grouped(media, episodeRepository.getByMediaIds(ids), System.currentTimeMillis())
            _state.update { it.copy(loading = false, groups = groups) }
            val anilist = mediaRepository.getExternalIdsByMediaIds(ids)
                .mapNotNull { (mediaId, list) ->
                    list.firstOrNull { it.provider == "anilist" }?.externalId?.toIntOrNull()
                        ?.let { id -> media.firstOrNull { it.id == mediaId }?.let { id to it } }
                }
                .toMap()
            val next = cachedAiring(anilist.keys.toList())
            _state.update { it.copy(upcoming = MediaUpdates.upcoming(anilist, next, System.currentTimeMillis())) }
        }
    }

    fun startUpdate() = MediaUpdateJob.startNow(context)

    fun forMode(mode: MediaMode, groups: List<Pair<UpdateBucket, List<MediaUpdateItem>>>) =
        groups.mapNotNull { (bucket, items) ->
            items.filter { it.media.kind in mode.kinds }.takeIf { it.isNotEmpty() }?.let { bucket to it }
        }

    private suspend fun cachedAiring(ids: List<Int>): List<NextAiring> {
        val now = System.currentTimeMillis()
        val cached = airingCache
        if (cached != null && cached.first == ids.toSet() && now - cached.second < AIRING_TTL_MS) return cached.third
        return airing.nextAiring(ids).also { airingCache = Triple(ids.toSet(), now, it) }
    }

    companion object {
        private const val AIRING_TTL_MS = 30 * 60_000L

        /** AniList is rate-limited; switching tabs shouldn't ask again every time. */
        private var airingCache: Triple<Set<Int>, Long, List<NextAiring>>? = null
    }
}
