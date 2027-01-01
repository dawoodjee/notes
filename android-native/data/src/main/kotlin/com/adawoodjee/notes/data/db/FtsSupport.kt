package com.adawoodjee.notes.data.db

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages the `notes_fts` FTS5 virtual table + synchronization triggers,
 * with safe query sanitization and automatic `LIKE` fallback if a host JVM SQLite
 * build lacks the `fts5` module.
 */
object FtsSupport {
    private val WORD_TOKEN_RE: Regex = Regex("[\\p{L}\\p{N}_]+")
    private val fts5Active: AtomicBoolean = AtomicBoolean(true)

    @Volatile
    var lastInstallDiagnostic: String = "not_initialized"
        private set

    val isFts5Active: Boolean
        get() = fts5Active.get()

    /**
     * Queries `PRAGMA compile_options` on [db] to check whether `ENABLE_FTS5` is compiled in.
     */
    fun hasCompileOptionFts5(db: SupportSQLiteDatabase): Boolean {
        return try {
            db.query("PRAGMA compile_options").use { cursor ->
                while (cursor.moveToNext()) {
                    val opt = cursor.getString(0) ?: continue
                    if (opt.equals("ENABLE_FTS5", ignoreCase = true)) return true
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Attempts to create `notes_fts` using SQLite/SQLCipher's built-in `fts5` module
     * and install `AFTER INSERT`, `AFTER DELETE`, and `AFTER UPDATE` triggers on `notes`.
     *
     * Returns `true` when FTS5 is available and installed (Android SQLCipher 4.6.1),
     * or `false` if the SQLite runtime does not include `fts5` (e.g. Robolectric's AOSP SQLite).
     */
    fun installFts5IfSupported(db: SupportSQLiteDatabase): Boolean {
        return try {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts5(
                    note_id UNINDEXED,
                    title,
                    body_plain,
                    tokenize='unicode61'
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS notes_fts_ai AFTER INSERT ON notes BEGIN
                    DELETE FROM notes_fts WHERE note_id = new.id;
                    INSERT INTO notes_fts(note_id, title, body_plain)
                    VALUES (new.id, new.title, new.body_plain);
                END
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS notes_fts_ad AFTER DELETE ON notes BEGIN
                    DELETE FROM notes_fts WHERE note_id = old.id;
                END
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS notes_fts_au AFTER UPDATE OF title, body_plain ON notes BEGIN
                    DELETE FROM notes_fts WHERE note_id = old.id;
                    INSERT INTO notes_fts(note_id, title, body_plain)
                    VALUES (new.id, new.title, new.body_plain);
                END
                """.trimIndent(),
            )
            // Backfill any rows inserted prior to trigger creation.
            db.execSQL(
                """
                INSERT INTO notes_fts(note_id, title, body_plain)
                SELECT id, title, body_plain FROM notes
                WHERE id NOT IN (SELECT note_id FROM notes_fts)
                """.trimIndent(),
            )
            fts5Active.set(true)
            lastInstallDiagnostic = "fts5_enabled"
            true
        } catch (e: Exception) {
            fts5Active.set(false)
            lastInstallDiagnostic = "${e::class.java.simpleName}: ${e.message}"
            false
        }
    }

    fun isFts5Installed(db: SupportSQLiteDatabase): Boolean {
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='notes_fts'").use { cursor ->
            return cursor.moveToFirst()
        }
    }

    /**
     * Extracts safe alphanumeric/Unicode word tokens from arbitrary user search input,
     * stripping FTS syntax characters such as quotes, hyphens, parentheses, colons, and `*`.
     */
    fun tokenizeSearchQuery(rawQuery: String): List<String> =
        WORD_TOKEN_RE.findAll(rawQuery)
            .map { it.value.lowercase() }
            .filter { it.isNotEmpty() }
            .toList()

    /**
     * Formats sanitized word tokens into a safe FTS5 prefix expression (e.g. `"milk"* "co"* "op"*`).
     * Quoting each lowercase token prevents FTS5 keywords (`AND`, `OR`, `NOT`, `NEAR`) from
     * triggering syntax errors.
     */
    fun buildFts5MatchExpression(tokens: List<String>): String =
        tokens.joinToString(" ") { token -> "\"${token.replace("\"", "\"\"")}\"*" }

    /**
     * Builds a parameterized [SupportSQLiteQuery] returning [NoteListItem] columns (never body columns),
     * or `null` if [rawQuery] contains no searchable tokens.
     */
    fun buildSearchQuery(rawQuery: String, useFts5: Boolean = fts5Active.get()): SupportSQLiteQuery? {
        val tokens = tokenizeSearchQuery(rawQuery)
        if (tokens.isEmpty()) return null

        return if (useFts5) {
            val matchExpr = buildFts5MatchExpression(tokens)
            SimpleSQLiteQuery(
                """
                SELECT DISTINCT
                    n.id,
                    n.title,
                    n.snippet,
                    n.updated_at,
                    n.is_pinned,
                    n.folder_id,
                    n.decrypt_failed,
                    n.sync_state,
                    n.is_trashed
                FROM notes n
                JOIN notes_fts fts ON fts.note_id = n.id
                WHERE n.is_trashed = 0 AND notes_fts MATCH ?
                ORDER BY n.is_pinned DESC, n.updated_at DESC
                """.trimIndent(),
                arrayOf(matchExpr),
            )
        } else {
            val conditions = ArrayList<String>(tokens.size)
            val bindArgs = ArrayList<Any>(tokens.size * 2)
            for (token in tokens) {
                val escaped = token
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_")
                conditions.add("(LOWER(n.title) LIKE ? ESCAPE '\\' OR LOWER(n.body_plain) LIKE ? ESCAPE '\\')")
                val pattern = "%$escaped%"
                bindArgs.add(pattern)
                bindArgs.add(pattern)
            }
            SimpleSQLiteQuery(
                """
                SELECT
                    n.id,
                    n.title,
                    n.snippet,
                    n.updated_at,
                    n.is_pinned,
                    n.folder_id,
                    n.decrypt_failed,
                    n.sync_state,
                    n.is_trashed
                FROM notes n
                WHERE n.is_trashed = 0 AND ${conditions.joinToString(" AND ")}
                ORDER BY n.is_pinned DESC, n.updated_at DESC
                """.trimIndent(),
                bindArgs.toTypedArray(),
            )
        }
    }
}
