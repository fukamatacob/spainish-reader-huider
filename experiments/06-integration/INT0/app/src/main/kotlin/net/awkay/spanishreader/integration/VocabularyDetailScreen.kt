package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyContext
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
import net.awkay.spanishreader.integration.core.userdb.VocabularyDetail
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-only Vocabulary card in the Terra Bento composition.
 *
 * It shows the saved unit and its *distinct* stored contexts of that exact
 * `lexical_unit_id`: the same sentence reached through several events is one row, and
 * its representative is the newest event. Pin/known are available as status actions.
 * A verified context row opens its exact stored occurrence in the Reader; the typed
 * request carries the representative event and the sentence identity, never a text
 * search or a guessed anchor.
 *
 * The hierarchy follows SPEC §11.2: the unit first, then its saved gloss, then the
 * read-only metadata, then the forms actually met, then the stored contexts. Every
 * value comes from the existing read models; nothing about morphology, examples or
 * source offsets is inferred.
 */
@Composable
fun VocabularyDetailScreen(
    detail: VocabularyDetail?,
    reading: Boolean,
    error: String?,
    statusBusy: Boolean,
    onPinned: (Boolean) -> Unit,
    onKnown: (Boolean) -> Unit,
    onOpenContext: (VocabularyContextRequest) -> Unit,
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
                .padding(start = 4.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).testTag("vocabulary-detail-back"),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to vocabulary",
                    tint = ReaderColors.ink,
                )
            }
            Text("Saved word", style = LibraryType.sectionTitle)
        }
        when {
            reading -> Text(
                "Reading saved word…",
                modifier = Modifier.padding(20.dp),
                style = LibraryType.ui,
            )
            error != null -> Column(Modifier.padding(20.dp)) {
                Text("Vocabulary could not be read", style = LibraryType.sectionTitle)
                Spacer(Modifier.height(6.dp))
                Text(error, style = LibraryType.ui, color = ReaderColors.error)
            }
            detail == null -> Text(
                "This saved word is no longer available.",
                modifier = Modifier.padding(20.dp),
                style = LibraryType.ui,
            )
            else -> VocabularyDetailBody(
                detail = detail,
                statusBusy = statusBusy,
                onPinned = onPinned,
                onKnown = onKnown,
                onOpenContext = onOpenContext,
            )
        }
    }
}

