@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.kyc.KycDoc
import ir.metromax.profile.Profile
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard

/**
 * Access levels 2 and 3: the national card (street vendors) and the business licence (shops). The images stay
 * on this phone, in the app's private folder, until a server exists; an admin checks the person in person.
 */
@Composable
internal fun KycCard(vm: ProfileViewModel, profile: Profile) {
    var message by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.kyc_failed)
    SectionCard(stringResource(R.string.kyc_title)) {
        if (!profile.verified) Banner(stringResource(R.string.kyc_needs_level1))
        DocRow(
            R.string.kyc_id_card,
            R.string.kyc_id_card_for,
            submitted = profile.idCardSubmitted,
            enabled = profile.verified,
            onPicked = { uri ->
                vm.submitDoc(KycDoc.ID_CARD, uri) { ok ->
                    message = if (ok) null else failed
                }
            },
            onRemove = { vm.removeDoc(KycDoc.ID_CARD) },
        )
        DocRow(
            R.string.kyc_license,
            R.string.kyc_license_for,
            submitted = profile.licenseSubmitted,
            enabled = profile.verified && profile.idCardSubmitted,
            onPicked = { uri ->
                vm.submitDoc(KycDoc.LICENSE, uri) { ok ->
                    message = if (ok) null else failed
                }
            },
            onRemove = { vm.removeDoc(KycDoc.LICENSE) },
        )
        message?.let { Banner(it, MaterialTheme.colorScheme.errorContainer) }
    }
}

@Composable
private fun DocRow(
    title: Int, forWhom: Int, submitted: Boolean, enabled: Boolean,
    onPicked: (Uri) -> Unit, onRemove: () -> Unit,
) {
    // The system photo picker: no storage permission is asked, and only the chosen picture is handed over.
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let(onPicked)
        }
    Column(Modifier
        .fillMaxWidth()
        .padding(top = 10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(forWhom),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (submitted) {
                Text(
                    stringResource(R.string.kyc_submitted),
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = {
                    picker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                }, enabled = enabled) {
                    Text(stringResource(R.string.kyc_replace))
                }
                OutlinedButton(onClick = onRemove) { Text(stringResource(R.string.kyc_remove)) }
            } else {
                Button(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = enabled
                ) {
                    Text(stringResource(R.string.kyc_choose))
                }
            }
        }
    }
}
