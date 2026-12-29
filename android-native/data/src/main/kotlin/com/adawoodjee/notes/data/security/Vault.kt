package com.adawoodjee.notes.data.security

import com.adawoodjee.notes.core.crypto.Keys
import kotlinx.serialization.Serializable

@Serializable
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String?,
)

interface Vault {
    fun getOrCreateDbPassphrase(): ByteArray
    fun getOrCreateDataKey(): ByteArray
    fun hasAdoptedAccountKey(): Boolean
    fun setDataKey(key: ByteArray, adoptedForAccount: Boolean)
    fun getSession(): AuthSession?
    fun setSession(session: AuthSession?)
    fun clearSessionAndAccountKey()
}

/**
 * Thread-safe in-memory [Vault] implementation for JVM/Robolectric tests and isolated sessions.
 */
class InMemoryVault : Vault {
    private var dbPassphrase: ByteArray? = null
    private var dataKey: ByteArray? = null
    private var adoptedAccountKey: Boolean = false
    private var session: AuthSession? = null

    @Synchronized
    override fun getOrCreateDbPassphrase(): ByteArray {
        val existing = dbPassphrase
        if (existing != null) return existing.copyOf()
        val created = Keys.generateDeviceKey()
        dbPassphrase = created
        return created.copyOf()
    }

    @Synchronized
    override fun getOrCreateDataKey(): ByteArray {
        val existing = dataKey
        if (existing != null) return existing.copyOf()
        val created = Keys.generateDataKey()
        dataKey = created
        return created.copyOf()
    }

    @Synchronized
    override fun hasAdoptedAccountKey(): Boolean = adoptedAccountKey

    @Synchronized
    override fun setDataKey(key: ByteArray, adoptedForAccount: Boolean) {
        require(key.size == Keys.KEY_BYTES) { "Expected a ${Keys.KEY_BYTES}-byte data key, got ${key.size}" }
        dataKey = key.copyOf()
        adoptedAccountKey = adoptedForAccount
    }

    @Synchronized
    override fun getSession(): AuthSession? = session

    @Synchronized
    override fun setSession(session: AuthSession?) {
        this.session = session
    }

    @Synchronized
    override fun clearSessionAndAccountKey() {
        session = null
        adoptedAccountKey = false
        dataKey?.fill(0)
        dataKey = null
    }
}
