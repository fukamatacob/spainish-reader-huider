package net.awkay.spanishreader.integration.core.dictionary

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
import java.io.File
import java.security.MessageDigest

/**
 * Read-only lookup over the small CC0 fixture. It never writes to the dictionary DB and
 * never invents a gloss when the form is absent.
 */
class DictionaryLookup(private val db: SQLiteDatabase) : AutoCloseable {
    fun lookup(form: String): LocalLookupResult {
        val normalized = SpanishNormalizer.normalize(form)
        val candidates = mutableListOf<LocalDictionaryCandidate>()
        val seen = mutableSetOf<String>()
        db.rawQuery(
            """SELECT form_uid, lexeme_uid, sense_uid, lemma, normalized_lemma, pos, upos,
                      gloss, dictionary_version
               FROM entries WHERE normalized_form = ?""",
            arrayOf(normalized),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val formUid = cursor.getString(0)
                val lexemeUid = cursor.getString(1)
                val senseUid = cursor.getString(2)
                val version = cursor.getString(8)
                val candidate = LocalDictionaryCandidate(
                    candidateKey = "",
                    lexemeUid = lexemeUid,
                    senseUid = senseUid,
                    formUid = formUid,
                    lemma = cursor.getString(3),
                    normalizedLemma = cursor.getString(4),
                    pos = cursor.getString(5),
                    upos = cursor.getString(6),
                    gloss = cursor.getString(7),
                    dictionaryVersion = version,
                    rank = candidates.size,
                ).let { it.copy(candidateKey = LexicalIdentity.forCandidate(it)) }
                if (seen.add(candidate.candidateKey)) candidates += candidate
            }
        }
        val sorted = candidates.sortedWith(
            compareBy<LocalDictionaryCandidate> { it.lexemeUid }
                .thenBy { it.senseUid }
                .thenBy { it.formUid },
        ).mapIndexed { index, candidate -> candidate.copy(rank = index) }
        return LocalLookupResult(
            query = form,
            normalizedQuery = normalized,
            dictionaryVersion = sorted.firstOrNull()?.dictionaryVersion ?: INT0_DICTIONARY_VERSION,
            candidates = sorted,
        )
    }

    override fun close() = db.close()
}

object DictionaryInstaller {
    private const val ASSET = "int0-dictionary-v1.db"
    private const val FILE = "int0-dictionary-v1.db"

    fun open(context: Context): DictionaryLookup {
        val target = File(context.filesDir, "dictionary/$FILE")
        target.parentFile?.mkdirs()
        context.assets.open(ASSET).use { input ->
            if (!target.isFile || target.length() == 0L) {
                target.outputStream().use { output -> input.copyTo(output) }
            } else {
                // Re-copy if the packaged asset changed. The fixture is tiny.
                val assetBytes = input.readBytes()
                val expected = MessageDigest.getInstance("SHA-256").digest(assetBytes)
                val current = target.readBytes()
                if (!current.contentEquals(assetBytes) &&
                    !MessageDigest.getInstance("SHA-256").digest(current).contentEquals(expected)
                ) {
                    target.writeBytes(assetBytes)
                }
            }
        }
        val db = SQLiteDatabase.openDatabase(
            target.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY,
        )
        return DictionaryLookup(db)
    }
}
