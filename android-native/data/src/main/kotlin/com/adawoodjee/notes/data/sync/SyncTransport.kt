package com.adawoodjee.notes.data.sync

/**
 * Backend-agnostic sync transport interface so Phase 1 can swap in `FrappeSyncTransport`
 * without modifying UI, Room entities, or [SyncEngine] orchestration.
 */
interface SyncTransport {
    suspend fun fetchUserKey(userId: String): RemoteUserKeyDto?
    suspend fun insertUserKey(userKey: RemoteUserKeyDto)
    suspend fun pullNotes(sinceUpdatedAt: String?): List<RemoteNoteDto>
    suspend fun pullAllNoteIds(): Set<String>
    suspend fun fetchNoteForMerge(noteId: String): RemoteNoteDto?
    suspend fun insertNote(note: RemoteNoteDto)
    suspend fun patchNoteConditional(
        noteId: String,
        fields: Map<String, Any?>,
        expectedUpdatedAt: String?,
    ): Boolean
    suspend fun patchNoteColumns(
        noteId: String,
        fields: Map<String, Any?>,
    ): Boolean
    suspend fun deleteNote(noteId: String)

    suspend fun pullFolders(sinceUpdatedAt: String?): List<RemoteFolderDto> = emptyList()
    suspend fun pullAllFolderIds(): Set<String> = emptySet()
    suspend fun upsertFolder(folder: RemoteFolderDto) = Unit
    suspend fun deleteFolder(folderId: String) = Unit
}
