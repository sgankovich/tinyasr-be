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

    @Test
    fun calculatesHeaderBottomPaddingAndScrollTopOverlapKeepingSubtitleClearOfCardAndWaves() {
        // Standard viewport (normal font): preserves dimen values unchanged
        val normal = LayoutAdaptation.headerOverlapMetrics(
            useCompactChrome = false,
            defaultHeaderBottomPx = 96,
            defaultLanguageOverlapPx = -60,
            cardTopShadowInsetPx = 12,
            imeVisible = false
        )
        assertEquals(96, normal.headerBottomPaddingPx)
        assertEquals(-60, normal.scrollTopMarginPx)
        assertEquals(12, normal.bodyTopPaddingPx)

        // Compact large font: keeps enough header bottom padding so subtitle clears card & fade/waves
        val compact = LayoutAdaptation.headerOverlapMetrics(
            useCompactChrome = true,
            defaultHeaderBottomPx = 96,
            defaultLanguageOverlapPx = -60,
            cardTopShadowInsetPx = 12,
            imeVisible = false
        )
        assertTrue(
            "Compact header bottom padding must leave >= 28px+ above overlap for subtitle & wave clearance",
            compact.headerBottomPaddingPx >= 96
        )
        assertTrue(
            "Overlap plus shadow inset must remain strictly below header bottom padding",
            compact.headerBottomPaddingPx + compact.scrollTopMarginPx + compact.bodyTopPaddingPx >= 48
        )

        // IME visible: removes negative overlap so output card never collides with collapsed header
        val editing = LayoutAdaptation.headerOverlapMetrics(
            useCompactChrome = true,
            defaultHeaderBottomPx = 96,
            defaultLanguageOverlapPx = -60,
            cardTopShadowInsetPx = 12,
            imeVisible = true
        )
        assertEquals(0, editing.scrollTopMarginPx)
        assertEquals(0, editing.bodyTopPaddingPx)
    }

    @Test
    fun counterPlacementReturnsDeferredWhenNotLaidOutAndNeverHidesBothViews() {
        assertEquals(
            LayoutAdaptation.CounterPlacement.HIDDEN,
            LayoutAdaptation.resolveCounterPlacement(
                counterSummary = "",
                availableWidthPx = 984,
                leadingWidthPx = 84,
                labelWidthPx = 400f,
                counterWidthPx = 0f,
                gapPx = 24
            )
        )
        assertEquals(
            LayoutAdaptation.CounterPlacement.INLINE,
            LayoutAdaptation.resolveCounterPlacement(
                counterSummary = "10 words · 57 chars",
                availableWidthPx = 0,
                leadingWidthPx = 0,
                labelWidthPx = 400f,
                counterWidthPx = 360f,
                gapPx = 24
            )
        )
        assertEquals(
            LayoutAdaptation.CounterPlacement.STACKED,
            LayoutAdaptation.resolveCounterPlacement(
                counterSummary = "11 слоў · 65 сімвалаў",
                availableWidthPx = 984,
                leadingWidthPx = 84,
                labelWidthPx = 540f,
                counterWidthPx = 480f,
                gapPx = 24
            )
        )
        assertEquals(
            LayoutAdaptation.CounterPlacement.INLINE,
            LayoutAdaptation.resolveCounterPlacement(
                counterSummary = "10 words · 57 chars",
                availableWidthPx = 984,
                leadingWidthPx = 84,
                labelWidthPx = 400f,
                counterWidthPx = 360f,
                gapPx = 24
            )
        )
    }

    @Test
    fun disallowsParentInterceptOnlyInDirectionsTranscriptCanActuallyScroll() {
        // Not in body scrollable mode: never disallow parent
        assertFalse(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = false,
                canScrollUp = true,
                canScrollDown = true,
                deltaY = -20f
            )
        )
        // Non-scrollable short transcript: never disallow parent
        assertFalse(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = true,
                canScrollUp = false,
                canScrollDown = false,
                deltaY = 0f
            )
        )
        // At top of long transcript: drag up (deltaY < 0, scroll down) stays in transcript;
        // drag down (deltaY > 0, scroll up) hands off to parent scroll view.
        assertTrue(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = true,
                canScrollUp = false,
                canScrollDown = true,
                deltaY = -12f
            )
        )
        assertFalse(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = true,
                canScrollUp = false,
                canScrollDown = true,
                deltaY = 12f
            )
        )
        // At bottom of long transcript: drag up (deltaY < 0, scroll down) hands off to parent;
        // drag down (deltaY > 0, scroll up) stays in transcript.
        assertFalse(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = true,
                canScrollUp = true,
                canScrollDown = false,
                deltaY = -12f
            )
        )
        assertTrue(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = true,
                canScrollUp = true,
                canScrollDown = false,
                deltaY = 12f
            )
        )
        // ACTION_DOWN (deltaY == 0) holds parent only when at least one direction can scroll
        assertTrue(
            LayoutAdaptation.shouldDisallowParentIntercept(
                bodyScrollableMode = true,
                canScrollUp = true,
                canScrollDown = false,
                deltaY = 0f
            )
        )
    }

    @Test
    fun distinguishesVerticalDragFromTapAndHorizontalDrag() {
        val slop = 24
        // Tap with small finger jitter
        assertFalse(LayoutAdaptation.isVerticalDrag(totalDeltaX = 4f, totalDeltaY = 10f, touchSlopPx = slop))
        // Exactly at slop boundary is still not a drag
        assertFalse(LayoutAdaptation.isVerticalDrag(totalDeltaX = 0f, totalDeltaY = 24f, touchSlopPx = slop))
        // Horizontal drag (e.g. text selection)
        assertFalse(LayoutAdaptation.isVerticalDrag(totalDeltaX = 60f, totalDeltaY = 30f, touchSlopPx = slop))
        // Vertical drag up or down
        assertTrue(LayoutAdaptation.isVerticalDrag(totalDeltaX = 6f, totalDeltaY = -30f, touchSlopPx = slop))
        assertTrue(LayoutAdaptation.isVerticalDrag(totalDeltaX = 12f, totalDeltaY = 40f, touchSlopPx = slop))
    }

    @Test
    fun resolvesOutputTextBoundsFromFixedAvailabilityWithoutStaleSectionHeight() {
        val scrollable = LayoutAdaptation.resolveOutputTextBounds(
            scrollable = true,
            viewportHeightPx = 1000,
            baseMinHeightPx = 192,
            minReadableHeightPx = 420,
            availableFixedTextHeightPx = 80
        )
        assertEquals(420, scrollable.minHeightPx)
        assertEquals(550, scrollable.maxHeightPx)

        // Switching back to fixed mode (e.g. IME visible) uses availableFixedTextHeightPx directly
        val fixed = LayoutAdaptation.resolveOutputTextBounds(
            scrollable = false,
            viewportHeightPx = 1000,
            baseMinHeightPx = 192,
            minReadableHeightPx = 420,
            availableFixedTextHeightPx = 310
        )
        assertEquals(192, fixed.minHeightPx)
        assertEquals(310, fixed.maxHeightPx)

        // Tight fixed mode clamps minHeight to availableFixedTextHeightPx
        val tightFixed = LayoutAdaptation.resolveOutputTextBounds(
            scrollable = false,
            viewportHeightPx = 1000,
            baseMinHeightPx = 192,
            minReadableHeightPx = 420,
            availableFixedTextHeightPx = 120
        )
        assertEquals(120, tightFixed.minHeightPx)
        assertEquals(120, tightFixed.maxHeightPx)
    }
}
