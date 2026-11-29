package net.awkay.spanishreader.integration.core.userdb

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Separate app-private user database. WAL is enabled on the helper before its first open;
 * foreign keys are enabled in onConfigure. The read-only dictionary asset is never opened here.
 */
class UserDatabase(
    context: Context,
    name: String = "int0-user.db",
    private val schemaAsset: String = "schemas/1.sql",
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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("No user DB migration is defined for $oldVersion -> $newVersion")
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("User DB downgrade is not supported: $oldVersion -> $newVersion")
    }

    companion object {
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
