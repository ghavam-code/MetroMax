package ir.metromax.tracking

import ir.metromax.data.journal.EventType
import ir.metromax.data.journal.JournalRepository
import ir.metromax.data.journal.MarkKind
import ir.metromax.engine.TrackingEngine
import ir.metromax.model.TransitMode
import ir.metromax.notify.ArrivalAlerts
import ir.metromax.sensors.GpsTracker

/**
 * What the user tells the running tracking (a [TrackingCommand]): "yes, I am at X", a mark on a
 * station, a note, a chat line, the line data is collected on. Each is logged with the ride and,
 * when it is about a station, goes to the engine (metro or BRT) that knows that station.
 */
class RideCommands(
    private val host: RideHost,
    private val controller: TrackingController,
    private val journal: JournalRepository,
    private val rideLog: RideLog,
    private val arrivals: ArrivalAlerts,
    private val brt: BrtWatch,
    private val schedule: ScheduleWatch,
    private val events: RideEvents,
    private val gps: GpsTracker,
) {
    suspend fun handle(command: TrackingCommand, metro: TrackingEngine) {
        // A command about a station goes to the engine (metro / BRT) that knows it.
        val station = when (command) {
            is TrackingCommand.Feedback -> command.stationId
            is TrackingCommand.Mark -> command.stationId
            else -> null
        }
        val eng = station?.let(host::engineOf) ?: host.activeEngine() ?: metro
        when (command) {
            is TrackingCommand.Feedback -> feedback(command, eng)
            is TrackingCommand.Note -> {
                val estimate = eng.currentEstimate()
                rideLog.log(EventType.NOTE, estimate.stationId, estimate.lineId, detail = command.text.take(NOTE_MAX_CHARS))
                controller.publish { it.copy(notes = it.notes + 1) }
            }
            is TrackingCommand.Chat -> {
                val estimate = eng.currentEstimate()
                rideLog.log(EventType.CHAT, estimate.stationId, estimate.lineId, detail = "${command.roomId} ${command.text.take(NOTE_MAX_CHARS)}")
            }
            is TrackingCommand.SurveyLine -> {
                host.surveyOnBrtLine = command.lineId?.let { host.reference?.network?.lineById?.get(it)?.mode } == TransitMode.BRT
            }
            is TrackingCommand.Mark -> mark(command, eng)
        }
    }

    private suspend fun feedback(command: TrackingCommand.Feedback, eng: TrackingEngine) {
        val sid = rideLog.sessionId
        val line = controller.state.value.pendingFeedback?.takeIf { it.stationId == command.stationId }?.lineId
        arrivals.cancel()
        if (command.correct) {
            rideLog.log(EventType.FEEDBACK_YES, command.stationId, line)
            sid?.let { journal.mark(it, command.stationId, MarkKind.CONFIRM_YES, line) }
        } else {
            rideLog.log(EventType.FEEDBACK_NO, command.stationId, line)
            sid?.let { journal.mark(it, command.stationId, MarkKind.CONFIRM_NO, line) }
            eng.rejectArrival(command.stationId)
        }
        command.correctedStationId?.let { real ->
            rideLog.log(EventType.FEEDBACK_CORRECTION, real, detail = "instead_of=${command.stationId}")
            sid?.let { journal.mark(it, real, MarkKind.CONFIRM_YES, null) }
            events.handle((host.engineOf(real) ?: eng).confirmStation(real))
        }
        controller.publish { it.copy(pendingFeedback = null, estimate = host.activeEngine()?.currentEstimate() ?: it.estimate) }
        schedule.publish(host.activeEngine()?.currentEstimate())
        host.refreshNotification()
    }

    private suspend fun mark(command: TrackingCommand.Mark, eng: TrackingEngine) {
        rideLog.sessionId?.let { journal.mark(it, command.stationId, command.kind, command.lineId) }
        if (command.kind != MarkKind.CONFIRM_NO) brt.learnStationPosition(command.stationId, host.reference?.brt, gps.latest)
        if (command.kind == MarkKind.CONFIRM_NO) eng.rejectStation(command.stationId)
        else events.handle(eng.confirmStation(command.stationId))
        controller.publish {
            it.copy(
                estimate = host.activeEngine()?.currentEstimate() ?: it.estimate,
                marks = it.marks + 1,
                lastMarkStationId = command.stationId,
            )
        }
        host.refreshNotification()
    }

    private companion object {
        const val NOTE_MAX_CHARS = 1000
    }
}
