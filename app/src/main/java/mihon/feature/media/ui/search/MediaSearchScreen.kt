package mihon.feature.media.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.components.GlobalSearchCardRow
import eu.kanade.presentation.browse.components.GlobalSearchErrorResultItem
import eu.kanade.presentation.browse.components.GlobalSearchLoadingResultItem
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.tabRootScrollBehavior
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchViewModel
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.LocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.feature.media.discover.AniListCatalogClient
import mihon.feature.media.discover.CatalogMedia
import mihon.feature.media.discover.DiscoverPreferences
import mihon.feature.media.discover.ui.formatLabel
import mihon.feature.media.discover.ui.rememberCatalogActions
import mihon.feature.media.runtime.MediaItem
import mihon.feature.media.runtime.MediaSourceManager
import mihon.feature.media.stremio.ui.StremioSearchResults
import mihon.feature.media.ui.MediaCarouselPoster
import mihon.feature.media.ui.MediaChips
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
class MediaSearchViewModel(
    private val manager: MediaSourceManager,
    private val catalog: AniListCatalogClient,
    private val discoverPreferences: DiscoverPreferences,
) : ViewModel() {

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
        /** The best title match across sources, shown first when AniList has none. */
        val topMatch: Pair<Long, MediaItem>? = null,
        /** AniList's best match for the query: the "Top match" card. */
        val catalogTop: CatalogMedia? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null
    private var typingJob: Job? = null
    private var searchedQuery: String? = null

    /** As-you-type: searches once typing pauses. */
    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        typingJob?.cancel()
        if (query.isBlank()) return search("")
        typingJob = viewModelScope.launch {
            delay(MediaSearchRanking.SEARCH_DEBOUNCE_MS)
            search(query)
        }
    }

    fun search(query: String) {
        typingJob?.cancel()
        if (query.isNotBlank() && query.trim() == searchedQuery) return
        job?.cancel()
        if (query.isBlank()) {
            searchedQuery = null
            _state.value = State()
            return
        }
        searchedQuery = query.trim()
        job = viewModelScope.launch {
            _state.value = State(query, searched = true)
            launch {
                val top = try {
                    catalog.search(query.trim(), discoverPreferences.adult.get()).firstOrNull()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                _state.update { it.copy(catalogTop = top) }
            }
            manager.start()
            val sources = manager.installed.value.orEmpty().values.sortedBy { it.entry.name.lowercase() }
            _state.update { state -> state.copy(results = sources.map { SourceResult(it.id, it.entry.name) }) }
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
                        val results = state.results.map { if (it.sourceId == source.id) result else it }
                        state.copy(
                            results = MediaSearchRanking.order(results),
                            topMatch = MediaSearchRanking.topMatch(query, results.map { it.sourceId to it.items }),
                        )
                    }
                }
            }
        }
    }
}

object MediaSearchRanking {

    /** 3 for the exact title, 2 for a prefix, 1 for containing the query, else 0. */
    fun score(query: String, title: String): Int {
        val q = query.trim().lowercase()
        val t = title.trim().lowercase()
        return when {
            q.isEmpty() -> 0
            t == q -> 3
            t.startsWith(q) -> 2
            q in t -> 1
            else -> 0
        }
    }

    /** The best-scoring item (earlier sources and results win ties), or null when nothing contains the query. */
    fun topMatch(query: String, results: List<Pair<Long, List<MediaItem>>>): Pair<Long, MediaItem>? =
        results.flatMap { (sourceId, items) -> items.map { sourceId to it } }
            .maxByOrNull { score(query, it.second.title) }
            ?.takeIf { score(query, it.second.title) > 0 }

    /** Sources with results first, then still loading, then empty or failed; otherwise in name order. */
    fun order(results: List<MediaSearchViewModel.SourceResult>) = results.sortedBy {
        when {
            it.items.isNotEmpty() -> 0
            it.loading -> 1
            else -> 2
        }
    }

    const val SEARCH_DEBOUNCE_MS = 600L
}

/**
 * The Search tab outside the Manga scope: anime sources (with AniList's "Top match" card first), plus the manga
 * sources in the All scope. Movies & TV searches the Stremio add-ons' catalogs.
 */
