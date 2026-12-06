package en.cycle.core.data

import en.cycle.core.data.datastore.SyncDataStore
import en.cycle.core.data.datastore.UserPreferencesDataStore
import en.cycle.core.data.local.CycleDatabase
import en.cycle.core.network.auth.SyncCredentialStore
import en.cycle.core.network.crypto.DuoKeyStore
import en.cycle.core.data.security.PinCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Executes a complete, GDPR-compliant local wipe of all user health records,
 * settings, sync metadata, and cryptographic credentials stored on device.
 */
@Singleton
class LocalDataPurgeManager @Inject constructor(
    private val database: CycleDatabase,
    private val userPreferencesDataStore: UserPreferencesDataStore,
    private val syncDataStore: SyncDataStore,
    private val syncCredentialStore: SyncCredentialStore,
    private val duoKeyStore: DuoKeyStore,
    private val pinCryptoManager: PinCryptoManager
) {
    suspend fun purgeAllLocalData(): Boolean {
        withContext(Dispatchers.IO) {
            database.clearAllTables()
        }
        userPreferencesDataStore.clear()
        syncDataStore.clear()
        val credentialsCleared = runCatching { syncCredentialStore.clearTracked() }.getOrDefault(false)
        val duoCleared = runCatching { duoKeyStore.clearTracked() }.getOrDefault(false)
        val pinCleared = runCatching { pinCryptoManager.clearPinTracked() }.getOrDefault(false)
        return credentialsCleared && duoCleared && pinCleared
    }
}
