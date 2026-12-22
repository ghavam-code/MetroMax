package ir.metromax.ui.settings


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.BuildExpiry
import ir.metromax.R
import ir.metromax.data.settings.uiLabel
import ir.metromax.schedule.JalaliDate
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.profile.ProBadge
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits
import java.time.Instant
import java.time.ZoneId

/** Version number, and for the trial build when it ends - at the foot of the settings. */
@Composable
internal fun VersionCard(version: String) {
    val end = Instant.ofEpochMilli(BuildExpiry.EXPIRES_AT_MS).atZone(ZoneId.of("Asia/Tehran"))
        .toLocalDate()
    SectionCard(stringResource(R.string.settings_version_card_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MetroYellow),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.DirectionsSubway,
                    null,
                    tint = Color.Black,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(R.string.settings_version, persianDigits(version)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ProBadge(fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(
                R.string.settings_trial_until,
                persianDigits(JalaliDate.of(end).uiLabel())
            ),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            stringResource(R.string.settings_trial_pro), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        UpdateCard()
    }
}
