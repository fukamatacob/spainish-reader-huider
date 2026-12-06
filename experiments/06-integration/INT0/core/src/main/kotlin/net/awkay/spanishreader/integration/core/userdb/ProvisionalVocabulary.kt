package net.awkay.spanishreader.integration.core.userdb

import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan

/** Reads the provisional rows through the same repository and immutable History evidence. */
internal class ProvisionalVocabulary(private val db: SQLiteDatabase) {
    fun entries(): List<VocabularyEntry> = db.rawQuery(
        """SELECT p.provisional_unit_id, p.status, e.root_count, e.latest, s.gloss, s.evidence
           FROM provisional_learning_status p
           JOIN (
               SELECT provisional_unit_id, COUNT(*) AS root_count, MAX(first_display) AS latest
               FROM (
                   SELECT provisional_unit_id, root_id, MIN(admitted_at) AS first_display
                   FROM lookup_display_snapshots WHERE part = 'CONTEXTUAL'
                   GROUP BY provisional_unit_id, root_id
               ) GROUP BY provisional_unit_id
           ) e ON e.provisional_unit_id = p.provisional_unit_id
           JOIN lookup_display_snapshots s ON s.rowid = (
               SELECT x.rowid FROM lookup_display_snapshots x WHERE x.provisional_unit_id = p.provisional_unit_id
               ORDER BY x.admitted_at DESC, x.root_id DESC, x.admission_order DESC LIMIT 1
           )""",
        null,
    ).use { rows ->
        buildList {
            while (rows.moveToNext()) {
                val id = rows.getString(0)
                val form = historySourceForm(HistoryDisplayCodec.sourceSegments(rows.getString(5)))
                add(VocabularyEntry(id, null, rows.getString(4), form, null, null,
                    SavedWordStatus.valueOf(rows.getString(1)), rows.getInt(2), rows.getLong(3),
                    listOf(form), LearningUnitRef.Provisional(id)))
            }
        }
    }

    fun snapshots(unit: LearningUnitRef.Provisional): List<ProvisionalSnapshot> = snapshots(
        "s.provisional_unit_id = ?", arrayOf(unit.id),
    )

    fun snapshot(unit: LearningUnitRef.Provisional, event: String, key: String): ProvisionalSnapshot? = snapshots(
        "s.provisional_unit_id = ? AND s.root_id = ? AND s.snapshot_key = ?", arrayOf(unit.id, event, key),
    ).singleOrNull()

    fun markable(documentId: String): List<ProvisionalSnapshot> = snapshots(
        """r.document_id = ? AND d.deleted_at IS NULL
           AND (p.status <> 'KNOWN' OR EXISTS (
               SELECT 1 FROM lookup_display_snapshots y WHERE y.provisional_unit_id = p.provisional_unit_id
               GROUP BY y.root_id HAVING MIN(y.admitted_at) > p.updated_at
           ))
           AND s.rowid = (
               SELECT x.rowid FROM lookup_display_snapshots x WHERE x.provisional_unit_id = s.provisional_unit_id
               ORDER BY x.admitted_at DESC, x.root_id DESC, x.admission_order DESC LIMIT 1
           )""", arrayOf(documentId),
    )

    private fun snapshots(condition: String, arguments: Array<String>): List<ProvisionalSnapshot> = db.rawQuery(
        """SELECT s.root_id, s.snapshot_key, s.provisional_unit_id, s.gloss, s.admitted_at,
                  r.document_id, r.block_id, r.request_binding, s.evidence, d.title
           FROM lookup_display_snapshots s
           JOIN provisional_learning_status p ON p.provisional_unit_id = s.provisional_unit_id
           JOIN logical_lookup_roots r ON r.id = s.root_id
           JOIN documents d ON d.id = r.document_id
           WHERE s.part = 'CONTEXTUAL' AND ($condition)
           ORDER BY s.admitted_at DESC, s.root_id DESC, s.admission_order DESC""", arguments,
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                val binding = JSONObject(cursor.getString(7))
                val text = binding.getString("context")
                val start = binding.getInt("contextStart")
                val segments = HistoryDisplayCodec.sourceSegments(cursor.getString(8))
                add(ProvisionalSnapshot(
                    LearningUnitRef.Provisional(cursor.getString(2)),
                    VocabularyDisplayEvidence(cursor.getString(0), cursor.getString(1), segments, text,
                        cursor.getString(3), cursor.getLong(4)),
                    SentenceIdentity(cursor.getString(5), cursor.getString(6),
                        binding.getString("blockHash"), start, start + text.length),
                    ProvisionalContextSource(binding.getString("contentHash"), binding.getString("model"),
                        binding.getInt("revision"), LexicalSpan(start, start + text.length, text), segments),
                    cursor.getString(9),
                ))
            }
        }
    }
}

internal data class ProvisionalSnapshot(
    val unit: LearningUnitRef.Provisional,
    val evidence: VocabularyDisplayEvidence,
    val identity: SentenceIdentity,
    val source: ProvisionalContextSource,
    val documentTitle: String,
) {
    fun context(available: Boolean): VocabularyContext = VocabularyContext(
        evidence.eventId, evidence.sourceForm, evidence.context, identity.documentId, documentTitle,
        evidence.admittedAt, available, evidence.snapshotKey,
    )
}
