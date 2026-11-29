package mihon.feature.media.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.tabRootScrollBehavior
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.feature.media.runtime.MediaItem
import mihon.feature.media.runtime.MediaSourceManager
import mihon.feature.media.ui.MediaCarouselPoster
import mihon.feature.media.ui.MediaMode
import mihon.feature.media.ui.browse.itemSubtitle
import mihon.feature.media.ui.detail.MediaDetailScreen
import mihon.feature.media.ui.mediaErrorMessage
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Hub
import mihon.icons.materialsymbols.rounded.TravelExplore
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.IosSearchField
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.theme.GroupedSectionHeader

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MediaSearchViewModel(private val manager: MediaSourceManager) : ViewModel() {

    /** One source's results; [error] is the message to show instead. */
    data class SourceResult(
        val sourceId: Long,
        val name: String,
        val loading: Boolean = true,
        val items: List<MediaItem> = emptyList(),
        val error: Throwable? = null,
    )

    data class State(
        val query: String = "",
        val results: List<SourceResult> = emptyList(),
        val searched: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun search(query: String) {
        job?.cancel()
        if (query.isBlank()) {
            _state.value = State()
            return
        }
        job = viewModelScope.launch {
            manager.start()
            val sources = manager.installed.value.orEmpty().values.sortedBy { it.entry.name.lowercase() }
            _state.value = State(query, sources.map { SourceResult(it.id, it.entry.name) }, searched = true)
            sources.map { source ->
                async {
                    val result = try {
                        SourceResult(
                            source.id,
                            source.entry.name,
                            loading = false,
                            items = source.host.search(query.trim()),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SourceResult(source.id, source.entry.name, loading = false, error = e)
                    }
                    _state.update { state ->
                        state.copy(results = state.results.map { if (it.sourceId == source.id) result else it })
                    }
                }
            }
        }
    }
}

/** The Search tab in a media mode: every installed media source at once. */
@Composable
fun MediaSearchScreen(mode: MediaMode) {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val viewModel = metroViewModel<MediaSearchViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBarScrollBehavior = tabRootScrollBehavior(),
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.action_search),
                largeTitle = true,
                scrollBehavior = scrollBehavior,
                bottomContent = if (mode == MediaMode.ANIME) {
                    {
                        IosSearchField(
                            query = state.query,
                            onQueryChange = {
                                viewModel.setQuery(it)
                                if (it.isEmpty()) viewModel.search("")
                            },
                            placeholder = stringResource(MR.strings.media_search_anime),
                            onSearch = viewModel::search,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    null
                },
            )
        },
    ) { padding ->
        when {
            mode == MediaMode.MOVIES_TV -> EmptyScreen(
                message = stringResource(MR.strings.media_stremio_coming),
                description = stringResource(MR.strings.media_stremio_coming_description),
                icon = MaterialSymbols.Rounded.Hub,
                modifier = Modifier.padding(padding),
            )
            !state.searched -> EmptyScreen(
                message = stringResource(MR.strings.media_search_hint),
                icon = MaterialSymbols.Rounded.TravelExplore,
                modifier = Modifier.padding(padding),
            )
            state.results.isEmpty() -> EmptyScreen(
                message = stringResource(MR.strings.media_sources_empty),
                modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                items(state.results, key = { it.sourceId }) { result ->
                    Column(Modifier.padding(top = 8.dp)) {
                        GroupedSectionHeader(result.name)
                        when {
                            result.loading -> Box(
                                Modifier.fillMaxWidth().height(80.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                            result.error != null -> Text(
                                mediaErrorMessage(context, result.error),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            result.items.isEmpty() -> Text(
                                stringResource(MR.strings.no_results_found),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            else -> LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                items(result.items, key = { it.url }) { item ->
                                    MediaCarouselPoster(
                                        title = item.title,
                                        cover = item.cover,
                                        subtitle = itemSubtitle(item),
                                        onClick = {
                                            navigator.push(
                                                MediaDetailScreen(result.sourceId, item.url, item.title, item.cover),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
