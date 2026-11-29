package mihon.feature.media.ui.detail

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sampled art colours by URL, so reopening a title paints its colour at once. */
private val sampledColours = object : LinkedHashMap<String, Int>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > 60
}

/**
 * The page colour for [artUrl]: the art's dominant colour eased into the theme ([ShowPalette.tint]), else
 * AniList's cover colour, else the theme background. Animates in when sampling finishes.
 */
@Composable
fun rememberShowPageColor(artUrl: String?, fallbackHex: String?): Color {
    val context = LocalContext.current
    val background = MaterialTheme.colorScheme.background
    val dark = background.luminance() < 0.5f
    var sampled by remember(artUrl) {
        mutableStateOf(artUrl?.let { synchronized(sampledColours) { sampledColours[it] } })
    }
    LaunchedEffect(artUrl) {
        if (artUrl == null || sampled != null) return@LaunchedEffect
        val colour = try {
            val request = ImageRequest.Builder(context).data(artUrl).size(48).allowHardware(false).build()
            val bitmap = context.imageLoader.execute(request).image?.toBitmap() ?: return@LaunchedEffect
            withContext(Dispatchers.Default) {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                ShowPalette.dominant(pixels)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@LaunchedEffect
        synchronized(sampledColours) { sampledColours[artUrl] = colour }
        sampled = colour
    }
    val target = ShowPalette.pick(sampled, fallbackHex)?.let { tint ->
        // The tint carries the hue; mixing it into the background keeps the theme's contrast.
        lerp(background, Color(ShowPalette.tint(tint, dark)), if (dark) 0.75f else 0.85f)
    } ?: background
    val animated by animateColorAsState(target, tween(450), label = "pageColor")
    return animated
}

/**
 * The page's backdrop: [artUrl] blurred across the whole screen under a wash of [pageColor] that thickens towards
 * the bottom. [fade] (0 at the top, 1 once scrolled) dims the art so a scrolled page reads as the plain tint.
 */
@Composable
fun ShowBackground(artUrl: String?, pageColor: Color, fade: () -> Float, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(modifier.fillMaxSize().background(pageColor)) {
        if (artUrl != null) {
            // A tiny copy scaled up is already soft, which is the blur on Android versions without RenderEffect.
            val request = remember(artUrl) { ImageRequest.Builder(context).data(artUrl).size(96).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (if (dark) 0.8f else 0.85f) * (1f - 0.7f * fade().coerceIn(0f, 1f)) }
                    .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(36.dp) else Modifier)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(
                                0f to pageColor.copy(alpha = if (dark) 0.3f else 0.2f),
                                0.45f to pageColor.copy(alpha = if (dark) 0.7f else 0.6f),
                                0.8f to pageColor,
                            ),
                        )
                    },
            )
        }
    }
}
