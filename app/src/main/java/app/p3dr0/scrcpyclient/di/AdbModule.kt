package app.p3dr0.scrcpyclient.di

import android.content.Context
import android.os.Build
import app.p3dr0.scrcpyclient.adb.AdbConnectionManager
import app.p3dr0.scrcpyclient.adb.WirelessPairingManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing ADB-related singletons.
 */
@Module
@InstallIn(SingletonComponent::class)
object AdbModule {

    @Provides
    @Singleton
    fun provideAdbConnectionManager(@ApplicationContext context: Context): AdbConnectionManager {
        return AdbConnectionManager(context)
    }

    @Provides
    @Singleton
    fun provideWirelessPairingManager(
        @ApplicationContext context: Context,
        adbConnectionManager: AdbConnectionManager
    ): WirelessPairingManager? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WirelessPairingManager(context, adbConnectionManager)
        } else {
            null
        }
    }
}

