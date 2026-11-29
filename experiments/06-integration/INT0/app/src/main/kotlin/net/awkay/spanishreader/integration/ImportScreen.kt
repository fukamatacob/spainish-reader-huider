package net.awkay.spanishreader.integration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val SAMPLE_TEXT = """El niño comió una manzana en el mercado. El vino estaba frío.
Ayer fui al banco. La guagua llegó tarde.

La ventana estaba abierta y el café estaba caliente."""

@Composable
fun ImportScreen(
    busy: Boolean,
    onBack: () -> Unit,
    onSave: (String, String?) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("New text", style = MaterialTheme.typography.headlineSmall)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Paste Spanish text. The original accents and line breaks are kept; no network is used.",
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.inkMuted,
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Spanish text") },
                minLines = 14,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { text = SAMPLE_TEXT }) { Text("Use sample text") }
                TextButton(onClick = { text = "" }) { Text("Clear") }
            }
            Button(
                onClick = {
                    val inferred = title.ifBlank {
                        text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80)
                            ?.ifBlank { null }
                    }
                    onSave(text, inferred)
                },
                enabled = !busy && text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save and read")
            }
            Text(
                "The completed document is stored in the local User DB. Lookup history is written only " +
                    "after a local dictionary result is actually shown.",
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
