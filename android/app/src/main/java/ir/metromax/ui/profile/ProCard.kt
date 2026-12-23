package ir.metromax.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.AccountResult
import ir.metromax.profile.ProDays
import ir.metromax.profile.ProPlans
import ir.metromax.profile.Profile
import ir.metromax.data.settings.uiLabel
import ir.metromax.schedule.JalaliDate
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits
import ir.metromax.util.format.toman
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun ProCard(vm: ProfileViewModel, profile: Profile) {
    var message by remember { mutableStateOf<String?>(null) }
    val needsServer = stringResource(R.string.account_needs_server)
    val pro = profile.isPro()
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BoardBg),
        border = BorderStroke(2.dp, MetroYellow),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.pro_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = OnBoard,
                    modifier = Modifier.weight(1f)
                )
                ProBadge(fontSize = 14.sp)
            }
            if (pro) {
                // Solar Hijri date and the days left, as people read it.
                val until = Instant.ofEpochMilli(profile.proEnd()).atZone(ZoneId.of("Asia/Tehran"))
                    .toLocalDate()
                val days = ProDays.left(profile.proEnd(), System.currentTimeMillis())
                Text(
                    pluralStringResource(
                        R.plurals.pro_active_until,
                        days,
                        persianDigits(JalaliDate.of(until).uiLabel()),
                        persianDigits(days)
                    ),
                    color = BoardAccent, style = MaterialTheme.typography.titleSmall
                )
            }
            val server by vm.serverSettings.collectAsStateWithLifecycle()
            server.subscriptionPlans.forEach { plan ->
                OutlinedButton(
                    onClick = {
                        vm.buyPro(plan) { r ->
                            message = when (r) {
                                AccountResult.NeedsServer -> needsServer
                                is AccountResult.Failed -> r.reason
                                AccountResult.Ok -> null
                            }
                        }
                    },
                    // Pro needs no verification (owner, Dec 2026); verifying needs Pro.
                    modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, MetroYellow),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val shown = ProPlans.applyCredit(
                            plan.price(renewal = pro),
                            profile.inviteCreditDays
                        ).first
                        Text(
                            pluralStringResource(
                                R.plurals.pro_plan,
                                plan.months,
                                persianDigits(plan.months),
                                toman(shown)
                            ), color = OnBoard
                        )
                        if (shown < plan.priceToman) Text(
                            stringResource(R.string.pro_plan_was, toman(plan.priceToman)),
                            color = OnBoardMuted,
                            style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                        )
                    }
                }
            }
            message?.let {
                Text(
                    it,
                    color = OnBoardMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }

        }
    }
}
