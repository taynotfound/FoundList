package de.taymaerz.foundlist

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import de.taymaerz.foundlist.data.TodoDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Upgrading an install that already has data.
 *
 * These replay the real `TodoDatabase.ALL_MIGRATIONS` against a handcrafted old
 * schema and assert nothing is lost. They cover the migration SQL and the
 * resulting schema; they do not cover Room's identity check, because a
 * handcrafted database has no room_master_table to verify against.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun cleanUp() {
        context.deleteDatabase(DB_NAME)
    }

    /** Opens the same file at [version], replaying our migrations on upgrade. */
    private fun openAt(version: Int): SupportSQLiteDatabase =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(DB_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) = createSchema(db, version)

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        for (v in (oldVersion + 1)..newVersion) {
                            val migration = TodoDatabase.ALL_MIGRATIONS.first { it.endVersion == v }
                            migration.migrate(db)
                        }
                    }
                })
                .build()
        ).writableDatabase

    private fun createSchema(db: SupportSQLiteDatabase, version: Int) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS todos (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, " +
                "notes TEXT NOT NULL DEFAULT '', category TEXT NOT NULL DEFAULT '', " +
                "priority TEXT NOT NULL DEFAULT 'MEDIUM', dueAt INTEGER, reminderAt INTEGER, " +
                "recurrence TEXT NOT NULL DEFAULT 'NONE', done INTEGER NOT NULL DEFAULT 0, " +
                "doneAt INTEGER, createdAt INTEGER NOT NULL DEFAULT 0" +
                (if (version >= 2) ", energy TEXT NOT NULL DEFAULT 'ANY')" else ")")
        )
        if (version >= 2) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS subtasks (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, todoId INTEGER NOT NULL, " +
                    "title TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0, " +
                    "position INTEGER NOT NULL DEFAULT 0, " +
                    "FOREIGN KEY(todoId) REFERENCES todos(id) ON DELETE CASCADE)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_subtasks_todoId ON subtasks(todoId)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS templates (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, " +
                    "category TEXT NOT NULL DEFAULT '', priority TEXT NOT NULL DEFAULT 'MEDIUM', " +
                    "energy TEXT NOT NULL DEFAULT 'ANY', recurrence TEXT NOT NULL DEFAULT 'NONE')"
            )
        }
    }

    @Test
    fun aV2InstallKeepsItsTasksAndTemplates() {
        openAt(2).apply {
            execSQL("INSERT INTO templates (title, category, priority, energy, recurrence) VALUES ('Morning', 'home', 'MEDIUM', 'LOW', 'DAILY')")
            execSQL("INSERT INTO todos (title, energy, createdAt) VALUES ('Old task', 'HIGH', 7)")
            close()
        }

        val db = openAt(4) // replays 2->3 and 3->4

        db.query("SELECT title, steps FROM templates").use { c ->
            assertTrue("template row survived the upgrade", c.moveToFirst())
            assertEquals("Morning", c.getString(0))
            assertEquals("", c.getString(1))
        }
        db.query("SELECT title, energy, someday, deferredUntil FROM todos").use { c ->
            assertTrue("todo row survived the upgrade", c.moveToFirst())
            assertEquals("Old task", c.getString(0))
            assertEquals("HIGH", c.getString(1))
            assertEquals(0, c.getInt(2))
            assertTrue("a migrated task is not deferred", c.isNull(3))
        }
        db.close()
    }

    @Test
    fun aV1InstallGainsStepsAndLaterColumns() {
        openAt(1).apply {
            execSQL("INSERT INTO todos (title, createdAt) VALUES ('Ancient', 1)")
            close()
        }

        val db = openAt(4) // replays 1->2, 2->3, 3->4

        db.query("SELECT title, energy FROM todos").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Ancient", c.getString(0))
            assertEquals("ANY", c.getString(1))
        }
        db.query("SELECT COUNT(*) FROM subtasks").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM templates").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun anUpgradedTemplateCanStoreSteps() {
        openAt(2).apply {
            execSQL("INSERT INTO templates (title) VALUES ('Evening')")
            close()
        }

        val db = openAt(4)
        db.execSQL("UPDATE templates SET steps = '[\"Teeth\",\"Book\"]' WHERE title = 'Evening'")
        db.query("SELECT steps FROM templates WHERE title = 'Evening'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("[\"Teeth\",\"Book\"]", c.getString(0))
        }
        db.close()
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
