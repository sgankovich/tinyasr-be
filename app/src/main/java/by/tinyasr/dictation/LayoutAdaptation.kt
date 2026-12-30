package by.tinyasr.dictation

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

data class LayoutAdaptation(
    val useCompactChrome: Boolean,
    val hideTileSubtitles: Boolean,
    val preferScrollableOutput: Boolean,
    val stackDialogActions: Boolean
) {
    data class HeaderOverlapMetrics(
        val headerBottomPaddingPx: Int,
        val scrollTopMarginPx: Int,
        val bodyTopPaddingPx: Int
    )

    data class OutputTextBounds(
        val minHeightPx: Int,
        val maxHeightPx: Int
    )

    enum class CounterPlacement {
        HIDDEN,
        INLINE,
        STACKED
    }

    companion object {
        private const val COMPACT_HEIGHT_DP = 700
        private const val LARGE_FONT_SCALE = 1.25f
        private const val EXTREME_FONT_SCALE = 1.5f
        private const val MIN_OUTPUT_LINES = 3
        private const val MAX_SCROLLABLE_OUTPUT_VIEWPORT_RATIO = 0.55f

        fun from(fontScale: Float, screenHeightDp: Int): LayoutAdaptation {
            val isCompactHeight = screenHeightDp <= COMPACT_HEIGHT_DP
            val isLargeFont = fontScale >= LARGE_FONT_SCALE
            val isExtremeFont = fontScale >= EXTREME_FONT_SCALE
            return LayoutAdaptation(
                useCompactChrome = isCompactHeight && isLargeFont,
                hideTileSubtitles = isCompactHeight && isExtremeFont,
                preferScrollableOutput = isCompactHeight && isExtremeFont,
                stackDialogActions = isExtremeFont
            )
        }

        fun shouldStackCounter(
            availableWidthPx: Int,
            leadingWidthPx: Int,
            labelWidthPx: Float,
            counterWidthPx: Float,
            gapPx: Int
        ): Boolean {
            if (availableWidthPx <= 0 || counterWidthPx <= 0f) {
                return false
            }
            val neededPx = leadingWidthPx + ceil(labelWidthPx).toInt() + gapPx + ceil(counterWidthPx).toInt()
            return neededPx > availableWidthPx
        }

        fun resolveCounterPlacement(
            counterSummary: String,
            availableWidthPx: Int,
            leadingWidthPx: Int,
            labelWidthPx: Float,
            counterWidthPx: Float,
            gapPx: Int
        ): CounterPlacement {
            if (counterSummary.isBlank()) {
                return CounterPlacement.HIDDEN
            }
            val stack = shouldStackCounter(
                availableWidthPx = availableWidthPx,
                leadingWidthPx = leadingWidthPx,
                labelWidthPx = labelWidthPx,
                counterWidthPx = counterWidthPx,
                gapPx = gapPx
            )
            return if (stack) CounterPlacement.STACKED else CounterPlacement.INLINE
        }

        fun headerOverlapMetrics(
            useCompactChrome: Boolean,
            defaultHeaderBottomPx: Int,
            defaultLanguageOverlapPx: Int,
            cardTopShadowInsetPx: Int,
            imeVisible: Boolean
        ): HeaderOverlapMetrics {
            if (imeVisible) {
                return HeaderOverlapMetrics(
                    headerBottomPaddingPx = defaultHeaderBottomPx,
                    scrollTopMarginPx = 0,
                    bodyTopPaddingPx = 0
                )
            }
            val shadowInset = cardTopShadowInsetPx.coerceAtLeast(0)
            if (!useCompactChrome) {
                return HeaderOverlapMetrics(
                    headerBottomPaddingPx = defaultHeaderBottomPx,
                    scrollTopMarginPx = defaultLanguageOverlapPx,
                    bodyTopPaddingPx = shadowInset
                )
            }
            // Keep subtitle clearly above the waves/fade band and card top edge on compact large-font screens.
            val scrollMargin = defaultLanguageOverlapPx.coerceAtLeast(-defaultHeaderBottomPx / 2)
            return HeaderOverlapMetrics(
                headerBottomPaddingPx = defaultHeaderBottomPx,
                scrollTopMarginPx = scrollMargin,
                bodyTopPaddingPx = shadowInset
            )
        }

        fun minReadableOutputHeightPx(
            baseMinHeightPx: Int,
            lineHeightPx: Int,
            verticalPaddingPx: Int
        ): Int {
            val linesHeight = lineHeightPx.coerceAtLeast(0) * MIN_OUTPUT_LINES + verticalPaddingPx.coerceAtLeast(0)
            return maxOf(baseMinHeightPx.coerceAtLeast(0), linesHeight)
        }

        fun shouldScrollBody(
            imeVisible: Boolean,
            preferScrollableOutput: Boolean,
            availableOutputTextHeightPx: Int,
            minReadableOutputHeightPx: Int
        ): Boolean {
            if (imeVisible) {
                return false
            }
            return preferScrollableOutput || availableOutputTextHeightPx < minReadableOutputHeightPx
        }

        fun shouldDisallowParentIntercept(
            bodyScrollableMode: Boolean,
            canScrollUp: Boolean,
            canScrollDown: Boolean,
            deltaY: Float
        ): Boolean {
            if (!bodyScrollableMode || (!canScrollUp && !canScrollDown)) {
                return false
            }
            return when {
                deltaY < 0f -> canScrollDown
                deltaY > 0f -> canScrollUp
                else -> true
            }
        }

        fun isVerticalDrag(
            totalDeltaX: Float,
            totalDeltaY: Float,
            touchSlopPx: Int
        ): Boolean {
            val absY = abs(totalDeltaY)
            val absX = abs(totalDeltaX)
            return absY > touchSlopPx && absY > absX
        }

        fun resolveOutputTextBounds(
            scrollable: Boolean,
            viewportHeightPx: Int,
            baseMinHeightPx: Int,
            minReadableHeightPx: Int,
            availableFixedTextHeightPx: Int
        ): OutputTextBounds {
            if (scrollable) {
                val safeMin = minReadableHeightPx.coerceAtLeast(0)
                val maxHeight = maxOf(
                    safeMin,
                    (viewportHeightPx.coerceAtLeast(0) * MAX_SCROLLABLE_OUTPUT_VIEWPORT_RATIO).roundToInt()
                )
                return OutputTextBounds(minHeightPx = safeMin, maxHeightPx = maxHeight)
            }
            val safeAvailable = availableFixedTextHeightPx.coerceAtLeast(0)
            val minHeight = minOf(baseMinHeightPx.coerceAtLeast(0), safeAvailable)
            return OutputTextBounds(minHeightPx = minHeight, maxHeightPx = safeAvailable)
        }
    }
}
