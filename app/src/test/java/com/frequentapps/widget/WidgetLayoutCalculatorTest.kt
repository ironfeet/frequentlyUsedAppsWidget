package com.frequentapps.widget

import com.frequentapps.widget.ranking.WidgetLayoutCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetLayoutCalculatorTest {

    @Test
    fun autoColumnsMatchLargePhoneWidthAndBounds() {
        // Large phone full-width widget (~436dp) -> 5 columns
        assertEquals(5, WidgetLayoutCalculator.resolveColumns(widthDp = 436, columnsMode = 0))
        // Default / unknown width -> 5 columns
        assertEquals(5, WidgetLayoutCalculator.resolveColumns(widthDp = 0, columnsMode = 0))
        // Narrow widget -> clamped to 3
        assertEquals(3, WidgetLayoutCalculator.resolveColumns(widthDp = 180, columnsMode = 0))
        // Wide tablet widget -> clamped to 7
        assertEquals(7, WidgetLayoutCalculator.resolveColumns(widthDp = 700, columnsMode = 0))
        // Manual override
        assertEquals(6, WidgetLayoutCalculator.resolveColumns(widthDp = 436, columnsMode = 6))
    }

    @Test
    fun collapsedCountAndCardStylingCalculations() {
        assertEquals(10, WidgetLayoutCalculator.collapsedCount(5))
        assertEquals(0xFF191A18.toInt(), WidgetLayoutCalculator.resolveCardRgb(isDark = true))
        assertEquals(0xFFF7F7F7.toInt(), WidgetLayoutCalculator.resolveCardRgb(isDark = false))
        assertEquals(244, WidgetLayoutCalculator.resolveAlpha(96))
        assertEquals(0, WidgetLayoutCalculator.resolveAlpha(0))
        assertEquals(255, WidgetLayoutCalculator.resolveAlpha(100))
    }

    @Test
    fun visibleRowsCalculateCleanlyForNonScrollableWidget() {
        // Full-screen card (~765dp) with 56dp header -> ~10 rows
        assertEquals(10, WidgetLayoutCalculator.resolveVisibleRows(heightDp = 765, showHeader = true, showLess = false))
        // Compact showLess mode always caps to 2 rows
        assertEquals(2, WidgetLayoutCalculator.resolveVisibleRows(heightDp = 765, showHeader = true, showLess = true))
        // Without header, extra row fits cleanly
        assertEquals(10, WidgetLayoutCalculator.resolveVisibleRows(heightDp = 720, showHeader = false, showLess = false))
        // Without labels, compact 54dp rows fit even more apps
        assertEquals(12, WidgetLayoutCalculator.resolveVisibleRows(heightDp = 720, showHeader = true, showLess = false, showLabels = false))
        // Very short height clamps to at least 1 row
        assertEquals(1, WidgetLayoutCalculator.resolveVisibleRows(heightDp = 100, showHeader = true, showLess = false))
        // Unknown height defaults to 10 rows
        assertEquals(10, WidgetLayoutCalculator.resolveVisibleRows(heightDp = 0, showHeader = true, showLess = false))
    }

    @Test
    fun resolveOrientationDimensionsSeparatesPortraitAndLandscapeBounds() {
        val dims = WidgetLayoutCalculator.resolveOrientationDimensions(
            minWidthDp = 407,
            maxWidthDp = 620,
            minHeightDp = 388,
            maxHeightDp = 698,
            fallbackWidthDp = 300,
            fallbackHeightDp = 500
        )
        assertEquals(407, dims.portraitWidthDp)
        assertEquals(698, dims.portraitHeightDp)
        assertEquals(620, dims.landscapeWidthDp)
        assertEquals(388, dims.landscapeHeightDp)
        assertEquals(9, WidgetLayoutCalculator.resolveVisibleRows(dims.portraitHeightDp, showHeader = true, showLess = false))
        assertEquals(4, WidgetLayoutCalculator.resolveVisibleRows(dims.landscapeHeightDp, showHeader = true, showLess = false))

        val fallback = WidgetLayoutCalculator.resolveOrientationDimensions(
            minWidthDp = 0,
            maxWidthDp = 0,
            minHeightDp = 0,
            maxHeightDp = 0,
            fallbackWidthDp = 407,
            fallbackHeightDp = 698
        )
        assertEquals(407, fallback.portraitWidthDp)
        assertEquals(698, fallback.portraitHeightDp)
        assertEquals(407, fallback.landscapeWidthDp)
        assertEquals(698, fallback.landscapeHeightDp)
    }
}
