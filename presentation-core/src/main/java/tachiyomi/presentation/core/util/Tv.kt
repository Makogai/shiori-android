package tachiyomi.presentation.core.util

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** True when the app runs on a TV (leanback, driven by a remote). */
val LocalIsTv = staticCompositionLocalOf { false }

fun Context.isTelevision(): Boolean {
    val uiMode = getSystemService(UiModeManager::class.java)?.currentModeType
    return uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/** On TV, moves D-pad focus to the element this is applied to (before its `clickable`) once [enabled]. */
@Composable
fun tvInitialFocus(enabled: Boolean = true): Modifier {
    if (!LocalIsTv.current) return Modifier
    val requester = remember { FocusRequester() }
    LaunchedEffect(enabled) {
        if (enabled) requester.requestFocus()
    }
    return Modifier.focusRequester(requester)
}

/**
 * The app-wide indication on TV: every `clickable` that uses `LocalIndication` grows slightly and gets an accent
 * border while it holds D-pad focus, so cards, rows and buttons show where the remote is without per-screen code.
 */
data class TvFocusIndication(val accent: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TvFocusNode(interactionSource, accent)
}

private class TvFocusNode(
    private val interactionSource: InteractionSource,
    private val accent: Color,
) : Modifier.Node(), DrawModifierNode {

    private val focus = Animatable(0f)
    private var pressed = false

    override fun onAttach() {
        coroutineScope.launch {
            var focused = 0
            var presses = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> focused++
                    is FocusInteraction.Unfocus -> focused--
                    is PressInteraction.Press -> presses++
                    is PressInteraction.Release, is PressInteraction.Cancel -> presses--
                }
                pressed = presses > 0
                invalidateDraw()
                launch { focus.animateTo(if (focused > 0) 1f else 0f, tween(120)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val progress = focus.value
        if (progress == 0f) {
            drawContent()
            if (pressed) drawRect(accent.copy(alpha = 0.12f))
            return
        }
        // A fixed few dp of growth: 5 % on a cover, barely noticeable on a full-width settings row.
        val grow = (12.dp.toPx() / maxOf(size.width, size.height)).coerceAtMost(0.05f)
        scale(1f + grow * progress) {
            this@draw.drawContent()
            val stroke = 3.dp.toPx()
            val radius = CornerRadius(12.dp.toPx())
            drawRoundRect(accent.copy(alpha = (if (pressed) 0.2f else 0.1f) * progress), cornerRadius = radius)
            // Inside the bounds: most cards clip to their shape before `clickable`. The white hairline keeps the
            // ring visible on accent-filled buttons.
            drawRoundRect(
                color = accent.copy(alpha = progress),
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = radius,
                style = Stroke(stroke),
            )
            val hairline = 1.dp.toPx()
            drawRoundRect(
                color = Color.White.copy(alpha = 0.8f * progress),
                topLeft = Offset(stroke + hairline / 2, stroke + hairline / 2),
                size = Size(size.width - 2 * stroke - hairline, size.height - 2 * stroke - hairline),
                cornerRadius = radius,
                style = Stroke(hairline),
            )
        }
    }
}
