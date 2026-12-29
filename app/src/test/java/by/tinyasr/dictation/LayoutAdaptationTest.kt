package by.tinyasr.dictation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutAdaptationTest {
    @Test
    fun normalViewportAndFontKeepsDefaultLayout() {
        val standard = LayoutAdaptation.from(fontScale = 1.0f, screenHeightDp = 915)
        assertFalse(standard.useCompactChrome)
        assertFalse(standard.hideTileSubtitles)
        assertFalse(standard.preferScrollableOutput)
        assertFalse(standard.stackDialogActions)

        val compactNormalFont = LayoutAdaptation.from(fontScale = 1.0f, screenHeightDp = 640)
        assertFalse(compactNormalFont.useCompactChrome)
        assertFalse(compactNormalFont.hideTileSubtitles)
        assertFalse(compactNormalFont.preferScrollableOutput)
        assertFalse(compactNormalFont.stackDialogActions)
    }

    @Test
    fun compactViewportAt130PercentUsesCompactChromeWithoutHidingSubtitles() {
        val adaptation = LayoutAdaptation.from(fontScale = 1.3f, screenHeightDp = 640)
        assertTrue(adaptation.useCompactChrome)
        assertFalse(adaptation.hideTileSubtitles)
        assertFalse(adaptation.preferScrollableOutput)
        assertFalse(adaptation.stackDialogActions)
    }

    @Test
    fun compactViewportAt200PercentEnablesFullLargeFontAdaptation() {
        val adaptation = LayoutAdaptation.from(fontScale = 2.0f, screenHeightDp = 640)
        assertTrue(adaptation.useCompactChrome)
        assertTrue(adaptation.hideTileSubtitles)
        assertTrue(adaptation.preferScrollableOutput)
        assertTrue(adaptation.stackDialogActions)
    }

    @Test
    fun tallViewportAt200PercentKeepsSubtitlesAndStacksDialogActions() {
        val adaptation = LayoutAdaptation.from(fontScale = 2.0f, screenHeightDp = 915)
        assertFalse(adaptation.useCompactChrome)
        assertFalse(adaptation.hideTileSubtitles)
        assertFalse(adaptation.preferScrollableOutput)
        assertTrue(adaptation.stackDialogActions)
    }

    @Test
    fun stacksCounterOnlyWhenInlineRowWouldSqueezeLabel() {
        // Fits comfortably at 1.0x on 360dp (328dp row = 984px at 3x)
        assertFalse(
            LayoutAdaptation.shouldStackCounter(
                availableWidthPx = 984,
                leadingWidthPx = 84,
                labelWidthPx = 400f,
                counterWidthPx = 360f,
                gapPx = 24
            )
        )
        // Squeezes label at 1.3x / 2.0x on 360dp
        assertTrue(
            LayoutAdaptation.shouldStackCounter(
                availableWidthPx = 984,
                leadingWidthPx = 84,
                labelWidthPx = 540f,
                counterWidthPx = 480f,
                gapPx = 24
            )
        )
        // No counter shown
        assertFalse(
            LayoutAdaptation.shouldStackCounter(
                availableWidthPx = 984,
                leadingWidthPx = 84,
                labelWidthPx = 900f,
                counterWidthPx = 0f,
                gapPx = 24
            )
        )
    }

    @Test
    fun computesMinimumReadableOutputHeightForThreeScaledLines() {
        // Normal font: base minHeight wins if larger than 3 lines + padding
        assertEquals(
            240,
            LayoutAdaptation.minReadableOutputHeightPx(
                baseMinHeightPx = 240,
                lineHeightPx = 50,
                verticalPaddingPx = 48
            )
        )
        // 2.0x font: 3 lines (3 * 120) + padding (72) = 432 > base 192
        assertEquals(
            432,
            LayoutAdaptation.minReadableOutputHeightPx(
                baseMinHeightPx = 192,
                lineHeightPx = 120,
                verticalPaddingPx = 72
            )
        )
    }

    @Test
    fun enablesBodyScrollingWhenOutputWouldBeStarvedUnlessImeIsOpen() {
        assertFalse(
            LayoutAdaptation.shouldScrollBody(
                imeVisible = false,
                preferScrollableOutput = false,
                availableOutputTextHeightPx = 360,
                minReadableOutputHeightPx = 280
            )
        )
        assertTrue(
            LayoutAdaptation.shouldScrollBody(
                imeVisible = false,
                preferScrollableOutput = false,
                availableOutputTextHeightPx = 120,
                minReadableOutputHeightPx = 280
            )
        )
        assertTrue(
            LayoutAdaptation.shouldScrollBody(
                imeVisible = false,
                preferScrollableOutput = true,
                availableOutputTextHeightPx = 400,
                minReadableOutputHeightPx = 280
            )
        )
        assertFalse(
            LayoutAdaptation.shouldScrollBody(
                imeVisible = true,
                preferScrollableOutput = true,
                availableOutputTextHeightPx = 100,
                minReadableOutputHeightPx = 280
            )
        )
    }
}
