package com.frequentapps.widget.ranking

/**
 * Pure Kotlin layout calculations matching Microsoft Launcher's Frequently Used Apps widget.
 */
object WidgetLayoutCalculator {

    data class OrientationDimensions(
        val portraitWidthDp: Int,
        val portraitHeightDp: Int,
        val landscapeWidthDp: Int,
        val landscapeHeightDp: Int
    )

    const val COLOR_CARD_DARK = 0xFF191A18.toInt()
    const val COLOR_CARD_LIGHT = 0xFFF7F7F7.toInt()

    fun resolveOrientationDimensions(
        minWidthDp: Int,
        maxWidthDp: Int,
        minHeightDp: Int,
        maxHeightDp: Int,
        fallbackWidthDp: Int,
        fallbackHeightDp: Int
    ): OrientationDimensions {
        val portraitW = minWidthDp.takeIf { it > 0 }
            ?: maxWidthDp.takeIf { it > 0 }
            ?: fallbackWidthDp
        val portraitH = maxHeightDp.takeIf { it > 0 }
            ?: minHeightDp.takeIf { it > 0 }
            ?: fallbackHeightDp
        val landscapeW = maxWidthDp.takeIf { it > 0 }
            ?: minWidthDp.takeIf { it > 0 }
            ?: fallbackWidthDp
        val landscapeH = minHeightDp.takeIf { it > 0 }
            ?: maxHeightDp.takeIf { it > 0 }
            ?: fallbackHeightDp
        return OrientationDimensions(
            portraitWidthDp = portraitW,
            portraitHeightDp = portraitH,
            landscapeWidthDp = landscapeW,
            landscapeHeightDp = landscapeH
        )
    }

    fun resolveColumns(widthDp: Int, columnsMode: Int): Int {
        if (columnsMode in 3..7) return columnsMode
        if (widthDp <= 0) return 5
        return ((widthDp - 32) / 76).coerceIn(3, 7)
    }

    fun collapsedCount(columns: Int): Int = columns.coerceAtLeast(1) * 2

    fun resolveVisibleRows(
        heightDp: Int,
        showHeader: Boolean,
        showLess: Boolean,
        showLabels: Boolean = true
    ): Int {
        if (showLess) return 2
        if (heightDp <= 0) return 10
        val rowHeightDp = if (showLabels) 69 else 54
        val overhead = (if (showHeader) 56 else 0) + 16
        return ((heightDp - overhead) / rowHeightDp).coerceIn(1, 14)
    }

    fun resolveCardRgb(isDark: Boolean): Int =
        if (isDark) COLOR_CARD_DARK else COLOR_CARD_LIGHT

    fun resolveAlpha(opacityPercent: Int): Int =
        ((opacityPercent.coerceIn(0, 100) * 255) / 100)
}
