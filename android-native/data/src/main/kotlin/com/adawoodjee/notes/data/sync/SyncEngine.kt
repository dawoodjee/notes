package com.adawoodjee.notes.data.sync

import androidx.room.withTransaction
import com.adawoodjee.notes.core.crypto.Envelope
import com.adawoodjee.notes.core.crypto.Keys
import com.adawoodjee.notes.core.crypto.RecoveryFormat
import com.adawoodjee.notes.core.crypto.WrongRecoveryCodeError
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.settings.isValidSettingKey
import com.adawoodjee.notes.core.settings.settingRowId
import com.adawoodjee.notes.core.sync.DirtyColumns
import com.adawoodjee.notes.core.sync.NoteColumn
import com.adawoodjee.notes.core.sync.NoteMerger
import com.adawoodjee.notes.core.sync.UploadOutcome
import com.adawoodjee.notes.data.db.AccountDeletionDao
import com.adawoodjee.notes.data.db.AccountDeletionEntity
import com.adawoodjee.notes.data.db.FolderDao
import com.adawoodjee.notes.data.db.FolderEntity
import com.adawoodjee.notes.data.db.NoteDao
import com.adawoodjee.notes.data.db.NoteEntity
import com.adawoodjee.notes.data.db.NoteSyncBaseEntity
import com.adawoodjee.notes.data.db.NotesDatabase
import com.adawoodjee.notes.data.db.SyncDao
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.data.db.SyncMetaEntity
import com.adawoodjee.notes.data.db.SyncState
import com.adawoodjee.notes.data.db.UserSettingDao
import com.adawoodjee.notes.data.db.UserSettingEntity
import com.adawoodjee.notes.data.images.ImageSync
import com.adawoodjee.notes.data.security.Vault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Instant

/**
 * Orchestrates encrypted push/pull synchronization, 3-way line-level CAS merging,
 * metadata-only PATCH optimization, remote hard-delete reconciliation, and recovery-key adoption.
 */
