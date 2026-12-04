package net.awkay.spanishreader.integration.core.userdb

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Separate app-private user database. WAL is enabled on the helper before its first open;
 * foreign keys are enabled in onConfigure. The read-only dictionary asset is never opened here.
 *
 * Version 2 adds the additive encounter tables. The v1 DDL is preserved byte for byte:
 * a fresh install runs the packaged `schemas/2.sql`, an existing v1 install runs the
 * incremental `schemas/migration-1-2.sql` inside the framework's upgrade transaction,
 * and both paths must produce the same schema. A failed migration throws, which makes
 * SQLiteOpenHelper roll the upgrade back instead of leaving a half-migrated database.
 */
class UserDatabase(
    context: Context,
    name: String = "int0-user.db",
    private val schemaAsset: String = "schemas/2.sql",
) : SQLiteOpenHelper(context.applicationContext, name, null, USER_DB_VERSION) {
    private val appContext = context.applicationContext

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        // PRAGMA statements are executed when the cursor is advanced, not when the
        // query is constructed. Advance it before closing.
        db.rawQuery("PRAGMA busy_timeout = 5000", null).use { cursor ->
            cursor.moveToFirst()
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        val schema = appContext.assets.open(schemaAsset).bufferedReader().use { it.readText() }
        statements(schema).forEach { db.execSQL(it) }
    }

    /**
     * Additive v1 -> v2 only. Any other pair is refused: there is no downgrade and no
     * destructive path that could silently drop user data.
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion != 1 || newVersion != 2) {
            throw IllegalStateException("Unsupported user DB migration: $oldVersion -> $newVersion")
        }
        val migration = appContext.assets.open(MIGRATION_1_2).bufferedReader().use { it.readText() }
        statements(migration).forEach { db.execSQL(it) }
        seedMissingEpochs(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("User DB downgrade is not supported: $oldVersion -> $newVersion")
    }

    /**
     * Existing saved units start at epoch 0. Historical encounters are deliberately
     * not reconstructed from progress, timestamps or old lookups.
     */
    private fun seedMissingEpochs(db: SQLiteDatabase) {
        db.execSQL(
            "INSERT INTO learning_epochs (lexical_unit_id, epoch, reset_event_id, " +
                "reset_block_id, reset_sentence_start_utf16, reset_sentence_end_utf16) " +
                "SELECT lexical_unit_id, 0, NULL, NULL, NULL, NULL FROM saved_words " +
                "WHERE lexical_unit_id NOT IN (SELECT lexical_unit_id FROM learning_epochs)",
        )
    }

    companion object {
        const val MIGRATION_1_2 = "schemas/migration-1-2.sql"

        internal fun statements(schema: String): List<String> =
            schema.split(Regex(";\\s*(?=CREATE\\s)")).mapNotNull { part ->
                val value = part.trim()
                if (value.isEmpty()) null else if (value.endsWith(";")) value else "$value;"
            }

        fun deleteForTest(context: Context, name: String = "int0-user-test.db") {
            context.deleteDatabase(name)
        }
    }
}
