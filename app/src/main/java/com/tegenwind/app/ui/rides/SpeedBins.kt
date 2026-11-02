package com.tegenwind.app.ui.rides

import com.tegenwind.app.ride.Sample
import kotlin.math.floor

/**
 * The time a ride spent riding at each speed: bin [i] holds the milliseconds at speeds from
 * [firstKmh] + i up to the next whole km/h.
 */
class SpeedBins(val firstKmh: Int, val ms: LongArray) {
    val lastKmh: Int get() = firstKmh + ms.size
}

/**
 * Sorts a ride's speed samples (km/h, time-sorted) into whole-km/h bins by the time spent in each:
 * every sample counts for the time until the next one. Standing still ([STANDING_KMH] and under) is
 * left out, since this is time spent riding, and so is a gap longer than [MAX_GAP_MS] (the GPS lost
 * you; nothing says how fast you went). Trimmed to the slowest and fastest speed ridden. Null when
 * there is no time spent riding to show.
 */
fun speedBins(samples: List<Sample>): SpeedBins? {
    val byBin = HashMap<Int, Long>()
    for ((a, b) in samples.zipWithNext()) {
        val dt = b.timeMs - a.timeMs
        if (dt <= 0 || dt > MAX_GAP_MS || a.value <= STANDING_KMH) continue
        byBin.merge(floor(a.value).toInt(), dt, Long::plus)
    }
    if (byBin.isEmpty()) return null
    val first = byBin.keys.min()
    val last = byBin.keys.max()
    return SpeedBins(first, LongArray(last - first + 1) { byBin[first + it] ?: 0L })
}

/** At or under this speed you are standing still: 1.5 km/h, as everywhere else in the app. */
const val STANDING_KMH = 1.5

/** Samples further apart than this say nothing about the time between them. */
const val MAX_GAP_MS = 5_000L
