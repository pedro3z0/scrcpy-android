package app.p3dr0.scrcpyclient.service

import android.app.*
import android.content.Intent
import android.content.Context
import android.os.Binder
import android.os.Build
import android.os.IBinder
import app.p3dr0.scrcpyclient.util.DebugLog
import androidx.core.app.NotificationCompat
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.MainActivity
import app.p3dr0.scrcpyclient.network.SocketManager
import app.p3dr0.scrcpyclient.control.ControlManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import android.content.pm.ServiceInfo

/**
 * Service to maintain scrcpy connection in the foreground.
 */
@AndroidEntryPoint
class MirrorService : Service() {
    companion object {
        private const val TAG = "MirrorService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "mirror_service_channel"
    }

    @Inject lateinit var socketManager: SocketManager
    @Inject lateinit var controlManager: ControlManager

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): MirrorService = this@MirrorService
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun attachBaseContext(newBase: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            super.attachBaseContext(newBase.createAttributionContext("scrcpy_mirroring"))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val deviceName = intent?.getStringExtra("device_name") ?: "Device"
        startForeground(deviceName)
        return START_NOT_STICKY
    }

    private fun startForeground(deviceName: String) {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Scrcpy Mirroring")
            .setContentText("Connected to $deviceName")
            .setSmallIcon(R.mipmap.ic_launcher) // Use mipmap for better scaling/theming support
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            
            // Check for Media Projection permission (usually handled via AppOps)
            var hasMediaProjection = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // On Android 14+, we only strict require the foreground type IF capturing.
                // However if we haven't acquired it yet, starting the FGS will crash.
                // Usually Scrcpy uses ADB/Shell which doesn't need this, but if the app does:
                val hasCapture = androidx.core.content.ContextCompat.checkSelfPermission(
                    this, 
                    "android.permission.CAPTURE_VIDEO_OUTPUT" // System permission
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                
                // For standard apps using MediaProjection API, they must have started the capture intent first
                // If we don't know for sure we have it, don't request the FGS type to avoid crashes.
                hasMediaProjection = hasCapture
            } else {
                hasMediaProjection = true // Less strict before Android 14
            }
            
            if (hasMediaProjection) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val hasRecordAudio = androidx.core.content.ContextCompat.checkSelfPermission(
                this, 
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            
            if (hasRecordAudio) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type != 0) {
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val serviceChannel = NotificationChannel(
            CHANNEL_ID,
            "Mirroring Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(serviceChannel)
    }

    override fun onDestroy() {
        super.onDestroy()
        DebugLog.d(TAG, "MirrorService destroyed")
    }
}

