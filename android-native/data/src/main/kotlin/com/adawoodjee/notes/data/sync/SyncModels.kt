package com.adawoodjee.notes.data.sync

import com.adawoodjee.notes.core.crypto.RecoveryFormat
import kotlinx.serialization.Serializable

@Serializable
data class RemoteNoteDto(
    val id: String,
    val user_id: String? = null,
    val body: String = "",
    val title: String = "",
    val created_at: String,
    val updated_at: String? = null,
    val is_trashed: Boolean = false,
    val trashed_at: String? = null,
    val is_pinned: Boolean = false,
    val folder_id: String? = null,
    val is_hidden_from_api: Boolean = false,
)

@Serializable
data class RemoteFolderDto(
    val id: String,
    val user_id: String? = null,
    val parent_id: String? = null,
    val name: String = "",
    val kind: String = "user",
    val depth: Int = 0,
    val sort_order: Int = 0,
    val include_in_notes: Boolean = true,
    val group_by_date: Boolean = false,
    val is_enabled: Boolean = true,
    val created_at: String,
    val updated_at: String? = null,
)

@Serializable
data class KdfParamsDto(
    val alg: String = "hkdf-sha256",
    val format: String? = null,
)

@Serializable
data class RemoteUserKeyDto(
    val user_id: String,
    val recovery_wrapped_key: String,
    val recovery_salt: String,
    val kdf_params: KdfParamsDto,
    val key_fingerprint: String,
    val created_at: String? = null,
    val updated_at: String? = null,
)

@Serializable
data class RemoteUserSettingDto(
    val id: String,
    val user_id: String,
    val key: String,
    val value: String,
    val updated_at: String,
)

@Serializable
data class RemoteAccountDeletionDto(
    val user_id: String,
    val requested_at: String,
    val purge_after: String,
)

@Serializable
data class RemoteProfileDto(
    val id: String,
    val username: String? = null,
    val full_name: String? = null,
    val username_changed_at: String? = null,
)

@Serializable
data class PendingDeletionInfo(
    val requestedAt: String,
    val purgeAfter: String,
)

enum class AccountDeletionStatus {
    PENDING,
    CANCELLED,
    PURGED,
    UNKNOWN,
}

data class AccountDeletionActionResult(
    val statusCode: Int?,
    val pending: PendingDeletionInfo? = null,
    val purged: Boolean? = null,
    val error: String? = null,
)

sealed class SyncStatus {
    data object Idle : SyncStatus()
    data object Syncing : SyncStatus()
    data class Synced(val atIso: String) : SyncStatus()
    data object Offline : SyncStatus()
    data class Error(val message: String) : SyncStatus()
}

sealed class RemoteKeyState {
    data object None : RemoteKeyState()
    data object MatchesLocal : RemoteKeyState()
    data class NeedsRecoveryCode(
        val format: RecoveryFormat,
        val remote: RemoteUserKeyDto,
    ) : RemoteKeyState()
}

class SupabaseHttpException(
    val statusCode: Int,
    val responseBody: String,
    message: String = "HTTP $statusCode: $responseBody",
) : Exception(message) {
    val isDuplicateKey: Boolean
        get() = statusCode == 409 || responseBody.contains("23505") || responseBody.contains("duplicate key")
}
