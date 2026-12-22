package ir.metromax.model

/**
 * First-run preselection from the phone's own language tag. The tag must come from the system,
 * not from [java.util.Locale.getDefault] after the app has forced Persian.
 */
object DeviceLanguage {
    fun preselect(systemTag: String?): AppLanguage = AppLanguage.preselect(systemTag)
}
