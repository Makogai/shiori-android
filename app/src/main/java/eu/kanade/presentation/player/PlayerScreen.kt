package eu.kanade.presentation.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.components.Glass
import eu.kanade.presentation.components.GlassTheme
import eu.kanade.presentation.components.glassPanel
import eu.kanade.tachiyomi.ui.player.PlayerPhase
import eu.kanade.tachiyomi.ui.player.PlayerPreferences
import eu.kanade.tachiyomi.ui.player.PlayerViewModel
import kotlinx.coroutines.delay
import mihon.feature.media.core.StreamKind
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Lock
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState as collectPreference

private const val AUTO_HIDE_MS = 4_000L

/**
 * The player: a portrait watch page (video on top, details and episodes below) or landscape fullscreen. Controls are
 * the reader's glass panels; sheets are bottom sheets in portrait and a right-side glass panel in landscape.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    preferences: PlayerPreferences,
    system: PlayerSystemControls,
    landscape: Boolean,
    videoSurface: @Composable (Modifier) -> Unit,
    onBack: () -> Unit,
    onEnterPip: (() -> Unit)?,
) {
    val state by viewModel.state.collectAsState()
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    val actions = remember(viewModel) {
        PlayerSheetActions(
            setRate = viewModel::setRate,
            selectQuality = viewModel::selectQuality,
            selectStream = { index -> viewModel.state.value.streams.getOrNull(index)?.let(viewModel::selectStream) },
            switchKind = viewModel::switchKind,
            selectAudio = viewModel::selectAudio,
            selectSubtitle = viewModel::selectSubtitle,
            setSubtitleDelay = viewModel::setSubtitleDelay,
            playEpisode = viewModel::playEpisode,
            enterPip = onEnterPip,
            close = { sheet = null },
        )
    }

    BackHandler(enabled = sheet != null || state.locked) {
        if (sheet != null) sheet = null
    }

    if (state.inPip) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoArea(viewModel, preferences, system, fullscreen = true, minimal = true, videoSurface, onBack) {}
        }
        return
    }

    GlassTheme {
        if (landscape) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                VideoArea(viewModel, preferences, system, fullscreen = true, minimal = false, videoSurface, onBack) {
                    sheet = it
                }
                SidePanel(visible = sheet != null, onDismiss = { sheet = null }) {
                    sheet?.let { PlayerSheetContent(it, state, preferences, actions) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    VideoArea(
                        viewModel,
                        preferences,
                        system,
                        fullscreen = false,
                        minimal = false,
                        videoSurface,
                        onBack,
                    ) {
                        sheet = it
                    }
                }
                WatchPage(viewModel, onSheet = { sheet = it })
            }
            sheet?.let { current ->
                val sheetState = rememberModalBottomSheetState()
                ModalBottomSheet(
                    onDismissRequest = { sheet = null },
                    sheetState = sheetState,
                    containerColor = Color(0xFF1C1C1E),
                    contentColor = Color.White,
                    scrimColor = Color.Black.copy(alpha = 0.4f),
                    contentWindowInsets = { WindowInsets.navigationBars },
                ) {
                    GlassTheme { PlayerSheetContent(current, state, preferences, actions) }
                }
            }
        }
    }
}

@Composable
private fun SidePanel(visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.25f))
                .clickable(
                    interactionSource = remember {
                        MutableInteractionSource()
                    },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) {
            Box(
                Modifier
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(10.dp)
                    .width(380.dp)
                    .fillMaxHeight()
                    .glassPanel()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) { content() }
        }
    }
}

@Composable
private fun VideoArea(
    viewModel: PlayerViewModel,
    preferences: PlayerPreferences,
    system: PlayerSystemControls,
    fullscreen: Boolean,
    minimal: Boolean,
    videoSurface: @Composable (Modifier) -> Unit,
    onBack: () -> Unit,
    onSheet: (PlayerSheet) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val position by viewModel.position.collectAsState()
    val cues by viewModel.cues.collectAsState()
    val subtitleSize by preferences.subtitleSize.collectPreference()
    val subtitleBackground by preferences.subtitleBackground.collectPreference()
    val step by preferences.doubleTapSeconds.collectPreference()
    var controlsVisible by remember { mutableStateOf(true) }
    var scrubbing by remember { mutableStateOf(false) }
    var unlockVisible by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val gestures = remember { GestureUiState() }
    val density = LocalDensity.current

    val keepVisible = !state.isPlaying || scrubbing || state.phase == PlayerPhase.FAILED
    LaunchedEffect(controlsVisible, keepVisible, interaction) {
        if (controlsVisible && !keepVisible) {
            delay(AUTO_HIDE_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(unlockVisible) {
        if (unlockVisible) {
            delay(2_500)
            unlockVisible = false
        }
    }
    fun bump() {
        interaction++
    }
    val openSheet: (PlayerSheet) -> Unit = {
        bump()
        onSheet(it)
    }

    Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val (width, height) = eu.kanade.tachiyomi.ui.player.PlayerGestures.videoSize(
                constraints.maxWidth,
                constraints.maxHeight,
                state.videoWidth,
                state.videoHeight,
                state.fit,
                state.zoom,
            )
            with(density) { videoSurface(Modifier.requiredSize(width.toDp(), height.toDp())) }
        }

        val showChrome = controlsVisible && !state.locked && !minimal
        val subtitleInset = when {
            minimal -> 8.dp
            showChrome && fullscreen -> 150.dp
            showChrome -> 96.dp
            else -> if (fullscreen) 32.dp else 12.dp
        }
        SubtitleOverlay(cues, if (fullscreen) subtitleSize else subtitleSize * 3 / 4, subtitleBackground, subtitleInset)
        if (minimal) return@Box

        PlayerGestureLayer(
            ui = gestures,
            locked = state.locked,
            controlsVisible = controlsVisible,
            stepSeconds = step,
            positionMs = { viewModel.position.value.positionMs },
            durationMs = { viewModel.position.value.durationMs },
            zoom = { viewModel.state.value.zoom },
            system = system,
            onShowControls = {
                controlsVisible = it
                bump()
            },
            onToggleControls = {
                controlsVisible = !controlsVisible
                bump()
            },
            onLockedTap = { unlockVisible = true },
            onSeekBy = viewModel::seekBy,
            onSeekTo = viewModel::seekTo,
            onBoost = viewModel::holdBoost,
            onZoom = viewModel::setZoom,
        )
        SeekRipple(gestures.seekSide, gestures.seekTotal, gestures.seekTick)

        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 72.dp else 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.boosting) BoostBadge()
            gestures.levelKind?.let { kind ->
                LevelHud(
                    label = stringResource(
                        if (kind == LevelKind.BRIGHTNESS) MR.strings.player_brightness else MR.strings.player_volume,
                    ),
                    level = gestures.level,
                    max = if (kind == LevelKind.BRIGHTNESS) 1f else system.maxVolume,
                )
            }
            gestures.scrubTarget?.let { ScrubBubble(it, gestures.scrubDelta) }
            PlayerToastView(state.toast)
        }

        val chromePadding = if (fullscreen) {
            Modifier.windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 16.dp, vertical = 10.dp)
        } else {
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
        }
        AnimatedVisibility(visible = showChrome, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.3f to Color.Transparent,
                            0.7f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.55f),
                        ),
                    )
                    .then(chromePadding),
            ) {
                PlayerTopBar(
                    state = state,
                    onBack = onBack,
                    onLock = {
                        viewModel.setLocked(true)
                        unlockVisible = true
                    },
                    onSettings = { openSheet(PlayerSheet.MORE) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                if (state.phase != PlayerPhase.FAILED) {
                    PlayerCenterControls(
                        state = state,
                        hasNext = state.episodes.indexOfFirst { it.id == state.episode?.id } in
                            0 until state.episodes.lastIndex,
                        onPrevious = {
                            bump()
                            viewModel.previous()
                        },
                        onTogglePlay = {
                            bump()
                            viewModel.togglePlay()
                        },
                        onNext = {
                            bump()
                            viewModel.next()
                        },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                PlayerBottomBar(
                    state = state,
                    position = position,
                    onSeek = {
                        bump()
                        viewModel.seekTo(it)
                    },
                    onScrubbing = { scrubbing = it },
                    onSheet = openSheet,
                    onCycleFit = {
                        bump()
                        viewModel.cycleFit()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        if (state.locked) {
            AnimatedVisibility(
                visible = unlockVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).then(chromePadding).padding(top = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .glassPanel(RoundedCornerShape(50))
                        .clickable {
                            viewModel.setLocked(false)
                            controlsVisible = true
                            bump()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(MaterialSymbols.Rounded.Lock, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(MR.strings.player_unlock), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        val pillBottom = when {
            showChrome && fullscreen -> 150.dp
            showChrome -> 100.dp
            else -> if (fullscreen) 36.dp else 12.dp
        }
        if (!state.locked) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(chromePadding)
                    .padding(bottom = pillBottom - if (fullscreen) 10.dp else 4.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.skipPill?.let { SkipPill(it, onSkip = { viewModel.skipSegment(it) }) }
                val upNext = state.upNext
                if (upNext != null && upNext.countdown == null) NextEpisodePill(onClick = viewModel::playUpNext)
                if (upNext?.countdown != null) {
                    UpNextCard(upNext, onPlay = viewModel::playUpNext, onCancel = viewModel::cancelUpNext)
                }
            }
            state.resumePrompt?.let { prompt ->
                ResumePill(
                    prompt = prompt,
                    onStartOver = viewModel::startOver,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .then(chromePadding)
                        .padding(bottom = pillBottom - if (fullscreen) 10.dp else 4.dp),
                )
            }
        }

        state.deadEnd?.let { deadEnd ->
            if (state.phase == PlayerPhase.FAILED) {
                DeadEndCard(
                    deadEnd = deadEnd,
                    onRetry = viewModel::retry,
                    onPickSource = { openSheet(PlayerSheet.SOURCES) },
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
            }
        }
    }
}

/** Below the video in portrait: title, episode, sub/dub, source, then the episode list. */
@Composable
private fun WatchPage(viewModel: PlayerViewModel, onSheet: (PlayerSheet) -> Unit) {
    val state by viewModel.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(state.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val line = episodeLine(state.episode)
                if (line.isNotEmpty()) Text(line, color = Glass.Secondary)
                state.activeStream?.let { stream ->
                    val label = listOfNotNull(stream.label, stream.quality).joinToString(" · ")
                    Text(
                        text = "${stringResource(MR.strings.player_sources)}: $label",
                        color = Color(0xFF0A84FF),
                        fontSize = 13.sp,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSheet(PlayerSheet.SOURCES) }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
        if (state.availableKinds.size > 1) {
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.availableKinds.forEach { kind ->
                        val on = kind == state.kind
                        Text(
                            text = stringResource(
                                when (kind) {
                                    StreamKind.DUB -> MR.strings.player_dub
                                    StreamKind.RAW -> MR.strings.player_raw
                                    else -> MR.strings.player_sub
                                },
                            ),
                            color = if (on) Color.Black else Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) Color.White else Glass.Surface)
                                .clickable { viewModel.switchKind(kind) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        item { HorizontalDivider(color = Glass.Border) }
        item {
            Text(
                text = stringResource(MR.strings.player_episodes),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
            )
        }
        episodeItems(state.episodes, state.episode?.id, viewModel::playEpisode)
        item { Spacer(Modifier.height(24.dp).windowInsetsPadding(WindowInsets.navigationBars)) }
    }
}
