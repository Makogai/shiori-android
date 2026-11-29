package mihon.feature.media.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.tabRootScrollBehavior
import eu.kanade.tachiyomi.ui.home.HomeScreen
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.feature.media.tracking.ui.TrackBadgeDot
import mihon.feature.media.ui.MediaMode
import mihon.feature.media.ui.MediaPosterCell
import mihon.feature.media.ui.MediaStill
import mihon.feature.media.ui.TvFilter
import mihon.feature.media.ui.detail.MediaDetailScreen
import mihon.feature.media.ui.extensions.MediaExtensionsScreen
import mihon.feature.media.ui.mediaErrorMessage
import mihon.feature.media.update.MediaUpdateJob
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Explore
import mihon.icons.materialsymbols.rounded.Movie
import mihon.icons.materialsymbols.rounded.SmartDisplay
import mihon.icons.materialsymbols.rounded.Storage
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SegmentedPicker
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.theme.GroupedSectionHeader
import tachiyomi.presentation.core.util.collectAsState

/** The Library tab in Anime or Movies & TV mode. */
@Composable
fun MediaLibraryScreen(mode: MediaMode) {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graph = context.appGraph
    val prefs = graph.mediaPreferences
    val viewModel = metroViewModel<MediaLibraryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tvFilter by prefs.tvFilter.collectAsState()
    val tabPreference = remember(mode) { prefs.libraryTab(mode) }
    val selectedTab by tabPreference.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var sheetFor by remember { mutableStateOf<MediaLibraryEntry?>(null) }
    val launcher = graph.mediaPlaybackLauncher
    val refreshing by remember { MediaUpdateJob.isRunning(context) }.collectAsState(initial = false)

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    val entries = remember(state.entries, mode, tvFilter) {
        state.entries.filter { MediaLibraryGrouping.matches(it.media, mode, tvFilter) }
    }
    val allLabel = stringResource(MR.strings.all)
    val tabs = remember(entries, state.categories, state.statusCategories) {
        MediaLibraryGrouping.tabs(entries, state.categories, state.statusCategories, allLabel)
    }
    val continueWatching = remember(entries) { MediaLibraryGrouping.continueWatching(entries) }
    val current = tabs.getOrNull(selectedTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)))

    val play: (MediaLibraryEntry) -> Unit = { entry ->
        scope.launch {
            try {
                launcher.play(context, entry.media, entry.resume?.id)
            } catch (e: Exception) {
                snackbar.showSnackbar(mediaErrorMessage(context, e))
            }
        }
    }
    val open: (MediaLibraryEntry) -> Unit = {
        navigator.push(MediaDetailScreen(it.media.sourceId, it.media.url, it.media.title))
    }

    Scaffold(
        topBarScrollBehavior = tabRootScrollBehavior(),
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.label_library),
                largeTitle = true,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> LoadingScreen(Modifier.padding(padding))
            state.entries.none { it.media.kind in mode.kinds } -> MediaLibraryEmpty(mode, Modifier.padding(padding)) {
                navigator.push(MediaExtensionsScreen())
            }
            else -> PullRefresh(
                refreshing = refreshing,
                enabled = true,
                onRefresh = { MediaUpdateJob.startNow(context) },
                indicatorPadding = PaddingValues(top = padding.calculateTopPadding()),
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (mode == MediaMode.MOVIES_TV) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "filter") {
                            SegmentedPicker(
                                options = listOf(
                                    stringResource(MR.strings.all),
                                    stringResource(MR.strings.media_filter_shows),
                                    stringResource(MR.strings.media_filter_movies),
                                ),
                                selectedIndex = tvFilter.ordinal,
                                onSelect = { prefs.tvFilter.set(TvFilter.entries[it]) },
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (continueWatching.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                            ContinueWatchingRow(continueWatching, onPlay = play, onOpen = open)
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "tabs") {
                        CategoryCapsules(
                            tabs = tabs,
                            selected = tabs.indexOf(current),
                            onSelect = { tabPreference.set(it) },
                        )
                    }
                    val items = current?.entries.orEmpty()
                    if (items.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "emptyTab") {
                            Text(
                                text = stringResource(MR.strings.media_category_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 32.dp),
                            )
                        }
                    }
                    items(items, key = { "m" + it.media.id }) { entry ->
                        val badgeDescription =
                            stringResource(MR.strings.media_new_episodes_badge, entry.newEpisodes)
                        MediaPosterCell(
                            title = entry.media.title,
                            cover = entry.media.thumbnailUrl,
                            progress = entry.progress,
                            badge = entry.newEpisodes,
                            badgeDescription = badgeDescription,
                            onClick = { open(entry) },
                            onLongClick = { sheetFor = entry },
                            overlay = { TrackBadgeDot(entry.trackBadge) },
                        )
                    }
                }
            }
        }
    }

    sheetFor?.let { entry ->
        MediaEntrySheet(
            entry = entry,
            categories = state.categories,
            onDismissRequest = { sheetFor = null },
            onOpen = { open(entry) },
            onPlay = { play(entry) },
            onSetCategories = { viewModel.setCategories(entry.media.id, it) },
            onAddCategory = viewModel::addCategory,
            onMarkWatched = { viewModel.markAllWatched(entry.media, it) },
            onRemove = { viewModel.removeFromLibrary(entry.media) },
        )
    }
}

