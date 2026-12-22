package app.p3dr0.scrcpyclient

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import org.conscrypt.Conscrypt
import java.security.Security

/**
 * Application class for scrcpy Android client.
 * Enables Hilt dependency injection throughout the app.
 */
@HiltAndroidApp
class ScrcpyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Register Conscrypt as the preferred security provider for TLS 1.3 support
        Security.insertProviderAt(Conscrypt.newProvider(), 1)
    }
}

