package ir.metromax.profile

import androidx.annotation.DrawableRes

/** Avatar families; each has its own frame colours (rarity). */
enum class AvatarGroup(val rarity: Rarity) {
    FREE(Rarity.COMMON), IRAN(Rarity.LEGENDARY), WORLD(Rarity.EPIC), SPORT(Rarity.RARE), WORK(Rarity.RARE), CREATURE(
        Rarity.EPIC
    )
}

enum class Rarity { COMMON, RARE, EPIC, LEGENDARY }

/**
 * One avatar: a 3D character with an optional emblem in the corner (Arash's bow, Kaveh's
 * hammer...) that makes heroes out of generic figures. [emblem] = 0 for none.
 */
data class Avatar(
    val id: Int,
    val title: String,
    val group: AvatarGroup,
    @param:DrawableRes val image: Int,
    @param:DrawableRes val emblem: Int
)

/** 100 avatars (Microsoft Fluent Emoji 3D, MIT): the first two free, the rest for Pro. */
object Avatars {
    val all: List<Avatar> get() = AvatarCatalog.all
    val COUNT: Int get() = all.size
    const val FREE = 2

    fun get(n: Int): Avatar = all[(n - 1).coerceIn(0, all.lastIndex)]

    @DrawableRes
    fun drawable(n: Int): Int = get(n).image

    fun isFree(n: Int) = n in 1..FREE
    fun allowed(n: Int, pro: Boolean) = n in 1..COUNT && (pro || isFree(n))
}
