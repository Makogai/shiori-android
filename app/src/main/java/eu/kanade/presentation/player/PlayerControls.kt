package eu.kanade.presentation.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.components.Glass
import eu.kanade.presentation.components.glassPanel
import eu.kanade.tachiyomi.ui.player.PlayerEpisode
import eu.kanade.tachiyomi.ui.player.PlayerFit
import eu.kanade.tachiyomi.ui.player.PlayerGestures
import eu.kanade.tachiyomi.ui.player.PlayerPhase
import eu.kanade.tachiyomi.ui.player.PlayerPosition
import eu.kanade.tachiyomi.ui.player.PlayerState
import mihon.feature.media.core.SkipLogic
import mihon.feature.media.core.SkipSegment
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowLeft
import mihon.icons.materialsymbols.rounded.Lock
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.SkipNext
import mihon.icons.materialsymbols.rounded.SkipPrevious
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

enum class PlayerSheet { SPEED, AUDIO_SUBS, QUALITY, SOURCES, EPISODES, MORE }

/** "S1·E5 · Name", "E5 · Name" or "E5". */
@Composable
fun episodeLine(episode: PlayerEpisode?): String {
    episode ?: return ""
    val number = formatNumber(episode.number)
    val code = episode.season?.let { stringResource(MR.strings.player_season_episode, it, number) }
        ?: stringResource(MR.strings.player_episode_short, number)
    return listOfNotNull(code, episode.title?.takeIf { it.isNotBlank() }).joinToString(" · ")
}

fun formatNumber(number: Double): String =
    if (number == Math.floor(number)) number.toLong().toString() else number.toString()

@Composable
fun PlayerTopBar(
    state: PlayerState,
    onBack: () -> Unit,
    onLock: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel()
            // Taps between buttons must not reach the gesture layer underneath.
            .pointerInput(Unit) {}
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(MaterialSymbols.Rounded.KeyboardArrowLeft, contentDescription = stringResource(MR.strings.player_back))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val line = episodeLine(state.episode)
            if (line.isNotEmpty()) {
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = Glass.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onLock) {
            Icon(MaterialSymbols.Rounded.Lock, contentDescription = stringResource(MR.strings.player_lock))
        }
        IconButton(onClick = onSettings) {
            Icon(MaterialSymbols.Rounded.Settings, contentDescription = stringResource(MR.strings.player_settings))
        }
    }
}

