package mihon.feature.media.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.DropdownMenu
import kotlinx.coroutines.launch
import mihon.feature.media.core.AniListShowClient
import mihon.feature.media.core.ShowRelation
import mihon.feature.media.tracking.tv.ui.TvMoreLikeThis
import mihon.feature.media.tracking.ui.TrackingChips
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.MoreHoriz
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.RemoveDone
import mihon.icons.materialsymbols.rounded.Share
import shiori.domain.media.model.MediaKind
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The page colour and whether the tab bar is stuck under the top bar. */
class ShowScope(val pageColor: Color, val tabsStuck: Boolean, val listState: LazyListState)

/**
 * The show page frame: the blurred, tinted backdrop behind everything, a list that starts under a top bar which
 * turns opaque in the page colour (with the title) once the header scrolls away, and the back button.
 */
@Composable
fun ShowScaffold(
    title: String,
    sampleArt: String?,
    backdrop: String?,
    fallbackHex: String?,
    onBack: () -> Unit,
    content: LazyListScope.(ShowScope) -> Unit,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val pageColor = rememberShowPageColor(sampleArt, fallbackHex)
    val fadePx = with(density) { 360.dp.toPx() }
    val barPx = with(density) { 48.dp.toPx() }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp
    val fade = {
        if (listState.firstVisibleItemIndex > 0) 1f else listState.firstVisibleItemScrollOffset / fadePx
    }
    val barAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex >
                0
            ) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / barPx).coerceIn(0f, 1f)
            }
        }
    }
    val tabsStuck by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == TABS_KEY }?.let { it.offset <= 0 } ==
                true
        }
    }
    val showTitle by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    Box(Modifier.fillMaxSize()) {
        ShowBackground(artUrl = backdrop, pageColor = pageColor, fade = fade)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 120.dp),
            modifier = Modifier.fillMaxSize().padding(top = topInset),
        ) {
            content(ShowScope(pageColor, tabsStuck, listState))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(topInset)
                .graphicsLayer { alpha = barAlpha }
                .background(pageColor),
        )
        AppBar(
            title = title.takeIf { showTitle },
            backgroundColor = Color.Transparent,
            navigateUp = onBack,
        )
    }
}

const val TABS_KEY = "tabs"

/** The sticky tab bar; picking a tab while stuck brings the new tab's top under the bar. */
fun LazyListScope.showTabs(scope: ShowScope, tabs: List<ShowTab>, selected: ShowTab, onSelect: (ShowTab) -> Unit) {
    if (tabs.size < 2) return
    stickyHeader(key = TABS_KEY) {
        val coroutines = rememberCoroutineScope()
        ShowTabBar(
            tabs = tabs,
            selected = selected,
            onSelect = { tab ->
                onSelect(tab)
                if (scope.tabsStuck) {
                    val index = scope.listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == TABS_KEY }?.index
                    if (index != null) coroutines.launch { scope.listState.scrollToItem(index) }
                }
            },
            background = if (scope.tabsStuck) scope.pageColor else Color.Transparent,
        )
    }
}