@Composable
private fun VocabularyDetailBody(
    detail: VocabularyDetail,
    statusBusy: Boolean,
    onPinned: (Boolean) -> Unit,
    onKnown: (Boolean) -> Unit,
    onOpenContext: (VocabularyContextRequest) -> Unit,
) {
    val entry = detail.entry
    // The rendered rows are the representatives; their group carries the typed identity
    // that makes the Reader jump exact. A row without a verified key stays read-only.
    val groupsByEventId = detail.distinctContexts.associateBy { it.representative.eventId }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .testTag("vocabulary-detail-list"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
    ) {
        item {
            val target = SpeechTarget(SpeechOwner.VOCABULARY, entry.heading, entry.unit.toString())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.heading,
                    style = WordCardType.wordHeadline,
                    modifier = Modifier.weight(1f, fill = false).testTag("vocabulary-detail-lemma"),
                )
                SpeakButton(target, "Pronounce saved word")
            }
            PronunciationNotice(target)
            if (entry.unit is LearningUnitRef.Provisional) {
                Text("In context · This occurrence", style = LibraryType.meta)
            }
            val gloss = entry.gloss
            if (!gloss.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    gloss,
                    style = WordCardType.translation,
                    modifier = Modifier.testTag("vocabulary-detail-gloss"),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val pos = entry.upos?.takeIf { it.isNotBlank() }
                    ?: entry.pos?.takeIf { it.isNotBlank() }
                if (pos != null) {
                    TonalPill(pos, tag = "vocabulary-detail-pos")
                }
                StatusBadge(entry.status)
                VocabularyStatusAction(
                    active = entry.status == SavedWordStatus.PINNED,
                    enabled = !statusBusy,
                    icon = if (entry.status == SavedWordStatus.PINNED) Icons.Filled.Add else Icons.Outlined.Add,
                    label = if (entry.status == SavedWordStatus.PINNED) "Unpin" else "Pin",
                    tag = "vocabulary-detail-pin",
                    onClick = { onPinned(entry.status != SavedWordStatus.PINNED) },
                )
                VocabularyStatusAction(
                    active = entry.status == SavedWordStatus.KNOWN,
                    enabled = !statusBusy,
                    icon = Icons.Default.Check,
                    label = if (entry.status == SavedWordStatus.KNOWN) "Unmark as known" else "Mark as known",
                    tag = "vocabulary-detail-known",
                    onClick = { onKnown(entry.status != SavedWordStatus.KNOWN) },
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                plural(entry.encounterCount, "successful lookup", "successful lookups"),
                style = WordCardType.sectionLabel,
                color = ReaderColors.ink,
                modifier = Modifier.testTag("vocabulary-detail-lookups"),
            )
            Spacer(Modifier.height(20.dp))
        }
        if (entry.forms.isNotEmpty()) {
            item {
                SectionLabel("Forms you met")
                FormsRow(entry.forms)
                Spacer(Modifier.height(20.dp))
            }
        }
        item {
            SectionLabel("Saved contexts")
            val total = detail.totalContextCount
            // SPEC §11.2 asks the card to state the number of distinct saved contexts.
            // The number is shown in the section heading regardless of the display cap;
            // the extra line below only explains the window when the cap actually trims.
            Text(
                "$total distinct " + (if (total == 1) "context" else "contexts"),
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
                modifier = Modifier.testTag("vocabulary-context-total"),
            )
            Spacer(Modifier.height(6.dp))
            if (total > detail.contexts.size) {
                Text(
                    "Showing the latest ${detail.contexts.size} of $total distinct saved contexts.",
                    style = LibraryType.meta,
                    color = ReaderColors.inkMuted,
                    modifier = Modifier.testTag("vocabulary-context-limit"),
                )
                Spacer(Modifier.height(6.dp))
            }
            // Unverified history is reported separately: it is never merged into the
            // distinct total by guessing coordinates or comparing clipped text. The
            // number counts lookup events, so the wording says "lookups", not contexts.
            if (detail.unverifiedLookupEventCount > 0) {
                Text(
                    "${detail.unverifiedLookupEventCount} " +
                        (if (detail.unverifiedLookupEventCount == 1) "lookup" else "lookups") +
                        " could not be verified against the stored text and " +
                        (if (detail.unverifiedLookupEventCount == 1) "is" else "are") +
                        " not included in the distinct count above.",
                    style = LibraryType.meta,
                    color = ReaderColors.inkMuted,
                    modifier = Modifier.testTag("vocabulary-context-unverified"),
                )
                Spacer(Modifier.height(6.dp))
            }
            if (detail.contexts.isEmpty() && detail.unavailableSnapshots.isEmpty()) {
                Text(
                    "No stored sentence for this word yet.",
                    style = LibraryType.ui,
                    color = ReaderColors.inkMuted,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        items(detail.contexts, key = { it.eventId }) { context ->
            val identity = groupsByEventId[context.eventId]?.identity
            VocabularyContextRow(
                context = context,
                onClick = identity?.takeIf { context.sourceAvailable }?.let {
                    {
                        onOpenContext(
                            VocabularyContextRequest(
                                lexicalUnitId = entry.lexicalUnitId,
                                eventId = context.eventId,
                                identity = it,
                                unit = entry.unit,
                                snapshotKey = context.snapshotKey,
                            ),
                        )
                    }
                },
            )
            HorizontalDivider(color = ReaderColors.outline)
        }
        if (detail.contextualEvidence.isNotEmpty()) {
            item { SectionLabel("Displayed translations") }
            items(detail.contextualEvidence, key = { "display-${it.eventId}-${it.snapshotKey}" }) { evidence ->
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text("${evidence.sourceForm} · ${evidence.gloss}", style = LibraryType.ui)
                    Text(evidence.context, style = LibraryType.meta, color = ReaderColors.inkMuted)
                }
            }
        }
        if (detail.unavailableSnapshots.isNotEmpty()) {
            item { SectionLabel("Saved lookup excerpts without verified positions") }
            items(detail.unavailableSnapshots, key = { it.eventId }) { context ->
                VocabularyContextRow(context, onClick = null)
                HorizontalDivider(color = ReaderColors.outline)
            }
        }
    }
}

/**
 * 20 dp glyph in a 48 dp target, matching the Reader card actions: primary on
 * primaryContainer when active, inkMuted when not, visibly dimmed while a write
 * is in flight so the same action cannot be fired twice.
 */
@Composable
private fun VocabularyStatusAction(
    active: Boolean,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> ReaderColors.inkMuted.copy(alpha = 0.38f)
        active -> ReaderColors.burntOrange
        else -> ReaderColors.inkMuted
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .then(
                if (active && enabled) {
                    Modifier.clip(RoundedCornerShape(8.dp)).background(ReaderColors.orangeTint)
                } else {
                    Modifier
                },
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { if (!enabled) disabled() }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = WordCardType.sectionLabel)
    Spacer(Modifier.height(8.dp))
}

/**
 * Wrapping tonal elements for the encountered forms. A word can have many forms,
 * so they flow onto further lines instead of being joined into one string that
 * would run past the screen edge.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormsRow(forms: List<String>) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().testTag("vocabulary-forms"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        forms.forEach { form ->
            TonalPill(form)
        }
    }
}

@Composable
private fun TonalPill(text: String, tag: String? = null) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ReaderColors.clay)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        style = LibraryType.meta,
        color = ReaderColors.ink,
    )
}

/**
 * One stored context: the saved sentence, the form met in it, and the actual
 * source title with the stored timestamp. Nothing here is translated or
 * repositioned: the sentence is exactly what the User DB kept.
 */
@Composable
private fun VocabularyContextRow(context: VocabularyContext, onClick: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = "Open in Reader", onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 14.dp)
            .testTag("vocabulary-context-${context.eventId}"),
    ) {
        Text(context.sentence, style = LibraryType.ui, color = ReaderColors.ink)
        if (!context.sourceAvailable) {
            Text("Source unavailable", style = LibraryType.meta, color = ReaderColors.inkMuted)
        }
        Spacer(Modifier.height(8.dp))
        TonalPill(context.surfaceForm)
        Spacer(Modifier.height(6.dp))
        Text(
            "${context.documentTitle} · ${format(context.occurredAt)}",
            style = LibraryType.meta,
            color = ReaderColors.inkMuted,
        )
    }
}

private fun format(epochMillis: Long): String =
    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(epochMillis))
