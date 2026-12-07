package net.awkay.spanishreader.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.awkay.spanishreader.poc05d.llm.GrammarCard
import net.awkay.spanishreader.poc05d.llm.GrammarKind
import net.awkay.spanishreader.poc05d.llm.GrammarPart
import net.awkay.spanishreader.poc05d.llm.GrammarRelation
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarResponse
import java.util.Locale

private val GrammarBlue = Color(0xFFE2E9ED)
private val GrammarGreen = Color(0xFFE4EBDD)
private val GrammarOchre = Color(0xFFF0E4CC)
private val GrammarLilac = Color(0xFFECE4EF)

@Composable
internal fun TeachingGrammarContent(analysis: TeachingGrammarResponse, showOriginal: Boolean = true) {
    Column(Modifier.fillMaxWidth().testTag("grammar-result"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AI grammar explanation", style = LibraryType.sectionTitle)
        if (showOriginal) Spanish(analysis.sentence)
        if (analysis.cards.isEmpty()) {
            Text("No reliable grammar breakdown available.", style = LibraryType.rowTitle)
        } else if (analysis.partial) {
            Text("Partial analysis · Some diagrams could not be validated.", style = LibraryType.meta)
        }
        analysis.cards.forEach { card ->
            Column(
                Modifier.fillMaxWidth().background(ReaderColors.clay, RoundedCornerShape(12.dp))
                    .padding(12.dp).testTag("grammar-${card.kind.name}"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(card.kind.title, style = LibraryType.rowTitle)
                when (card.kind) {
                    GrammarKind.WORD_FORMATION -> {
                        Text(requireNotNull(card.formation).name.label(), style = LibraryType.label)
                        RoleChips(card.parts, GrammarOchre)
                    }
                    GrammarKind.CLITIC_BREAKDOWN -> RoleChips(card.parts, GrammarLilac)
                    GrammarKind.AGREEMENT -> AgreementGroup(card)
                    GrammarKind.SYNTAX -> {
                        RoleChips(card.parts, GrammarBlue)
                        card.inferredSubject?.let { Text("Inferred subject · $it", style = LibraryType.meta) }
                    }
                    GrammarKind.TENSE_TIMELINE -> Timeline(card)
                    GrammarKind.EXPRESSION -> {
                        Column(Modifier.fillMaxWidth().background(GrammarOchre, RoundedCornerShape(8.dp)).padding(8.dp)) {
                            Spanish(card.parts.first().surface)
                            Text(requireNotNull(card.meaning), style = LibraryType.rowTitle)
                        }
                        val internalParts = card.parts.drop(1)
                        if (internalParts.isNotEmpty()) RoleChips(internalParts, GrammarOchre)
                    }
                }
                Text(card.explanation, style = LibraryType.ui)
                if (card.rule != null || card.example != null) {
                    var expanded by rememberSaveable(analysis.sentence, analysis.focus, card.kind) { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (expanded) "Hide rule and example" else "Rule and example")
                    }
                    if (expanded) {
                        card.rule?.let { Text(it, style = LibraryType.ui) }
                        card.example?.let { Spanish(it) }
                    }
                }
            }
        }
        if (analysis.cards.isNotEmpty() && !analysis.partial) {
            Text(analysis.explanation, style = LibraryType.ui)
        }
    }
}

@Composable
private fun RoleChips(parts: List<GrammarPart>, color: Color) {
    FlowRow(
        Modifier.fillMaxWidth().testTag("grammar-role-chips"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        parts.forEach { part ->
            Column(Modifier.background(color, RoundedCornerShape(6.dp)).padding(8.dp)) {
                Spanish(part.surface)
                Text(part.role.name.label(), style = LibraryType.label)
            }
        }
    }
}

@Composable
private fun AgreementGroup(card: GrammarCard) {
    Column(
        Modifier.fillMaxWidth().background(GrammarGreen, RoundedCornerShape(8.dp))
            .padding(8.dp).testTag("grammar-agreement-group"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            card.parts.forEach { Spanish(it.surface) }
        }
        HorizontalDivider(thickness = 2.dp, color = ReaderColors.inkMuted)
        Text("Shared · " + card.features.joinToString(" · ") { it.name.label() },
            style = LibraryType.ui.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun Timeline(card: GrammarCard) {
    val relation = card.relation
    if (card.parts.size != 2 || relation == GrammarRelation.UNKNOWN) {
        RoleChips(card.parts, GrammarLilac)
        if (card.parts.size == 2) Text("Order is uncertain", style = LibraryType.meta)
        return
    }

    Column(Modifier.fillMaxWidth().testTag("grammar-timeline-${relation?.name}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (relation == GrammarRelation.SIMULTANEOUS) {
            Text("Events overlap", style = LibraryType.label)
            // The common guide connects both event markers without a duration scale.
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                    .background(GrammarLilac, RoundedCornerShape(8.dp)).padding(8.dp),
            ) {
                Box(Modifier.width(20.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(ReaderColors.inkMuted))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    card.parts.forEach { part ->
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(width = 16.dp, height = 6.dp)
                                .background(ReaderColors.inkMuted, RoundedCornerShape(4.dp)))
                            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                Spanish(part.surface)
                                Text(part.role.name.label(), style = LibraryType.label)
                            }
                        }
                    }
                }
            }
        } else {
            val ordered = if (relation == GrammarRelation.AFTER) card.parts.reversed() else card.parts
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 270.dp || LocalDensity.current.fontScale >= 1.3f) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        EventMarker(ordered[0], "Earlier", Modifier.fillMaxWidth())
                        Text("↓", style = LibraryType.label)
                        EventMarker(ordered[1], "Later", Modifier.fillMaxWidth())
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EventMarker(ordered[0], "Earlier", Modifier.weight(1f))
                        Text("→", style = LibraryType.label)
                        EventMarker(ordered[1], "Later", Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun EventMarker(part: GrammarPart, label: String, modifier: Modifier) {
    Column(modifier.background(GrammarLilac, RoundedCornerShape(8.dp)).padding(8.dp)) {
        Text(label, style = LibraryType.label)
        Spanish(part.surface)
        Text(part.role.name.label(), style = LibraryType.label)
    }
}

@Composable
private fun Spanish(text: String) {
    Text(text, style = LibraryType.bookTitle.copy(fontSize = 19.sp, lineHeight = 24.sp))
}

private fun String.label(): String = lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase() }
