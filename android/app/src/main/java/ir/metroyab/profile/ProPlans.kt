package ir.metroyab.profile

/**
 * Subscription plans. Prices are placeholders to be set by the business (one place);
 * buying needs a payment gateway / store billing, which needs the server.
 */
data class ProPlan(val id: String, val months: Int, val priceToman: Long) {
    /** Renewing while still Pro: [ProPlans.RENEW_DISCOUNT_PERCENT] off. */
    fun price(renewal: Boolean): Long = if (renewal) priceToman * (100 - ProPlans.RENEW_DISCOUNT_PERCENT) / 100 else priceToman
}

object ProPlans {
    const val RENEW_DISCOUNT_PERCENT = 10

    /** A renewal is added after the current end, never instead of it. */
    fun extend(proUntil: Long, months: Int, now: Long = System.currentTimeMillis()): Long =
        maxOf(proUntil, now) + months * 30L * 24 * 3600 * 1000

    val all = listOf(
        ProPlan("pro_1m", 1, 49_000),
        ProPlan("pro_3m", 3, 129_000),
        ProPlan("pro_12m", 12, 399_000),
    )
}
