package app.p3dr0.scrcpyclient

import android.content.Context
import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import app.p3dr0.scrcpyclient.data.repository.SettingsRepository
import app.p3dr0.scrcpyclient.ui.navigation.ScrcpyNavHost
import app.p3dr0.scrcpyclient.ui.theme.ScrcpyTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Main entry point for the scrcpy Android client.
 * Sets up edge-to-edge display and Compose-based UI.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    
    companion object {
        /**
         * Set to true when an active mirroring session is running.
         * Gates PiP entry so it only triggers during mirroring.
         */
        @Volatile
        var isMirroring: Boolean = false
    }

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun attachBaseContext(newBase: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            super.attachBaseContext(newBase.createAttributionContext("scrcpy_mirroring"))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            val useDynamicColor = settings?.useDynamicColor ?: true
            val darkTheme = when (settings?.themeMode) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            ScrcpyTheme(dynamicColor = useDynamicColor, darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ScrcpyNavHost()
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        
        if (!isMirroring) return
        
        try {
            val builder = android.app.PictureInPictureParams.Builder()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Enter PiP automatically when the user leaves the app.
                builder.setAutoEnterEnabled(true)
            }
            enterPictureInPictureMode(builder.build())
        } catch (e: Exception) {
            // Ignore errors if PiP is not supported or we are in a state that can't enter PiP
        }
    }
}


