package ir.metromax.data.settings

/** SharedPreferences locale mirror commit failed. DataStore may already hold the language. */
class LocaleMirrorException : Exception("locale mirror")

/** LocaleManager did not keep the requested per-app language. */
class LocaleManagerException : Exception("locale manager")
