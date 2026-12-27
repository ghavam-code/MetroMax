package ir.metromax.data.journal

/**
 * One outing may switch between trip recording and data collection. The file is written only after
 * that whole outing has ended, so the pieces stay in one JSON instead of one file per switch.
 */
object OutingExport {
    /** True when finished sessions may be packed into a recording file. */
    fun mayWrite(serviceRunning: Boolean, openSessions: Int, outingClosing: Boolean = false): Boolean =
        !serviceRunning && !outingClosing && openSessions == 0
}
