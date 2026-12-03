package net.awkay.spanishreader.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.VocabularyContext
import net.awkay.spanishreader.integration.core.userdb.VocabularyDetail
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-only Vocabulary card. It shows the saved unit and the stored contexts of
 * that exact `lexical_unit_id` and adds no actions: pin/known are displayed as
 * existing statuses only, and no Reader jump or text generation is offered here.
 */
@Composable
fun VocabularyDetailScreen(
    detail: VocabularyDetail?,
    reading: Boolean,
    error: String?,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .statusBarsPadding()
            .testTag("vocabulary-detail"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("vocabulary-detail-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to vocabulary")
            }
            Text("Word", style = MaterialTheme.typography.headlineSmall)
        }
        when {
            reading -> Text(
                "Reading saved word…",
                modifier = Modifier.padding(20.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            error != null -> Column(Modifier.padding(20.dp)) {
                Text("Vocabulary could not be read", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(error, style = MaterialTheme.typography.bodyMedium, color = ReaderColors.error)
            }
            detail == null -> Text(
                "This saved word is no longer available.",
                modifier = Modifier.padding(20.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> VocabularyDetailBody(detail)
        }
    }
}

@Composable
private fun VocabularyDetailBody(detail: VocabularyDetail) {
    val entry = detail.entry
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.lemma, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.width(10.dp))
                StatusBadge(entry.status)
            }
            val gloss = entry.gloss
            if (!gloss.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(gloss, style = MaterialTheme.typography.titleMedium, color = ReaderColors.ink)
            }
            val pos = entry.upos?.takeIf { it.isNotBlank() } ?: entry.pos?.takeIf { it.isNotBlank() }
            if (pos != null) {
                Spacer(Modifier.height(4.dp))
                Text(pos, style = MaterialTheme.typography.labelMedium, color = ReaderColors.inkMuted)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                plural(entry.encounterCount, "successful lookup", "successful lookups"),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
        }
        if (entry.forms.isNotEmpty()) {
            item {
                SectionTitle("Forms you met")
                Text(
                    entry.forms.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("vocabulary-forms"),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
        item {
            SectionTitle("Saved contexts")
            val total = detail.totalContextCount
            if (total > detail.contexts.size) {
                Text(
                    "Showing the latest ${detail.contexts.size} of $total saved contexts.",
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderColors.inkMuted,
                    modifier = Modifier.testTag("vocabulary-context-limit"),
                )
                Spacer(Modifier.height(6.dp))
            }
            if (detail.contexts.isEmpty()) {
                Text(
                    "No stored sentence for this word yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ReaderColors.inkMuted,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        items(detail.contexts, key = { it.eventId }) { context ->
            VocabularyContextCard(context)
            HorizontalDivider(color = ReaderColors.outline)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun VocabularyContextCard(context: VocabularyContext) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("vocabulary-context-${context.eventId}"),
    ) {
        Text(context.sentence, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(ReaderColors.clay)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(context.surfaceForm, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "${context.documentTitle} · ${format(context.occurredAt)}",
            style = MaterialTheme.typography.labelMedium,
            color = ReaderColors.inkMuted,
        )
    }
}

private fun format(epochMillis: Long): String =
    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(epochMillis))
