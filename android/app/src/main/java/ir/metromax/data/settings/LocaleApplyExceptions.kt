package ir.metromax.data.settings

/** SharedPreferences locale mirror commit failed. DataStore may already hold the language. */
class LocaleMirrorException : Exception("locale mirror")

/** LocaleManager was missing, threw, or did not keep the requested per-app language. */
class LocaleManagerException(cause: Throwable? = null) : Exception("locale manager", cause)
