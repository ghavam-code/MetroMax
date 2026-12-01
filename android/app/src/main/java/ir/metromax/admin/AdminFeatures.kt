package ir.metromax.admin

import ir.metromax.ui.Section

/**
 * Optional sections supplied by the active edition of the app. Each edition defines [createAdminFeatures] itself
 * (src/user: none, src/admin: survey, management, online data), so shared code reaches an edition only through this
 * interface and that one function, with no lookup by name.
 */
interface AdminFeatures {
    fun sections(): List<Section> = emptyList()
}
