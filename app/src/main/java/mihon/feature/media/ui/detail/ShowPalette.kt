package mihon.feature.media.ui.detail

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The show page's background colour: the strongest hue in the art, eased into a calm tint for the theme.
 * Plain Kotlin on ARGB ints so it runs in unit tests; the screen feeds it a 48 px copy of the art.
 */
object ShowPalette {

    private const val BUCKETS = 24
    private const val MIN_SATURATION = 0.18f
    private const val MIN_VALUE = 0.12f
    private const val MAX_VALUE = 0.98f

    /** Below this share of colourful pixels the art counts as grey and the page keeps its own colours. */
    private const val MIN_COLOURFUL_SHARE = 0.04f

    /**
     * The dominant colourful colour, or null for grey, near-black or empty art. Pixels are weighted by
     * saturation × brightness, so a small vivid area beats a large muddy one but a single speck doesn't.
     */
    fun dominant(pixels: IntArray): Int? {
        if (pixels.isEmpty()) return null
        val weight = FloatArray(BUCKETS)
        val red = FloatArray(BUCKETS)
        val green = FloatArray(BUCKETS)
        val blue = FloatArray(BUCKETS)
        var colourful = 0
        var counted = 0
        val hsv = FloatArray(3)
        for (pixel in pixels) {
            if ((pixel ushr 24) < 128) continue
            counted++
            toHsv(pixel, hsv)
            val (hue, saturation, value) = Triple(hsv[0], hsv[1], hsv[2])
            if (saturation < MIN_SATURATION || value < MIN_VALUE || value > MAX_VALUE) continue
            colourful++
            val bucket = ((hue / 360f) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
            val w = saturation * value
            weight[bucket] += w
            red[bucket] += w * ((pixel shr 16) and 0xFF)
            green[bucket] += w * ((pixel shr 8) and 0xFF)
            blue[bucket] += w * (pixel and 0xFF)
        }
        if (counted == 0 || colourful.toFloat() / counted < MIN_COLOURFUL_SHARE) return null
        // Neighbouring buckets count together so a hue sitting on a bucket edge isn't split in two.
        val best = (0 until BUCKETS).maxBy {
            weight[it] +
                0.5f * (weight[(it + 1) % BUCKETS] + weight[(it + BUCKETS - 1) % BUCKETS])
        }
        val w = weight[best].takeIf { it > 0f } ?: return null
        return argb((red[best] / w).roundToInt(), (green[best] / w).roundToInt(), (blue[best] / w).roundToInt())
    }

    /**
     * [colour] as the page tint: dark theme → a deep shade (lightness 0.22–0.30), light theme → a pale wash
     * (lightness 0.88–0.92); saturation is capped so the page never shouts.
     */
    fun tint(colour: Int, dark: Boolean): Int {
        val hsl = toHsl(colour)
        val saturation = min(hsl[1], if (dark) 0.55f else 0.45f)
        val lightness = if (dark) hsl[2].coerceIn(0.22f, 0.30f) else hsl[2].coerceIn(0.88f, 0.92f)
        return fromHsl(hsl[0], saturation, lightness)
    }

    /** `#rrggbb` (AniList's cover colour) as ARGB, or null. */
    fun parseHex(hex: String?): Int? {
        val digits = hex?.removePrefix("#")?.takeIf { it.length == 6 } ?: return null
        return digits.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
    }

    /** The art's colour, else AniList's cover colour, else none (the theme's own background). */
    fun pick(sampled: Int?, aniListColour: String?): Int? = sampled ?: parseHex(aniListColour)

    private fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or
        (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun toHsv(pixel: Int, out: FloatArray) {
        val r = ((pixel shr 16) and 0xFF) / 255f
        val g = ((pixel shr 8) and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        out[0] = hue(r, g, b, maxC, delta)
        out[1] = if (maxC == 0f) 0f else delta / maxC
        out[2] = maxC
    }

    private fun hue(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        if (delta == 0f) return 0f
        val h = when (maxC) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return if (h < 0f) h + 360f else h
    }

    fun toHsl(colour: Int): FloatArray {
        val r = ((colour shr 16) and 0xFF) / 255f
        val g = ((colour shr 8) and 0xFF) / 255f
        val b = (colour and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val lightness = (maxC + minC) / 2f
        val saturation = if (delta == 0f) 0f else delta / (1f - abs(2f * lightness - 1f))
        return floatArrayOf(hue(r, g, b, maxC, delta), saturation.coerceIn(0f, 1f), lightness)
    }

    private fun fromHsl(h: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return argb(((r + m) * 255).roundToInt(), ((g + m) * 255).roundToInt(), ((b + m) * 255).roundToInt())
    }
}
