package en.cycle.app.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import en.cycle.core.data.seed.TestDataSeeder
import en.cycle.core.data.seed.TestDataSeederImpl
import en.cycle.core.data.datastore.UserPreferencesDataStore
import en.cycle.core.data.repository.BiomarkerRepository
import en.cycle.core.data.repository.BiomarkerRepositoryImpl
import en.cycle.core.data.repository.CycleRepository
import en.cycle.core.data.repository.CycleRepositoryImpl
import en.cycle.core.data.repository.DailyEntryRepository
import en.cycle.core.data.repository.DailyEntryRepositoryImpl
import en.cycle.core.data.repository.SymptomRepository
import en.cycle.core.data.repository.SymptomRepositoryImpl
import en.cycle.core.data.repository.UserRepository
import en.cycle.core.data.repository.UserRepositoryImpl
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindCycleRepository(
        cycleRepositoryImpl: CycleRepositoryImpl
    ): CycleRepository

    @Binds
    @Singleton
    abstract fun bindDailyEntryRepository(
        dailyEntryRepositoryImpl: DailyEntryRepositoryImpl
    ): DailyEntryRepository

    @Binds
    @Singleton
    abstract fun bindBiomarkerRepository(
        biomarkerRepositoryImpl: BiomarkerRepositoryImpl
    ): BiomarkerRepository

    @Binds
    @Singleton
    abstract fun bindSymptomRepository(
        symptomRepositoryImpl: SymptomRepositoryImpl
    ): SymptomRepository

    @Binds
    @Singleton
    abstract fun bindUserRepository(
        userRepositoryImpl: UserRepositoryImpl
    ): UserRepository
    @Binds
    @Singleton
    abstract fun bindTestDataSeeder(
        testDataSeederImpl: TestDataSeederImpl
    ): TestDataSeeder


    companion object {
        @Provides
        @Singleton
        fun provideClock(): Clock {
            return Clock.systemUTC()
        }

        @Provides
        @Singleton
        fun provideUserPreferencesDataStore(
            @ApplicationContext context: Context
        ): UserPreferencesDataStore {
            return UserPreferencesDataStore(context)
        }
    }
}
