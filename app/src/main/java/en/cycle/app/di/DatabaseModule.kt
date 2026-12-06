package en.cycle.app.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import en.cycle.core.data.local.BiomarkerDao
import en.cycle.core.data.local.CycleDao
import en.cycle.core.data.local.DailyEntryDao
import en.cycle.core.data.local.DuoWidgetCacheDao
import en.cycle.core.data.local.CycleDatabase
import en.cycle.core.data.local.SyncStateDao
import en.cycle.core.data.local.SymptomDao
import en.cycle.core.data.local.UserProfileDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideCycleDatabase(
        @ApplicationContext context: Context
    ): CycleDatabase {
        return Room.databaseBuilder(
            context,
            CycleDatabase::class.java,
            "cycle.db"
        ).addMigrations(
                CycleDatabase.MIGRATION_1_2,
                CycleDatabase.MIGRATION_2_3,
                CycleDatabase.MIGRATION_3_4,
                CycleDatabase.MIGRATION_4_5,
                CycleDatabase.MIGRATION_5_6,
                CycleDatabase.MIGRATION_6_7,
                CycleDatabase.MIGRATION_7_8,
                CycleDatabase.MIGRATION_8_9
            ).build()
    }

    @Provides
    @Singleton
    fun provideCycleDao(database: CycleDatabase): CycleDao {
        return database.cycleDao()
    }

    @Provides
    @Singleton
    fun provideSyncStateDao(database: CycleDatabase): SyncStateDao {
        return database.syncStateDao()
    }

    @Provides
    @Singleton
    fun provideDailyEntryDao(database: CycleDatabase): DailyEntryDao {
        return database.dailyEntryDao()
    }

    @Provides
    @Singleton
    fun provideDuoWidgetCacheDao(database: CycleDatabase): DuoWidgetCacheDao {
        return database.duoWidgetCacheDao()
    }

    @Provides
    @Singleton
    fun provideSymptomDao(database: CycleDatabase): SymptomDao {
        return database.symptomDao()
    }

    @Provides
    @Singleton
    fun provideUserProfileDao(database: CycleDatabase): UserProfileDao {
        return database.userProfileDao()
    }

    @Provides
    @Singleton
    fun provideBiomarkerDao(database: CycleDatabase): BiomarkerDao {
        return database.biomarkerDao()
    }
}
