package mihon.feature.media.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.components.LocalAppBarLeading
import eu.kanade.tachiyomi.ui.main.MainActivity
import mihon.app.di.appGraph
import tachiyomi.presentation.core.util.collectAsState

private val chip: @Composable () -> Unit = { MediaModeChip() }

/**
 * A tab root that follows the media mode. While the feature is off it is just [manga], with nothing added. When it
 * is on, the bar gets the mode chip, the modes crossfade and each keeps its own scroll and saved state.
 */
@Composable
fun MediaTabHost(
    manga: @Composable () -> Unit,
    media: @Composable (MediaMode) -> Unit,
) {
    val context = LocalContext.current
    val enabled by context.appGraph.mediaPreferences.enabled.collectAsState()
    if (!enabled) {
        manga()
        return
    }
    val mode = rememberMediaMode()
    val states = rememberSaveableStateHolder()
    if (mode.isMedia) {
        // The manga library normally reports startup done; a media library has to as well.
        LaunchedEffect(Unit) { (context as? MainActivity)?.ready = true }
    }
    CompositionLocalProvider(LocalAppBarLeading provides chip) {
        Crossfade(targetState = mode, animationSpec = tween(220), label = "mediaMode") { current ->
            states.SaveableStateProvider(current.name) {
                if (current == MediaMode.MANGA) manga() else media(current)
            }
        }
    }
}