@Composable
fun MediaSearchScreen(scope: SearchScopeState) {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val viewModel = metroViewModel<MediaSearchViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = rememberCatalogActions()
    val withManga = SearchScopes.includesManga(scope.scope)
    val manga = if (withManga) {
        assistedMetroViewModel<GlobalSearchViewModel, GlobalSearchViewModel.Factory> {
            create(initialQuery = "", initialExtensionFilter = null)
        }
    } else {
        null
    }
    val mangaState = manga?.state?.collectAsStateWithLifecycle()?.value
    val query = scope.query
    LaunchedEffect(scope.scope, scope.submitted) {
        // Coming from another scope with a query: search it here too.
        if (query.isNotBlank()) {
            viewModel.setQuery(query)
            viewModel.search(query)
            manga?.updateSearchQuery(query)
            manga?.search()
        }
    }
    if (manga != null) {
        // Manga sources search as you type here too, once typing pauses.
        LaunchedEffect(query) {
            if (query.isBlank()) return@LaunchedEffect
            delay(MediaSearchRanking.SEARCH_DEBOUNCE_MS)
            manga.search()
        }
    }
    val onQueryChange: (String) -> Unit = {
        scope.query = it
        viewModel.setQuery(it)
        manga?.updateSearchQuery(it)
    }
    val onSearch: (String) -> Unit = {
        viewModel.search(it)
        manga?.search()
    }

    Scaffold(
        topBarScrollBehavior = tabRootScrollBehavior(),
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.action_search),
                largeTitle = true,
                scrollBehavior = scrollBehavior,
                bottomContent = {
                    Column(Modifier.padding(bottom = 6.dp)) {
                        IosSearchField(
                            query = query,
                            onQueryChange = onQueryChange,
                            placeholder = stringResource(
                                when {
                                    scope.scope == SearchScope.MOVIES_TV -> MR.strings.stremio_search_placeholder
                                    withManga -> MR.strings.search_all_sources_hint
                                    else -> MR.strings.media_search_anime
                                },
                            ),
                            onSearch = onSearch,
                        )
                        SearchScopeChips(scope)
                    }
                },
            )
        },
    ) { padding ->
        when {
            scope.scope == SearchScope.MOVIES_TV -> StremioSearchResults(query, padding)
            !state.searched -> EmptyScreen(
                message = stringResource(
                    if (withManga) MR.strings.search_scope_all_hint else MR.strings.media_search_hint,
                ),
                icon = MaterialSymbols.Rounded.TravelExplore,
                modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                val catalogTop = state.catalogTop
                if (catalogTop != null) {
                    item(key = "catalog-top") {
                        GroupedSectionHeader(stringResource(MR.strings.media_top_match))
                        CatalogTopCard(catalogTop) { actions.open(catalogTop) }
                    }
                } else {
                    state.topMatch?.let { (sourceId, item) ->
                        item(key = "top") {
                            SourceTopMatch(sourceId, item, state.results.firstOrNull { it.sourceId == sourceId }?.name)
                        }
                    }
                }
                items(state.results, key = { it.sourceId }) { result ->
                    SourceResults(result, title = if (withManga) "${result.name} · ${animeLabel()}" else result.name)
                }
                mangaState?.filteredItems?.forEach { (source, result) ->
                    item(key = "manga-${source.id}") {
                        GlobalSearchResultItem(
                            title = source.name,
                            subtitle = LocaleHelper.getLocalizedDisplayName(source.lang),
                            onClick = { navigator.push(BrowseSourceScreen(source.id, query)) },
                        ) {
                            when (result) {
                                SearchItemResult.Loading -> GlobalSearchLoadingResultItem()
                                is SearchItemResult.Success -> GlobalSearchCardRow(
                                    titles = result.result,
                                    getManga = { manga!!.getManga(it) },
                                    onClick = { navigator.push(MangaScreen(it.id, true)) },
                                    onLongClick = { navigator.push(MangaScreen(it.id, true)) },
                                )
                                is SearchItemResult.Error -> GlobalSearchErrorResultItem(result.throwable.message)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun animeLabel() = stringResource(MR.strings.media_mode_anime)

/** AniList's best match: poster, titles and the main facts; tapping finds it on a source. */
@Composable
private fun CatalogTopCard(media: CatalogMedia, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = media.cover, modifier = Modifier.width(84.dp), contentDescription = media.title)
        Column(
            modifier = Modifier
                .padding(start = 14.dp)
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                media.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            media.subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                listOfNotNull(
                    media.format?.let(::formatLabel),
                    media.startYear?.toString(),
                    media.episodes?.let { stringResource(MR.strings.discover_episodes_count, it) },
                    media.averageScore?.let { "★ $it%" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MediaChips(media.genres.take(3))
        }
    }
}

@Composable
private fun SourceTopMatch(sourceId: Long, item: MediaItem, sourceName: String?) {
    val navigator = LocalNavigator.currentOrThrow
    val open = { navigator.push(MediaDetailScreen(sourceId, item.url, item.title, item.cover)) }
    Column(Modifier.padding(top = 8.dp)) {
        GroupedSectionHeader(stringResource(MR.strings.media_top_match))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = open)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaCarouselPoster(title = "", cover = item.cover, subtitle = null, onClick = open)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(sourceName, itemSubtitle(item)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SourceResults(result: MediaSearchViewModel.SourceResult, title: String) {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    Column(Modifier.padding(top = 8.dp)) {
        GroupedSectionHeader(title)
        when {
            result.loading -> Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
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
                            navigator.push(MediaDetailScreen(result.sourceId, item.url, item.title, item.cover))
                        },
                    )
                }
            }
        }
    }
}
