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
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.poc05d.llm.LlmUncertainty
import net.awkay.spanishreader.poc05d.llm.GrammarCard
import net.awkay.spanishreader.poc05d.llm.GrammarKind
import net.awkay.spanishreader.poc05d.llm.GrammarPart
import net.awkay.spanishreader.poc05d.llm.GrammarRole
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
        Text("AI grammar explanation", style = AirType.label)
        if (showOriginal) Spanish(analysis.sentence)
        if (analysis.cards.isEmpty() && analysis.uncertainty != LlmUncertainty.CONFIDENT) {
            Text("No reliable grammar breakdown available.", style = AirType.title)
        } else if (analysis.partial) {
            Text("Partial analysis · Some diagrams could not be validated.", style = AirType.meta)
        }
        analysis.cards.forEach { card ->
            Column(
                Modifier.fillMaxWidth().background(ReaderColors.clay, RoundedCornerShape(12.dp))
                    .padding(12.dp).testTag("grammar-${card.kind.name}"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(card.kind.title, style = AirType.title)
                when (card.kind) {
                    GrammarKind.WORD_FORMATION -> {
                        Text(requireNotNull(card.formation).name.label(), style = AirType.label)
                        PartSequence(card.parts, join = "+")
                    }
                    GrammarKind.CLITIC_BREAKDOWN -> PartSequence(card.parts, join = "+")
                    GrammarKind.AGREEMENT -> AgreementGroup(card)
                    GrammarKind.SYNTAX -> {
                        PartSequence(card.parts, join = null)
                        card.inferredSubject?.let { Text("Inferred subject · $it", style = AirType.meta) }
                    }
                    GrammarKind.TENSE_TIMELINE -> Timeline(card)
                    GrammarKind.EXPRESSION -> {
                        Column(Modifier.fillMaxWidth().background(GrammarOchre, RoundedCornerShape(8.dp)).padding(8.dp)) {
                            Spanish(card.parts.first().surface)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("→", style = AirType.meaning, color = ReaderColors.burntOrange)
                                Text(requireNotNull(card.meaning), style = AirType.meaning, modifier = Modifier.weight(1f))
                            }
                        }
                        val internalParts = card.parts.drop(1)
                        if (internalParts.isNotEmpty()) RoleChips(internalParts, GrammarOchre)
                    }
                }
                Text(card.explanation, style = AirType.body)
                if (card.rule != null || card.example != null) {
                    var expanded by rememberSaveable(analysis.sentence, analysis.focus, card.kind) { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (expanded) "Hide rule and example" else "Rule and example", style = AirType.body)
                    }
                    if (expanded) {
                        card.rule?.let { Text(it, style = AirType.body) }
                        card.example?.let { Spanish(it) }
                    }
                }
            }
        }
        if (analysis.uncertainty == LlmUncertainty.CONFIDENT && !analysis.partial &&
            analysis.cards.none { it.explanation.trim() == analysis.explanation.trim() }) {
            Text(analysis.explanation, style = AirType.body)
        }
    }
}

/** Join only explicitly compositional spans. Syntax tiles show source-order roles. */
@Composable
private fun PartSequence(parts: List<GrammarPart>, join: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            parts.forEachIndexed { index, part ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (index > 0 && join != null) {
                        Text(join, style = AirType.meaning, color = ReaderColors.burntOrange)
                    }
                    Column(Modifier.background(roleColor(part.role), RoundedCornerShape(6.dp)).padding(8.dp)) {
                        Text(part.role.teachingLabel(), style = AirType.label)
                        Spanish(part.surface)
                    }
                }
            }
        }
    }
}

private fun roleColor(role: GrammarRole): Color = when (role) {
    GrammarRole.STEM, GrammarRole.ROOT, GrammarRole.VERB -> GrammarBlue
    GrammarRole.INDIRECT, GrammarRole.PREFIX -> GrammarLilac
    GrammarRole.SUBJECT, GrammarRole.REFLEXIVE -> GrammarGreen
    else -> GrammarOchre
}

private fun GrammarRole.teachingLabel(): String = when (this) {
    GrammarRole.DIRECT -> "Direct object"
    GrammarRole.INDIRECT -> "Indirect object"
    GrammarRole.BOUNDED -> "Bounded event"
    GrammarRole.BACKGROUND -> "Ongoing background"
    else -> name.label()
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
                Text(part.role.teachingLabel(), style = AirType.label)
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
            card.parts.forEach { part ->
                Column(Modifier.background(ReaderColors.floating, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Spanish(part.surface)
                }
            }
        }
        HorizontalDivider(color = ReaderColors.inkMuted)
        Text("Shared · " + card.features.joinToString(" · ") { it.name.label() },
            style = AirType.label)
    }
}

@Composable
private fun Timeline(card: GrammarCard) {
    val relation = card.relation
    if (card.parts.size != 2 || relation == GrammarRelation.UNKNOWN) {
        RoleChips(card.parts, GrammarLilac)
        if (card.parts.size == 2) Text("Order is uncertain", style = AirType.meta)
        return
    }

    Column(Modifier.fillMaxWidth().testTag("grammar-timeline-${relation?.name}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (relation == GrammarRelation.SIMULTANEOUS) {
            Text("Events overlap", style = AirType.label)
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
                            Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
                                val ongoing = part.role == GrammarRole.BACKGROUND
                                Box(Modifier.size(width = if (ongoing) 24.dp else 8.dp, height = 8.dp)
                                    .background(ReaderColors.inkMuted, RoundedCornerShape(4.dp)))
                            }
                            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                Spanish(part.surface)
                                Text(part.role.teachingLabel(), style = AirType.label)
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
                        Text("↓", style = AirType.label)
                        EventMarker(ordered[1], "Later", Modifier.fillMaxWidth())
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EventMarker(ordered[0], "Earlier", Modifier.weight(1f))
                        Text("→", style = AirType.label)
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
        Text(label, style = AirType.label)
        Spanish(part.surface)
        Text(part.role.teachingLabel(), style = AirType.label)
    }
}

@Composable
private fun Spanish(text: String) {
    Text(text, style = AirType.source)
}

private fun String.label(): String = lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase() }
