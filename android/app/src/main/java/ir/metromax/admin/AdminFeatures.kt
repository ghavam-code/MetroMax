package ir.metromax.admin

import androidx.annotation.Keep
import ir.metromax.ui.Section

/** Optional sections supplied by the active edition of the app. */
interface AdminFeatures {
    fun sections(): List<Section> = emptyList()
}

/** Creates the edition's implementation without linking shared code to any edition's screens. */
fun createAdminFeatures(): AdminFeatures = runCatching {
    @Suppress("UNCHECKED_CAST")
    Class.forName("ir.metromax.admin.EditionAdminFeatures")
        .getDeclaredConstructor()
        .newInstance() as AdminFeatures
}.getOrDefault(EmptyAdminFeatures)

@Keep
private object EmptyAdminFeatures : AdminFeatures
