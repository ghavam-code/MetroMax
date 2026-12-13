package ir.metromax.online

/** First-launch recovery depends on whether the account, transport, package or local storage failed. */
enum class ReferenceIssue { NETWORK, ACCOUNT, SERVER, UNAVAILABLE, INVALID, LOCAL }

/** Keep server response bodies out of the UI and never interpret an empty bundle as a KYC requirement. */
internal fun ServerResult<*>.referenceIssue(): ReferenceIssue = when (this) {
    ServerResult.Offline -> ReferenceIssue.NETWORK
    ServerResult.SessionEnded -> ReferenceIssue.ACCOUNT
    is ServerResult.Failed -> if (code == 401 || code == 403) ReferenceIssue.ACCOUNT else ReferenceIssue.SERVER
    is ServerResult.Ok -> ReferenceIssue.UNAVAILABLE
}
