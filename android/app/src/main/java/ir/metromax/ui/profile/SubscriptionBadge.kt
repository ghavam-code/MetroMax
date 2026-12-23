package ir.metromax.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.profile.ProDays
import ir.metromax.profile.Profile
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.util.format.persianDigits

/** Show one remaining-time label for a real subscription, never for the free access period. */
@Composable
internal fun SubscriptionBadge(profile: Profile) {
    val now = System.currentTimeMillis()
    val days = ProDays.left(profile.proEnd(), now)
    if (!profile.isPro(now) || days <= 0) return
    Text(
        pluralStringResource(R.plurals.profile_pro_days, days, persianDigits(days)),
        modifier = Modifier.padding(top = 4.dp)
            .background(BoardAccent.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium,
        color = BoardAccent
    )
}
