package ir.metromax.profile

import androidx.annotation.StringRes
import ir.metromax.R

/**
 * What a section or an action asks for (owner, Dec 2026): Pro, a verification level, or both. The two are independent:
 * the wallet asks for verification alone, the live map for Pro alone, the chat for both.
 *
 * Verification levels: 1 mobile confirmed by SMS and matched to the national code (Shahkar), 2 the national card too
 * (street vendors), 3 the business licence too (shops).
 */
enum class Need(val pro: Boolean, val kyc: Int, @StringRes val unlock: Int) {
    NONE(false, 0, R.string.need_none),
    PRO(true, 0, R.string.need_pro),
    KYC1(false, 1, R.string.need_kyc1),
    KYC2(false, 2, R.string.need_kyc2),
    KYC3(false, 3, R.string.need_kyc3),
    PRO_KYC1(true, 1, R.string.need_pro_kyc1),
    PRO_KYC2(true, 2, R.string.need_pro_kyc2),
    PRO_KYC3(true, 3, R.string.need_pro_kyc3),
}

/** What a person has: Pro or not, and how far verified (0..3). */
data class Access(val pro: Boolean, val kyc: Int, val rules: Map<Feature, Need?> = emptyMap()) {
    infix fun meets(need: Need): Boolean = (pro || !need.pro) && kyc >= need.kyc

    /** As an admin phone stores a simulated access ("pro:2", "free:0"). */
    fun encoded(): String = (if (pro) "pro" else "free") + ":" + kyc

    companion object {
        val NONE = Access(pro = false, kyc = 0)

        /** [verified]: mobile confirmed and matched to the national code. A licence counts only with the national card. */
        fun of(pro: Boolean, verified: Boolean, idCard: Boolean, license: Boolean): Access =
            Access(
                pro, kyc = when {
                    !verified -> 0
                    !idCard -> 1
                    !license -> 2
                    else -> 3
                }
            )

        /** An admin phone's simulated access; also reads the names of the old ladder. Null = none set. */
        fun decode(text: String): Access? {
            OLD[text]?.let { return it }
            val (p, k) = text.split(':').takeIf { it.size == 2 } ?: return null
            val kyc = k.toIntOrNull()?.takeIf { it in 0..3 } ?: return null
            return Access(p == "pro", kyc)
        }

        private val OLD = mapOf(
            "NORMAL" to Access(false, 0), "PRO" to Access(true, 0), "PRO_KYC1" to Access(true, 1),
            "PRO_KYC2" to Access(true, 2), "PRO_KYC3" to Access(true, 3),
        )
    }
}
