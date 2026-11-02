package com.tegenwind.app.ui.rides

import com.tegenwind.app.ride.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedBinsTest {
    /** One sample a second at the given speeds. */
    private fun at1Hz(vararg kmh: Double) = kmh.mapIndexed { i, v -> Sample(i * 1000L, v) }

    @Test
    fun everySampleCountsForTheTimeUntilTheNextOneInItsWholeKmhBin() {
        // 20.4 and 20.9 are in 20-21, 21.0 in 21-22, 23.5 in 23-24; the last sample has no next one.
        val bins = speedBins(at1Hz(20.4, 20.9, 21.0, 23.5, 23.9))!!
        assertEquals(20, bins.firstKmh)
        assertEquals(24, bins.lastKmh)
        assertEquals(listOf(2000L, 1000L, 0L, 1000L), bins.ms.toList())
    }

    @Test
    fun standingStillAndGapsAreLeftOut() {
        val samples = listOf(
            Sample(0, 25.0), Sample(1000, 0.5), Sample(2000, 1.5), Sample(3000, 25.5),
            Sample(20_000, 25.5), // the GPS lost you for 17 s: nothing says how fast you went
            Sample(21_000, 30.0),
        )
        val bins = speedBins(samples)!!
        assertEquals(25, bins.firstKmh)
        assertEquals(26, bins.lastKmh)
        // Only the two seconds at 25.0 and 25.5 km/h that have a next sample close behind them.
        assertEquals(listOf(2000L), bins.ms.toList())
    }

    @Test
    fun nothingRiddenShowsNothing() {
        assertNull(speedBins(emptyList()))
        assertNull(speedBins(at1Hz(0.0, 0.5, 1.0)))
    }
}
