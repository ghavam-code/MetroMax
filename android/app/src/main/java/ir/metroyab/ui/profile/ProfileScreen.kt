package ir.metroyab.ui.profile

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.profile.Avatars
import ir.metroyab.profile.Points
import ir.metroyab.profile.Profile
import ir.metroyab.profile.Ranks
import ir.metroyab.util.format.persianDigits
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardTrack
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted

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

        PersonalCard(profile, onSave = { f, l, n, m ->
            // A new mobile must be confirmed again, and a new code or mobile matched again (Shahkar).
            vm.updateProfile {
                it.copy(firstName = f, lastName = l, nationalId = n, mobile = m,
                    mobileVerified = it.mobileVerified && m == it.mobile,
                    identityVerified = it.identityVerified && m == it.mobile && n == it.nationalId)
            }
        })
        IdentityCard(vm, profile)
        KycCard(vm, profile)
        MyBusinessCard(viewModel(), onOpenShop)
        InviteCard(vm)
        ProCard(vm, profile, admin)
        AvatarCard(profile.avatar, pro) { n -> vm.updateProfile { it.copy(avatar = n) } }
    }
}
