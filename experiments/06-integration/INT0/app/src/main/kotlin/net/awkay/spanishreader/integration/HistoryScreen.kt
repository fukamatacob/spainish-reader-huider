package net.awkay.spanishreader.integration

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import net.awkay.spanishreader.integration.core.userdb.LookupEventRecord
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(items: List<LookupEventRecord>, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Lookup history", style = MaterialTheme.typography.headlineSmall)
        }
        Text(
            "Local meanings shown in the Reader appear here.",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        if (items.isEmpty()) {
            Text("No local lookups yet.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(items, key = { it.id }) { item ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.surfaceForm, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.fillMaxWidth(0.02f))
                            if ((item.originalDictionaryResolution ?: item.resolution) == LookupResolution.AMBIGUOUS) {
                                Text("ambiguous", style = MaterialTheme.typography.labelMedium, color = ReaderColors.burntOrange)
                            }
                        }
                        if (item.displays.isEmpty()) {
                            Text(item.gloss ?: "No confident single meaning", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            item.displays.forEach { display ->
                                val label = when (display.part) {
                                    HistoryDisplayPart.CONTEXTUAL -> "In context"
                                    HistoryDisplayPart.DICTIONARY -> "Dictionary"
                                }
                                val source = if (display.sourceSegments != item.headingSourceSegments) {
                                    " · ${display.sourceForm}"
                                } else ""
                                Text("$label$source · ${display.gloss}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        item.selectedCandidateGloss?.let {
                            Text("Your choice · $it", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            "${item.documentTitle} · ${format(item.occurredAt)}" +
                                (item.lemma?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    HorizontalDivider(color = ReaderColors.outline)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun format(epochMillis: Long): String =
    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(epochMillis))
