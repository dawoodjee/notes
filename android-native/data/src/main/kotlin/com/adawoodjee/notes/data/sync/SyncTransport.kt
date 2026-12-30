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

    suspend fun pullUserSettings(): List<RemoteUserSettingDto> = emptyList()
    suspend fun upsertUserSetting(setting: RemoteUserSettingDto) = Unit
    suspend fun fetchAccountDeletion(userId: String): RemoteAccountDeletionDto? = null
    suspend fun fetchProfile(userId: String): RemoteProfileDto? = null
    suspend fun updateProfile(
        userId: String,
        fullName: String?,
        username: String?,
    ): RemoteProfileDto? = null
    suspend fun updateUserKey(userKey: RemoteUserKeyDto) = Unit
    suspend fun invokeAccountDeletion(
        action: String,
        userId: String? = null,
    ): AccountDeletionActionResult = AccountDeletionActionResult(statusCode = null)
}
