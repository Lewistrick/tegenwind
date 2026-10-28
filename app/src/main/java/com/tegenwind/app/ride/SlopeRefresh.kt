package com.tegenwind.app.ride

import com.tegenwind.app.data.RideDao
import com.tegenwind.app.data.RouteDao
import com.tegenwind.app.data.RouteSegmentEntity
import com.tegenwind.app.data.SegmentTraversalEntity
import com.tegenwind.app.eta.EtaModel
import com.tegenwind.app.eta.Physics
import com.tegenwind.app.eta.RiderParams
import com.tegenwind.app.eta.SegmentCorrection
import com.tegenwind.app.eta.SegmentLearner
import com.tegenwind.app.routes.AltitudeFix
import com.tegenwind.app.routes.GeoPoint
import com.tegenwind.app.routes.LoadedRoute
import com.tegenwind.app.routes.PhoneSlopes
import com.tegenwind.app.routes.RouteTracker
import kotlin.math.abs
import kotlin.math.roundToLong

/** The segments with their new slopes and what they learned against them, and the passes with their prediction redone. */
class Relearned(val segments: List<RouteSegmentEntity>, val passes: List<SegmentTraversalEntity>)

/**
 * Gives the segments in [newGrades] (index to percent) their new slope, and teaches them again what
 * their road costs beyond physics. What a segment learned was measured against its old slope: leave
 * it, and a segment whose slope was too steep would still be corrected for that on top of the right
 * slope. So each pass's physics prediction is redone for the new slope (the old one scaled by how
 * much the slope changes the time, headwind as it was), and the segment learns from its real passes
 * again, oldest first, at the form of the ride, as it did the first time.
 *
 * What each pass expected at the time ([SegmentTraversalEntity.expectedMovingMs]) and what it taught stay
 * as recorded. Segments whose slope hardly changes are left alone. [passes] are the route's.
 */
fun relearnSegments(
    segments: List<RouteSegmentEntity>,
    newGrades: Map<Int, Double>,
    passes: List<SegmentTraversalEntity>,
    rides: Map<Long, PassRide>,
    params: RiderParams = RiderParams(),
    windFeel: Double = 1.0,
): Relearned {
    val rho = Physics.airDensity(null)
    fun timeS(lengthM: Double, grade: Double, headwind: Double?): Double =
        lengthM / Physics.speedMps(params.powerW, grade, (headwind ?: 0.0) * windFeel, rho, params).coerceAtLeast(EtaModel.MIN_SPEED_MPS)

    val outSegments = ArrayList<RouteSegmentEntity>()
    val outPasses = ArrayList<SegmentTraversalEntity>()
    for (seg in segments) {
        val grade = newGrades[seg.idx] ?: continue
        val old = seg.gradePct ?: 0.0
        if (abs(grade - old) <= PhoneSlopes.MIN_CHANGE_PCT) continue
        val length = seg.endM - seg.startM
        val redone = passes.filter { it.segIdx == seg.idx }.sortedBy { it.enterMs }.map { p ->
            val scale = timeS(length, grade, p.headwindMps) / timeS(length, old, p.headwindMps)
            p.copy(predictedMovingMs = (p.predictedMovingMs * scale).roundToLong())
        }
        var learned = SegmentCorrection()
        for (p in redone) {
            val ride = rides[p.rideId] ?: continue
            if (ride.simulated) continue
            learned = SegmentLearner.update(learned, p.movingMs, p.predictedMovingMs, ride.formFactor ?: 1.0)
        }
        outPasses += redone
        outSegments += seg.copy(gradePct = grade, learnedLogMean = learned.logMean, learnedLogVar = learned.logVar, learnedPasses = learned.passes)
    }
    return Relearned(outSegments, outPasses)
}

/**
 * Corrects [route]'s slopes from the altitude the phone measured on its rides (see [PhoneSlopes]) and
 * has the segments that changed learn again ([relearnSegments]). Needs at least
 * [PhoneSlopes.MIN_RIDES] real rides. Returns whether anything changed.
 */
suspend fun refreshSlopes(rideDao: RideDao, routeDao: RouteDao, route: LoadedRoute, windFeel: Double): Boolean {
    val routeId = route.route.id
    val real = rideDao.ridesOnRoute(routeId).filter { !it.simulated && it.endedAtMs != null }
    if (real.size < PhoneSlopes.MIN_RIDES) return false
    val readings = real.map { ride ->
        // Where along the route each altitude was read, as the ride screen follows a route.
        val tracker = RouteTracker(route.line)
        rideDao.points(ride.id).mapNotNull { p ->
            if (p.altitudeM == null || (p.accuracyM ?: 0.0) > RideTracker.MAX_ACCURACY_M) return@mapNotNull null
            val progress = tracker.update(GeoPoint(p.lat, p.lon))
            if (!progress.onRouteYet || progress.offRoute) null else AltitudeFix(progress.progressM, p.altitudeM)
        }
    }
    val segments = routeDao.segments(routeId)
    val slopes = PhoneSlopes.slopes(readings, segments.map { it.startM to it.endM })
    val newGrades = segments.indices.mapNotNull { i -> slopes[i]?.let { segments[i].idx to it } }.toMap()
    val rides = real.associate { it.id to PassRide(false, it.formFactor) }
    val relearned = relearnSegments(segments, newGrades, rideDao.traversalsForRoute(routeId), rides, windFeel = windFeel)
    if (relearned.segments.isEmpty()) return false
    rideDao.updateTraversals(relearned.passes)
    routeDao.setSlopes(relearned.segments)
    return true
}
