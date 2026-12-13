package ir.metromax.profile

/** Simulates SMS and account matching in memory only. It never authenticates the real profile. */
internal class LoginPreview {
    enum class Result { NEW, RETURNING, CONFLICT, WRONG }

    private val members = mutableMapOf<String, String>()
    private var pending: Pair<String, String>? = null
    private var expected: String? = null

    /** Replace any previous challenge so an edited number cannot use the old code. */
    fun request(nationalId: String, mobile: String): String? {
        cancel()
        if (!Validators.nationalId(nationalId)) return null
        pending = Validators.normalizeNationalId(nationalId) to (Validators.normalizeMobile(mobile) ?: return null)
        return kotlin.random.Random.nextInt(MIN_CODE, CODE_LIMIT).toString().also { expected = it }
    }

    /** Consume a valid demo code once and reject either half of a conflicting identity. */
    fun confirm(code: String): Result {
        val (id, mobile) = pending ?: return Result.WRONG
        if (Validators.latin(code) != expected) return Result.WRONG
        cancel()
        return when {
            members[id] == mobile -> Result.RETURNING
            id in members || mobile in members.values -> Result.CONFLICT
            else -> {
                members[id] = mobile
                Result.NEW
            }
        }
    }

    fun cancel() {
        pending = null
        expected = null
    }

    private companion object {
        const val MIN_CODE = 100_000
        const val CODE_LIMIT = 1_000_000
    }
}
