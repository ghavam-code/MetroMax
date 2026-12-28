package ir.metromax.admin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.ui.MenuGroup
import ir.metromax.ui.Section
import ir.metromax.ui.SectionKeys
import ir.metromax.ui.admin.AdminScreen
import ir.metromax.ui.diagnostics.DiagnosticsScreen
import ir.metromax.ui.online.OnlineDataScreen
import ir.metromax.ui.survey.SurveyScreen

/** The admin edition's sections: the survey, management and the online-data viewer. */
fun createAdminFeatures(): AdminFeatures = object : AdminFeatures {
    override fun sections(): List<Section> = listOf(
        Section(
            SectionKeys.SURVEY,
            R.string.tab_survey,
            Icons.Default.EditLocationAlt,
            MenuGroup.APP
        ) { SurveyScreen(viewModel()) },
        Section(
            SectionKeys.ADMIN,
            R.string.tab_admin,
            Icons.Default.AdminPanelSettings,
            MenuGroup.APP,
            adminOnly = true
        ) { AdminScreen(viewModel()) },
        Section(
            "online_data",
            R.string.online_data_title,
            Icons.Default.Storage,
            MenuGroup.APP
        ) { OnlineDataScreen(viewModel()) },
        Section(
            "diagnostics",
            R.string.tab_diagnostics,
            Icons.Default.Speed,
            MenuGroup.APP
        ) { DiagnosticsScreen(viewModel()) },
    )
}
