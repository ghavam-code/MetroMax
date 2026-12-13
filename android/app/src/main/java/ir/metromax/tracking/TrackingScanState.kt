package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.model.GpsFix
import ir.metromax.model.MotionReading
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.TransitMode
import ir.metromax.schedule.ScheduleInfo
import ir.metromax.sensors.WalkReading
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.tracking.contract.TrackingState

/** Publishes a scan atomically while preserving unrelated ride and alarm state. */
internal fun TrackingState.withScan(
    estimate: Estimate,
    snapshot: RadioSnapshot,
    motion: MotionReading,
    walk: WalkReading,
    pressureHpa: Float?,
    problem: TrackingProblem?,
    schedule: ScheduleInfo?,
    recorded: Boolean,
    transit: TransitMode,
    gpsOn: Boolean,
    gps: GpsFix?,
    brtStop: Pair<Int, Int>?,
): TrackingState = copy(
    estimate = estimate, snapshot = snapshot, motion = motion, walk = walk,
    pressureHpa = pressureHpa, problem = problem,
    schedule = schedule ?: this.schedule.takeIf { transit == TransitMode.METRO },
    recordedScans = recordedScans + if (recorded) 1 else 0,
    transit = transit, gpsOn = gpsOn, gps = gps,
    // A street stop near a metro platform is only evidence for a possible later transfer.
    brtStopId = brtStop?.first.takeIf { transit == TransitMode.BRT },
    brtStopDistanceM = brtStop?.second.takeIf { transit == TransitMode.BRT },
)
