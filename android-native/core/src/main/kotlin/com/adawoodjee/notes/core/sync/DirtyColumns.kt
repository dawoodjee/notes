package com.adawoodjee.notes.core.sync

/**
 * Exact Postgres `public.notes` column names tracked for partial PATCH uploads,
 * plus [ALL] (`"*"`) for newly created notes or full-row upserts.
 *
 * Ported from `/lib/sync/changedColumns.ts`.
 */
enum class NoteColumn(val columnName: String, val bit: Int) {
    BODY("body", 1 shl 0),
    TITLE("title", 1 shl 1),
    IS_PINNED("is_pinned", 1 shl 2),
    IS_TRASHED("is_trashed", 1 shl 3),
    TRASHED_AT("trashed_at", 1 shl 4),
    FOLDER_ID("folder_id", 1 shl 5),
    IS_HIDDEN_FROM_API("is_hidden_from_api", 1 shl 6),
    UPDATED_AT("updated_at", 1 shl 7),
    ALL("*", 1 shl 30),
    ;

    companion object {
        val REAL_COLUMNS: List<NoteColumn> = entries.filter { it != ALL }
        private val BY_NAME: Map<String, NoteColumn> = entries.associateBy { it.columnName }

        fun fromColumnName(name: String): NoteColumn? = BY_NAME[name]
    }
}

object DirtyColumns {
    const val WILDCARD: String = "*"

    fun encode(cols: Set<NoteColumn>): String {
        if (cols.isEmpty()) return ""
        if (NoteColumn.ALL in cols) return WILDCARD
        return NoteColumn.REAL_COLUMNS
            .filter { it in cols }
            .joinToString(",") { it.columnName }
    }

    fun decode(raw: String): Set<NoteColumn> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptySet()
        if (trimmed == WILDCARD) return setOf(NoteColumn.ALL)

        val out = LinkedHashSet<NoteColumn>()
        for (part in trimmed.split(',')) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if (token == WILDCARD) return setOf(NoteColumn.ALL)
            NoteColumn.fromColumnName(token)?.let(out::add)
        }
        return out
    }

    fun markDirty(existing: String, vararg cols: NoteColumn): String {
        val current = decode(existing)
        if (NoteColumn.ALL in current || cols.any { it == NoteColumn.ALL }) {
            return WILDCARD
        }
        if (cols.isEmpty()) return encode(current)
        val merged = LinkedHashSet<NoteColumn>(current.size + cols.size)
        merged.addAll(current)
        merged.addAll(cols)
        return encode(merged)
    }

    /**
     * `true` when at least one column is dirty and neither [NoteColumn.BODY] nor [NoteColumn.ALL]
     * is marked, allowing metadata-only PATCHes (`is_pinned`, `folder_id`, trash state, etc.)
     * without downloading/decrypting/merging the note body.
     */
    fun isMetadataOnly(cols: Set<NoteColumn>): Boolean =
        cols.isNotEmpty() && NoteColumn.BODY !in cols && NoteColumn.ALL !in cols

    fun isMetadataOnly(raw: String): Boolean = isMetadataOnly(decode(raw))

    fun changesBody(cols: Set<NoteColumn>): Boolean =
        NoteColumn.ALL in cols || NoteColumn.BODY in cols

    fun toBitmask(cols: Set<NoteColumn>): Int {
        if (NoteColumn.ALL in cols) return NoteColumn.ALL.bit
        var mask = 0
        for (col in cols) mask = mask or col.bit
        return mask
    }

    fun fromBitmask(mask: Int): Set<NoteColumn> {
        if (mask == 0) return emptySet()
        if ((mask and NoteColumn.ALL.bit) != 0) return setOf(NoteColumn.ALL)
        val out = LinkedHashSet<NoteColumn>()
        for (col in NoteColumn.REAL_COLUMNS) {
            if ((mask and col.bit) != 0) out.add(col)
        }
        return out
    }
}

fun encode(cols: Set<NoteColumn>): String = DirtyColumns.encode(cols)

fun decode(raw: String): Set<NoteColumn> = DirtyColumns.decode(raw)

fun markDirty(existing: String, vararg cols: NoteColumn): String =
    DirtyColumns.markDirty(existing, *cols)

fun isMetadataOnly(cols: Set<NoteColumn>): Boolean = DirtyColumns.isMetadataOnly(cols)
