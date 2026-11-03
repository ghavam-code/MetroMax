package ir.metroyab.ui.profile

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import ir.metroyab.R
import ir.metroyab.schedule.JalaliDate
import androidx.compose.ui.text.style.TextDecoration
import ir.metroyab.profile.AccountResult
import ir.metroyab.profile.AvatarGroup
import ir.metroyab.profile.Avatars
import ir.metroyab.profile.Invites
import ir.metroyab.profile.Points
import ir.metroyab.profile.ProPlans
import ir.metroyab.profile.Profile
import ir.metroyab.profile.Ranks
import ir.metroyab.profile.Validators
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.shops.toman
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardTrack
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import java.time.Instant
import java.time.ZoneId

/** Profile: who I am, identity checks, the Pro subscription, my avatar and my rank. */
@Composable
fun ProfileScreen(vm: ProfileViewModel, onCompetition: () -> Unit, onOpenShop: (Long) -> Unit = {}) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val admin by vm.isAdmin.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshStats() }
    val progress = Ranks.progress(Points.of(stats))
    val pro = profile.isPro()

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Header: avatar, name, Pro, rank.
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarView(Avatars.get(profile.avatar), 88.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(profile.displayName.ifEmpty { stringResource(R.string.profile_guest) },
                            style = MaterialTheme.typography.titleLarge, color = OnBoard)
                        if (pro) { Spacer(Modifier.width(8.dp)); ProBadge() }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RankEmblem(progress.rank, 34.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(progress.rank.title, style = MaterialTheme.typography.titleSmall, color = BoardAccent)
                    }
                    Text(stringResource(R.string.rank_level_points, persianDigits(progress.rank.level), persianDigits(progress.points)),
                        style = MaterialTheme.typography.bodySmall, color = OnBoardMuted)
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { progress.fraction }, color = BoardAccent, trackColor = BoardTrack,
                gapSize = 0.dp, drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
            Spacer(Modifier.height(10.dp))
            Button(onClick = onCompetition, colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk)) {
                Icon(Icons.Default.EmojiEvents, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.profile_competition))
            }
        }

        PersonalCard(profile, onSave = { f, l, n, m -> vm.updateProfile { it.copy(firstName = f, lastName = l, nationalId = n, mobile = m) } })
        IdentityCard(vm, profile)
        MyBusinessCard(viewModel(), onOpenShop)
        InviteCard(vm)
        ProCard(vm, profile, admin)
        AvatarCard(profile.avatar, pro) { n -> vm.updateProfile { it.copy(avatar = n) } }
    }
}

@Composable
private fun PersonalCard(profile: Profile, onSave: (String, String, String, String) -> Unit) {
    var first by rememberSaveable(profile.firstName) { mutableStateOf(profile.firstName) }
    var last by rememberSaveable(profile.lastName) { mutableStateOf(profile.lastName) }
    var nid by rememberSaveable(profile.nationalId) { mutableStateOf(profile.nationalId) }
    var mobile by rememberSaveable(profile.mobile) { mutableStateOf(profile.mobile) }
    val nidOk = nid.isEmpty() || Validators.nationalId(nid)
    val mobileOk = mobile.isEmpty() || Validators.mobile(mobile)
    val changed = first != profile.firstName || last != profile.lastName || nid != profile.nationalId || mobile != profile.mobile

    SectionCard(stringResource(R.string.profile_personal)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.profile_first)) }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(last, { last = it }, label = { Text(stringResource(R.string.profile_last)) }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(nid, { nid = it.take(10) }, label = { Text(stringResource(R.string.profile_national_id)) }, singleLine = true,
            isError = !nidOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            supportingText = { if (!nidOk) Text(stringResource(R.string.profile_national_id_bad)) })
        OutlinedTextField(mobile, { mobile = it.take(14) }, label = { Text(stringResource(R.string.profile_mobile)) }, singleLine = true,
            isError = !mobileOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
            supportingText = { if (!mobileOk) Text(stringResource(R.string.profile_mobile_bad)) })
        Text(stringResource(R.string.profile_privacy), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            onClick = { onSave(first.trim(), last.trim(), Validators.latin(nid).trim(), Validators.normalizeMobile(mobile) ?: mobile.trim()) },
            enabled = changed && nidOk && mobileOk, modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.shops_save)) }
    }
}

