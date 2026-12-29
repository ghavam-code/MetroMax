package ir.metromax.monitoring

/** Fixed categories keep network bodies and user identifiers out of diagnostics. */
internal enum class ErrorCategory { PACKAGE_VALIDATION, REFERENCE_OPEN, TRIP_SERVICE, CELL_SCAN }
