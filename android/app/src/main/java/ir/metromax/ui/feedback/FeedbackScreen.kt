package ir.metromax.ui.feedback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.shops.FeedbackPhotoQuota
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale

private val KINDS = listOf(
    "suggestion" to R.string.fb_suggestion, "complaint" to R.string.fb_complaint,
    "bug" to R.string.fb_bug, "other" to R.string.fb_other
)

/**
 * Suggestions and complaints: saved here as the user's history and handed to the share
 * sheet (Telegram, e-mail...) until the server receives them directly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeedbackScreen(vm: FeedbackViewModel) {
    val history by remember { vm.feedbackHistory }.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf("suggestion") }
    var text by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    // Photos waiting to be sent with this message: up to three a day, each at most 5 MB.
    val photos = remember { mutableStateListOf<File>() }
    var photoMessage by remember { mutableStateOf<String?>(null) }
    var photosLeft by remember { mutableIntStateOf(vm.photosLeftToday()) }
    val scope = rememberCoroutineScope()
    val tooBig = stringResource(R.string.fb_photo_too_big)
    val limit = stringResource(R.string.fb_photo_limit)
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(FeedbackPhotoQuota.MAX_PER_DAY)
    ) { uris ->
        scope.launch {
            val added = withContext(Dispatchers.IO) { uris.map { copyPhoto(context, it) } }
            var message: String? = null
            for (result in added) {
                when {
                    result.tooBig -> message = tooBig
                    result.file == null -> Unit
                    photos.size >= photosLeft -> {
                        result.file.delete(); message = limit
                    }

                    else -> photos += result.file
                }
            }
            photoMessage = message
        }
    }
    LaunchedEffect(Unit) {
        // Photos left over from a message never sent are not kept.
        withContext(Dispatchers.IO) { photoDir(context).listFiles()?.forEach { it.delete() } }
    }
    val kindLabels = KINDS.associate { (k, r) -> k to stringResource(r) }
    val subject = stringResource(R.string.fb_subject, vm.appVersion)

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(stringResource(R.string.fb_title)) {
            Text(stringResource(R.string.fb_desc), style = MaterialTheme.typography.bodyMedium)
            // Wraps to more rows instead of squeezing the last choices away.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                KINDS.forEach { (k, r) ->
                    FilterChip(
                        selected = kind == k,
                        onClick = { kind = k },
                        label = { Text(stringResource(r)) })
                }
            }
            OutlinedTextField(
                text,
                { text = it.take(800) },
                label = { Text(stringResource(R.string.fb_text)) },
                supportingText = { Text(persianDigits(text.length) + " / " + persianDigits(800)) },
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                contact,
                { contact = it.take(100) },
                label = { Text(stringResource(R.string.fb_contact)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
            // Photos: three a day, 5 MB each.
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = photos.size < photosLeft,
                modifier = Modifier.padding(top = 8.dp),
            ) { Text(stringResource(R.string.fb_add_photo)) }
            Text(
                stringResource(
                    R.string.fb_photos_left,
                    persianDigits(photosLeft - photos.size),
                    persianDigits(FeedbackPhotoQuota.MAX_PER_DAY)
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            photos.toList().forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "🖼 " + persianDigits(
                            String.format(
                                Locale.US,
                                "%.1f",
                                f.length() / 1_048_576.0
                            )
                        ) + " MB",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { f.delete(); photos.remove(f) }) { Text("✕") }
                }
            }
            photoMessage?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Button(
                onClick = {
                    val body =
                        "[${kindLabels[kind]}]\n${text.trim()}" + if (contact.isNotBlank()) "\n\n${contact.trim()}" else ""
                    val attached = photos.toList()
                    vm.saveFeedback(kind, text, contact) { id, device ->
                        context.startActivity(
                            Intent.createChooser(
                                shareIntent(
                                    context,
                                    subject,
                                    body + "\n\n---\n" + device,
                                    attached
                                ), null
                            )
                        )
                        vm.feedbackSent(id)
                        if (attached.isNotEmpty()) {
                            vm.photosSent(attached.size)
                            photosLeft = vm.photosLeftToday()
                        }
                    }
                    photos.clear()
                    photoMessage = null
                    text = ""
                    done = true
                },
                enabled = text.trim().length >= 5,
                modifier = Modifier.padding(top = 10.dp),
            ) { Text(stringResource(R.string.fb_send)) }
            Text(
                stringResource(R.string.fb_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (done) Banner(stringResource(R.string.fb_thanks))
        if (history.isNotEmpty()) {
            SectionCard(stringResource(R.string.fb_history)) {
                history.forEach { f ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(
                            (kindLabels[f.kind] ?: f.kind) + " • " + persianDigits(
                                TehranClock.hhmm(
                                    TehranClock.secondOfDay(f.createdAt)
                                )
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(f.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                    }
                }
            }
        }
    }
}

private fun photoDir(context: Context): File =
    File(context.getExternalFilesDir(null), "feedback").apply { mkdirs() }

private class PhotoResult(val file: File?, val tooBig: Boolean)

/** Copies a picked photo into the app's own folder (so it can be shared), unless it is over 5 MB. */
private fun copyPhoto(context: Context, uri: Uri): PhotoResult {
    val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
        ?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    if (size != null && size > FeedbackPhotoQuota.MAX_PHOTO_BYTES) return PhotoResult(
        null,
        tooBig = true
    )
    val file =
        File(photoDir(context), "photo-${System.currentTimeMillis()}-${(0..9999).random()}.jpg")
    return try {
        context.contentResolver.openInputStream(uri)
            ?.use { input -> file.outputStream().use { input.copyTo(it) } }
        if (file.length() > FeedbackPhotoQuota.MAX_PHOTO_BYTES) {
            file.delete(); PhotoResult(null, tooBig = true)
        } else PhotoResult(file, false)
    } catch (e: IOException) {
        file.delete()
        PhotoResult(null, false)
    }
}

/** The message as text, or as text with the photos when there are any. */
private fun shareIntent(
    context: Context,
    subject: String,
    body: String,
    photos: List<File>
): Intent {
    if (photos.isEmpty()) {
        return Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
    }
    val uris = ArrayList(photos.map {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            it
        )
    })
    return Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*")
        .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
