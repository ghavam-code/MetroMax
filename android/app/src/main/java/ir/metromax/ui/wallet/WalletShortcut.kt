package ir.metromax.ui.wallet

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard

/** The drawer stays composed while closed, so remove its unlocked amount when it closes. */
@Composable
internal fun WalletShortcut(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    active: Boolean = true,
) {
    Surface(onClick = onOpen, modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large, color = BoardBg) {
        if (compact) {
            Row(
                Modifier.background(BoardAccent.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painterResource(R.drawable.wl_money_bag), null, Modifier.size(30.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tab_wallet), color = OnBoard,
                        style = MaterialTheme.typography.titleSmall)
                    // Reserve the eye button's touch target throughout the drawer animation.
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                        if (active) WalletBalance(viewModel(), compact = true)
                        else Text(stringResource(R.string.wallet_balance_hidden),
                            color = OnBoard, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = BoardAccent)
            }
            return@Surface
        }
        Column(
            Modifier.background(Brush.linearGradient(listOf(BoardAccent.copy(alpha = 0.13f), BoardBg)))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.wl_money_bag), null,
                    Modifier.size(32.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.tab_wallet), Modifier.weight(1f),
                    color = OnBoard, style = MaterialTheme.typography.titleMedium)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = BoardAccent)
            }
            WalletBalance(viewModel())
        }
    }
}