/** Previous / play-pause / next, with the spinner in the play button's place while loading. */
@Composable
fun PlayerCenterControls(
    state: PlayerState,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(enabled = state.hasPrevious, size = 52, onClick = onPrevious) {
            Icon(MaterialSymbols.Rounded.SkipPrevious, stringResource(MR.strings.player_previous))
        }
        Box(
            modifier = Modifier
                .size(72.dp)
                .glassPanel(CircleShape, shadow = 8.dp)
                .clickable(enabled = !state.isLoading || state.phase == PlayerPhase.BUFFERING, onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
            } else {
                val playing = state.isPlaying
                Icon(
                    imageVector = with(MaterialSymbols.RoundedFilled) { if (playing) Pause else PlayArrow },
                    contentDescription = stringResource(
                        if (playing) MR.strings.player_pause else MR.strings.player_play,
                    ),
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        RoundButton(enabled = hasNext, size = 52, onClick = onNext) {
            Icon(MaterialSymbols.Rounded.SkipNext, stringResource(MR.strings.player_next))
        }
    }
}

@Composable
private fun RoundButton(enabled: Boolean, size: Int, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .glassPanel(CircleShape, shadow = 6.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .then(if (enabled) Modifier else Modifier.background(Color.Black.copy(alpha = 0.3f))),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Seek bar, times, then Speed · Audio & Subs · Quality · Sources | Episodes · Fit · More. */
@Composable
fun PlayerBottomBar(
    state: PlayerState,
    position: PlayerPosition,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onSheet: (PlayerSheet) -> Unit,
    onCycleFit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel()
            // Taps between buttons must not reach the gesture layer underneath.
            .pointerInput(Unit) {}
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        var scrubMs by remember { mutableStateOf<Long?>(null) }
        val duration = maxOf(position.durationMs, state.durationMs)
        val shown = scrubMs ?: position.positionMs
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(PlayerGestures.formatTime(shown), fontSize = 12.sp, color = Glass.Secondary)
            SeekBar(
                positionMs = shown,
                bufferedMs = position.bufferedMs,
                durationMs = duration,
                segments = state.skipSegments,
                onScrub = {
                    if (scrubMs == null) onScrubbing(true)
                    scrubMs = it
                },
                onScrubEnd = {
                    scrubMs?.let(onSeek)
                    scrubMs = null
                    onScrubbing(false)
                },
                onTap = onSeek,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            )
            Text(
                text = if (duration > 0) PlayerGestures.formatTime(duration) else "--:--",
                fontSize = 12.sp,
                color = Glass.Secondary,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val speed = if (state.rate == 1f) stringResource(MR.strings.player_speed) else "${formatRate(state.rate)}×"
            BarChip(speed) { onSheet(PlayerSheet.SPEED) }
            BarChip(stringResource(MR.strings.player_audio_subs)) { onSheet(PlayerSheet.AUDIO_SUBS) }
            BarChip(qualityLabel(state)) { onSheet(PlayerSheet.QUALITY) }
            BarChip(stringResource(MR.strings.player_sources)) { onSheet(PlayerSheet.SOURCES) }
            Box(
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .width(1.dp)
                    .height(18.dp)
                    .background(Glass.Border),
            )
            BarChip(stringResource(MR.strings.player_episodes)) { onSheet(PlayerSheet.EPISODES) }
            BarChip(fitLabel(state.fit), onClick = onCycleFit)
            BarChip(stringResource(MR.strings.player_more)) { onSheet(PlayerSheet.MORE) }
        }
    }
}

@Composable
fun qualityLabel(state: PlayerState): String = when {
    state.selectedQuality != null -> "${state.selectedQuality}p"
    state.qualities.size > 1 -> state.playingHeight?.let { stringResource(MR.strings.player_auto_playing, "${it}p") }
        ?: stringResource(MR.strings.player_auto)
    else -> stringResource(MR.strings.player_quality)
}

@Composable
fun fitLabel(fit: PlayerFit): String = stringResource(
    when (fit) {
        PlayerFit.FIT -> MR.strings.player_fit_fit
        PlayerFit.FILL -> MR.strings.player_fit_fill
        PlayerFit.STRETCH -> MR.strings.player_fit_stretch
    },
)

fun formatRate(rate: Float): String = if (rate == rate.toInt().toFloat()) rate.toInt().toString() else rate.toString()

@Composable
private fun BarChip(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    )
}

/** Played, buffered and track, with notches and tinted spans for skip segments. */
@Composable
fun SeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    segments: List<SkipSegment>,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onTap: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableStateOf(1f) }
    fun at(x: Float): Long = if (durationMs <=
        0
    ) {
        0
    } else {
        (x / widthPx).coerceIn(0f, 1f).let { (it * durationMs).toLong() }
    }
    Canvas(
        modifier = modifier
            .height(28.dp)
            .pointerInput(durationMs) {
                detectTapGestures { onTap(at(it.x)) }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        onScrub(at(it.x))
                    },
                    onDragEnd = {
                        dragging = false
                        onScrubEnd()
                    },
                    onDragCancel = {
                        dragging = false
                        onScrubEnd()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onScrub(at(change.position.x))
                    },
                )
            },
    ) {
        widthPx = size.width
        val trackHeight = if (dragging) 6.dp.toPx() else 4.dp.toPx()
        val top = (size.height - trackHeight) / 2
        val radius = CornerRadius(trackHeight / 2)
        fun x(ms: Long) = if (durationMs <= 0) 0f else (ms.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
        drawRoundRect(Color.White.copy(alpha = 0.2f), Offset(0f, top), Size(size.width, trackHeight), radius)
        drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(0f, top), Size(x(bufferedMs), trackHeight), radius)
        segments.forEach {
            val color = if (SkipLogic.isEnding(it.type)) Color(0xFF64D2FF) else Color(0xFFFFD60A)
            drawRect(
                color.copy(alpha = 0.45f),
                Offset(x(it.startMs), top),
                Size(x(it.endMs) - x(it.startMs), trackHeight),
            )
            drawRect(
                Color.Black.copy(alpha = 0.6f),
                Offset(x(it.startMs) - 1.dp.toPx(), top),
                Size(2.dp.toPx(), trackHeight),
            )
        }
        drawRoundRect(Color.White, Offset(0f, top), Size(x(positionMs), trackHeight), radius)
        val thumb = if (dragging) 9.dp.toPx() else 6.dp.toPx()
        drawCircle(Color.White, thumb, Offset(x(positionMs), size.height / 2))
    }
}
