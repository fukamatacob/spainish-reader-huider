package net.awkay.spanishreader.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
internal fun TeachingGrammarContent(analysis: TeachingGrammarResponse) {
    Column(Modifier.fillMaxWidth().testTag("grammar-result"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AI grammar explanation", style = LibraryType.sectionTitle)
        Spanish(analysis.sentence)
        if (analysis.cards.isEmpty()) {
            Text("No reliable grammar breakdown available.", style = LibraryType.rowTitle)
        } else if (analysis.partial) {
            Text("Partial analysis · Some diagrams could not be validated.", style = LibraryType.meta)
        } else {
            Text(analysis.explanation, style = LibraryType.ui)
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
                        PartStack(card.parts, GrammarOchre)
                    }
                    GrammarKind.CLITIC_BREAKDOWN -> {
                        card.parts.forEachIndexed { index, part ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${index + 1}", style = LibraryType.label,
                                    modifier = Modifier.background(GrammarLilac, RoundedCornerShape(6.dp)).padding(6.dp))
                                Column(Modifier.weight(1f)) {
                                    Spanish(part.surface)
                                    Text(part.role.name.label(), style = LibraryType.label)
                                }
                            }
                        }
                    }
                    GrammarKind.AGREEMENT -> {
                        Text("Shared · " + card.features.joinToString(" · ") { it.name.label() },
                            Modifier.fillMaxWidth().background(GrammarGreen, RoundedCornerShape(8.dp)).padding(8.dp),
                            style = LibraryType.ui.copy(fontWeight = FontWeight.SemiBold))
                        card.parts.forEach { Spanish(it.surface) }
                    }
                    GrammarKind.SYNTAX -> {
                        card.parts.forEach { part ->
                            Column(Modifier.fillMaxWidth().background(GrammarBlue, RoundedCornerShape(6.dp)).padding(6.dp)) {
                                Spanish(part.surface)
                                Text(part.role.name.label(), style = LibraryType.label)
                            }
                        }
                        card.inferredSubject?.let { Text("Inferred subject · $it", style = LibraryType.meta) }
                    }
                    GrammarKind.TENSE_TIMELINE -> {
                        Column(Modifier.fillMaxWidth().background(GrammarLilac, RoundedCornerShape(8.dp)).padding(8.dp)) {
                            card.parts.forEachIndexed { index, part ->
                                if (index > 0) {
                                    val relation = when (requireNotNull(card.relation)) {
                                        GrammarRelation.BEFORE -> "First event happens before the second"
                                        GrammarRelation.AFTER -> "First event happens after the second"
                                        GrammarRelation.SIMULTANEOUS -> "Events overlap"
                                        GrammarRelation.UNKNOWN -> "Order is uncertain"
                                    }
                                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = ReaderColors.outline)
                                    Text(relation, style = LibraryType.meta)
                                }
                                Spanish(part.surface)
                                Text(part.role.name.label(), style = LibraryType.label)
                            }
                        }
                    }
                    GrammarKind.EXPRESSION -> {
                        Column(Modifier.fillMaxWidth().background(GrammarOchre, RoundedCornerShape(8.dp)).padding(8.dp)) {
                            Spanish(card.parts.first().surface)
                            Text(requireNotNull(card.meaning), style = LibraryType.rowTitle)
                        }
                        card.parts.drop(1).forEach { Spanish(it.surface) }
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
    }
}

@Composable
private fun PartStack(parts: List<GrammarPart>, color: Color) {
    Column(Modifier.fillMaxWidth().background(color, RoundedCornerShape(8.dp)).padding(8.dp)) {
        parts.forEachIndexed { index, part ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = ReaderColors.outline)
            Spanish(part.surface)
            Text(part.role.name.label(), style = LibraryType.label)
        }
    }
}

@Composable
private fun Spanish(text: String) {
    Text(text, style = LibraryType.bookTitle.copy(fontSize = 19.sp, lineHeight = 24.sp))
}

private fun String.label(): String = lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase() }
