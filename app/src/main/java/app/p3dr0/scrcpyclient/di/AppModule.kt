package app.p3dr0.scrcpyclient.di

import android.content.Context
import app.p3dr0.scrcpyclient.adb.ShizukuAdbManager
import app.p3dr0.scrcpyclient.control.ControlManager
import app.p3dr0.scrcpyclient.data.repository.ConnectionHistoryRepository
import app.p3dr0.scrcpyclient.data.repository.SettingsRepository
import app.p3dr0.scrcpyclient.network.SocketManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing app-wide dependencies.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    
    @Provides
    @Singleton
    fun provideSocketManager(): SocketManager = SocketManager()
    
    @Provides
    @Singleton
    fun provideControlManager(): ControlManager = ControlManager()
    
    @Provides
    @Singleton
    fun provideShizukuAdbManager(
        @ApplicationContext context: Context
    ): ShizukuAdbManager = ShizukuAdbManager(context)
    
    @Provides
    @Singleton
    fun provideSettingsRepository(
        @ApplicationContext context: Context
    ): SettingsRepository = SettingsRepository(context)
    
    @Provides
    @Singleton
    fun provideConnectionHistoryRepository(
        @ApplicationContext context: Context
    ): ConnectionHistoryRepository = ConnectionHistoryRepository(context)

    @Provides
    @Singleton
    fun provideAvSyncManager(): app.p3dr0.scrcpyclient.decoder.AvSyncManager = app.p3dr0.scrcpyclient.decoder.AvSyncManager()

    @Provides
    @Singleton
    fun provideRotationHandler(): app.p3dr0.scrcpyclient.decoder.RotationHandler = app.p3dr0.scrcpyclient.decoder.RotationHandler()
}

