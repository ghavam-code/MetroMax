package ir.metromax.ui.profile

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.AccountResult
import ir.metromax.profile.InviteRewards
import ir.metromax.profile.Invites
import ir.metromax.profile.access
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits

/** Invite friends: a personal code and link; when one signs up and buys Pro the inviter gets a discount, points and a notification. */
@Composable
internal fun InviteCard(vm: ProfileViewModel) {
    val code by vm.inviteCode.collectAsStateWithLifecycle()
    val pending by vm.pendingInvite.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var friend by rememberSaveable(pending) { mutableStateOf(pending ?: profile.referredBy) }
    var message by remember { mutableStateOf<String?>(null) }
    val needsServer = stringResource(R.string.invite_pending_server)
    val needsVerify = stringResource(R.string.invite_needs_verify)
    val shareText = code?.let { stringResource(R.string.invite_share_text, it, Invites.link(it)) }
    SectionCard(stringResource(R.string.invite_title)) {
        Text(
            stringResource(
                R.string.invite_desc,
                persianDigits(InviteRewards.POINTS),
                persianDigits(InviteRewards.GIFT_DAYS)
            ), style = MaterialTheme.typography.bodyMedium
        )
        // Codes only for verified people: one real person, one code (no invite farms).
        if (!ir.metromax.profile.AccessPolicy.allows(
                profile.access(),
                ir.metromax.profile.Feature.INVITE_FRIENDS
            )
        ) {
            Spacer(Modifier.height(8.dp))
            Banner(stringResource(R.string.invite_needs_verify))
            return@SectionCard
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(BoardBg)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.invite_your_code),
                    color = OnBoardMuted,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    code ?: "…",
                    color = BoardAccent,
                    style = MaterialTheme.typography.headlineSmall
                )
            }
            Button(
                onClick = {
                    shareText?.let {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType(
                                    "text/plain"
                                ).putExtra(Intent.EXTRA_TEXT, it), null
                            )
                        )
                    }
                },
                enabled = shareText != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MetroYellow,
                    contentColor = BoardInk
                ),
            ) {
                Icon(
                    Icons.Default.Share,
                    null
                ); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.invite_share))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                friend,
                { friend = it.uppercase().take(6) },
                label = { Text(stringResource(R.string.invite_friend_code)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            val done = stringResource(R.string.invite_done)
            val unknown = stringResource(R.string.invite_unknown_code)
            val own = stringResource(R.string.invite_own_code)
            val samePhone = stringResource(R.string.invite_same_phone)
            val already = stringResource(R.string.invite_already_used)
            val phoneUsed = stringResource(R.string.invite_phone_used)
            val offline = stringResource(R.string.invite_offline)
            val server = stringResource(R.string.invite_server)
            OutlinedButton(onClick = {
                vm.redeemInvite(friend) { r ->
                    message = when (r) {
                        AccountResult.Ok -> done
                        AccountResult.NeedsServer -> needsServer
                        is AccountResult.Failed -> when (r.reason) {
                            "unknown_code", "invalid" -> unknown
                            "own_code" -> own
                            "same_phone" -> samePhone
                            "already_used" -> already
                            "phone_used" -> phoneUsed
                            "not_verified", "unverified" -> needsVerify
                            "network" -> offline
                            else -> server
                        }
                    }
                }
            }, enabled = Invites.isCode(friend)) { Text(stringResource(R.string.invite_redeem)) }
        }
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
