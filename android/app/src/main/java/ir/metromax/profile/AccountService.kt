package ir.metromax.profile

/** What the server will do; the local stand-in says it is not there yet. */
sealed interface AccountResult {
    data object Ok : AccountResult

    /** No server: the step cannot be done yet. */
    data object NeedsServer : AccountResult
    data class Failed(val reason: String) : AccountResult
}

interface AccountService {
    val online: Boolean

    /** Sends a one-time code by SMS. */
    suspend fun requestCode(mobile: String): AccountResult
    suspend fun verifyCode(mobile: String, code: String): AccountResult

    /** Shahkar: does [nationalId] own [mobile]? */
    suspend fun verifyIdentity(nationalId: String, mobile: String): AccountResult

    /** Starts the payment for [plan] ([renewal]: discounted); on success the server extends Pro. */
    suspend fun buy(plan: ProPlan, renewal: Boolean): AccountResult

    /** Registers [code] as this user's inviter; the server gives both 30 days of Pro. */
    suspend fun redeemInvite(code: String): AccountResult
}

class LocalAccountService : AccountService {
    override val online = false
    override suspend fun requestCode(mobile: String) = AccountResult.NeedsServer
    override suspend fun verifyCode(mobile: String, code: String) = AccountResult.NeedsServer
    override suspend fun verifyIdentity(nationalId: String, mobile: String) =
        AccountResult.NeedsServer

    override suspend fun buy(plan: ProPlan, renewal: Boolean) = AccountResult.NeedsServer
    override suspend fun redeemInvite(code: String) = AccountResult.NeedsServer
}
