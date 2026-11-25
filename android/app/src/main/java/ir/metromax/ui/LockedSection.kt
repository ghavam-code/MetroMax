package ir.metromax.ui

import androidx.compose.foundation.layout.PaddingValues
import ir.metromax.ui.components.CenteredPage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.profile.AccessLevel
import ir.metromax.ui.components.Banner

/** What a section shows to a role below its minimum: what it needs, and where to get it. */
@Composable
internal fun LockedSection(required: AccessLevel, current: AccessLevel, onOpenProfile: () -> Unit) {
    CenteredPage(
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.level_locked_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Banner(stringResource(required.unlock))
        Text(
            stringResource(R.string.level_yours, stringResource(current.label)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Button(onClick = onOpenProfile) { Text(stringResource(R.string.level_locked_open_profile)) }
    }
}
