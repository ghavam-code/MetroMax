package ir.metromax.ui.profile

import ir.metromax.util.format.toman
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.R
import ir.metromax.schedule.JalaliDate
import androidx.compose.ui.text.style.TextDecoration
import ir.metromax.profile.AccountResult
import ir.metromax.profile.ProPlans
import ir.metromax.profile.Profile
import ir.metromax.util.format.persianDigits
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun ProCard(vm: ProfileViewModel, profile: Profile, admin: Boolean) {
    var message by remember { mutableStateOf<String?>(null) }
    val needsServer = stringResource(R.string.account_needs_server)
    val unverified = stringResource(R.string.pro_needs_verify)
    val pro = profile.isPro()
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BoardBg),
        border = BorderStroke(2.dp, MetroYellow),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pro_title), style = MaterialTheme.typography.titleLarge, color = OnBoard, modifier = Modifier.weight(1f))
                ProBadge(fontSize = 14.sp)
            }
            if (pro) {
                // Solar Hijri date and the days left, as people read it.
                val until = Instant.ofEpochMilli(profile.proEnd()).atZone(ZoneId.of("Asia/Tehran")).toLocalDate()
                val days = ((profile.proEnd() - System.currentTimeMillis()) / (24 * 3600 * 1000L)).toInt().coerceAtLeast(0)
                Text(stringResource(R.string.pro_active_until, persianDigits(JalaliDate.of(until).label()), persianDigits(days)),
                    color = BoardAccent, style = MaterialTheme.typography.titleSmall)
            }
            listOf(R.string.pro_feature_avatars, R.string.pro_feature_live_trains, R.string.pro_feature_badge,
                R.string.pro_feature_icon, R.string.pro_feature_support).forEach {
                Text("• " + stringResource(it), color = OnBoard, style = MaterialTheme.typography.bodyMedium)
            }
            if (pro) {
                Text(stringResource(R.string.pro_renew_title, persianDigits(ProPlans.RENEW_DISCOUNT_PERCENT)), color = OnBoard,
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
            }
            if (!profile.verified) {
                Text(stringResource(R.string.pro_needs_verify), color = BoardAccent, style = MaterialTheme.typography.bodySmall)
            }
            if (profile.inviteCreditDays > 0) Text(
                stringResource(R.string.pro_invite_credit, persianDigits(profile.inviteCreditDays)), color = BoardAccent,
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp),
            )
            Text(stringResource(R.string.pro_visually_impaired), color = OnBoard, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp))
            ProPlans.all.forEach { plan ->
                OutlinedButton(
                    onClick = {
                        vm.buyPro(plan) { r ->
                            message = when (r) {
                                AccountResult.NeedsServer -> needsServer
                                is AccountResult.Failed -> if (r.reason == "unverified") unverified else r.reason
                                AccountResult.Ok -> null
                            }
                        }
                    },
                    enabled = profile.verified,
                    modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, if (profile.verified) MetroYellow else OnBoardMuted),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val shown = ProPlans.applyCredit(plan.price(renewal = pro), profile.inviteCreditDays).first
                        Text(stringResource(R.string.pro_plan, persianDigits(plan.months), toman(shown)), color = OnBoard)
                        if (pro || profile.inviteCreditDays > 0) Text(
                            stringResource(R.string.pro_plan_was, toman(plan.priceToman)), color = OnBoardMuted,
                            style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                        )
                    }
                }
            }
            message?.let { Text(it, color = OnBoardMuted, style = MaterialTheme.typography.bodySmall) }
            if (admin) {
                OutlinedButton(onClick = vm::adminTogglePro, border = BorderStroke(1.dp, OnBoardMuted)) {
                    Text(stringResource(if (pro) R.string.pro_admin_off else R.string.pro_admin_on), color = OnBoardMuted)
                }
            }
        }
    }
}
