package ir.metroyab.profile

import androidx.annotation.StringRes
import ir.metroyab.R

/**
 * The user's role, a ladder: each level has everything of the one below. It is worked out from four
 * facts (see [of]) and decides which sections and actions are open ([AccessPolicy]).
 *
 *  - [NORMAL]   no Pro
 *  - [PRO]      Pro (a subscription, or for everybody during the trial)
 *  - [PRO_KYC1] Pro and the mobile confirmed by SMS and matched to the national code (Shahkar)
 *  - [PRO_KYC2] ... and the national card uploaded (street vendors)
 *  - [PRO_KYC3] ... and the business licence uploaded too (shops)
 *
 * Whether a shop or a vendor is listed and payable is a different gate: an admin visits and approves
 * it (see ShopStatus). The role only says what the person may register.
 */
enum class AccessLevel(@StringRes val label: Int, @StringRes val unlock: Int, @StringRes val gives: Int) {
    NORMAL(R.string.level_normal, R.string.level_unlock_normal, R.string.level_gives_normal),
    PRO(R.string.level_pro, R.string.level_unlock_pro, R.string.level_gives_pro),
    PRO_KYC1(R.string.level_kyc1, R.string.level_unlock_kyc1, R.string.level_gives_kyc1),
    PRO_KYC2(R.string.level_kyc2, R.string.level_unlock_kyc2, R.string.level_gives_kyc2),
    PRO_KYC3(R.string.level_kyc3, R.string.level_unlock_kyc3, R.string.level_gives_kyc3);

    infix fun atLeast(other: AccessLevel) = ordinal >= other.ordinal

    companion object {
        /** [verified]: mobile confirmed and matched to the national code. [idCard], [license]: documents handed in. */
        fun of(pro: Boolean, verified: Boolean, idCard: Boolean, license: Boolean): AccessLevel = when {
            !pro -> NORMAL
            !verified -> PRO
            !idCard -> PRO_KYC1
            !license -> PRO_KYC2
            else -> PRO_KYC3
        }
    }
}
