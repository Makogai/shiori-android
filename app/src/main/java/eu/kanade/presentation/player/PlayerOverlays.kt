package eu.kanade.presentation.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.Glass
import eu.kanade.presentation.components.GlassTheme
import eu.kanade.presentation.components.glassPanel
import eu.kanade.tachiyomi.ui.player.DeadEnd
import eu.kanade.tachiyomi.ui.player.PlayerGestures
import eu.kanade.tachiyomi.ui.player.PlayerToast
import eu.kanade.tachiyomi.ui.player.ResumePrompt
import eu.kanade.tachiyomi.ui.player.SubtitleBackground
import eu.kanade.tachiyomi.ui.player.UpNext
import mihon.feature.media.core.SkipSegment
import mihon.feature.media.core.SkipType
import mihon.feature.media.core.SubtitleCue
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Our own subtitle renderer: bottom cues above the controls, `{\an8}`-style cues at the top. */
@Composable
fun BoxScope.SubtitleOverlay(
    cues: List<SubtitleCue>,
    sizePercent: Int,
    background: SubtitleBackground,
    bottomInset: Dp,
) {
    if (cues.isEmpty()) return
    val fontSize = (18 * sizePercent / 100f).sp
    val style = TextStyle(
        color = Color.White,
        fontSize = fontSize,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        shadow = if (background == SubtitleBackground.BOX) null else Shadow(Color.Black, blurRadius = 6f),
        lineHeight = fontSize * 1.2f,
    )

    @Composable
    fun Block(items: List<SubtitleCue>, modifier: Modifier) {
        Column(modifier = modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            items.forEach { cue ->
                Text(
                    text = styled(cue.text),
                    style = style,
                    modifier = if (background == SubtitleBackground.BOX) {
                        Modifier
                            .padding(vertical = 1.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
    val (top, bottom) = cues.partition { it.top }
    if (top.isNotEmpty()) Block(top, Modifier.align(Alignment.TopCenter).padding(top = 24.dp))
    if (bottom.isNotEmpty()) Block(bottom, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset))
}

/** Renders the `<i>` and `<b>` markup [mihon.feature.media.core.SubtitleParser] keeps. */
fun styled(text: String): AnnotatedString = buildAnnotatedString {
    var italic = 0
    var bold = 0
    var index = 0
    while (index < text.length) {
        val tag = listOf("<i>", "</i>", "<b>", "</b>").firstOrNull { text.startsWith(it, index, ignoreCase = true) }
        if (tag != null) {
            when (tag) {
                "<i>" -> italic++
                "</i>" -> italic = maxOf(0, italic - 1)
                "<b>" -> bold++
                "</b>" -> bold = maxOf(0, bold - 1)
            }
            index += tag.length
            continue
        }
        val style = SpanStyle(
            fontStyle = if (italic > 0) FontStyle.Italic else null,
            fontWeight = if (bold > 0) FontWeight.Bold else null,
        )
        pushStyle(style)
        append(text[index])
        pop()
        index++
    }
}

@Composable
fun SkipPill(segment: SkipSegment, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(
        when (segment.type) {
            SkipType.RECAP -> MR.strings.player_skip_recap
            SkipType.ED, SkipType.MIXED_ED -> MR.strings.player_skip_ending
            SkipType.OP, SkipType.MIXED_OP -> MR.strings.player_skip_opening
        },
    )
    WhitePill(label, onSkip, modifier)
}

@Composable
fun NextEpisodePill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    WhitePill(stringResource(MR.strings.player_next_episode_pill) + "  ›", onClick, modifier)
}

@Composable
private fun WhitePill(text: String, onClick: () -> Unit, modifier: Modifier) {
    Text(
        text = text,
        color = Color.Black,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

@Composable
fun ResumePill(prompt: ResumePrompt, onStartOver: () -> Unit, modifier: Modifier = Modifier) {
    GlassTheme {
        Row(
            modifier = modifier
                .glassPanel(RoundedCornerShape(50), shadow = 6.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(MR.strings.player_resumed_at, PlayerGestures.formatTime(prompt.positionMs)),
                fontSize = 13.sp,
            )
            Text(" · ", color = Glass.Secondary)
            Text(
                text = stringResource(MR.strings.player_start_over),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0A84FF),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onStartOver)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
fun UpNextCard(upNext: UpNext, onPlay: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    GlassTheme {
        Column(
            modifier = modifier
                .widthIn(max = 320.dp)
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(MR.strings.player_up_next_in, upNext.countdown ?: 0),
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val still = upNext.episode.still
                if (still != null) {
                    AsyncImage(
                        model = still,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(96.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = episodeLine(upNext.episode),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LinearProgressIndicator(
                progress = { 1f - (upNext.countdown ?: 0) / 5f },
                modifier = Modifier.fillMaxWidth(),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.2f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(MR.strings.player_play_now),
                    color = Color.Black,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .clickable(onClick = onPlay)
                        .padding(vertical = 10.dp),
                )
                Text(
                    text = stringResource(MR.strings.action_cancel),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Glass.Surface)
                        .clickable(onClick = onCancel)
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
fun DeadEndCard(
    deadEnd: DeadEnd,
    onRetry: () -> Unit,
    onPickSource: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassTheme {
        Column(
            modifier = modifier
                .widthIn(max = 360.dp)
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(MR.strings.player_dead_end_title), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(
                text = stringResource(MR.strings.player_dead_end_body, deadEnd.triedCount, deadEnd.message),
                color = Glass.Secondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardButton(stringResource(MR.strings.player_try_again), primary = true, onClick = onRetry)
                CardButton(stringResource(MR.strings.player_pick_source), primary = false, onClick = onPickSource)
            }
            CardButton(stringResource(MR.strings.player_back), primary = false, onClick = onBack)
        }
    }
}

@Composable
private fun CardButton(text: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (primary) Color.Black else Color.White,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) Color.White else Glass.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
fun PlayerToastView(toast: PlayerToast?, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = toast != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        val text = when (toast) {
            is PlayerToast.TryingNext -> stringResource(MR.strings.player_trying_next, toast.label)
            is PlayerToast.Skipped -> stringResource(
                when (toast.type) {
                    SkipType.RECAP -> MR.strings.player_skipped_recap
                    SkipType.ED, SkipType.MIXED_ED -> MR.strings.player_skipped_ending
                    SkipType.OP, SkipType.MIXED_OP -> MR.strings.player_skipped_opening
                },
            )
            PlayerToast.SubtitleFailed -> stringResource(MR.strings.player_subtitle_failed)
            PlayerToast.NoOtherKind -> stringResource(MR.strings.player_no_other_kind)
            null -> ""
        }
        GlassTheme {
            Text(
                text = text,
                fontSize = 13.sp,
                modifier = Modifier
                    .glassPanel(RoundedCornerShape(50), shadow = 4.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** The double-tap ripple on one side with the running total ("+30 s"). */
@Composable
fun BoxScope.SeekRipple(side: Int, totalSeconds: Int, tick: Int) {
    AnimatedVisibility(
        visible = side != 0,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd)
            .fillMaxHeight()
            .fillMaxWidth(0.4f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(
                    if (side < 0) {
                        RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
                    } else {
                        RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
                    },
                )
                .background(Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            val sign = if (side < 0) "−" else "+"
            androidx.compose.runtime.key(tick) {
                AnimatedVisibility(visible = true, enter = scaleIn(initialScale = 0.8f) + fadeIn(), exit = scaleOut()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (side < 0) "«" else "»", color = Color.White, fontSize = 28.sp)
                        Text(
                            text = "$sign${stringResource(MR.strings.player_seconds, totalSeconds)}",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/** Brightness or volume level while dragging; volume past 100% shows in orange. */
@Composable
fun LevelHud(label: String, level: Float, max: Float, modifier: Modifier = Modifier) {
    GlassTheme {
        Column(
            modifier = modifier
                .glassPanel(RoundedCornerShape(16.dp), shadow = 4.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("$label ${(level * 100).toInt()}%", fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .width(140.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth((level / max).coerceIn(0f, 1f))
                        .background(if (level > 1f) Color(0xFFFF9F0A) else Color.White),
                )
            }
        }
    }
}

@Composable
fun ScrubBubble(targetMs: Long, deltaMs: Long, modifier: Modifier = Modifier) {
    GlassTheme {
        Column(
            modifier = modifier
                .glassPanel(RoundedCornerShape(16.dp), shadow = 4.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(PlayerGestures.formatTime(targetMs), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            val sign = if (deltaMs >= 0) "+" else ""
            Text("$sign${PlayerGestures.formatTime(deltaMs)}", fontSize = 12.sp, color = Glass.Secondary)
        }
    }
}

@Composable
fun BoostBadge(modifier: Modifier = Modifier) {
    GlassTheme {
        Text(
            text = "2× »",
            fontWeight = FontWeight.SemiBold,
            modifier = modifier
                .glassPanel(RoundedCornerShape(50), shadow = 4.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}
