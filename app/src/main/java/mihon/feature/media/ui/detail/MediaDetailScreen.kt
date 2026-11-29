package mihon.feature.media.ui.detail

import android.content.Intent
import android.webkit.WebSettings
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.track.anime.AnimeTrackerApi
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import eu.kanade.tachiyomi.ui.webview.WebViewScreen
import kotlinx.coroutines.launch
import mihon.feature.media.core.MediaStream
import mihon.feature.media.runtime.ChallengeRequired
import mihon.feature.media.tracking.TrackRow
import mihon.feature.media.tracking.TrackingNotice
import mihon.feature.media.tracking.TrackingTexts
import mihon.feature.media.tracking.ui.TrackPromptDialog
import mihon.feature.media.tracking.ui.TrackSearchDialog
import mihon.feature.media.tracking.ui.TrackingChips
import mihon.feature.media.tracking.ui.TrackingSheet
import mihon.feature.media.ui.MediaChips
import mihon.feature.media.ui.MediaErrorState
import mihon.feature.media.ui.library.episodeLabel
import mihon.feature.media.ui.library.formatNumber
import mihon.feature.media.ui.mediaErrorMessage
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.BookmarkAdd
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SegmentedPicker
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.theme.card

/** A media entry from a source: backdrop, actions, description, seasons, sub/dub and episodes. */
class MediaDetailScreen(
    private val sourceId: Long,
    private val url: String,
    private val title: String? = null,
    private val cover: String? = null,
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current
        val viewModel = assistedMetroViewModel<MediaDetailViewModel, MediaDetailViewModel.Factory> {
            create(sourceId, url)
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        var pickerFor by remember { mutableStateOf<EpisodeRow?>(null) }
        var pendingChallenge by rememberSaveable { mutableStateOf<String?>(null) }
        var trackingSheet by remember { mutableStateOf(false) }
        var promptFor by remember { mutableStateOf<Pair<List<AnimeTrackerApi>, () -> Unit>?>(null) }
        val openTrackingSettings = { navigator.push(SettingsScreen(SettingsScreen.Destination.Tracking)) }

        val startPlayback: (EpisodeRow?, MediaStream?) -> Unit = { row, stream ->
            scope.launch {
                try {
                    viewModel.play(context, row, stream)
                } catch (e: Exception) {
                    val result = snackbar.showSnackbar(
                        message = mediaErrorMessage(context, e),
                        actionLabel = context.stringResource(MR.strings.action_open_in_web_view)
                            .takeIf { e is ChallengeRequired },
                    )
                    if (e is ChallengeRequired && result == SnackbarResult.ActionPerformed) {
                        pendingChallenge = e.host
                        navigator.push(WebViewScreen(e.url, e.host))
                    }
                }
            }
        }
        // "Track on AniList?" once, before the first play of an entry nothing tracks.
        val play: (EpisodeRow?, MediaStream?) -> Unit = { row, stream ->
            scope.launch {
                val trackers = runCatching { viewModel.firstPlayPrompt() }.getOrDefault(emptyList())
                if (trackers.isEmpty()) {
                    startPlayback(row, stream)
                } else {
                    promptFor = trackers to { startPlayback(row, stream) }
                }
            }
        }
        LaunchedEffect(viewModel) {
            viewModel.bindFailures.collect { (name, error) ->
                snackbar.showSnackbar(context.stringResource(MR.strings.media_track_bind_failed, name, error))
            }
        }
        val notice by viewModel.trackingNotices.collectAsStateWithLifecycle()
        val mediaId = state.media?.id
        LaunchedEffect(notice?.id, mediaId) {
            val current = notice?.takeIf { it.mediaId == mediaId } ?: return@LaunchedEffect
            val result = snackbar.showSnackbar(
                message = TrackingTexts.text(context, current),
                actionLabel = TrackingTexts.action(context, current, canLogIn = true),
                withDismissAction = current.persistent,
                duration = if (current.persistent) SnackbarDuration.Indefinite else SnackbarDuration.Short,
            )
            when {
                result == SnackbarResult.ActionPerformed && current.kind == TrackingNotice.Kind.AUTH -> {
                    viewModel.dismissNotice(current)
                    openTrackingSettings()
                }
                result == SnackbarResult.ActionPerformed -> viewModel.actOnNotice(current)
                else -> viewModel.dismissNotice(current)
            }
        }
        val catchUp = state.catchUp
        LaunchedEffect(catchUp) {
            if (catchUp == null) return@LaunchedEffect
            val result = snackbar.showSnackbar(
                message = context.stringResource(
                    MR.strings.media_track_catch_up,
                    catchUp.trackerName,
                    catchUp.remoteProgress,
                ),
                actionLabel = context.stringResource(MR.strings.media_track_catch_up_action),
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
            viewModel.answerCatchUp(result == SnackbarResult.ActionPerformed)
        }

        // Back from the WebView: the cookies are in the shared jar; send its User-Agent too, then reload.
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            pendingChallenge?.let { passed ->
                pendingChallenge = null
                val userAgent = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
                viewModel.host?.challengePassed(passed, userAgent)
                viewModel.load()
            }
        }

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            when {
                state.detail == null && state.loading && state.media == null -> LoadingScreen()
                state.detail == null && state.error != null && state.media == null -> Box(
                    Modifier.padding(top = 56.dp),
                ) {
                    MediaErrorState(state.error!!, viewModel.host, viewModel::load)
                }
                else -> DetailContent(
                    state = state,
                    fallbackTitle = title,
                    fallbackCover = cover,
                    onToggleFavorite = {
                        val feedback = if (state.favorite) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
                        haptic.performHapticFeedback(feedback)
                        viewModel.toggleFavorite()
                    },
                    onShare = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, viewModel.shareUrl())
                        }
                        context.startActivity(Intent.createChooser(intent, null))
                    },
                    onCategory = viewModel::setCategory,
                    onSeason = viewModel::selectSeason,
                    onPlay = { play(it, null) },
                    onPicker = { pickerFor = it },
                    onWatched = viewModel::setWatched,
                    onPrevious = viewModel::markPreviousWatched,
                    onOpenTracking = { trackingSheet = true },
                    onTrack = viewModel::track,
                )
            }
            AppBar(
                title = null,
                backgroundColor = Color.Transparent,
                navigateUp = navigator::pop,
            )
            val resume = state.resume
            if (resume != null && state.detail != null) {
                PlayCapsule(
                    label = when {
                        state.isMovie -> stringResource(MR.strings.media_play)
                        state.started -> stringResource(
                            MR.strings.media_resume,
                            episodeLabel(resume.season, resume.number),
                        )
                        else -> stringResource(
                            MR.strings.media_play_episode,
                            episodeLabel(resume.season, resume.number),
                        )
                    },
                    onClick = { play(resume, null) },
                    onLongClick = { pickerFor = resume },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }

        if (trackingSheet && state.tracks.isNotEmpty()) {
            TrackingSheet(
                rows = state.tracks,
                personalScore = state.personalScore,
                onStatus = viewModel::setTrackStatus,
                onProgress = viewModel::setTrackProgress,
                onScore = viewModel::setPersonalScore,
                onRetry = viewModel::retryTrack,
                onLogIn = {
                    trackingSheet = false
                    openTrackingSettings()
                },
                onOpen = { row: TrackRow ->
                    row.track.remoteUrl.takeIf { it.isNotBlank() }?.let {
                        context.startActivity(Intent(Intent.ACTION_VIEW, it.toUri()))
                    }
                },
                onRemove = viewModel::removeTrack,
                onAdd = if (state.unlinked.isNotEmpty()) viewModel::track else null,
                onDismissRequest = { trackingSheet = false },
            )
        }
        state.searchFor?.let { api ->
            TrackSearchDialog(
                trackerName = api.name,
                initialQuery = state.detail?.item?.title ?: state.media?.title ?: title.orEmpty(),
                search = viewModel::searchTracker,
                onPick = viewModel::pickSearchResult,
                onDismissRequest = viewModel::nextSearch,
            )
        }
        promptFor?.let { (trackers, then) ->
            TrackPromptDialog(
                trackerNames = trackers.map { it.name },
                onTrack = {
                    promptFor = null
                    viewModel.answerPrompt(track = true)
                    then()
                },
                onNotNow = {
                    promptFor = null
                    viewModel.answerPrompt(track = false)
                    then()
                },
            )
        }

        pickerFor?.let { row ->
            StreamPickerSheet(
                episodeTitle = episodeLabel(row.season, row.number),
                load = { viewModel.streams(row) },
                onDismissRequest = { pickerFor = null },
                onPick = { stream ->
                    pickerFor = null
                    play(row, stream)
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    state: MediaDetailViewModel.State,
    fallbackTitle: String?,
    fallbackCover: String?,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onCategory: (String) -> Unit,
    onSeason: (Double) -> Unit,
    onPlay: (EpisodeRow) -> Unit,
    onPicker: (EpisodeRow) -> Unit,
    onWatched: (EpisodeRow, Boolean) -> Unit,
    onPrevious: (EpisodeRow) -> Unit,
    onOpenTracking: () -> Unit,
    onTrack: () -> Unit,
) {
    val detail = state.detail
    val title = detail?.item?.title?.ifBlank { null } ?: state.media?.title ?: fallbackTitle.orEmpty()
    val cover = detail?.item?.cover ?: state.media?.thumbnailUrl ?: fallbackCover
    val backdrop = state.media?.backgroundUrl ?: cover
    LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
        item(key = "header") {
            Box {
                AsyncImage(
                    model = backdrop,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.35f),
                                0.45f to Color.Transparent,
                                1f to MaterialTheme.colorScheme.background,
                            ),
                        ),
                )
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 170.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    MangaCover.Book(
                        data = cover,
                        contentDescription = title,
                        modifier = Modifier
                            .width(110.dp)
                            .shadow(8.dp, RoundedCornerShape(8.dp)),
                    )
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            detail?.item?.year?.toString(),
                            detail?.item?.type,
                            detail?.status,
                            detail?.studios?.firstOrNull(),
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        state.sourceName?.let {
                            Text(
                                stringResource(MR.strings.media_source_line, it),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item(key = "actions") {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val favorite = state.favorite
                val colors = MaterialTheme.colorScheme
                ActionButton(
                    label = stringResource(
                        if (favorite) MR.strings.media_in_library else MR.strings.add_to_library,
                    ),
                    icon = if (favorite) BookmarkFilled else BookmarkOutline,
                    tint = if (favorite) colors.primary else colors.onSurface,
                    onClick = onToggleFavorite,
                    modifier = Modifier.weight(1f),
                )
                ActionButton(
                    label = stringResource(MR.strings.action_share),
                    icon = MaterialSymbols.Rounded.Share,
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (state.tracks.isNotEmpty() || state.unlinked.isNotEmpty()) {
            item(key = "tracking") {
                TrackingChips(
                    rows = state.tracks,
                    showAdd = state.unlinked.isNotEmpty(),
                    onOpen = onOpenTracking,
                    onAdd = onTrack,
                )
            }
        }
        if (state.dubAvailable) {
            item(key = "category") {
                SegmentedPicker(
                    options = listOf(stringResource(MR.strings.media_sub), stringResource(MR.strings.media_dub)),
                    selectedIndex = if (state.category == "dub") 1 else 0,
                    onSelect = { onCategory(if (it == 1) "dub" else "sub") },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        detail?.description?.takeIf { it.isNotBlank() }?.let { description ->
            item(key = "description") { ExpandableText(description) }
        }
        val genres = detail?.genres.orEmpty().ifEmpty { detail?.item?.genres.orEmpty() }
        if (genres.isNotEmpty()) {
            item(key = "genres") {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    genres.forEach { MediaChips(listOf(it)) }
                }
            }
        }
        if (state.seasons.size > 1) {
            item(key = "seasons") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.seasons) { season ->
                        val selected = season == state.season
                        val colors = MaterialTheme.colorScheme
                        Text(
                            text = stringResource(MR.strings.media_season, formatNumber(season)),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) colors.onPrimary else colors.onSurface,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) colors.primary else colors.surfaceContainerHighest)
                                .clickable(role = Role.Tab) { onSeason(season) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
        item(key = "episodesHeader") {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.visibleEpisodes.size.let {
                        pluralStringResource(MR.plurals.media_episode_count, it, it)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (state.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        items(state.visibleEpisodes, key = { "e" + it.url }) { row ->
            EpisodeRowItem(
                row = row,
                fallbackStill = backdrop,
                onClick = { onPlay(row) },
                onPicker = { onPicker(row) },
                onWatched = { onWatched(row, it) },
                onPrevious = { onPrevious(row) },
            )
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.card)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, modifier = Modifier.padding(top = 2.dp))
    }
}

private val BookmarkFilled get() = MaterialSymbols.RoundedFilled.Bookmark
private val BookmarkOutline get() = MaterialSymbols.Rounded.BookmarkAdd

@Composable
private fun ExpandableText(text: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val more = stringResource(if (expanded) MR.strings.media_show_less else MR.strings.media_show_more)
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .animateContentSize()
            .clickable { expanded = !expanded },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
        )
        Text(more, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayCapsule(label: String, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
            .shadow(10.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .combinedClickable(
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(horizontal = 26.dp, vertical = 14.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MaterialSymbols.RoundedFilled.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary)
    }
}
