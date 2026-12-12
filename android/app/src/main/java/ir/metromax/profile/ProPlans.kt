package ir.metromax.profile

/**
 * Subscription plans. Prices are placeholders to be set by the business (one place);
 * buying needs a payment gateway / store billing, which needs the server.
 */
data class ProPlan(
    val id: String, val months: Int, val priceToman: Long,
    val purchaseDiscount: Int = 0, val renewalDiscount: Int = ProPlans.RENEW_DISCOUNT_PERCENT
) {
    /** Renewing while still Pro: [ProPlans.RENEW_DISCOUNT_PERCENT] off. */
    fun price(renewal: Boolean): Long =
        priceToman * (100 - if (renewal) renewalDiscount else purchaseDiscount) / 100
}

object ProPlans {
    const val RENEW_DISCOUNT_PERCENT = 10

    /** A renewal is added after the current end, never instead of it. */
    fun extend(proUntil: Long, months: Int, now: Long = System.currentTimeMillis()): Long =
        maxOf(proUntil, now) + months * 30L * 24 * 3600 * 1000

    /** One day of Pro in toman: the one-month plan's price over 30 days. */
    private fun dayToman(): Long = all.first { it.months == 1 }.priceToman / 30

    /** What [creditDays] days of invite credit are worth in toman. */
    fun creditToman(creditDays: Int): Long = creditDays.coerceAtLeast(0) * dayToman()

    /**
     * [price] after the invite credit, and the credit days left over (the credit never makes a price negative,
     * and what it did not use stays for the next purchase).
     */
    fun applyCredit(price: Long, creditDays: Int): Pair<Long, Int> {
        val value = creditToman(creditDays)
        if (value <= price) return (price - value) to 0
        val usedDays = ((price + dayToman() - 1) / dayToman()).toInt().coerceAtMost(creditDays)
        return 0L to (creditDays - usedDays)
    }

    val all = listOf(
        ProPlan("pro_1m", 1, 49_000),
        ProPlan("pro_3m", 3, 129_000),
        ProPlan("pro_12m", 12, 399_000),
    )
}
