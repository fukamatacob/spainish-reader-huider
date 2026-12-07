package net.awkay.spanishreader.integration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(
    keyConfigured: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    testing: Boolean,
    connectionStatus: String?,
    onTest: () -> Unit,
) {
    // Plain Compose state only: rememberSaveable would register the plaintext key in
    // Android saved-state restoration. Clear the draft on submit and on exit.
    var key by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        onDispose { key = "" }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row {
            IconButton(onClick = { key = ""; onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("DeepSeek settings", style = MaterialTheme.typography.headlineSmall)
        }
        Text(
            if (keyConfigured) "A DeepSeek key is stored in Android Keystore. Test it to check the connection."
            else "No DeepSeek key is configured. Local reading and dictionary lookup still work.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "The key is never written to the User DB, preferences, logs or Git. " +
                "It is read only when you explicitly press an AI action.",
            style = MaterialTheme.typography.labelMedium,
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("New DeepSeek API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().testTag("deepseek-key-field"),
        )
        Button(
            onClick = {
                val submitted = key
                key = ""
                onSave(submitted)
            },
            enabled = !busy && key.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save key") }
        OutlinedButton(
            onClick = onDelete,
            enabled = !busy && keyConfigured,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Delete stored key") }
        Text("Test connection sends one diagnostic request and may incur a charge.")
        OutlinedButton(
            onClick = onTest,
            enabled = keyConfigured && !busy && !testing,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Test connection") }
        connectionStatus?.let { Text(it) }
        Text(
            "Saving does not make a test request. Clarify and sentence translation are explicit actions " +
                "in the Reader card; no automatic paid request happens on open, tap or scroll.",
            style = MaterialTheme.typography.labelMedium,
        )
        PronunciationSettings()
    }
}