/** The source's show page: header, actions, tracking, description, then Episodes · Cast · Relations · Details. */
@Composable
fun ShowPage(
    state: MediaDetailViewModel.State,
    fallbackTitle: String?,
    fallbackCover: String?,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onOpenWeb: () -> Unit,
    onRefresh: () -> Unit,
    onMarkAll: (Boolean) -> Unit,
    onOpenTracking: () -> Unit,
    onTrack: () -> Unit,
    onOpenRelation: (ShowRelation) -> Unit,
    resolving: Long?,
    episodeActions: EpisodesTabActions,
    searchOpen: Boolean,
    selectedTab: String,
    onSelectTab: (ShowTab) -> Unit,
) {
    val detail = state.detail
    val info = state.info
    val anilist = info?.anilist
    val title = detail?.item?.title?.ifBlank { null } ?: state.media?.title ?: fallbackTitle.orEmpty()
    val cover = detail?.item?.cover ?: state.media?.thumbnailUrl ?: fallbackCover
    // The poster sets the colour (it is always there and rarely grey); the wide art, once known, is the backdrop.
    val backdrop = if (state.infoLoading) {
        cover
    } else {
        anilist?.banner ?: info?.cinemeta?.background
            ?: state.media?.backgroundUrl
            ?: cover
    }
    val characters = anilist?.characters.orEmpty()
    val castNames = info?.cinemeta?.cast.orEmpty()
    val relations = remember(anilist) { AniListShowClient.watchable(anilist?.relations.orEmpty()) }
    val tabs = buildList {
        if (!state.isMovie) add(ShowTab.EPISODES)
        if (characters.isNotEmpty() || castNames.isNotEmpty()) add(ShowTab.CAST)
        if (relations.isNotEmpty()) add(ShowTab.RELATIONS)
        add(ShowTab.DETAILS)
    }
    val selected = ShowTab.valueOf(selectedTab).takeIf { it in tabs } ?: tabs.first()
    var castExpanded by rememberSaveable { mutableStateOf(false) }
    val meta = listOfNotNull(
        (anilist?.seasonYear ?: detail?.item?.year)?.toString(),
        AniListShowClient.humanize(anilist?.format)
            ?: detail?.item?.type?.takeIf { it.length > 2 }?.replaceFirstChar { it.uppercase() },
        AniListShowClient.humanize(anilist?.status) ?: detail?.status?.takeIf { it != "unknown" },
        anilist?.studios?.firstOrNull() ?: detail?.studios?.firstOrNull(),
    ).joinToString(" · ")
    val rows = remember(state.episodes, state.season, state.info, state.sourceExtras, state.display, state.query) {
        EpisodeDisplay.apply(state.decorated(), state.display, state.query)
    }

    ShowScaffold(
        title = title,
        sampleArt = cover,
        backdrop = backdrop,
        fallbackHex = anilist?.color,
        onBack = onBack,
    ) { scope ->
        item(key = "header") {
            ShowHeader(title = title, cover = cover, meta = meta, rating = info?.rating)
        }
        item(key = "actions") {
            var menu by remember { mutableStateOf(false) }
            val allSeen = state.episodes.isNotEmpty() && state.episodes.all { it.seen }
            val markLabel = if (allSeen) MR.strings.media_mark_all_unwatched else MR.strings.media_mark_all_watched
            val markIcon = if (allSeen) MaterialSymbols.Rounded.RemoveDone else MaterialSymbols.Rounded.DoneAll
            ShowActions(
                inLibrary = state.favorite,
                onLibrary = onToggleFavorite,
                secondary = listOf(
                    MaterialSymbols.Rounded.Share to stringResource(MR.strings.action_share),
                    MaterialSymbols.Rounded.Public to stringResource(MR.strings.media_open_on_web),
                ),
                onSecondary = { if (it == 0) onShare() else onOpenWeb() },
                trailing = {
                    Box {
                        RoundButton(MaterialSymbols.Rounded.MoreHoriz, stringResource(MR.strings.label_more)) {
                            menu =
                                true
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (state.episodes.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(markLabel)) },
                                    leadingIcon = { Icon(markIcon, null) },
                                    onClick = {
                                        menu = false
                                        onMarkAll(!allSeen)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(MR.strings.media_refresh)) },
                                leadingIcon = { Icon(MaterialSymbols.Rounded.Refresh, null) },
                                onClick = {
                                    menu = false
                                    onRefresh()
                                },
                            )
                        }
                    }
                },
            )
        }
        if (state.tracks.isNotEmpty() || state.unlinked.isNotEmpty()) {
            item(key = "tracking") {
                Box(Modifier.padding(top = 12.dp)) {
                    TrackingChips(
                        rows = state.tracks,
                        showAdd = state.unlinked.isNotEmpty(),
                        onOpen = onOpenTracking,
                        onAdd = onTrack,
                    )
                }
            }
        }
        (detail?.description?.ifBlank { null } ?: anilist?.description)?.let { description ->
            item(key = "description") { ShowDescription(description) }
        }
        item(key = "tabsGap") { Box(Modifier.height(16.dp)) }
        showTabs(scope, tabs, selected, onSelectTab)
        when (selected) {
            ShowTab.EPISODES -> episodeItems(
                EpisodesTabModel(
                    rows = rows,
                    total = state.visibleEpisodes.size,
                    seasons = state.seasons,
                    season = state.shownSeason,
                    dubAvailable = state.dubAvailable,
                    dub = state.category == "dub",
                    loading = state.loading,
                    display = state.display,
                    query = state.query,
                    searchOpen = searchOpen,
                    fallbackStill = anilist?.banner ?: state.media?.backgroundUrl ?: cover,
                    background = scope.pageColor,
                ),
                episodeActions,
            )
            ShowTab.CAST -> castItems(characters, castNames, castExpanded) { castExpanded = true }
            ShowTab.RELATIONS -> relationItems(relations, resolving, onOpenRelation)
            ShowTab.DETAILS -> {
                detailItems(detail, info, state.sourceName)
                tvKind(state)?.let { kind ->
                    val ids = buildMap {
                        info?.cinemeta?.imdbId?.takeIf { it.startsWith("tt") }?.let { put("imdb", it) }
                        detail?.tmdbId?.let { put("tmdb", it.toString()) }
                    }
                    item(key = "moreLikeThis") { TvMoreLikeThis(kind, ids) }
                }
            }
        }
    }
}

/** Movies & TV pages get "More like this" from Trakt / TMDB; anime pages don't. */
private fun tvKind(state: MediaDetailViewModel.State): MediaKind? = when {
    state.isMovie -> MediaKind.MOVIE
    state.media?.kind == MediaKind.TV -> MediaKind.TV
    state.media == null && state.info?.anilist == null && state.info?.cinemeta != null -> MediaKind.TV
    else -> null
}
