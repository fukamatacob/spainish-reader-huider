package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry

/**
 * Read-only Vocabulary list in the Terra Bento composition.
 *
 * It never writes to the User DB: opening the screen, filtering, searching and
 * sorting only read the saved collection. The flat list, the tonal filter chips
 * and the single segmented sort control follow DESIGN_SYSTEM.md §"Vocabulary":
 * calm rows, tonal filters, orange reserved for active actions.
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
    onPractice: () -> Unit = {},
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
                .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Vocabulary",
                modifier = Modifier.weight(1f),
                style = LibraryType.screenTitle,
            )
            IconButton(
                onClick = onHistory,
                modifier = Modifier.size(48.dp).testTag("vocabulary-history"),
            ) {
                Icon(
                    Icons.Default.History,
                    contentDescription = "Lookup history",
                    tint = ReaderColors.ink,
                )
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = ReaderColors.ink,
                )
            }
        }
        TextButton(onClick = onPractice) { Text("Practice vocabulary") }


        if (state != null) {
            Text(
                plural(state.totalCount, "saved word", "saved words"),
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .testTag("vocabulary-total"),
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
            )
        }

        Spacer(Modifier.height(12.dp))

        VocabularySearchField(
            value = search,
            onValueChange = onSearch,
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VocabularyFilterChip(
                label = "All",
                count = state?.totalCount,
                active = filter == VocabularyFilter.ALL,
                modifier = Modifier.testTag("vocabulary-filter-all"),
                onClick = { onFilter(VocabularyFilter.ALL) },
            )
            VocabularyFilterChip(
                label = "Pinned",
                count = state?.pinnedCount,
                active = filter == VocabularyFilter.PINNED,
                modifier = Modifier.testTag("vocabulary-filter-pinned"),
                onClick = { onFilter(VocabularyFilter.PINNED) },
            )
            VocabularyFilterChip(
                label = "Known",
                count = state?.knownCount,
                active = filter == VocabularyFilter.KNOWN,
                modifier = Modifier.testTag("vocabulary-filter-known"),
                onClick = { onFilter(VocabularyFilter.KNOWN) },
            )
        }

        Spacer(Modifier.height(10.dp))

        VocabularySortControl(
            sort = sort,
            onSort = onSort,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(10.dp))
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
                    Text("Vocabulary could not be read", style = LibraryType.sectionTitle)
                    Spacer(Modifier.height(6.dp))
                    Text(error, style = LibraryType.ui, color = ReaderColors.error)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "This is a read error, not an empty collection.",
                        style = LibraryType.meta,
                        color = ReaderColors.inkMuted,
                    )
                }
                state == null || state.totalCount == 0 -> EmptyVocabulary(search.isNotBlank(), filter)
                state.rows.isEmpty() -> NoMatches(search.isNotBlank(), filter)
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("vocabulary-list"),
                ) {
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

/**
 * Compact tonal search field.
 *
 * The container is the approved Clay surface and the only ink colour available on
 * it that clears WCAG AA is `ink` (10.8:1). The placeholder therefore uses ink at
 * reduced opacity, which still measures above 5:1 on Clay, instead of the muted
 * ink that measured 4.07:1. The whole field region is 48 dp tall, so the text
 * entry target meets the design-system minimum.
 */
@Composable
private fun VocabularySearchField(value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ReaderColors.clay)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Search,
            contentDescription = null,
            tint = ReaderColors.ink,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Search words, meanings or forms" },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    "Search words, meanings or forms",
                    style = LibraryType.ui,
                    color = ReaderColors.ink.copy(alpha = 0.75f),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("vocabulary-search"),
                singleLine = true,
                textStyle = LibraryType.ui.copy(color = ReaderColors.ink),
                cursorBrush = SolidColor(ReaderColors.burntOrange),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(
                onClick = { onValueChange("") },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Clear search",
                    tint = ReaderColors.ink,
                )
            }
        }
    }
}

@Composable
private fun EmptyVocabulary(searched: Boolean, filter: VocabularyFilter) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text(
            "Your vocabulary is empty.",
            style = WordCardType.translation,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Words you look up while reading are saved here automatically. " +
                "This screen does not generate demo entries.",
            style = LibraryType.ui,
            color = ReaderColors.inkMuted,
        )
        if (searched || filter != VocabularyFilter.ALL) {
            Spacer(Modifier.height(10.dp))
            Text(
                "No saved words match the current search or filter.",
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
            )
        }
    }
}

