package ir.metromax.ui.missions

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.missions.MissionDef
import ir.metromax.missions.MissionEngine
import ir.metromax.missions.MissionView
import ir.metromax.missions.Missions
import ir.metromax.online.PointsOutbox
import ir.metromax.profile.Access
import ir.metromax.profile.access
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The missions with their progress for the person's role, and the claiming of finished ones. */
class MissionsViewModel(application: Application) : MetroViewModel(application) {
    val level: StateFlow<Access> =
        profile.map { it.access() }.stateIn(viewModelScope, SharingStarted.Eagerly, Access.NONE)

    val missions: StateFlow<List<MissionView>> =
        combine(container.missions.state, level) { state, role ->
            val now = System.currentTimeMillis()
            Missions.all.map { MissionEngine.view(state, it, role, now) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun claim(def: MissionDef) {
        viewModelScope.launch {
            val points = container.missions.claim(def)
            if (points > 0) {
                session.updateProfile { it.copy(missionPoints = it.missionPoints + points) }
                // The server pays it too, by its own table (once per period).
                container.sendLater(PointsOutbox.mission(def.id))
            }
        }
    }
}
