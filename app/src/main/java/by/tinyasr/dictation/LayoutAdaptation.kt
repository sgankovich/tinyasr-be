package by.tinyasr.dictation

import kotlin.math.ceil

data class LayoutAdaptation(
    val useCompactChrome: Boolean,
    val hideTileSubtitles: Boolean,
    val preferScrollableOutput: Boolean,
    val stackDialogActions: Boolean
) {
    companion object {
        private const val COMPACT_HEIGHT_DP = 700
        private const val LARGE_FONT_SCALE = 1.25f
        private const val EXTREME_FONT_SCALE = 1.5f
        private const val MIN_OUTPUT_LINES = 3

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
    }
}