@Composable
private fun NoMatches(searched: Boolean, filter: VocabularyFilter) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text(
            "No saved words match this filter or search.",
            style = WordCardType.translation,
            color = ReaderColors.ink,
        )
        if (searched) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Search covers the saved word, its meaning and the forms you met. " +
                    "Accents are significant.",
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
            )
        }
        if (filter != VocabularyFilter.ALL) {
            Spacer(Modifier.height(6.dp))
            Text(
                "This filter shows only ${filter.name.lowercase()} saved words.",
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
            )
        }
    }
}

/**
 * Flat list row: lemma first, saved gloss second, POS and lookup count third.
 * Long values wrap inside the row and never push against the filters above.
 */
@Composable
private fun VocabularyListRow(entry: VocabularyEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("vocabulary-row-${entry.lexicalUnitId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.heading,
                    style = WordCardType.rowLemma,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.unit is LearningUnitRef.Provisional) {
                    Text("In context", style = LibraryType.meta, color = ReaderColors.inkMuted)
                }
                if (entry.status != SavedWordStatus.AUTO_TRACKED) {
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(entry.status)
                }
            }
            val gloss = entry.gloss
            if (!gloss.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(gloss, style = LibraryType.ui, color = ReaderColors.ink)
            }
            Spacer(Modifier.height(2.dp))
            val meta = buildList {
                entry.upos?.takeIf { it.isNotBlank() }?.let { add(it) }
                add(plural(entry.encounterCount, "lookup", "lookups"))
            }.joinToString(" · ")
            Text(meta, style = LibraryType.meta, color = ReaderColors.inkMuted)
        }
    }
}

/**
 * Saved-status chip. The surface stays Orange tint; the label is `ink` because
 * burnt orange on the tint measured 4.07:1, below AA for this small text.
 */
@Composable
internal fun StatusBadge(status: SavedWordStatus) {
    val label = when (status) {
        SavedWordStatus.PINNED -> "Pinned"
        SavedWordStatus.KNOWN -> "Known"
        SavedWordStatus.AUTO_TRACKED -> "Saved"
    }
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ReaderColors.orangeTint)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        style = LibraryType.meta.copy(fontWeight = FontWeight.Medium),
        color = ReaderColors.ink,
    )
}

/**
 * Filter chip: Clay when inactive, Orange tint when active, always `ink` text.
 * Selection is also exposed as semantics, so it is not colour-only information,
 * and the whole 48 dp row is the touch target.
 */
@Composable
private fun VocabularyFilterChip(
    label: String,
    count: Int?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ReaderColors.orangeTint else ReaderColors.clay)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count == null) label else "$label $count",
            style = LibraryType.meta.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = ReaderColors.ink,
        )
    }
}

/**
 * One compact control for all three sort orders. It keeps the three existing
 * behaviours and their test tags, and reads as a single segmented control instead
 * of three independent buttons.
 */
@Composable
private fun VocabularySortControl(
    sort: VocabularySort,
    onSort: (VocabularySort) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(ReaderColors.clay)
            .semantics { contentDescription = "Sort order" }
            .testTag("vocabulary-sort-control"),
    ) {
        SortSegment(
            label = "Recent",
            active = sort == VocabularySort.RECENT,
            tag = "vocabulary-sort-recent",
            modifier = Modifier.weight(1f),
            onClick = { onSort(VocabularySort.RECENT) },
        )
        SortSegment(
            label = "Most looked up",
            active = sort == VocabularySort.ENCOUNTERS,
            tag = "vocabulary-sort-encounters",
            modifier = Modifier.weight(1f),
            onClick = { onSort(VocabularySort.ENCOUNTERS) },
        )
        SortSegment(
            label = "A–Z",
            active = sort == VocabularySort.ALPHABETICAL,
            tag = "vocabulary-sort-alphabetical",
            modifier = Modifier.weight(1f),
            onClick = { onSort(VocabularySort.ALPHABETICAL) },
        )
    }
}

@Composable
private fun SortSegment(
    label: String,
    active: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ReaderColors.orangeTint else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 6.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = LibraryType.meta.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = ReaderColors.ink,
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