@Composable
private fun IdentityCard(vm: ProfileViewModel, profile: Profile) {
    var code by rememberSaveable { mutableStateOf("") }
    var codeSent by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val needsServer = stringResource(R.string.account_needs_server)
    val ready = Validators.mobile(profile.mobile)
    fun show(r: AccountResult, onOk: () -> Unit = {}) {
        message = when (r) {
            AccountResult.Ok -> null.also { onOk() }
            AccountResult.NeedsServer -> needsServer
            is AccountResult.Failed -> r.reason
        }
    }
    SectionCard(stringResource(R.string.profile_identity)) {
        StepRow(stringResource(R.string.profile_step_mobile, persianDigits(profile.mobile.ifEmpty { "—" })), profile.mobileVerified)
        StepRow(stringResource(R.string.profile_step_shahkar), profile.identityVerified)
        if (!vm.accountOnline) Text(stringResource(R.string.account_offline), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
        if (!profile.mobileVerified) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.account({ requestCode(profile.mobile) }) { show(it) { codeSent = true } } }, enabled = ready) {
                    Text(stringResource(R.string.profile_send_code))
                }
                if (codeSent) {
                    OutlinedTextField(code, { code = it.take(6) }, label = { Text(stringResource(R.string.profile_code)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
            }
            if (codeSent) Button(onClick = {
                vm.account({ verifyCode(profile.mobile, Validators.latin(code)) }) { show(it) { vm.updateProfile { p -> p.copy(mobileVerified = true) } } }
            }, enabled = code.length >= 4) { Text(stringResource(R.string.profile_verify)) }
        } else if (!profile.identityVerified) {
            Button(onClick = {
                vm.account({ verifyIdentity(profile.nationalId, profile.mobile) }) { show(it) { vm.updateProfile { p -> p.copy(identityVerified = true) } } }
            }, enabled = Validators.nationalId(profile.nationalId)) { Text(stringResource(R.string.profile_verify_identity)) }
        }
        message?.let { Banner(it) }
    }
}

@Composable
private fun StepRow(text: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Icon(if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
            tint = if (done) Color(0xFF43A047) else MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ProCard(vm: ProfileViewModel, profile: Profile, admin: Boolean) {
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
                val until = Instant.ofEpochMilli(profile.proUntil).atZone(ZoneId.of("Asia/Tehran")).toLocalDate()
                val days = ((profile.proUntil - System.currentTimeMillis()) / (24 * 3600 * 1000L)).toInt().coerceAtLeast(0)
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
                        Text(stringResource(R.string.pro_plan, persianDigits(plan.months), toman(plan.price(renewal = pro))), color = OnBoard)
                        if (pro) Text(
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

/** Invite friends: a personal code and link; on sign-up both get 30 days of Pro. */
@Composable
private fun InviteCard(vm: ProfileViewModel) {
    val code by vm.inviteCode.collectAsStateWithLifecycle()
    val pending by vm.pendingInvite.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var friend by rememberSaveable(pending) { mutableStateOf(pending ?: profile.referredBy) }
    var message by remember { mutableStateOf<String?>(null) }
    val needsServer = stringResource(R.string.invite_pending_server)
    val invalid = stringResource(R.string.invite_invalid)
    val shareText = code?.let { stringResource(R.string.invite_share_text, it, Invites.link(it)) }
    SectionCard(stringResource(R.string.invite_title)) {
        Text(stringResource(R.string.invite_desc, persianDigits(Invites.REWARD_DAYS)), style = MaterialTheme.typography.bodyMedium)
        // Codes only for verified people: one real person, one code (no invite farms).
        if (!profile.verified) {
            Spacer(Modifier.height(8.dp))
            Banner(stringResource(R.string.invite_needs_verify))
            return@SectionCard
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(BoardBg).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.invite_your_code), color = OnBoardMuted, style = MaterialTheme.typography.labelMedium)
                Text(code ?: "…", color = BoardAccent, style = MaterialTheme.typography.headlineSmall)
            }
            Button(
                onClick = {
                    shareText?.let {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it), null))
                    }
                },
                enabled = shareText != null,
                colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk),
            ) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.invite_share)) }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(friend, { friend = it.uppercase().take(6) }, label = { Text(stringResource(R.string.invite_friend_code)) },
                singleLine = true, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = {
                vm.redeemInvite(friend) { r ->
                    message = when (r) {
                        AccountResult.Ok -> null
                        AccountResult.NeedsServer -> needsServer
                        is AccountResult.Failed -> invalid
                    }
                }
            }, enabled = Invites.isCode(friend)) { Text(stringResource(R.string.invite_redeem)) }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** 100 avatars in families; locked ones dimmed with a lock until Pro. */
@Composable
private fun AvatarCard(selected: Int, pro: Boolean, onPick: (Int) -> Unit) {
    var hint by remember { mutableStateOf(false) }
    SectionCard(stringResource(R.string.profile_avatars, persianDigits(Avatars.COUNT))) {
        Text(stringResource(R.string.profile_avatars_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Avatars.all.groupBy { it.group }.forEach { (group, list) ->
            Spacer(Modifier.height(12.dp))
            Text(stringResource(groupLabel(group)), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            list.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a ->
                        val allowed = Avatars.allowed(a.id, pro)
                        Column(Modifier.weight(1f).clickable { if (allowed) onPick(a.id) else hint = true },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(contentAlignment = Alignment.Center) {
                                AvatarView(a, 72.dp, dim = !allowed,
                                    modifier = if (a.id == selected) Modifier.border(3.dp, MetroYellow, RoundedCornerShape(22.dp)) else Modifier)
                                if (!allowed) Icon(Icons.Default.Lock, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Text(a.title, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                color = if (a.id == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (hint) Banner(stringResource(R.string.profile_avatar_pro_only))
    }
}

private fun groupLabel(g: AvatarGroup) = when (g) {
    AvatarGroup.FREE -> R.string.avg_free
    AvatarGroup.IRAN -> R.string.avg_iran
    AvatarGroup.WORLD -> R.string.avg_world
    AvatarGroup.SPORT -> R.string.avg_sport
    AvatarGroup.WORK -> R.string.avg_work
    AvatarGroup.CREATURE -> R.string.avg_creature
}
