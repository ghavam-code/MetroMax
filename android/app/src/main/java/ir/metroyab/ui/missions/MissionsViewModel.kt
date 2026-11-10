package ir.metroyab.ui.missions

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.missions.MissionDef
import ir.metroyab.missions.MissionEngine
import ir.metroyab.missions.MissionView
import ir.metroyab.missions.Missions
import ir.metroyab.profile.AccessLevel
import ir.metroyab.profile.accessLevel
import ir.metroyab.ui.MetroViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The missions with their progress for the person's role, and the claiming of finished ones. */
class MissionsViewModel(application: Application) : MetroViewModel(application) {
    val level: StateFlow<AccessLevel> = profile.map { it.accessLevel() }.stateIn(viewModelScope, SharingStarted.Eagerly, AccessLevel.NORMAL)

    val missions: StateFlow<List<MissionView>> = combine(container.missions.state, level) { state, role ->
        val now = System.currentTimeMillis()
        Missions.all.map { MissionEngine.view(state, it, role, now) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun claim(def: MissionDef) {
        viewModelScope.launch {
            val points = container.missions.claim(def)
            if (points > 0) session.updateProfile { it.copy(missionPoints = it.missionPoints + points) }
        }
    }
}
