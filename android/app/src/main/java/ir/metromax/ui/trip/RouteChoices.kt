package ir.metromax.ui.trip

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.planner.PlannedWay

/** The start button, map and duration must all refer to the same alternative. */
@Composable
internal fun choosePreview(snapshot: MixedPreview.Snapshot, selectable: Boolean): PlannedWay? {
    val choices = listOfNotNull(
        snapshot.way?.let { R.string.trip_choice_default to it },
        snapshot.metro?.let { R.string.trip_choice_metro to it },
        snapshot.bus?.let { R.string.trip_choice_bus to it }
    ).distinctBy { it.second }
    if (!selectable || choices.size < 2) return snapshot.way
    var choice by rememberSaveable(snapshot.from, snapshot.to) { mutableIntStateOf(choices.first().first) }
    val selected = choices.firstOrNull { it.first == choice } ?: choices.first()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { (label, route) ->
            FilterChip(selected.first == label, { choice = label }, label = {
                Text(stringResource(R.string.trip_choice_minutes, stringResource(label),
                    (route.seconds + MINUTE_S - 1) / MINUTE_S))
            })
        }
    }
    return selected.second
}

private const val MINUTE_S = 60
