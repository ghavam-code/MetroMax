package ir.metromax.ui.profile

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.shownTitle
import ir.metromax.profile.AvatarGroup
import ir.metromax.profile.Avatars
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits

/** 100 avatars in families; locked ones dimmed with a lock until Pro. */
@Composable
internal fun AvatarCard(selected: Int, pro: Boolean, onPick: (Int) -> Unit) {
    var hint by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard(stringResource(R.string.profile_avatars, persianDigits(Avatars.COUNT))) {
        Text(
            stringResource(R.string.profile_avatars_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Closed at first: the profile opens at once and holds one picture, not a hundred.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarView(Avatars.get(selected), 56.dp)
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { open = !open }, modifier = Modifier.weight(1f)) {
                Text(stringResource(if (open) R.string.profile_avatars_hide else R.string.profile_avatars_show))
            }
        }
        if (open) Avatars.all.groupBy { it.group }.forEach { (group, list) ->
            Spacer(Modifier.height(12.dp))
            Text(stringResource(groupLabel(group)), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            list.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a ->
                        val allowed = Avatars.allowed(a.id, pro)
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable { if (allowed) onPick(a.id) else hint = true },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AvatarView(
                                    a, 72.dp, dim = !allowed,
                                    modifier = if (a.id == selected) Modifier.border(
                                        3.dp,
                                        MetroYellow,
                                        RoundedCornerShape(22.dp)
                                    ) else Modifier
                                )
                                if (!allowed) Icon(
                                    Icons.Default.Lock,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Text(
                                a.shownTitle(), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                color = if (a.id == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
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
