package com.tegenwind.app.ride

import com.tegenwind.app.data.RouteSegmentEntity
import com.tegenwind.app.data.SegmentTraversalEntity
import com.tegenwind.app.eta.EtaModel
import com.tegenwind.app.eta.Physics
import com.tegenwind.app.eta.RiderParams
import com.tegenwind.app.routes.AltitudeFix
import com.tegenwind.app.routes.PhoneSlopes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToLong

class SlopeRefreshTest {
    private val spans = listOf(0.0 to 250.0, 250.0 to 500.0, 500.0 to 750.0)

    /** Fixes every 6 m with the altitude [at] gives, plus a constant [drift] for the ride. */
    private fun ride(drift: Double, at: (Double) -> Double) = (0..125).map { AltitudeFix(it * 6.0, at(it * 6.0) + drift) }

    @Test
    fun aRiseOnTheMiddleSegmentIsItsSlopeWhateverTheDriftOfEachRide() {
        // Flat, then up 5 m over the middle 250 m (2%), then flat on the higher level.
        val altitude = { m: Double -> if (m < 250) 0.0 else if (m < 500) (m - 250) / 50 else 5.0 }
        val rides = (0 until 8).map { ride(drift = it * 3.0 - 10, at = altitude) }
        val slopes = PhoneSlopes.slopes(rides, spans)
        assertEquals(0.0, slopes[0]!!, 0.35)
        assertEquals(2.0, slopes[1]!!, 0.35)
        assertEquals(0.0, slopes[2]!!, 0.35)
    }

    @Test
    fun tooFewRidesLeaveTheSlopeAlone() {
        val rides = (0 until PhoneSlopes.MIN_RIDES - 1).map { ride(0.0) { 0.0 } }
        assertTrue(PhoneSlopes.slopes(rides, spans).all { it == null })
    }

    private fun segment(grade: Double) = RouteSegmentEntity(1, 0, 0.0, 250.0, 90.0, gradePct = grade)

    /** A pass that took as long as physics says for [trueGrade], at the model rider's power. */
    private fun pass(ride: Long, trueGrade: Double, predictedAtOld: Long, oldGrade: Double): SegmentTraversalEntity {
        val rho = Physics.airDensity(null)
        val p = RiderParams()
        fun t(g: Double) = 250.0 / Physics.speedMps(p.powerW, g, 0.0, rho, p).coerceAtLeast(EtaModel.MIN_SPEED_MPS)
        return SegmentTraversalEntity(
            rideId = ride, routeId = 1, segIdx = 0, enterMs = ride * 1000, exitMs = ride * 1000 + 60_000,
            movingMs = (t(trueGrade) * 1000).roundToLong(), headwindMps = 0.0, predictedMovingMs = predictedAtOld,
        )
    }

    @Test
    fun aSegmentWhoseSlopeWasTooSteepStopsBeingCorrectedForIt() {
        val rho = Physics.airDensity(null)
        val p = RiderParams()
        val steepMs = (250.0 / Physics.speedMps(p.powerW, 2.4, 0.0, rho, p) * 1000).roundToLong()
        // The road is flat, it was believed to climb 2.4%, and over 12 rides the segment learned to
        // be much faster than that physics said.
        val passes = (1L..12L).map { pass(it, trueGrade = 0.0, predictedAtOld = steepMs, oldGrade = 2.4) }
        val rides = passes.associate { it.rideId to PassRide(false, 1.0) }
        val learnedBefore = passes.fold(com.tegenwind.app.eta.SegmentCorrection()) { c, t ->
            com.tegenwind.app.eta.SegmentLearner.update(c, t.movingMs, t.predictedMovingMs)
        }
        assertTrue("learned ${learnedBefore.logMean}", learnedBefore.logMean < -0.3)

        val out = relearnSegments(listOf(segment(2.4)), mapOf(0 to 0.0), passes, rides)
        val seg = out.segments.single()
        assertEquals(0.0, seg.gradePct!!, 0.0)
        // The prediction is redone for the flat road, and what the segment learned is now about nothing.
        assertTrue(out.passes.all { abs(it.predictedMovingMs - it.movingMs) < 600 })
        assertTrue("learned ${seg.learnedLogMean}", abs(seg.learnedLogMean) < 0.05)
        assertEquals(12, seg.learnedPasses)
    }

    @Test
    fun aSlopeThatHardlyChangesLeavesTheSegmentAlone() {
        val out = relearnSegments(listOf(segment(1.0)), mapOf(0 to 1.03), emptyList(), emptyMap())
        assertTrue(out.segments.isEmpty())
        assertNull(PhoneSlopes.slopes(emptyList(), spans).firstOrNull())
    }
}