class SyncEngine(
    private val noteDao: NoteDao,
    private val syncDao: SyncDao,
    private val vault: Vault,
    private val transport: SyncTransport,
    private val database: NotesDatabase? = null,
    private val nowIsoProvider: () -> String = { Instant.now().toString() },
    private val folderDao: FolderDao? = null,
    private val userSettingDao: UserSettingDao? = null,
    private val accountDeletionDao: AccountDeletionDao? = null,
    private val images: ImageSync? = null,
) {
    private val syncMutex = Mutex()
    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    suspend fun syncNow() {
        syncMutex.withLock {
            val session = vault.getSession() ?: return@withLock
            _syncStatus.value = SyncStatus.Syncing
            try {
                if (accountDeletionDao != null) {
                    val isSuspended = checkAndReconcilePendingDeletion(
                        dao = accountDeletionDao,
                        userId = session.userId,
                    )
                    if (isSuspended) {
                        if (_syncStatus.value == SyncStatus.Syncing) {
                            _syncStatus.value = SyncStatus.Idle
                        }
                        return@withLock
                    }
                }
                if (folderDao != null) {
                    pushDirtyFolders(folderDao)
                }
                pushDirtyNotes()
                if (folderDao != null) {
                    pullAndReconcileFolders(folderDao)
                }
                pullAndReconcileNotes()
                if (userSettingDao != null) {
                    pullAndReconcileSettings(userSettingDao, session.userId)
                    pushDirtySettings(userSettingDao, session.userId)
                }
                purgeExpiredTrash(DEFAULT_TRASH_RETENTION_DAYS)
                images?.start()
                syncDao.clearIssue(APP_SYNC_ISSUE_KEY)
                if (_syncStatus.value != SyncStatus.Offline) {
                    _syncStatus.value = SyncStatus.Synced(nowIsoProvider())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isConnectivityError(e)) {
                    _syncStatus.value = SyncStatus.Offline
                } else {
                    val message = e.message ?: "Sync failed"
                    recordIssue(
                        key = APP_SYNC_ISSUE_KEY,
                        noteId = null,
                        message = message,
                    )
                    _syncStatus.value = SyncStatus.Error(message)
                }
            }
        }
    }

    suspend fun deleteFolderPermanently(folderIds: List<String>, rootFolderId: String) {
        val ids = if (folderIds.isEmpty()) listOf(rootFolderId) else folderIds
        val existingRoot = folderDao?.getFolderById(rootFolderId)
        if (existingRoot?.decryptFailed == true) return
        val shouldDeleteRemote =
            (existingRoot == null || existingRoot.userId != null) && vault.getSession() != null

        runInDbTransaction {
            if (ids.isNotEmpty()) {
                folderDao?.deleteByIds(ids)
            }
            for (id in ids) {
                syncDao.clearIssue(folderIssueKey(id))
            }
        }

        if (shouldDeleteRemote) {
            try {
                transport.deleteFolder(rootFolderId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isConnectivityError(e)) {
                    _syncStatus.value = SyncStatus.Offline
                } else {
                    throw e
                }
            }
        }
    }

    suspend fun purgeExpiredTrash(retentionDays: Long = DEFAULT_TRASH_RETENTION_DAYS) {
        val nowInstant = try {
            Instant.parse(nowIsoProvider())
        } catch (_: Exception) {
            Instant.now()
        }
        val cutoffIso = nowInstant.minusSeconds(retentionDays * SECONDS_PER_DAY).toString()
        val expiredNotes = noteDao.getExpiredTrashedNotes(cutoffIso)
        for (expired in expiredNotes) {
            if (expired.decryptFailed) continue
            deleteNotePermanently(expired.id)
        }
    }

    suspend fun deleteNotePermanently(noteId: String) {
        val existing = noteDao.getNoteById(noteId)
        if (existing?.decryptFailed == true) return
        runInDbTransaction {
            noteDao.deleteById(noteId)
            syncDao.clearSyncBase(noteId)
            syncDao.clearIssue(noteIssueKey(noteId))
        }
        if (existing?.userId != null && vault.getSession() != null) {
            try {
                transport.deleteNote(noteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isConnectivityError(e)) {
                    // Local deletion succeeded; remote deletion will be retried or is offline.
                    _syncStatus.value = SyncStatus.Offline
                } else {
                    throw e
                }
            }
        }
    }

    suspend fun checkRemoteKeyState(): RemoteKeyState {
        val session = vault.getSession() ?: throw IllegalStateException("Not authenticated")
        val remote = transport.fetchUserKey(session.userId) ?: return RemoteKeyState.None
        val localKey = vault.getOrCreateDataKey()
        val localFingerprint = Keys.keyFingerprint(localKey)
        return if (localFingerprint == remote.key_fingerprint) {
            if (!vault.hasAdoptedAccountKey()) {
                vault.setDataKey(localKey, adoptedForAccount = true)
            }
            RemoteKeyState.MatchesLocal
        } else {
            val format = RecoveryFormat.fromWire(remote.kdf_params.format)
            RemoteKeyState.NeedsRecoveryCode(format = format, remote = remote)
        }
    }

    /**
     * Generates a 12-word recovery code + salt, wraps the local `dataKey`, uploads `user_keys`,
     * claims any pre-sign-in unowned notes, and returns the recovery code once for display.
     */
    suspend fun setupNewAccountKey(): String {
        val session = vault.getSession() ?: throw IllegalStateException("Not authenticated")
        val dataKey = vault.getOrCreateDataKey()
        val recoveryCode = Keys.generateRecoveryCode()
        val salt = Keys.generateSalt()
        val format = RecoveryFormat.CURRENT
        val wrapped = Keys.wrapDataKeyWithRecoveryCode(
            dataKey = dataKey,
            code = recoveryCode,
            saltB64 = salt,
            format = format,
        )
        val fingerprint = Keys.keyFingerprint(dataKey)
        transport.insertUserKey(
            RemoteUserKeyDto(
                user_id = session.userId,
                recovery_wrapped_key = wrapped,
                recovery_salt = salt,
                kdf_params = KdfParamsDto(alg = "hkdf-sha256", format = format.wireName),
                key_fingerprint = fingerprint,
            ),
        )
        vault.setDataKey(dataKey, adoptedForAccount = true)
        val now = nowIsoProvider()
        noteDao.claimUnownedNotes(userId = session.userId, nowIso = now)
        folderDao?.claimUnownedFolders(userId = session.userId, nowIso = now)
        return recoveryCode
    }

    /**
     * Fetches `user_keys`, resolves `kdf_params.format` (`words12` or legacy `crockford25` when null),
     * unwraps `dataKey`, verifies `key_fingerprint`, adopts the key into [vault], claims unowned notes,
     * and runs [syncNow].
     */
    suspend fun unlockWithRecoveryCode(code: String): Result<Unit> {
        return try {
            val session = vault.getSession()
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            val remote = transport.fetchUserKey(session.userId)
                ?: return Result.failure(IllegalStateException("No encryption key found for this account"))
            val format = RecoveryFormat.fromWire(remote.kdf_params.format)
            val unwrappedKey = Keys.unwrapDataKeyWithRecoveryCode(
                wrapped = remote.recovery_wrapped_key,
                code = code,
                saltB64 = remote.recovery_salt,
                format = format,
            )
            if (unwrappedKey.size != Keys.KEY_BYTES) {
                return Result.failure(WrongRecoveryCodeError("Invalid unwrapped key size"))
            }
            val fingerprint = Keys.keyFingerprint(unwrappedKey)
            if (fingerprint != remote.key_fingerprint) {
                return Result.failure(WrongRecoveryCodeError("Key fingerprint does not match account"))
            }

            vault.setDataKey(unwrappedKey, adoptedForAccount = true)
            syncDao.clearMeta(META_LAST_PULL_CURSOR)
            syncDao.clearMeta(META_LAST_FOLDERS_PULL_CURSOR)
            val now = nowIsoProvider()
            noteDao.claimUnownedNotes(userId = session.userId, nowIso = now)
            folderDao?.claimUnownedFolders(userId = session.userId, nowIso = now)
            syncNow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            Result.failure(e)
        }
    }

    /**
     * Generates a fresh 12-word recovery code and salt, re-wraps the SAME local `dataKey`
     * without changing the account's encryption key or `key_fingerprint`, and updates `user_keys`.
     */
    suspend fun rotateRecoveryCode(): Result<String> {
        return try {
            val session = vault.getSession()
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            val dataKey = vault.getOrCreateDataKey()
            val recoveryCode = Keys.generateRecoveryCode()
            val salt = Keys.generateSalt()
            val format = RecoveryFormat.CURRENT
            val wrapped = Keys.wrapDataKeyWithRecoveryCode(
                dataKey = dataKey,
                code = recoveryCode,
                saltB64 = salt,
                format = format,
            )
            val fingerprint = Keys.keyFingerprint(dataKey)
            transport.updateUserKey(
                RemoteUserKeyDto(
                    user_id = session.userId,
                    recovery_wrapped_key = wrapped,
                    recovery_salt = salt,
                    kdf_params = KdfParamsDto(alg = "hkdf-sha256", format = format.wireName),
                    key_fingerprint = fingerprint,
                    updated_at = nowIsoProvider(),
                ),
            )
            if (!vault.hasAdoptedAccountKey()) {
                vault.setDataKey(dataKey, adoptedForAccount = true)
            }
            Result.success(recoveryCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            Result.failure(e)
        }
    }

    suspend fun fetchProfile(): Result<RemoteProfileDto?> {
        return try {
            val session = vault.getSession()
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            Result.success(transport.fetchProfile(session.userId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            Result.failure(e)
        }
    }

    suspend fun updateProfile(fullName: String?, username: String?): Result<RemoteProfileDto?> {
        return try {
            val session = vault.getSession()
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            Result.success(transport.updateProfile(session.userId, fullName, username))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            Result.failure(e)
        }
    }

    suspend fun requestAccountDeletion(): Result<PendingDeletionInfo> {
        return try {
            val session = vault.getSession()
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            val res = transport.invokeAccountDeletion(action = "request")
            if (res.statusCode == null) {
                _syncStatus.value = SyncStatus.Offline
                return Result.failure(IOException(res.error ?: "Network unavailable"))
            }
            if (res.statusCode !in 200..299 || res.pending == null) {
                return Result.failure(
                    IllegalStateException(res.error ?: "Account deletion request failed (HTTP ${res.statusCode})"),
                )
            }
            accountDeletionDao?.upsert(
                AccountDeletionEntity(
                    userId = session.userId,
                    requestedAt = res.pending.requestedAt,
                    purgeAfter = res.pending.purgeAfter,
                ),
            )
            Result.success(res.pending)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            Result.failure(e)
        }
    }

    suspend fun cancelAccountDeletion(): Result<Unit> {
        return try {
            val session = vault.getSession()
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            val res = transport.invokeAccountDeletion(action = "cancel")
            if (res.statusCode == null) {
                _syncStatus.value = SyncStatus.Offline
                return Result.failure(IOException(res.error ?: "Network unavailable"))
            }
            if (res.statusCode !in 200..299) {
                return Result.failure(
                    IllegalStateException(res.error ?: "Cancelling account deletion failed (HTTP ${res.statusCode})"),
                )
            }
            accountDeletionDao?.deleteForUser(session.userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            Result.failure(e)
        }
    }

    /**
     * Queries the `account-deletion` Edge Function for the account's current grace-period or
     * tombstone state.
     *
     * Safety invariant: NEVER returns [AccountDeletionStatus.PURGED] on a network failure,
     * server error, or ambiguous 401 alone — ONLY when `was-purged` explicitly responds HTTP 2xx
     * with `purged == true`.
     */
    suspend fun checkAccountDeletionState(rememberedUserId: String? = null): AccountDeletionStatus {
        return try {
            val session = vault.getSession()
            if (session != null) {
                val statusRes = transport.invokeAccountDeletion(action = "status")
                if (statusRes.statusCode == null) {
                    _syncStatus.value = SyncStatus.Offline
                    return AccountDeletionStatus.UNKNOWN
                }
                if (statusRes.statusCode in 200..299) {
                    val pending = statusRes.pending
                    return if (pending != null) {
                        accountDeletionDao?.upsert(
                            AccountDeletionEntity(
                                userId = session.userId,
                                requestedAt = pending.requestedAt,
                                purgeAfter = pending.purgeAfter,
                            ),
                        )
                        AccountDeletionStatus.PENDING
                    } else {
                        accountDeletionDao?.deleteForUser(session.userId)
                        AccountDeletionStatus.CANCELLED
                    }
                }
                if (statusRes.statusCode != 401) {
                    return AccountDeletionStatus.UNKNOWN
                }

                val targetUserId = session.userId.ifBlank { rememberedUserId.orEmpty() }
                if (targetUserId.isBlank()) return AccountDeletionStatus.UNKNOWN
                return queryTombstone(targetUserId)
            }

            if (rememberedUserId.isNullOrBlank()) {
                return AccountDeletionStatus.UNKNOWN
            }
            queryTombstone(rememberedUserId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isConnectivityError(e)) {
                _syncStatus.value = SyncStatus.Offline
            }
            AccountDeletionStatus.UNKNOWN
        }
    }

    private suspend fun queryTombstone(userId: String): AccountDeletionStatus {
        val purgeRes = transport.invokeAccountDeletion(action = "was-purged", userId = userId)
        if (purgeRes.statusCode == null) {
            _syncStatus.value = SyncStatus.Offline
            return AccountDeletionStatus.UNKNOWN
        }
        return if (purgeRes.statusCode in 200..299 && purgeRes.purged == true) {
            AccountDeletionStatus.PURGED
        } else {
            AccountDeletionStatus.UNKNOWN
        }
    }

    /**
     * Transactionally wipes all local Room tables (`notes`, `folders`, `note_sync_base`,
     * `sync_issues`, `sync_meta`, `undo_history`, `user_settings`, `account_deletions`).
     */
    suspend fun clearAllLocalTables() {
        syncMutex.withLock {
            runInDbTransaction {
                noteDao.deleteAll()
                (folderDao ?: database?.folderDao())?.deleteAll()
                syncDao.clearAllSyncBases()
                syncDao.clearAllIssues()
                syncDao.clearAllMeta()
                database?.undoHistoryDao()?.deleteAll()
                (userSettingDao ?: database?.userSettingDao())?.deleteAll()
                (accountDeletionDao ?: database?.accountDeletionDao())?.deleteAll()
            }
            _syncStatus.value = SyncStatus.Idle
        }
    }

    private suspend fun checkAndReconcilePendingDeletion(
        dao: AccountDeletionDao,
        userId: String,
    ): Boolean {
        val localPending = dao.getPendingDeletion(userId)
        val remotePending = try {
            transport.fetchAccountDeletion(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (localPending != null) {
                if (isConnectivityError(e)) {
                    _syncStatus.value = SyncStatus.Offline
                }
                // Preserve local pending suspension and skip sync even if remote check failed.
                return true
            }
            throw e
        }

        return if (remotePending != null) {
            dao.upsert(
                AccountDeletionEntity(
                    userId = remotePending.user_id,
                    requestedAt = remotePending.requested_at,
                    purgeAfter = remotePending.purge_after,
                ),
            )
            true
        } else {
            if (localPending != null) {
                dao.deleteForUser(userId)
            }
            false
        }
    }

    private suspend fun pushDirtySettings(dao: UserSettingDao, userId: String) {
        val dirtySnapshot = dao.getDirtySettings()
        if (dirtySnapshot.isEmpty()) return

        for (item in dirtySnapshot) {
            if (item.userId != userId) continue
            val currentBeforePush = dao.getSetting(userId, item.key) ?: continue
            if (!currentBeforePush.dirty) continue
            if (!isValidSettingKey(currentBeforePush.key)) continue

            val canonicalId = settingRowId(userId, currentBeforePush.key)
            transport.upsertUserSetting(
                RemoteUserSettingDto(
                    id = canonicalId,
                    user_id = userId,
                    key = currentBeforePush.key,
                    value = currentBeforePush.value,
                    updated_at = currentBeforePush.updatedAt,
                ),
            )

            runInDbTransaction {
                val latest = dao.getSetting(userId, currentBeforePush.key) ?: return@runInDbTransaction
                val unchangedInFlight =
                    latest.updatedAt == currentBeforePush.updatedAt &&
                        latest.value == currentBeforePush.value
                if (unchangedInFlight) {
                    dao.upsert(
                        latest.copy(
                            id = canonicalId,
                            dirty = false,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun pullAndReconcileSettings(dao: UserSettingDao, userId: String) {
        val remoteSettings = transport.pullUserSettings()
        for (remote in remoteSettings) {
            if (remote.user_id != userId) continue
            if (!isValidSettingKey(remote.key)) continue

            runInDbTransaction {
                val local = dao.getSetting(userId, remote.key)
                val canonicalId = local?.id ?: settingRowId(userId, remote.key)
                when {
                    local == null -> {
                        dao.upsert(
                            UserSettingEntity(
                                id = canonicalId,
                                userId = userId,
                                key = remote.key,
                                value = remote.value,
                                updatedAt = remote.updated_at,
                                dirty = false,
                            ),
                        )
                    }
                    !local.dirty -> {
                        val cmp = compareIsoTimestamps(remote.updated_at, local.updatedAt)
                        if (cmp > 0 || (cmp == 0 && remote.value != local.value)) {
                            dao.upsert(
                                local.copy(
                                    id = canonicalId,
                                    value = remote.value,
                                    updatedAt = remote.updated_at,
                                    dirty = false,
                                ),
                            )
                        }
                    }
                    else -> {
                        // Never overwrite a dirty local setting unless remote is strictly newer (LWW).
                        if (compareIsoTimestamps(remote.updated_at, local.updatedAt) > 0) {
                            dao.upsert(
                                local.copy(
                                    id = canonicalId,
                                    value = remote.value,
                                    updatedAt = remote.updated_at,
                                    dirty = false,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun compareIsoTimestamps(a: String, b: String): Int {
        if (a == b) return 0
        return try {
            Instant.parse(a).compareTo(Instant.parse(b))
        } catch (_: Exception) {
            a.compareTo(b)
        }
    }

    private suspend fun pushDirtyFolders(dao: FolderDao) {
        val dirtySnapshot = dao.getDirtyFolders()
        if (dirtySnapshot.isEmpty()) return
        val dataKey = vault.getOrCreateDataKey()

        for (item in dirtySnapshot) {
            val folder = dao.getFolderById(item.id) ?: continue
            if (folder.decryptFailed || folder.userId == null || !folder.dirty) continue

            val dto = RemoteFolderDto(
                id = folder.id,
                user_id = folder.userId,
                parent_id = folder.parentId,
                name = Envelope.encrypt(folder.name, dataKey),
                kind = folder.kind,
                depth = folder.depth,
                sort_order = folder.sortOrder,
                include_in_notes = folder.includeInNotes,
                group_by_date = folder.groupByDate,
                is_enabled = folder.isEnabled,
                created_at = folder.createdAt,
                updated_at = folder.updatedAt,
            )
            transport.upsertFolder(dto)

            runInDbTransaction {
                val current = dao.getFolderById(folder.id) ?: return@runInDbTransaction
                val unchangedInFlight =
                    current.updatedAt == folder.updatedAt &&
                        current.name == folder.name &&
                        current.sortOrder == folder.sortOrder &&
                        current.includeInNotes == folder.includeInNotes &&
                        current.groupByDate == folder.groupByDate &&
                        current.isEnabled == folder.isEnabled
                if (unchangedInFlight) {
                    dao.upsertFolder(
                        current.copy(
                            serverUpdatedAt = folder.updatedAt,
                            dirty = false,
                        ),
                    )
                } else {
                    dao.upsertFolder(current.copy(serverUpdatedAt = folder.updatedAt))
                }
                syncDao.clearIssue(folderIssueKey(folder.id))
            }
        }
    }

    private suspend fun pullAndReconcileFolders(dao: FolderDao) {
        val lastPullCursor = syncDao.getMeta(META_LAST_FOLDERS_PULL_CURSOR)
        val remoteFolders = transport.pullFolders(lastPullCursor)
        val dataKey = vault.getOrCreateDataKey()

        var allDecryptedCleanly = true
        var maxUpdatedAt: String? = lastPullCursor

        for (remote in remoteFolders) {
            val decryptedName = try {
                Envelope.decrypt(remote.name, dataKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isConnectivityError(e)) throw e
                null
            }

            val remoteTs = remote.updated_at ?: remote.created_at
            if (decryptedName == null) {
                allDecryptedCleanly = false
                recordIssue(
                    key = folderIssueKey(remote.id),
                    noteId = null,
                    message = "Folder could not be decrypted with this device's key.",
                )
                runInDbTransaction {
                    val existing = dao.getFolderById(remote.id)
                    if (existing == null) {
                        dao.upsertFolder(
                            FolderEntity(
                                id = remote.id,
                                userId = remote.user_id,
                                parentId = remote.parent_id,
                                name = "",
                                kind = remote.kind,
                                depth = remote.depth,
                                sortOrder = remote.sort_order,
                                includeInNotes = remote.include_in_notes,
                                groupByDate = remote.group_by_date,
                                isEnabled = remote.is_enabled,
                                createdAt = remote.created_at,
                                updatedAt = remoteTs,
                                serverUpdatedAt = remote.updated_at,
                                dirty = false,
                                decryptFailed = true,
                            ),
                        )
                    } else if (existing.decryptFailed || existing.name.isEmpty()) {
                        dao.upsertFolder(
                            existing.copy(
                                userId = remote.user_id ?: existing.userId,
                                parentId = remote.parent_id,
                                kind = remote.kind,
                                depth = remote.depth,
                                sortOrder = remote.sort_order,
                                includeInNotes = remote.include_in_notes,
                                groupByDate = remote.group_by_date,
                                isEnabled = remote.is_enabled,
                                updatedAt = remoteTs,
                                serverUpdatedAt = remote.updated_at,
                                dirty = false,
                                decryptFailed = true,
                            ),
                        )
                    } else {
                        // Never overwrite valid local plaintext folder name!
                        dao.upsertFolder(
                            existing.copy(
                                dirty = false,
                                decryptFailed = true,
                            ),
                        )
                    }
                }
                continue
            }

            if (remote.updated_at != null && (maxUpdatedAt == null || remote.updated_at > maxUpdatedAt!!)) {
                maxUpdatedAt = remote.updated_at
            }

            runInDbTransaction {
                val local = dao.getFolderById(remote.id)
                when {
                    local == null -> {
                        dao.upsertFolder(
                            FolderEntity(
                                id = remote.id,
                                userId = remote.user_id,
                                parentId = remote.parent_id,
                                name = decryptedName,
                                kind = remote.kind,
                                depth = remote.depth,
                                sortOrder = remote.sort_order,
                                includeInNotes = remote.include_in_notes,
                                groupByDate = remote.group_by_date,
                                isEnabled = remote.is_enabled,
                                createdAt = remote.created_at,
                                updatedAt = remoteTs,
                                serverUpdatedAt = remote.updated_at,
                                dirty = false,
                                decryptFailed = false,
                            ),
                        )
                        syncDao.clearIssue(folderIssueKey(remote.id))
                    }

                    !local.dirty -> {
                        if (local.decryptFailed || local.serverUpdatedAt != remote.updated_at) {
                            dao.upsertFolder(
                                local.copy(
                                    userId = remote.user_id,
                                    parentId = remote.parent_id,
                                    name = decryptedName,
                                    kind = remote.kind,
                                    depth = remote.depth,
                                    sortOrder = remote.sort_order,
                                    includeInNotes = remote.include_in_notes,
                                    groupByDate = remote.group_by_date,
                                    isEnabled = remote.is_enabled,
                                    createdAt = remote.created_at,
                                    updatedAt = remoteTs,
                                    serverUpdatedAt = remote.updated_at,
                                    dirty = false,
                                    decryptFailed = false,
                                ),
                            )
                            syncDao.clearIssue(folderIssueKey(remote.id))
                        }
                    }

                    else -> {
                        if (remoteTs > local.updatedAt) {
                            dao.upsertFolder(
                                local.copy(
                                    userId = remote.user_id ?: local.userId,
                                    parentId = remote.parent_id,
                                    name = decryptedName,
                                    kind = remote.kind,
                                    depth = remote.depth,
                                    sortOrder = remote.sort_order,
                                    includeInNotes = remote.include_in_notes,
                                    groupByDate = remote.group_by_date,
                                    isEnabled = remote.is_enabled,
                                    updatedAt = remoteTs,
                                    serverUpdatedAt = remote.updated_at,
                                    dirty = false,
                                    decryptFailed = false,
                                ),
                            )
                            syncDao.clearIssue(folderIssueKey(remote.id))
                        } else {
                            dao.upsertFolder(
                                local.copy(
                                    userId = remote.user_id ?: local.userId,
                                    serverUpdatedAt = remote.updated_at,
                                    decryptFailed = false,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // Reconcile remote hard-deleted folders and clear folder_id on local notes in vanished folders.
        val remoteFolderIds = transport.pullAllFolderIds()
        for (localFolderId in dao.getAllFolderIds()) {
            if (localFolderId in remoteFolderIds) continue
            runInDbTransaction {
                val localFolder = dao.getFolderById(localFolderId) ?: return@runInDbTransaction
                val isCleanSyncedAndOwned =
                    localFolder.userId != null && !localFolder.dirty && !localFolder.decryptFailed
                if (isCleanSyncedAndOwned) {
                    for (note in noteDao.getNotesInFolders(listOf(localFolderId))) {
                        noteDao.upsertNote(note.copy(folderId = null))
                    }
                    dao.deleteByIds(listOf(localFolderId))
                    syncDao.clearIssue(folderIssueKey(localFolderId))
                }
            }
        }

        if (allDecryptedCleanly && maxUpdatedAt != null) {
            syncDao.setMeta(
                SyncMetaEntity(
                    key = META_LAST_FOLDERS_PULL_CURSOR,
                    value = maxUpdatedAt!!,
                ),
            )
        }
    }

    private suspend fun pushDirtyNotes() {
        val dirtySnapshot = noteDao.getDirtyNotes()
        for (item in dirtySnapshot) {
            val note = noteDao.getNoteById(item.id) ?: continue
            // NEVER overwrite unreadable notes or leak unclaimed pre-sign-in notes.
            if (note.decryptFailed) continue
            if (note.userId == null) continue

            val dirtyCols = DirtyColumns.decode(note.dirtyColumns)
            if (dirtyCols.isEmpty()) continue

            // Fast path: metadata-only PATCH (never touches body or title!)
            if (DirtyColumns.isMetadataOnly(dirtyCols) && NoteColumn.TITLE !in dirtyCols) {
                val metaFields = buildMetadataOnlyFields(note, dirtyCols)
                val updatedOnServer = transport.patchNoteColumns(note.id, metaFields)
                if (updatedOnServer) {
                    runInDbTransaction {
                        val current = noteDao.getNoteById(note.id) ?: return@runInDbTransaction
                        val unchangedWhileInFlight =
                            current.updatedAt == note.updatedAt && current.dirtyColumns == note.dirtyColumns
                        if (unchangedWhileInFlight) {
                            noteDao.upsertNote(
                                current.copy(
                                    serverUpdatedAt = note.updatedAt,
                                    dirtyColumns = "",
                                    syncState = SyncState.CLEAN,
                                ),
                            )
                        } else {
                            noteDao.upsertNote(current.copy(serverUpdatedAt = note.updatedAt))
                        }
                        syncDao.clearIssue(noteIssueKey(note.id))
                    }
                    continue
                }
                // Server returned false (row does not exist server-side yet) -> fall through to full insert/CAS loop.
            }

            pushNoteBodyWithCas(note.id)
        }
    }

    private suspend fun pushNoteBodyWithCas(noteId: String) {
        var succeeded = false
        for (attempt in 0 until UPLOAD_CAS_ATTEMPTS) {
            val localAtStart = noteDao.getNoteById(noteId) ?: return
            if (localAtStart.decryptFailed || localAtStart.userId == null) return
            val dirtyCols = DirtyColumns.decode(localAtStart.dirtyColumns)
            if (dirtyCols.isEmpty()) return

            val dataKey = vault.getOrCreateDataKey()
            val remote = transport.fetchNoteForMerge(noteId)

            if (remote == null) {
                val dto = RemoteNoteDto(
                    id = localAtStart.id,
                    user_id = localAtStart.userId,
                    body = Envelope.encrypt(localAtStart.bodyHtml, dataKey),
                    title = Envelope.encrypt(localAtStart.title, dataKey),
                    created_at = localAtStart.createdAt,
                    updated_at = localAtStart.updatedAt,
                    is_trashed = localAtStart.isTrashed,
                    trashed_at = localAtStart.trashedAt,
                    is_pinned = localAtStart.isPinned,
                    folder_id = localAtStart.folderId,
                    is_hidden_from_api = localAtStart.isHiddenFromApi,
                )
                try {
                    transport.insertNote(dto)
                } catch (e: SupabaseHttpException) {
                    if (e.isDuplicateKey) continue
                    throw e
                }

                runInDbTransaction {
                    applyWriteBackAfterConfirmedUpload(
                        localAtStart = localAtStart,
                        uploadedBodyHtml = localAtStart.bodyHtml,
                        serverUpdatedAt = localAtStart.updatedAt,
                        uploadOutcome = UploadOutcome.CLEAN,
                    )
                    syncDao.setSyncBase(
                        NoteSyncBaseEntity(
                            noteId = localAtStart.id,
                            bodyHtml = localAtStart.bodyHtml,
                            updatedAt = localAtStart.updatedAt,
                        ),
                    )
                }
                succeeded = true
                break
            }

            val remotePlain = try {
                Envelope.decrypt(remote.body, dataKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isConnectivityError(e)) throw e
                recordIssue(
                    key = noteIssueKey(noteId),
                    noteId = noteId,
                    message = "Cannot merge note: remote content could not be decrypted.",
                )
                // Abort without overwriting remote ciphertext or local plaintext.
                return
            }

            val ancestor = syncDao.getSyncBase(noteId)?.bodyHtml
            val plan = NoteMerger.planUpload(
                ancestor = ancestor,
                local = localAtStart.bodyHtml,
                server = remotePlain,
            )
            val mergedTitle = if (plan.body == localAtStart.bodyHtml) {
                localAtStart.title
            } else {
                HtmlCodec.parseTitleAndSnippet(plan.body).title
            }

            val remoteUpdatedAt = remote.updated_at
            val effectiveUpdatedAt = when {
                remoteUpdatedAt == null -> localAtStart.updatedAt
                compareIsoTimestamps(localAtStart.updatedAt, remoteUpdatedAt) > 0 -> localAtStart.updatedAt
                plan.body == remotePlain -> remoteUpdatedAt
                else -> advanceTimestampPast(remoteUpdatedAt)
            }

            val patchFields = buildBodyPatchFields(
                note = localAtStart,
                dirtyCols = dirtyCols,
                encryptedBody = Envelope.encrypt(plan.body, dataKey),
                encryptedTitle = Envelope.encrypt(mergedTitle, dataKey),
                effectiveUpdatedAt = effectiveUpdatedAt,
            )

            val patched = transport.patchNoteConditional(
                noteId = noteId,
                fields = patchFields,
                expectedUpdatedAt = remote.updated_at,
            )
            if (!patched) {
                // Another device wrote concurrently; re-read and re-merge.
                continue
            }

            runInDbTransaction {
                applyWriteBackAfterConfirmedUpload(
                    localAtStart = localAtStart,
                    uploadedBodyHtml = plan.body,
                    serverUpdatedAt = effectiveUpdatedAt,
                    uploadOutcome = plan.outcome,
                )
                syncDao.setSyncBase(
                    NoteSyncBaseEntity(
                        noteId = noteId,
                        bodyHtml = plan.body,
                        updatedAt = effectiveUpdatedAt,
                    ),
                )
            }
            succeeded = true
            break
        }

        if (!succeeded) {
            val msg = "Note $noteId kept changing on the server during upload; will retry"
            recordIssue(
                key = noteIssueKey(noteId),
                noteId = noteId,
                message = msg,
            )
            throw IllegalStateException(msg)
        }
    }

    private suspend fun applyWriteBackAfterConfirmedUpload(
        localAtStart: NoteEntity,
        uploadedBodyHtml: String,
        serverUpdatedAt: String,
        uploadOutcome: UploadOutcome,
    ) {
        val rowNow = noteDao.getNoteById(localAtStart.id) ?: return
        val wb = NoteMerger.writeBackLocal(
            readAtStart = localAtStart.bodyHtml,
            rowNow = rowNow.bodyHtml,
            merged = uploadedBodyHtml,
        )

        val typedMidFlight = rowNow.bodyHtml != localAtStart.bodyHtml
        val finalBody = wb.body ?: rowNow.bodyHtml
        val parsed = HtmlCodec.parseTitleAndSnippet(finalBody)
        val finalPlain = HtmlCodec.toPlainText(finalBody)

        val remainingDirty = LinkedHashSet<NoteColumn>()
        if (typedMidFlight && finalBody != uploadedBodyHtml) {
            remainingDirty.add(NoteColumn.BODY)
            remainingDirty.add(NoteColumn.TITLE)
            remainingDirty.add(NoteColumn.UPDATED_AT)
        }
        if (rowNow.isPinned != localAtStart.isPinned) {
            remainingDirty.add(NoteColumn.IS_PINNED)
            remainingDirty.add(NoteColumn.UPDATED_AT)
        }
        if (rowNow.isTrashed != localAtStart.isTrashed || rowNow.trashedAt != localAtStart.trashedAt) {
            remainingDirty.add(NoteColumn.IS_TRASHED)
            remainingDirty.add(NoteColumn.TRASHED_AT)
            remainingDirty.add(NoteColumn.UPDATED_AT)
        }
        if (rowNow.folderId != localAtStart.folderId) {
            remainingDirty.add(NoteColumn.FOLDER_ID)
            remainingDirty.add(NoteColumn.UPDATED_AT)
        }
        if (rowNow.isHiddenFromApi != localAtStart.isHiddenFromApi) {
            remainingDirty.add(NoteColumn.IS_HIDDEN_FROM_API)
            remainingDirty.add(NoteColumn.UPDATED_AT)
        }

        val nextUpdatedAt = if (remainingDirty.isNotEmpty() && compareIsoTimestamps(rowNow.updatedAt, serverUpdatedAt) > 0) {
            rowNow.updatedAt
        } else {
            serverUpdatedAt
        }

        noteDao.upsertNote(
            rowNow.copy(
                title = parsed.title,
                snippet = parsed.snippet,
                bodyHtml = finalBody,
                bodyPlain = finalPlain,
                updatedAt = nextUpdatedAt,
                serverUpdatedAt = serverUpdatedAt,
                dirtyColumns = DirtyColumns.encode(remainingDirty),
                syncState = if (remainingDirty.isEmpty()) SyncState.CLEAN else SyncState.DIRTY,
            ),
        )

        when {
            uploadOutcome == UploadOutcome.OVERWROTE || wb.outcome == UploadOutcome.OVERWROTE -> {
                recordIssue(
                    key = noteIssueKey(localAtStart.id),
                    noteId = localAtStart.id,
                    message = OVERWROTE_ISSUE_MESSAGE,
                )
            }
            uploadOutcome == UploadOutcome.PARTIAL || wb.outcome == UploadOutcome.PARTIAL -> {
                recordIssue(
                    key = noteIssueKey(localAtStart.id),
                    noteId = localAtStart.id,
                    message = PARTIAL_MERGE_ISSUE_MESSAGE,
                )
            }
            else -> syncDao.clearIssue(noteIssueKey(localAtStart.id))
        }
    }

    private suspend fun pullAndReconcileNotes() {
        val lastPullCursor = syncDao.getMeta(META_LAST_PULL_CURSOR)
        val remoteNotes = transport.pullNotes(lastPullCursor)
        val dataKey = vault.getOrCreateDataKey()

        var allDecryptedCleanly = true
        var maxUpdatedAt: String? = lastPullCursor

        for (remote in remoteNotes) {
            val decrypted = try {
                val plainBody = Envelope.decrypt(remote.body, dataKey)
                val plainTitle = if (remote.title.isNotEmpty()) {
                    Envelope.decrypt(remote.title, dataKey)
                } else {
                    HtmlCodec.parseTitleAndSnippet(plainBody).title
                }
                plainBody to plainTitle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isConnectivityError(e)) throw e
                null
            }

            if (decrypted == null) {
                allDecryptedCleanly = false
                recordIssue(
                    key = noteIssueKey(remote.id),
                    noteId = remote.id,
                    message = "Note could not be decrypted with this device's key.",
                )
                runInDbTransaction {
                    val existing = noteDao.getNoteById(remote.id)
                    val remoteTs = remote.updated_at ?: remote.created_at
                    if (existing == null) {
                        noteDao.upsertNote(
                            NoteEntity(
                                id = remote.id,
                                userId = remote.user_id,
                                title = "",
                                snippet = "",
                                bodyHtml = "",
                                bodyPlain = "",
                                folderId = remote.folder_id,
                                isPinned = remote.is_pinned,
                                isTrashed = remote.is_trashed,
                                trashedAt = remote.trashed_at,
                                isHiddenFromApi = remote.is_hidden_from_api,
                                createdAt = remote.created_at,
                                updatedAt = remoteTs,
                                serverUpdatedAt = remote.updated_at,
                                dirtyColumns = "",
                                syncState = SyncState.DECRYPT_FAILED,
                                decryptFailed = true,
                            ),
                        )
                    } else if (existing.decryptFailed || existing.bodyHtml.isEmpty()) {
                        noteDao.upsertNote(
                            existing.copy(
                                userId = remote.user_id ?: existing.userId,
                                folderId = remote.folder_id,
                                isPinned = remote.is_pinned,
                                isTrashed = remote.is_trashed,
                                trashedAt = remote.trashed_at,
                                isHiddenFromApi = remote.is_hidden_from_api,
                                updatedAt = remoteTs,
                                serverUpdatedAt = remote.updated_at,
                                syncState = SyncState.DECRYPT_FAILED,
                                decryptFailed = true,
                            ),
                        )
                    } else {
                        // NEVER overwrite valid local plaintext if we already have one!
                        noteDao.upsertNote(
                            existing.copy(
                                syncState = SyncState.DECRYPT_FAILED,
                                decryptFailed = true,
                            ),
                        )
                    }
                }
                continue
            }

            val (remoteBodyHtml, remoteTitle) = decrypted
            if (remote.updated_at != null && (maxUpdatedAt == null || remote.updated_at > maxUpdatedAt!!)) {
                maxUpdatedAt = remote.updated_at
            }

            val parsed = HtmlCodec.parseTitleAndSnippet(remoteBodyHtml)
            val resolvedTitle = remoteTitle.ifEmpty { parsed.title }
            val plainText = HtmlCodec.toPlainText(remoteBodyHtml)
            val remoteTs = remote.updated_at ?: remote.created_at

            runInDbTransaction {
                val local = noteDao.getNoteById(remote.id)
                when {
                    local == null -> {
                        noteDao.upsertNote(
                            NoteEntity(
                                id = remote.id,
                                userId = remote.user_id,
                                title = resolvedTitle,
                                snippet = parsed.snippet,
                                bodyHtml = remoteBodyHtml,
                                bodyPlain = plainText,
                                folderId = remote.folder_id,
                                isPinned = remote.is_pinned,
                                isTrashed = remote.is_trashed,
                                trashedAt = remote.trashed_at,
                                isHiddenFromApi = remote.is_hidden_from_api,
                                createdAt = remote.created_at,
                                updatedAt = remoteTs,
                                serverUpdatedAt = remote.updated_at,
                                dirtyColumns = "",
                                syncState = SyncState.CLEAN,
                                decryptFailed = false,
                            ),
                        )
                        syncDao.setSyncBase(
                            NoteSyncBaseEntity(
                                noteId = remote.id,
                                bodyHtml = remoteBodyHtml,
                                updatedAt = remoteTs,
                            ),
                        )
                        syncDao.clearIssue(noteIssueKey(remote.id))
                    }

                    local.dirtyColumns.isEmpty() -> {
                        if (local.decryptFailed || local.serverUpdatedAt != remote.updated_at) {
                            noteDao.upsertNote(
                                local.copy(
                                    userId = remote.user_id,
                                    title = resolvedTitle,
                                    snippet = parsed.snippet,
                                    bodyHtml = remoteBodyHtml,
                                    bodyPlain = plainText,
                                    folderId = remote.folder_id,
                                    isPinned = remote.is_pinned,
                                    isTrashed = remote.is_trashed,
                                    trashedAt = remote.trashed_at,
                                    isHiddenFromApi = remote.is_hidden_from_api,
                                    createdAt = remote.created_at,
                                    updatedAt = remoteTs,
                                    serverUpdatedAt = remote.updated_at,
                                    dirtyColumns = "",
                                    syncState = SyncState.CLEAN,
                                    decryptFailed = false,
                                ),
                            )
                            syncDao.setSyncBase(
                                NoteSyncBaseEntity(
                                    noteId = remote.id,
                                    bodyHtml = remoteBodyHtml,
                                    updatedAt = remoteTs,
                                ),
                            )
                            syncDao.clearIssue(noteIssueKey(remote.id))
                        }
                    }

                    else -> {
                        mergeIncomingIntoDirtyLocal(
                            local = local,
                            remote = remote,
                            remoteBodyHtml = remoteBodyHtml,
                            remoteTitle = resolvedTitle,
                            remoteSnippet = parsed.snippet,
                            remotePlain = plainText,
                            remoteTs = remoteTs,
                        )
                    }
                }
            }
        }

        // Reconcile remote hard deletes: delete local clean owned notes missing from server IDs.
        val remoteIds = transport.pullAllNoteIds()
        for (localId in noteDao.getAllLocalIds()) {
            if (localId in remoteIds) continue
            runInDbTransaction {
                val local = noteDao.getNoteById(localId) ?: return@runInDbTransaction
                val isCleanSyncedAndOwned =
                    local.userId != null &&
                        local.dirtyColumns.isEmpty() &&
                        local.syncState == SyncState.CLEAN &&
                        !local.decryptFailed
                if (isCleanSyncedAndOwned && noteDao.voiceDraft(localId) == null) {
                    noteDao.deleteById(localId)
                    syncDao.clearSyncBase(localId)
                    syncDao.clearIssue(noteIssueKey(localId))
                }
            }
        }

        if (allDecryptedCleanly && maxUpdatedAt != null) {
            syncDao.setMeta(SyncMetaEntity(key = META_LAST_PULL_CURSOR, value = maxUpdatedAt!!))
        }
    }

    private suspend fun mergeIncomingIntoDirtyLocal(
        local: NoteEntity,
        remote: RemoteNoteDto,
        remoteBodyHtml: String,
        remoteTitle: String,
        remoteSnippet: String,
        remotePlain: String,
        remoteTs: String,
    ) {
        val dirtyCols = DirtyColumns.decode(local.dirtyColumns)
        val hasAll = NoteColumn.ALL in dirtyCols

        val (mergedBody, mergedTitle, mergedSnippet, mergedPlain) = if (DirtyColumns.changesBody(dirtyCols)) {
            val ancestor = syncDao.getSyncBase(remote.id)?.bodyHtml
            val plan = NoteMerger.planUpload(
                ancestor = ancestor,
                local = local.bodyHtml,
                server = remoteBodyHtml,
            )
            val p = HtmlCodec.parseTitleAndSnippet(plan.body)
            Quadruple(plan.body, p.title, p.snippet, HtmlCodec.toPlainText(plan.body))
        } else {
            Quadruple(remoteBodyHtml, remoteTitle, remoteSnippet, remotePlain)
        }

        val mergedPinned = if (hasAll || NoteColumn.IS_PINNED in dirtyCols) local.isPinned else remote.is_pinned
        val mergedTrashed = if (hasAll || NoteColumn.IS_TRASHED in dirtyCols) local.isTrashed else remote.is_trashed
        val mergedTrashedAt =
            if (hasAll || NoteColumn.TRASHED_AT in dirtyCols || NoteColumn.IS_TRASHED in dirtyCols) {
                local.trashedAt
            } else {
                remote.trashed_at
            }
        val mergedFolderId = if (hasAll || NoteColumn.FOLDER_ID in dirtyCols) local.folderId else remote.folder_id
        val mergedHidden =
            if (hasAll || NoteColumn.IS_HIDDEN_FROM_API in dirtyCols) {
                local.isHiddenFromApi
            } else {
                remote.is_hidden_from_api
            }

        val stillDirty = LinkedHashSet<NoteColumn>()
        if (mergedBody != remoteBodyHtml) {
            stillDirty.add(NoteColumn.BODY)
            stillDirty.add(NoteColumn.TITLE)
            stillDirty.add(NoteColumn.UPDATED_AT)
        }
        if (mergedPinned != remote.is_pinned) {
            stillDirty.add(NoteColumn.IS_PINNED)
            stillDirty.add(NoteColumn.UPDATED_AT)
        }
        if (mergedTrashed != remote.is_trashed || mergedTrashedAt != remote.trashed_at) {
            stillDirty.add(NoteColumn.IS_TRASHED)
            stillDirty.add(NoteColumn.TRASHED_AT)
            stillDirty.add(NoteColumn.UPDATED_AT)
        }
        if (mergedFolderId != remote.folder_id) {
            stillDirty.add(NoteColumn.FOLDER_ID)
            stillDirty.add(NoteColumn.UPDATED_AT)
        }
        if (mergedHidden != remote.is_hidden_from_api) {
            stillDirty.add(NoteColumn.IS_HIDDEN_FROM_API)
            stillDirty.add(NoteColumn.UPDATED_AT)
        }

        val nextUpdatedAt = if (stillDirty.isEmpty()) remoteTs else maxOf(local.updatedAt, remoteTs, Comparator(::compareIsoTimestamps))

        noteDao.upsertNote(
            local.copy(
                userId = remote.user_id ?: local.userId,
                title = mergedTitle,
                snippet = mergedSnippet,
                bodyHtml = mergedBody,
                bodyPlain = mergedPlain,
                folderId = mergedFolderId,
                isPinned = mergedPinned,
                isTrashed = mergedTrashed,
                trashedAt = mergedTrashedAt,
                isHiddenFromApi = mergedHidden,
                updatedAt = nextUpdatedAt,
                serverUpdatedAt = remote.updated_at,
                dirtyColumns = DirtyColumns.encode(stillDirty),
                syncState = if (stillDirty.isEmpty()) SyncState.CLEAN else SyncState.DIRTY,
                decryptFailed = false,
            ),
        )
        syncDao.setSyncBase(
            NoteSyncBaseEntity(
                noteId = remote.id,
                bodyHtml = remoteBodyHtml,
                updatedAt = remoteTs,
            ),
        )
    }

    private fun buildMetadataOnlyFields(
        note: NoteEntity,
        dirtyCols: Set<NoteColumn>,
    ): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        if (NoteColumn.IS_PINNED in dirtyCols) out["is_pinned"] = note.isPinned
        if (NoteColumn.IS_TRASHED in dirtyCols) out["is_trashed"] = note.isTrashed
        if (NoteColumn.TRASHED_AT in dirtyCols) out["trashed_at"] = note.trashedAt
        if (NoteColumn.FOLDER_ID in dirtyCols) out["folder_id"] = note.folderId
        if (NoteColumn.IS_HIDDEN_FROM_API in dirtyCols) out["is_hidden_from_api"] = note.isHiddenFromApi
        out["updated_at"] = note.updatedAt
        return out
    }

    private fun buildBodyPatchFields(
        note: NoteEntity,
        dirtyCols: Set<NoteColumn>,
        encryptedBody: String,
        encryptedTitle: String,
        effectiveUpdatedAt: String,
    ): Map<String, Any?> {
        val hasAll = NoteColumn.ALL in dirtyCols
        val out = LinkedHashMap<String, Any?>()
        out["body"] = encryptedBody
        out["title"] = encryptedTitle
        out["updated_at"] = effectiveUpdatedAt
        if (hasAll || NoteColumn.IS_PINNED in dirtyCols) out["is_pinned"] = note.isPinned
        if (hasAll || NoteColumn.IS_TRASHED in dirtyCols) out["is_trashed"] = note.isTrashed
        if (hasAll || NoteColumn.TRASHED_AT in dirtyCols) out["trashed_at"] = note.trashedAt
        if (hasAll || NoteColumn.FOLDER_ID in dirtyCols) out["folder_id"] = note.folderId
        if (hasAll || NoteColumn.IS_HIDDEN_FROM_API in dirtyCols) out["is_hidden_from_api"] = note.isHiddenFromApi
        return out
    }

    private fun advanceTimestampPast(remoteUpdatedAt: String): String {
        val now = nowIsoProvider()
        if (compareIsoTimestamps(now, remoteUpdatedAt) > 0) return now
        return try {
            Instant.parse(remoteUpdatedAt).plusMillis(1).toString()
        } catch (_: Exception) {
            now
        }
    }

    private suspend fun recordIssue(
        key: String,
        noteId: String?,
        message: String,
    ) {
        val now = nowIsoProvider()
        val existing = syncDao.getIssue(key)
        val firstOccurredAt = existing?.firstOccurredAt?.takeIf { it.isNotBlank() }
            ?: existing?.occurredAt
            ?: now
        val occurrences = (existing?.occurrences ?: 0) + 1
        syncDao.upsertIssue(
            SyncIssueEntity(
                key = key,
                noteId = noteId,
                message = message,
                occurredAt = now,
                occurrences = occurrences,
                firstOccurredAt = firstOccurredAt,
            ),
        )
    }

    private suspend fun <T> runInDbTransaction(block: suspend () -> T): T {
        val db = database
        return if (db != null) db.withTransaction { block() } else block()
    }

    private data class Quadruple(
        val body: String,
        val title: String,
        val snippet: String,
        val plain: String,
    )

    companion object {
        const val UPLOAD_CAS_ATTEMPTS: Int = 4
        const val META_LAST_PULL_CURSOR: String = "last_pull_cursor"
        const val META_LAST_FOLDERS_PULL_CURSOR: String = "last_folders_pull_cursor"
        const val APP_SYNC_ISSUE_KEY: String = "app:sync"
        const val DEFAULT_TRASH_RETENTION_DAYS: Long = 30L
        private const val SECONDS_PER_DAY: Long = 86_400L

        const val OVERWROTE_ISSUE_MESSAGE: String =
            "This note was changed on two devices at once and the changes could not be combined, " +
                "so this device's version was kept. Changes made on the other device at the same time were not."

        const val PARTIAL_MERGE_ISSUE_MESSAGE: String =
            "Some offline edits to this note could not be merged with changes from another device."

        fun noteIssueKey(noteId: String): String = "note:$noteId"

        fun folderIssueKey(folderId: String): String = "folder:$folderId"

        internal fun isConnectivityError(t: Throwable): Boolean {
            val visited = HashSet<Throwable>(4)
            var current: Throwable? = t
            while (current != null && visited.add(current)) {
                if (current is IOException) return true
                current = current.cause
            }
            return false
        }
    }
}
