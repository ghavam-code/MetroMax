package ir.metroyab.ui.feedback

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.schedule.TehranClock
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.format.persianDigits

private val KINDS = listOf("suggestion" to R.string.fb_suggestion, "complaint" to R.string.fb_complaint,
    "bug" to R.string.fb_bug, "other" to R.string.fb_other)

/**
 * Suggestions and complaints: saved here as the user's history and handed to the share
 * sheet (Telegram, e-mail...) until the server receives them directly.
 */
@Composable
fun FeedbackScreen(vm: MainViewModel) {
    val history by remember { vm.feedbackHistory }.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf("suggestion") }
    var text by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    val kindLabels = KINDS.associate { (k, r) -> k to stringResource(r) }
    val subject = stringResource(R.string.fb_subject, vm.appVersion)

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(stringResource(R.string.fb_title)) {
            Text(stringResource(R.string.fb_desc), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                KINDS.forEach { (k, r) -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(stringResource(r)) }) }
            }
            OutlinedTextField(text, { text = it.take(2000) }, label = { Text(stringResource(R.string.fb_text)) },
                minLines = 4, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(contact, { contact = it.take(100) }, label = { Text(stringResource(R.string.fb_contact)) },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Button(
                onClick = {
                    val body = "[${kindLabels[kind]}]\n${text.trim()}" + if (contact.isNotBlank()) "\n\n${contact.trim()}" else ""
                    vm.saveFeedback(kind, text, contact) { id ->
                        context.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body),
                            null,
                        ))
                        vm.feedbackSent(id)
                    }
                    text = ""
                    done = true
                },
                enabled = text.trim().length >= 5,
                modifier = Modifier.padding(top = 10.dp),
            ) { Text(stringResource(R.string.fb_send)) }
            Text(stringResource(R.string.fb_note), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        if (done) Banner(stringResource(R.string.fb_thanks))
        if (history.isNotEmpty()) {
            SectionCard(stringResource(R.string.fb_history)) {
                history.forEach { f ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(
                            (kindLabels[f.kind] ?: f.kind) + " • " + persianDigits(TehranClock.hhmm(TehranClock.secondOfDay(f.createdAt))),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        )
                        Text(f.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                    }
                }
            }
        }
    }
}
