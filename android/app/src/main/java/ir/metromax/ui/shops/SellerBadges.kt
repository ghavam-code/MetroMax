package ir.metromax.ui.shops

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.metromax.R

private val Verified = Color(0xFF2E7D32)
private val Removed = Color(0xFFC62828)

/** Green star with a check: the owner's identity is verified. */
@Composable
fun VerifiedStar(size: Dp = 20.dp) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            Icons.Default.Star,
            stringResource(R.string.seller_verified),
            tint = Verified,
            modifier = Modifier.size(size)
        )
        Icon(
            Icons.Default.Check,
            null,
            tint = Color.White,
            modifier = Modifier
                .size(size * 0.45f)
                .padding(top = size * 0.04f)
        )
    }
}

/** No-entry sign: closed for good; the information stays but nobody can pay it. */
@Composable
fun RemovedSign(size: Dp = 20.dp) {
    Icon(
        Icons.Default.Block,
        stringResource(R.string.seller_removed),
        tint = Removed,
        modifier = Modifier.size(size)
    )
}

/** The business name with its signs; under it, the owner's real name. */
@Composable
fun SellerTitle(
    name: String,
    ownerName: String,
    verified: Boolean,
    removed: Boolean,
    big: Boolean = false,
    color: Color = Color.Unspecified
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (verified) {
            Spacer(Modifier.width(6.dp)); VerifiedStar(if (big) 26.dp else 20.dp)
        }
        if (removed) {
            Spacer(Modifier.width(6.dp)); RemovedSign(if (big) 26.dp else 20.dp)
        }
    }
    if (ownerName.isNotBlank()) {
        Text(
            stringResource(R.string.seller_owner, ownerName),
            style = MaterialTheme.typography.labelMedium,
            color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color.copy(
                alpha = 0.75f
            )
        )
    }
}

/** Why the pay button is off: paused by the owner, or closed for good. */
@Composable
fun NotPayableTag(active: Boolean, removed: Boolean) {
    if (active && !removed) return
    Text(
        stringResource(if (removed) R.string.seller_removed_note else R.string.seller_paused),
        color = Color.White, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (removed) Removed else Color(0xFF757575))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
