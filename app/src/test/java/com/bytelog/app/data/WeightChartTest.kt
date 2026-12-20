package com.bytelog.app.data

import com.bytelog.app.data.analytics.AdaptiveTdeeEngine
import com.bytelog.app.data.local.model.WeightEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeightChartTest {
    private fun series(days: Int) = AdaptiveTdeeEngine.buildChartPoints(
        emptyList(), listOf(
            WeightEntry("2026-01-03", 100f, "kg"),
            WeightEntry("2026-01-07", 98f, "kg"),
            WeightEntry("2026-01-15", 96f, "kg"),
            WeightEntry("2026-01-22", 92f, "kg")
        ), days, "2026-01-16", weightUnit = "kg"
    )

    @Test fun missingDaysNeverCreateReadingsOrExtendTheLine() {
        val points = series(16)
        assertEquals(3, points.count { it.actualWeight != null })
        points.filter { it.actualWeight == null }.forEach { assertNull(it.smoothedWeight) }
        assertEquals(99f, points[6].smoothedWeight)
        assertEquals(96f, points[14].smoothedWeight)
    }

    @Test fun changingRangeKeepsTheSameTrailingAverage() {
        assertEquals(series(16).takeLast(10), series(10))
    }
}
