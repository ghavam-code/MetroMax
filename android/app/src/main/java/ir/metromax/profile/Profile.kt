package ir.metromax.profile


/*
 * The passenger's profile. Personal data (national code, mobile) stays on the phone until
 * a server exists; identity checks (Shahkar: national code <-> mobile owner), the SMS code
 * and payments all need that server, so they sit behind [AccountService] whose local
 * implementation says so instead of pretending.
 */

data class Profile(
    val firstName: String = "",
    val lastName: String = "",
    val nationalId: String = "",
    val mobile: String = "",
    /** 1..[Avatars.COUNT]; 1 and 2 are free. */
    val avatar: Int = 1,
    val mobileVerified: Boolean = false,
    /** National code matched to the mobile's owner (Shahkar). */
    val identityVerified: Boolean = false,
    /** Pro subscription valid until (epoch ms; 0 = none). */
    val proUntil: Long = 0,
    /** The global promotion satisfies subscription gates without recording a purchased subscription. */
    val openAccess: Boolean = false,
    val rules: Map<Feature, Need?> = emptyMap(),
    /** Points won in the train quizzes, and right answers given. */
    val quizPoints: Int = 0,
    val quizCorrect: Int = 0,
    /** Points claimed from finished missions. */
    val missionPoints: Int = 0,
    /** Days of Pro (as a discount at the next purchase) earned by friends invited before Nov 2026 (since then: days of Pro). */
    val inviteCreditDays: Int = 0,
    /** Development only: an admin phone behaves as this access ([Access.encoded]; "" = its real one), to try what each sees. */
    val devLevel: String = "",
    /** Invite code of the friend who introduced this user (both get 30 days Pro once confirmed). */
    val referredBy: String = "",
    /** The national card was handed in (access level 2, vendors). The image itself stays in app-private storage. */
    val idCardSubmitted: Boolean = false,
    /** The business licence was handed in too (access level 3, shops). */
    val licenseSubmitted: Boolean = false,
) {
    val displayName: String get() = "$firstName $lastName".trim()

    /** Pro by subscription (bought, invite, points, or the one-time identity welcome gift). */
    fun isPro(now: Long = System.currentTimeMillis()) = devAccess?.pro ?: (proUntil > now)

    /** The simulated access of an admin phone in development, or null. */
    val devAccess: Access? get() = Access.decode(devLevel)

    /** When Pro ends. */
    fun proEnd(): Long = proUntil

    /**
     * The verification the server holds (1 mobile and identity, 2 + national card, 3 + licence). Step 1 is the server's
     * word both ways (an administrator may undo it); the documents of 2 and 3 live on the phone, so only raised here.
     */
    fun withServerKyc(level: Int): Profile = copy(
        mobileVerified = level >= 1,
        identityVerified = level >= 1,
        idCardSubmitted = idCardSubmitted || level >= 2,
        licenseSubmitted = licenseSubmitted || level >= 3,
    )

    /** Mobile confirmed by SMS and national code matched to it: needed for invites, Pro and the wallet. */
    val verified: Boolean
        get() = devAccess?.let { it.kyc >= 1 } ?: (mobileVerified && identityVerified)
}

/** Restoring verified fields is not a manual edit. A local change still invalidates its verification. */
internal fun Profile.checkedIdentity(old: Profile): Profile = when {
    mobile != old.mobile -> copy(mobileVerified = false, identityVerified = false)
    nationalId != old.nationalId -> copy(identityVerified = false)
    else -> this
}

/** Match a complete server pair to this exact profile. Partial or masked replies cannot grant trust. */
internal fun Profile.reconcileIdentity(level: Int, phone: String, code: String): Profile {
    if (level == 0) return withServerKyc(0)
    if (level !in 1..3) return this
    val digits = Validators.latin(code.trim())
    val number = Validators.latin(phone.trim())
    val validPhone = number.takeIf { it.all { c -> c in '0'..'9' || c in "+ -" } }
        ?.let(Validators::normalizeMobile)
    val validCode = digits.takeIf { it.length == 10 && it.all { c -> c in '0'..'9' } && Validators.nationalId(it) }
    if ((validPhone != null && mobile.isNotBlank() && Validators.normalizeMobile(mobile) != validPhone) ||
        (validCode != null && nationalId.isNotBlank() && Validators.normalizeNationalId(nationalId) != validCode)
    ) return withServerKyc(0)
    if (validPhone == null || validCode == null) return this
    return copy(mobile = mobile.ifBlank { validPhone }, nationalId = nationalId.ifBlank { validCode })
        .withServerKyc(level)
}
