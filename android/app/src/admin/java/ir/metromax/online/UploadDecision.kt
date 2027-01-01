package ir.metromax.online

/** Only a positive receipt allows retiring a local journal entry. */
internal enum class UploadDecision {
    STOP, RETRY, SKIP, ACCEPT;

    companion object {
        fun transient(code: Int) = code == 0 || code == 408 || code == 429 || code in 500..599

        /** An account failure stops the batch. A malformed individual document does not. */
        fun classify(code: Int, body: String): UploadDecision = when {
            transient(code) -> RETRY
            code in 200..299 && body.trim() == "true" -> ACCEPT
            ServerApi.isSessionRejection(code, body) -> STOP
            code in listOf(400, 413, 422) || code in 200..299 && body.trim() == "false" -> SKIP
            else -> STOP
        }
    }
}
