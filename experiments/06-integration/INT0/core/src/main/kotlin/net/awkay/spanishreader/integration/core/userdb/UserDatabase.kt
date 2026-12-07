package net.awkay.spanishreader.integration.core.userdb

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Separate app-private user database. WAL is enabled on the helper before its first open;
 * foreign keys are enabled in onConfigure. The read-only dictionary asset is never opened here.
 *
 * Version 6 adds status for committed provisional occurrences.
 * Fresh installs use the same additions as upgrades, inside the framework transaction. A failed migration throws, which makes
 * SQLiteOpenHelper roll the upgrade back instead of leaving a half-migrated database.
 */
class UserDatabase(
    context: Context,
    name: String = "int0-user.db",
    private val schemaAsset: String = "schemas/4.sql",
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
        applyHistoryMigration(db)
        applyProvisionalLearningMigration(db)
        applyMigration(db, MIGRATION_6_7)
    }

    /**
     * Additive upgrades from v1 through v5. There is no downgrade and no
     * destructive path that could silently drop user data.
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion !in 1..6 || newVersion != 7) {
            throw IllegalStateException("Unsupported user DB migration: $oldVersion -> $newVersion")
        }
        if (oldVersion == 1) {
            applyMigration(db, MIGRATION_1_2)
            seedMissingEpochs(db)
        }
        if (oldVersion < 3) applyMigration(db, MIGRATION_2_3)
        if (oldVersion < 4) applyMigration(db, MIGRATION_3_4)
        if (oldVersion < 5) applyHistoryMigration(db)
        if (oldVersion < 6) applyProvisionalLearningMigration(db)
        applyMigration(db, MIGRATION_6_7)
    }

    private fun applyHistoryMigration(db: SQLiteDatabase) {
        applyMigration(db, MIGRATION_4_5)
        db.execSQL(
            """INSERT INTO logical_lookup_roots(id, document_id, block_id, first_admitted_at, request_binding)
               SELECT id, document_id, block_id, occurred_at, NULL
               FROM lookup_events WHERE display_committed = 1""",
        )
    }

    private fun applyProvisionalLearningMigration(db: SQLiteDatabase) {
        applyMigration(db, MIGRATION_5_6)
        db.execSQL(
            """INSERT INTO provisional_learning_status(provisional_unit_id, status, created_at, updated_at)
               SELECT u.id, 'AUTO_TRACKED', MIN(s.admitted_at), MIN(s.admitted_at)
               FROM contextual_provisional_units u
               JOIN lookup_display_snapshots s ON s.provisional_unit_id = u.id AND s.part = 'CONTEXTUAL'
               GROUP BY u.id""",
        )
    }

    private fun applyMigration(db: SQLiteDatabase, asset: String) {
        val migration = appContext.assets.open(asset).bufferedReader().use { it.readText() }
        statements(migration).forEach { db.execSQL(it) }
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
        const val MIGRATION_6_7 = "schemas/migration-6-7.sql"
        const val MIGRATION_5_6 = "schemas/migration-5-6.sql"
        const val MIGRATION_4_5 = "schemas/migration-4-5.sql"
        const val MIGRATION_3_4 = "schemas/migration-3-4.sql"
        const val MIGRATION_2_3 = "schemas/migration-2-3.sql"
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
