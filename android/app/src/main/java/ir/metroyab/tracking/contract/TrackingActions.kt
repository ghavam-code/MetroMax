package ir.metroyab.tracking.contract

/**
 * The names the tracking service answers to (intent actions and extras). They live here, below both
 * the service and the notifications that send them, so neither has to import the other.
 */
object TrackingActions {
    const val ACTION_START = "ir.metroyab.action.START"
    const val ACTION_STOP = "ir.metroyab.action.STOP"
    const val ACTION_STOP_ALARM = "ir.metroyab.action.STOP_ALARM"
    const val ACTION_FEEDBACK = "ir.metroyab.action.FEEDBACK"
    const val ACTION_MISSED_ANSWER = "ir.metroyab.action.MISSED_ANSWER"
    const val EXTRA_REROUTE = "reroute"
    const val EXTRA_MODE = "mode"
    const val EXTRA_STATION = "station"
    const val EXTRA_CORRECT = "correct"
}
