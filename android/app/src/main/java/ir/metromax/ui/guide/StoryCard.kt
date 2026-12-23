package ir.metromax.ui.guide

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.guide.StationStory
import ir.metromax.data.settings.shownStory
import ir.metromax.data.settings.shownWhere
import ir.metromax.ui.components.SectionCard

/** The station's story: its history first, the surroundings after it is opened. */
@Composable
internal fun StoryCard(story: StationStory) {
    var open by rememberSaveable(story.s) { mutableStateOf(false) }
    SectionCard(stringResource(R.string.story_title)) {
        val history = story.shownStory()
        val surroundings = story.shownWhere()
        val first = history.ifEmpty { surroundings }
        if (history.isNotEmpty()) Heading(R.string.story_history)
        else Heading(R.string.story_where)
        // Closed, only the first lines show; the button says there is more.
        Text(
            first,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (open) Int.MAX_VALUE else CLOSED_LINES,
            overflow = TextOverflow.Ellipsis
        )
        if (open) {
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Heading(R.string.story_where)
                Text(surroundings, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
        }
        TextButton(onClick = {
            open = !open
        }) { Text(stringResource(if (open) R.string.story_less else R.string.story_more)) }
    }
}

@Composable
private fun Heading(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
    Spacer(Modifier.height(4.dp))
}

private const val CLOSED_LINES = 4
