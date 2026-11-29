package mihon.feature.media.ui.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.DropdownMenu
import kotlinx.coroutines.launch
import mihon.feature.media.ui.MediaStill
import mihon.feature.media.ui.library.episodeLabel
import mihon.feature.media.ui.library.remainingText
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.RemoveDone
import mihon.icons.materialsymbols.rounded.Tune
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.IosColors
import kotlin.math.roundToInt

/**
 * An episode: still, number and title, duration or time left, progress, watched check and filler tag. Swiping it
 * sideways toggles watched; a long press offers the rest.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeRowItem(
    row: EpisodeRow,
    fallbackStill: String?,
    onClick: () -> Unit,
    onPicker: () -> Unit,
    onWatched: (Boolean) -> Unit,
    onPrevious: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val offset = remember { Animatable(0f) }
    var menu by remember { mutableStateOf(false) }
    val label = episodeLabel(row.season, row.number)
    val markLabel = stringResource(if (row.seen) MR.strings.media_mark_unwatched else MR.strings.media_mark_watched)
    val previousLabel = stringResource(MR.strings.media_mark_previous_watched)
    val description = listOfNotNull(
        label,
        row.title,
        stringResource(MR.strings.media_watched).takeIf { row.seen },
        stringResource(MR.strings.media_filler).takeIf { row.filler },
    ).joinToString(", ")

    Box {
        Box(
            Modifier
                .matchParentSize()
                .background(if (row.seen) IosColors.Gray else IosColors.Green),
            contentAlignment = Alignment.CenterStart,
        ) {
            Icon(
                if (row.seen) MaterialSymbols.Rounded.RemoveDone else MaterialSymbols.Rounded.Check,
                null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.padding(start = 24.dp).alpha((offset.value / threshold).coerceIn(0f, 1f)),
            )
        }
        Row(
            modifier = Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(row.seen) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offset.value >= threshold) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onWatched(!row.seen)
                                }
                                offset.animateTo(0f)
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { _, drag ->
                        scope.launch { offset.snapTo((offset.value + drag).coerceIn(0f, threshold * 1.4f)) }
                    }
                }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu = true
                    },
                )
                .semantics {
                    contentDescription = description
                    customActions = listOf(
                        CustomAccessibilityAction(markLabel) {
                            onWatched(!row.seen)
                            true
                        },
                        CustomAccessibilityAction(previousLabel) {
                            onPrevious()
                            true
                        },
                    )
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaStill(
                url = row.still ?: fallbackStill,
                progress = row.progress,
                modifier = Modifier
                    .width(132.dp)
                    .alpha(if (row.seen) 0.55f else 1f),
                corner = 8.dp,
            )
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    text = listOfNotNull(label, row.title).joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.run { if (row.seen) onSurfaceVariant else onSurface },
                )
                val time = remainingText(row.positionMs, row.durationMs)?.takeIf { !row.seen }
                    ?.let { stringResource(MR.strings.media_time_left, it) }
                    ?: row.durationMs.takeIf { it > 0 }?.let { "${(it / 60_000).coerceAtLeast(1)}m" }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (row.filler) {
                        Text(
                            text = stringResource(MR.strings.media_filler),
                            style = MaterialTheme.typography.labelSmall,
                            color = IosColors.Orange,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(CircleShape)
                                .background(IosColors.Orange.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    time?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (row.seen) {
                Icon(
                    MaterialSymbols.Rounded.Check,
                    null,
                    tint = IosColors.Green,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(markLabel) },
                    leadingIcon = {
                        Icon(if (row.seen) MaterialSymbols.Rounded.RemoveDone else MaterialSymbols.Rounded.Check, null)
                    },
                    onClick = {
                        menu = false
                        onWatched(!row.seen)
                    },
                )
                DropdownMenuItem(
                    text = { Text(previousLabel) },
                    leadingIcon = { Icon(MaterialSymbols.Rounded.DoneAll, null) },
                    onClick = {
                        menu = false
                        onPrevious()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(MR.strings.media_choose_source)) },
                    leadingIcon = { Icon(MaterialSymbols.Rounded.Tune, null) },
                    onClick = {
                        menu = false
                        onPicker()
                    },
                )
            }
        }
    }
}
