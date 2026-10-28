package com.tegenwind.app.routes

/** The altitude (m) the phone read where a ride was [alongM] metres along the route. */
class AltitudeFix(val alongM: Double, val altitudeM: Double)

/**
 * Slopes read from the altitude the phone measured while riding, instead of from an elevation
 * lookup: over many rides the phone's own readings agree with each other from one direction and one
 * day to the next, and with how fast you ride, while the lookup's slopes, sampled coarsely and
 * averaged over a segment, do not (a bridge on a flat road, say).
 */
object PhoneSlopes {
    /** The altitude at each end of a segment is the median of the fixes this close to it. */
    const val WINDOW_M = 40.0

    /** Fewer rides than this and a segment keeps the slope it has. */
    const val MIN_RIDES = 6

    /** A change smaller than this (percent) isn't worth rewriting what a segment has learned. */
    const val MIN_CHANGE_PCT = 0.05

    private const val MIN_FIXES = 3

    /**
     * The slope in percent of each of [spans] (start and end, metres along the route): per ride the
     * rise between the two ends over the distance between them, then the median over the rides.
     * Null for a segment that fewer than [MIN_RIDES] rides read well enough. A ride's altitude may
     * be off by a constant (drift from one day to the next): only the rise within a segment counts.
     */
    fun slopes(rides: List<List<AltitudeFix>>, spans: List<Pair<Double, Double>>): List<Double?> =
        spans.map { (start, end) ->
            val perRide = rides.mapNotNull { fixes ->
                val first = fixes.filter { it.alongM in start..(start + WINDOW_M) }
                val last = fixes.filter { it.alongM in (end - WINDOW_M)..end }
                if (first.size < MIN_FIXES || last.size < MIN_FIXES) return@mapNotNull null
                val run = last.map { it.alongM }.average() - first.map { it.alongM }.average()
                if (run < 0.5 * (end - start)) return@mapNotNull null
                (median(last.map { it.altitudeM }) - median(first.map { it.altitudeM })) / run * 100
            }
            if (perRide.size < MIN_RIDES) null else median(perRide)
        }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
