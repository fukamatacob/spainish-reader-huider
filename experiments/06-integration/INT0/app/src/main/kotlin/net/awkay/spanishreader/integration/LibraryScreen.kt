package net.awkay.spanishreader.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.LibraryItem

@Composable
fun LibraryScreen(
    viewModel: AppViewModel,
    onOpen: (String) -> Unit,
    onPaste: () -> Unit,
    onFile: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Reader Huider",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
            )
            IconButton(onClick = onSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = ReaderColors.ink)
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            val latest = viewModel.library.firstOrNull()
            if (latest != null) {
                ContinueCard(latest, onClick = { onOpen(latest.document.id) })
                Spacer(Modifier.height(24.dp))
            }
            Text("Add something to read", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BentoAction(
                    title = "Paste text",
                    subtitle = "From the clipboard",
                    icon = Icons.Default.ContentPaste,
                    modifier = Modifier.weight(1f),
                    onClick = onPaste,
                )
                BentoAction(
                    title = "Load TXT",
                    subtitle = "UTF-8 / UTF-16",
                    icon = Icons.Default.FolderOpen,
                    modifier = Modifier.weight(1f),
                    onClick = onFile,
                )
            }
            Spacer(Modifier.height(28.dp))
            val reading = viewModel.library.filter {
                val progress = it.progress
                progress != null && progress.progressPermille in 1..999
            }
            val wantToRead = viewModel.library.filter {
                val progress = it.progress
                progress == null || progress.progressPermille == 0
            }
            if (reading.isNotEmpty()) {
                Text("Reading now", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                reading.take(3).forEach { item -> LibraryRow(item, onClick = { onOpen(item.document.id) }) }
                Spacer(Modifier.height(20.dp))
            }
            if (wantToRead.isNotEmpty()) {
                Text("Want to read", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                wantToRead.forEach { item -> LibraryRow(item, onClick = { onOpen(item.document.id) }) }
            }
            if (viewModel.library.isEmpty()) {
                Text(
                    "Your library is empty. Paste a Spanish text or choose a TXT file; " +
                        "everything stays on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ReaderColors.inkMuted,
                )
            }
            Spacer(Modifier.height(40.dp))
        }
        HorizontalDivider(color = ReaderColors.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp),
        ) {
            NavigationItem(
                label = "Library",
                icon = Icons.Default.FolderOpen,
                active = true,
                modifier = Modifier.weight(1f),
                onClick = {},
            )
            NavigationItem(
                label = "History",
                icon = Icons.Default.History,
                active = false,
                modifier = Modifier.weight(1f),
                onClick = onHistory,
            )
        }
    }
}

@Composable
private fun ContinueCard(item: LibraryItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ReaderColors.clay)
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Text("Continue reading", style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(4.dp))
        Text(item.document.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { (item.progress?.progressPermille ?: 0) / 1000f },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = ReaderColors.burntOrange,
            trackColor = ReaderColors.progressTrack,
        )
    }
}

@Composable
private fun BentoAction(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ReaderColors.clay)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Icon(icon, contentDescription = title, tint = ReaderColors.burntOrange)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun LibraryRow(item: LibraryItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.document.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text("${item.document.wordCount} words", style = MaterialTheme.typography.labelMedium)
        }
        val progress = item.progress?.progressPermille
        if (progress != null) {
            Text("$progress‰", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(8.dp))
        }
    }
    HorizontalDivider(color = ReaderColors.outline)
}

@Composable
private fun NavigationItem(
    label: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (active) ReaderColors.burntOrange else ReaderColors.inkMuted,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) ReaderColors.burntOrange else ReaderColors.inkMuted,
        )
    }
}
