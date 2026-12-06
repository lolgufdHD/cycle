package en.cycle.app.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import en.cycle.app.BuildConfig
import en.cycle.core.data.datastore.SyncDataStore
import en.cycle.core.data.local.BiomarkerDao
import en.cycle.core.data.local.CycleDatabase
import en.cycle.core.data.local.DailyEntryDao
import en.cycle.core.data.local.SyncStateDao
import en.cycle.core.data.local.SymptomDao
import en.cycle.core.data.repository.CycleRepository
import en.cycle.core.network.FolicularApiClient
import en.cycle.core.network.OkHttpFolicularApiClient
import en.cycle.core.network.auth.EncryptedSyncCredentialStore
import en.cycle.core.network.auth.SyncCredentialStore
import en.cycle.core.network.crypto.RecordSealer
import en.cycle.core.network.sync.AccountUpgradeManager
import en.cycle.core.network.sync.CycleSyncEngine
import en.cycle.core.network.sync.DataStoreRevisionWatermarkStore
import en.cycle.core.network.sync.DataStoreSyncCursorStore
import en.cycle.core.network.sync.FolicularApiClientFactory
import en.cycle.core.network.sync.RevisionWatermarkStore
import en.cycle.core.network.sync.SyncCursorStore
import en.cycle.core.network.sync.SyncLock
import en.cycle.core.network.sync.SyncRevisionClock
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

/**
 * Default folicular base URL for online sync, per build type: the debug/dev
 * build targets the local trial server (emulator loopback), the release build
 * targets the production API over HTTPS. Overridable at runtime in Settings
 * (debug only).
 */
private val DEFAULT_SYNC_BASE_URL: String = BuildConfig.SYNC_BASE_URL

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {

    @Binds
    @Singleton
    abstract fun bindSyncCredentialStore(
        impl: EncryptedSyncCredentialStore
    ): SyncCredentialStore

    companion object {

        @Provides
        @Singleton
        fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        @Provides
        @Singleton
        fun provideFolicularApiClientFactory(
            okHttpClient: OkHttpClient
        ): FolicularApiClientFactory = FolicularApiClientFactory { baseUrl ->
            OkHttpFolicularApiClient(baseUrl, okHttpClient)
        }

        @Provides
        @Singleton
        fun provideSyncCursorStore(syncDataStore: SyncDataStore): SyncCursorStore =
            DataStoreSyncCursorStore(syncDataStore, DEFAULT_SYNC_BASE_URL)

        @Provides
        @Singleton
        fun provideRevisionWatermarkStore(syncDataStore: SyncDataStore): RevisionWatermarkStore =
            DataStoreRevisionWatermarkStore(syncDataStore)

        @Provides
        @Singleton
        fun provideCycleSyncEngine(
            cycleRepository: CycleRepository,
            syncStateDao: SyncStateDao,
            dailyEntryDao: DailyEntryDao,
            symptomDao: SymptomDao,
            biomarkerDao: BiomarkerDao,
            credentialStore: SyncCredentialStore,
            apiClientFactory: FolicularApiClientFactory,
            cursorStore: SyncCursorStore,
            recordSealer: RecordSealer,
            database: CycleDatabase,
            revisionClock: SyncRevisionClock,
            syncLock: SyncLock
        ): CycleSyncEngine = CycleSyncEngine(
            cycleRepository = cycleRepository,
            syncStateDao = syncStateDao,
            dailyEntryDao = dailyEntryDao,
            symptomDao = symptomDao,
            biomarkerDao = biomarkerDao,
            credentialStore = credentialStore,
            apiClientFactory = apiClientFactory,
            cursorStore = cursorStore,
            recordSealer = recordSealer,
            database = database,
            revisionClock = revisionClock,
            syncLock = syncLock
        )
    }
}
