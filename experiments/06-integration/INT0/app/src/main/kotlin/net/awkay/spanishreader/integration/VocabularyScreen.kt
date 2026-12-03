package net.awkay.spanishreader.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry

/**
 * Read-only Vocabulary list. It never writes to the User DB: opening the screen,
 * filtering, searching and sorting only read the saved collection.
 */
@Composable
fun VocabularyScreen(
    state: VocabularyListState?,
    reading: Boolean,
    error: String?,
    filter: VocabularyFilter,
    search: String,
    sort: VocabularySort,
    listState: LazyListState,
    onFilter: (VocabularyFilter) -> Unit,
    onSearch: (String) -> Unit,
    onSort: (VocabularySort) -> Unit,
    onOpen: (String) -> Unit,
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .statusBarsPadding()
            .testTag("vocabulary-screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Vocabulary",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
            )
            IconButton(onClick = onHistory, modifier = Modifier.testTag("vocabulary-history")) {
                Icon(Icons.Default.History, contentDescription = "Lookup history", tint = ReaderColors.ink)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = ReaderColors.ink)
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = onSearch,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("vocabulary-search"),
            singleLine = true,
            placeholder = { Text("Search lemma, meaning or form") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (search.isNotEmpty()) {
                    IconButton(onClick = { onSearch("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                label = "All",
                count = state?.totalCount,
                active = filter == VocabularyFilter.ALL,
                modifier = Modifier.testTag("vocabulary-filter-all"),
                onClick = { onFilter(VocabularyFilter.ALL) },
            )
            FilterChip(
                label = "Pinned",
                count = state?.pinnedCount,
                active = filter == VocabularyFilter.PINNED,
                modifier = Modifier.testTag("vocabulary-filter-pinned"),
                onClick = { onFilter(VocabularyFilter.PINNED) },
            )
            FilterChip(
                label = "Known",
                count = state?.knownCount,
                active = filter == VocabularyFilter.KNOWN,
                modifier = Modifier.testTag("vocabulary-filter-known"),
                onClick = { onFilter(VocabularyFilter.KNOWN) },
            )
        }
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SortButton("Recent", sort == VocabularySort.RECENT, "vocabulary-sort-recent") {
                onSort(VocabularySort.RECENT)
            }
            SortButton("Most looked up", sort == VocabularySort.ENCOUNTERS, "vocabulary-sort-encounters") {
                onSort(VocabularySort.ENCOUNTERS)
            }
            SortButton("A–Z", sort == VocabularySort.ALPHABETICAL, "vocabulary-sort-alphabetical") {
                onSort(VocabularySort.ALPHABETICAL)
            }
        }
        HorizontalDivider(color = ReaderColors.outline)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                reading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ReaderColors.burntOrange)
                }
                error != null -> Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("Vocabulary could not be read", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(error, style = MaterialTheme.typography.bodyMedium, color = ReaderColors.error)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "This is a read error, not an empty collection.",
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.inkMuted,
                    )
                }
                state == null || state.totalCount == 0 -> EmptyVocabulary(search.isNotBlank(), filter)
                state.rows.isEmpty() -> Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text("No saved words match this filter or search.", style = MaterialTheme.typography.bodyMedium)
                }
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag("vocabulary-list")) {
                    items(state.rows, key = { it.entry.lexicalUnitId }) { row ->
                        VocabularyListRow(row.entry) { onOpen(row.entry.lexicalUnitId) }
                        HorizontalDivider(color = ReaderColors.outline)
                    }
                }
            }
        }

        HorizontalDivider(color = ReaderColors.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(72.dp),
        ) {
            NavigationTab(
                label = "Library",
                icon = Icons.AutoMirrored.Outlined.List,
                active = false,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tab-library"),
                onClick = onLibrary,
            )
            NavigationTab(
                label = "Vocabulary",
                icon = Icons.Outlined.Search,
                active = true,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tab-vocabulary"),
                onClick = {},
            )
        }
    }
}

@Composable
private fun EmptyVocabulary(searched: Boolean, filter: VocabularyFilter) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text(
            "Your vocabulary is empty.",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Words you look up while reading are saved here automatically. " +
                "This screen does not generate demo entries.",
            style = MaterialTheme.typography.bodyMedium,
            color = ReaderColors.inkMuted,
        )
        if (searched || filter != VocabularyFilter.ALL) {
            Spacer(Modifier.height(10.dp))
            Text(
                "No saved words match the current search or filter.",
                style = MaterialTheme.typography.labelMedium,
                color = ReaderColors.inkMuted,
            )
        }
    }
}

@Composable
private fun VocabularyListRow(entry: VocabularyEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("vocabulary-row-${entry.lexicalUnitId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.lemma, style = MaterialTheme.typography.titleMedium)
                if (entry.status != SavedWordStatus.AUTO_TRACKED) {
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(entry.status)
                }
            }
            val gloss = entry.gloss
            if (!gloss.isNullOrBlank()) {
                Text(gloss, style = MaterialTheme.typography.bodyMedium, color = ReaderColors.ink)
            }
            val meta = buildList {
                entry.upos?.takeIf { it.isNotBlank() }?.let { add(it) }
                add(plural(entry.encounterCount, "lookup", "lookups"))
            }.joinToString(" · ")
            Text(meta, style = MaterialTheme.typography.labelMedium, color = ReaderColors.inkMuted)
        }
    }
}

@Composable
internal fun StatusBadge(status: SavedWordStatus) {
    val (label, color) = when (status) {
        SavedWordStatus.PINNED -> "Pinned" to ReaderColors.burntOrange
        SavedWordStatus.KNOWN -> "Known" to ReaderColors.inkMuted
        SavedWordStatus.AUTO_TRACKED -> "Saved" to ReaderColors.inkMuted
    }
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ReaderColors.orangeTint)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = color,
    )
}

@Composable
private fun FilterChip(
    label: String,
    count: Int?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ReaderColors.orangeTint else ReaderColors.clay)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (count == null) label else "$label $count",
            style = MaterialTheme.typography.labelMedium,
            color = if (active) ReaderColors.burntOrange else ReaderColors.inkMuted,
        )
    }
}

@Composable
private fun SortButton(label: String, active: Boolean, tag: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) ReaderColors.burntOrange else ReaderColors.inkMuted,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
internal fun NavigationTab(
    label: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            // fillMaxWidth + fillMaxHeight, NOT fillMaxSize: inside a Row whose
            // height is not tightly constrained, fillMaxSize expands to the parent's
            // maximum height and would push the whole screen content away.
            .fillMaxWidth()
            .fillMaxHeight()
            // Explicit selected state for TalkBack; the colour alone is not a
            // state a screen reader can announce.
            .semantics { selected = active }
            .clickable(
                onClick = onClick,
                role = Role.Tab,
            )
            .heightIn(min = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Soft tonal indicator behind the active icon. Drawn as a pill so the
        // selected tab is distinguishable without relying on colour alone.
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (active) ReaderColors.orangeTint else Color.Transparent)
                .padding(horizontal = 14.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) ReaderColors.burntOrange else ReaderColors.inkMuted,
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = LibraryType.label,
            color = if (active) ReaderColors.burntOrange else ReaderColors.inkMuted,
        )
    }
}

internal fun plural(count: Int, one: String, many: String): String =
    if (count == 1) "1 $one" else "$count $many"
