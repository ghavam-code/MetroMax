@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.shops

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.shops.ShopEntity
import ir.metromax.data.shops.ShopStatus
import ir.metromax.data.shops.ShopSummary
import ir.metromax.model.MetroNetwork
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

@Composable
internal fun ShopRow(
    s: ShopSummary,
    network: MetroNetwork,
    showStation: Boolean,
    onClick: () -> Unit
) {
    val open = ShopEntity(
        stationId = s.stationId,
        name = "",
        category = "",
        opensMin = s.opensMin,
        closesMin = s.closesMin,
        ownerDevice = ""
    )
        .isOpenAt(TehranClock.at(System.currentTimeMillis()).toLocalTime())
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) { Image(painterResource(R.drawable.shop_store), null, Modifier.size(42.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                SellerTitle(s.name, s.ownerName, s.ownerVerified, s.removed)
                Text(
                    listOfNotNull(
                        categoryLabel(s.category),
                        network.stationById[s.stationId]?.shown()?.takeIf { showStation },
                        s.location.takeIf { it.isNotBlank() },
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NotPayableTag(s.active, s.removed)
                    OpenBadge(open)
                    DiscountBadge(s.walletDiscount)
                    Text(
                        "${hm(s.opensMin)} – ${hm(s.closesMin)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    s.rating?.let {
                        Icon(
                            Icons.Default.Star,
                            null,
                            tint = BoardAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            persianDigits("%.1f".format(it)) + " (" + persianDigits(s.reviews) + ")",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            // Only the owner sees their shop before approval.
            when (s.status) {
                ShopStatus.PENDING -> StatusTag(
                    stringResource(R.string.shops_status_pending),
                    Color(0xFFF9A825)
                )

                ShopStatus.REJECTED -> StatusTag(
                    stringResource(R.string.shops_status_rejected),
                    Color(0xFFC62828)
                )
            }
        }
    }
}

@Composable
private fun StatusTag(text: String, color: Color) {
    Text(
        text, color = Color.White, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** "پرداخت با کیف پول ۵٪ تخفیف": shown only when the seller gives one. */
@Composable
internal fun DiscountBadge(percent: Int) {
    if (percent <= 0) return
    Text(
        stringResource(R.string.discount_badge, persianDigits(percent)),
        color = Color.Black,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFFF5B800))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
internal fun OpenBadge(open: Boolean) {
    val (text, color) = if (open) R.string.shops_open to Color(0xFF2E7D32) else R.string.shops_closed to Color(
        0xFFC62828
    )
    Text(
        stringResource(text), color = Color.White, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
internal fun categoryLabel(key: String): String = stringResource(
    when (key) {
        "food" -> R.string.shopcat_food; "cafe" -> R.string.shopcat_cafe; "bakery" -> R.string.shopcat_bakery
        "books" -> R.string.shopcat_books; "clothes" -> R.string.shopcat_clothes; "accessories" -> R.string.shopcat_accessories
        "mobile" -> R.string.shopcat_mobile; "pharmacy" -> R.string.shopcat_pharmacy; "flowers" -> R.string.shopcat_flowers
        else -> R.string.shopcat_other
    },
)
