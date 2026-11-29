package mihon.feature.media.ui.detail

import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ShowPaletteTest {

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun `grey, empty and transparent art fall back to no colour`() {
        ShowPalette.dominant(IntArray(0)).shouldBeNull()
        ShowPalette.dominant(IntArray(400) { rgb(it % 255, it % 255, it % 255) }).shouldBeNull()
        ShowPalette.dominant(IntArray(400) { 0x00FF0000 }).shouldBeNull()
        // A few coloured specks on grey are not enough.
        ShowPalette.dominant(IntArray(400) { if (it < 8) rgb(255, 0, 0) else rgb(128, 128, 128) }).shouldBeNull()
    }

    @Test
    fun `the strongest hue wins over a larger muddy area`() {
        val pixels = IntArray(400) { i ->
            when {
                i < 120 -> rgb(30, 90, 220) // vivid blue
                i < 300 -> rgb(120, 110, 100) // muddy, low saturation
                else -> rgb(20, 20, 20)
            }
        }
        val colour = ShowPalette.dominant(pixels).shouldNotBeNull()
        ShowPalette.toHsl(colour)[0] shouldBe (220f plusOrMinus 6f)
    }

    @Test
    fun `tints stay calm in both themes`() {
        val red = rgb(255, 0, 0)
        ShowPalette.toHsl(ShowPalette.tint(red, dark = true)).let {
            it[2] shouldBe (0.30f plusOrMinus 0.01f)
            it[1] shouldBe (0.55f plusOrMinus 0.02f)
        }
        ShowPalette.toHsl(ShowPalette.tint(red, dark = false))[2] shouldBe (0.88f plusOrMinus 0.01f)
    }

    @Test
    fun `AniList's cover colour is the fallback when sampling found nothing`() {
        ShowPalette.pick(null, "#d6e4a1") shouldBe rgb(0xd6, 0xe4, 0xa1)
        ShowPalette.pick(rgb(1, 2, 3), "#d6e4a1") shouldBe rgb(1, 2, 3)
        ShowPalette.pick(null, null).shouldBeNull()
        ShowPalette.pick(null, "#zzz").shouldBeNull()
    }
}