@Composable
private fun ContinueWatchingRow(
    entries: List<MediaLibraryEntry>,
    onPlay: (MediaLibraryEntry) -> Unit,
    onOpen: (MediaLibraryEntry) -> Unit,
) {
    Column(Modifier.padding(bottom = 8.dp)) {
        GroupedSectionHeader(stringResource(MR.strings.media_continue_watching))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(entries, key = { it.media.id }) { entry ->
                ContinueCard(entry, onPlay = { onPlay(entry) }, onOpen = { onOpen(entry) })
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: MediaLibraryEntry, onPlay: () -> Unit, onOpen: () -> Unit) {
    val episode = entry.resume ?: return
    val haptic = LocalHapticFeedback.current
    val label = episodeLabel(episode.seasonNumber, episode.episodeNumber)
    val left = remainingText(episode.positionMs, episode.durationMs)
    val line = listOfNotNull(label, left?.let { stringResource(MR.strings.media_time_left, it) }).joinToString(" · ")
    val description = stringResource(MR.strings.media_resume_description, entry.media.title, line)
    Column(
        modifier = Modifier
            .width(232.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onPlay()
            }
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        val progress = if (episode.durationMs > 0) episode.positionMs.toFloat() / episode.durationMs else 0f
        MediaStill(
            url = episode.previewUrl ?: entry.media.backgroundUrl ?: entry.media.thumbnailUrl,
            progress = progress,
            showPlay = true,
        )
        Text(
            text = entry.media.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 6.dp)
                .clickable(onClick = onOpen),
        )
        Text(
            text = line,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CategoryCapsules(tabs: List<MediaLibraryTab>, selected: Int, onSelect: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tabs.size) { index ->
            val tab = tabs[index]
            val isSelected = index == selected
            Text(
                text = "${tab.category.name}  ${tab.entries.size}",
                style = MaterialTheme.typography.labelLarge,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.run { if (isSelected) primary else surfaceContainerHighest })
                    .clickable(role = Role.Tab) {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(index)
                    }
                    .semantics { this.selected = isSelected }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun MediaLibraryEmpty(mode: MediaMode, modifier: Modifier, onOpenExtensions: () -> Unit) {
    val scope = rememberCoroutineScope()
    if (mode == MediaMode.MOVIES_TV) {
        EmptyScreen(
            message = stringResource(MR.strings.media_library_empty_tv),
            description = stringResource(MR.strings.media_library_empty_tv_description),
            icon = MaterialSymbols.Rounded.Movie,
            modifier = modifier,
        )
        return
    }
    EmptyScreen(
        message = stringResource(MR.strings.media_library_empty_anime),
        description = stringResource(MR.strings.media_library_empty_anime_description),
        icon = MaterialSymbols.Rounded.SmartDisplay,
        modifier = modifier,
        actions = listOf(
            EmptyScreenAction(MR.strings.media_action_browse_sources, MaterialSymbols.Rounded.Explore) {
                scope.launch { HomeScreen.openTab(HomeScreen.Tab.Browse()) }
            },
            EmptyScreenAction(MR.strings.media_action_get_sources, MaterialSymbols.Rounded.Storage, onOpenExtensions),
        ),
    )
}
