package ir.metromax.notify

/**
 * The screens and the service a notification leads to. The app's start-up ([ir.metromax.MetroApp])
 * fills this in, so the notification code does not depend on the ui or on the tracking service.
 */
object AppTargets {
    lateinit var main: Class<*>
    lateinit var alarm: Class<*>
    lateinit var service: Class<*>
}

/** Extras of the full-screen alarm ([ir.metromax.ui.AlarmActivity]); also used by the settings' test button. */
object AlarmScreenArgs {
    const val TITLE = "title"
    const val TEXT = "text"
    const val QUIZ = "quiz"
    const val TEST = "test"

    /** The settings' test only: a station to show (a real alarm's station comes from the tracking state). */
    const val STATION = "station"
}
