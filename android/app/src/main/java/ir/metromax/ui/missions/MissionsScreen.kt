package ir.metromax.ui.missions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.missions.MissionView
import ir.metromax.missions.Period
import ir.metromax.profile.access
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.shops.CommerceViewModel
import ir.metromax.ui.shops.ReportDiscoveryCard
import ir.metromax.util.format.persianDigits

@Composable
fun MissionsScreen(vm: MissionsViewModel, commerce: CommerceViewModel = viewModel()) {
    val reference by commerce.reference.collectAsStateWithLifecycle()
    val missions by vm.missions.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Spacer(Modifier.height(6.dp)) }
        item { Banner(stringResource(R.string.missions_hint)) }
        item {
            Text(
                pluralStringResource(
                    R.plurals.missions_points_total,
                    profile.missionPoints,
                    persianDigits(profile.missionPoints)
                ),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
        }
        for (period in Period.entries) {
            val inPeriod = missions.filter { it.def.period == period }
            if (inPeriod.isEmpty()) continue
            item(key = "h_" + period.name) {
                SectionTitle(
                    stringResource(
                        when (period) {
                            Period.DAILY -> R.string.missions_period_daily
                            Period.WEEKLY -> R.string.missions_period_weekly
                            Period.ONCE -> R.string.missions_period_once
                        }
                    )
                )
            }
            items(inPeriod, key = { it.def.id }) { v ->
                MissionCard(
                    v,
                    profile.access(),
                    onClaim = { vm.claim(v.def) })
            }
        }
        // Discoveries: a shop or a sight the app does not list yet; once management confirms it, the mission pays.
        reference?.network?.let { network ->
            item(key = "h_discover") { SectionTitle(stringResource(R.string.discover_title)) }
            item(key = "d_shop") { ReportDiscoveryCard(commerce, network) }
            item(key = "d_place") { ReportDiscoveryCard(commerce, network, place = true) }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MissionCard(v: MissionView, access: ir.metromax.profile.Access, onClaim: () -> Unit) {
    SectionCard(stringResource(v.def.title)) {
        Text(stringResource(v.def.text), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.mission_points, v.def.points, persianDigits(v.def.points)),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            if (v.unlocked && !v.def.needsServer) {
                Text(
                    stringResource(
                        R.string.mission_progress,
                        persianDigits(v.count),
                        persianDigits(v.def.target)
                    ), style = MaterialTheme.typography.labelLarge
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            v.def.needsServer -> Text(
                stringResource(R.string.mission_soon),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            !v.unlocked -> Text(
                stringResource(
                    R.string.mission_locked,
                    stringResource(
                        (ir.metromax.profile.AccessPolicy.need(
                            access,
                            v.def.feature
                        )?.unlock ?: R.string.feature_off)
                    )
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )

            v.claimed -> Text(
                stringResource(R.string.mission_claimed),
                color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.Bold
            )

            else -> {
                LinearProgressIndicator(
                    progress = { v.fraction },
                    modifier = Modifier.fillMaxWidth()
                )
                if (v.claimable) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onClaim, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.mission_claim)
                        )
                    }
                }
            }
        }
    }
}
