package app.p3dr0.scrcpyclient.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import app.p3dr0.scrcpyclient.data.model.AudioCodec
import app.p3dr0.scrcpyclient.data.model.VideoCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * User settings stored in DataStore.
 */
data class UserSettings(
    val lastHost: String = "localhost",
    val lastPort: Int = 27183,
    val maxSize: Int = 0,
    val videoBitrate: Int = 8_000_000,
    val maxFps: Int = 0,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val audioCodec: AudioCodec = AudioCodec.OPUS,
    val enableAudio: Boolean = true,
    val audioDup: Boolean = false,
    val audioBufferMs: Int = 50,
    val showTouches: Boolean = true,
    val stayAwake: Boolean = true,
    val preferredAdbMethod: String = "Auto",
    val displayId: Int = 0,
    val crop: String? = null,
    val powerOffOnClose: Boolean = false,
    val clipboardAutosync: Boolean = true,
    val turnScreenOff: Boolean = false,
    val videoSource: String = "screen",
    val cameraId: String? = null,
    val virtualDisplay: String? = null,
    val useDynamicColor: Boolean = true,
    /** "system", "light" or "dark". */
    val themeMode: String = "system",
    val customOptions: String = "",
    val showMetrics: Boolean = false,
    val metricsOpacity: Int = 60,
    val metricsRefreshMs: Int = 500,
    val displayBufferMs: Int = 0,
    val videoEncoder: String? = null,
    val audioEncoder: String? = null,
    val gamepadLayoutJson: String? = null,
    val macrosJson: String? = null,
    val enabledControls: Set<String> = setOf(
        "back", "home", "recents", "power", "volume_up", "volume_down",
        "keyboard", "gamepad", "record_macro", "mouse", "rotate", 
        "screenshot", "pull_folder", "recording", "disconnect"
    ),
    val quickActions: List<String> = listOf("back", "home", "recents"),
    val pairedDevices: Set<String> = emptySet()
)

/**
 * Repository for persisting user settings using DataStore.
 */
@Singleton
class SettingsRepository @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private object Keys {
        val LAST_HOST = stringPreferencesKey("last_host")
        val LAST_PORT = intPreferencesKey("last_port")
        val MAX_SIZE = intPreferencesKey("max_size")
        val VIDEO_BITRATE = intPreferencesKey("video_bitrate")
        val MAX_FPS = intPreferencesKey("max_fps")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val AUDIO_CODEC = stringPreferencesKey("audio_codec")
        val ENABLE_AUDIO = booleanPreferencesKey("enable_audio")
        val AUDIO_DUP = booleanPreferencesKey("audio_dup")
        val AUDIO_BUFFER_MS = intPreferencesKey("audio_buffer_ms")
        val SHOW_TOUCHES = booleanPreferencesKey("show_touches")
        val STAY_AWAKE = booleanPreferencesKey("stay_awake")
        val PREFERRED_ADB_METHOD = stringPreferencesKey("preferred_adb_method")
        val DISPLAY_ID = intPreferencesKey("display_id")
        val CROP = stringPreferencesKey("crop")
        val POWER_OFF_ON_CLOSE = booleanPreferencesKey("power_off_on_close")
        val CLIPBOARD_AUTOSYNC = booleanPreferencesKey("clipboard_autosync")
        val TURN_SCREEN_OFF = booleanPreferencesKey("turn_screen_off")
        val VIDEO_SOURCE = stringPreferencesKey("video_source")
        val CAMERA_ID = stringPreferencesKey("camera_id")
        val VIRTUAL_DISPLAY = stringPreferencesKey("virtual_display")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CUSTOM_OPTIONS = stringPreferencesKey("custom_options")
        val SHOW_METRICS = booleanPreferencesKey("show_metrics")
        val METRICS_OPACITY = intPreferencesKey("metrics_opacity")
        val METRICS_REFRESH_MS = intPreferencesKey("metrics_refresh_ms")
        val DISPLAY_BUFFER_MS = intPreferencesKey("display_buffer_ms")
        val VIDEO_ENCODER = stringPreferencesKey("video_encoder")
        val AUDIO_ENCODER = stringPreferencesKey("audio_encoder")
        val GAMEPAD_LAYOUT_JSON = stringPreferencesKey("gamepad_layout_json")
        val MACROS_JSON = stringPreferencesKey("macros_json")
        val ENABLED_CONTROLS = stringSetPreferencesKey("enabled_controls")
        val QUICK_ACTIONS = stringPreferencesKey("quick_actions")
        val PAIRED_DEVICES = stringSetPreferencesKey("paired_devices")
    }
    
    /**
     * Flow of current settings, emits on any change.
     */
    val settings: Flow<UserSettings> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            UserSettings(
                lastHost = preferences[Keys.LAST_HOST] ?: "localhost",
                lastPort = (preferences[Keys.LAST_PORT] ?: 27183).coerceIn(1, 65535),
                maxSize = preferences[Keys.MAX_SIZE] ?: 0,
                videoBitrate = (preferences[Keys.VIDEO_BITRATE] ?: 8_000_000).coerceAtLeast(100_000),
                maxFps = (preferences[Keys.MAX_FPS] ?: 0).coerceAtLeast(0),
                videoCodec = try { 
                    VideoCodec.valueOf(preferences[Keys.VIDEO_CODEC] ?: VideoCodec.H264.name) 
                } catch (_: Exception) { VideoCodec.H264 },
                audioCodec = try { 
                    AudioCodec.valueOf(preferences[Keys.AUDIO_CODEC] ?: AudioCodec.OPUS.name)
                } catch (_: Exception) { AudioCodec.OPUS },
                enableAudio = preferences[Keys.ENABLE_AUDIO] ?: true,
                audioDup = preferences[Keys.AUDIO_DUP] ?: false,
                audioBufferMs = (preferences[Keys.AUDIO_BUFFER_MS] ?: 50).coerceIn(0, 1000),
                showTouches = preferences[Keys.SHOW_TOUCHES] ?: true,
                stayAwake = preferences[Keys.STAY_AWAKE] ?: true,
                preferredAdbMethod = preferences[Keys.PREFERRED_ADB_METHOD] ?: "Auto",
                displayId = (preferences[Keys.DISPLAY_ID] ?: 0).coerceAtLeast(0),
                crop = preferences[Keys.CROP],
                powerOffOnClose = preferences[Keys.POWER_OFF_ON_CLOSE] ?: false,
                clipboardAutosync = preferences[Keys.CLIPBOARD_AUTOSYNC] ?: true,
                turnScreenOff = preferences[Keys.TURN_SCREEN_OFF] ?: false,
                videoSource = preferences[Keys.VIDEO_SOURCE] ?: "screen",
                cameraId = preferences[Keys.CAMERA_ID],
                virtualDisplay = preferences[Keys.VIRTUAL_DISPLAY],
                useDynamicColor = preferences[Keys.USE_DYNAMIC_COLOR] ?: true,
                themeMode = preferences[Keys.THEME_MODE]?.takeIf { it in setOf("system", "light", "dark") } ?: "system",
                customOptions = preferences[Keys.CUSTOM_OPTIONS] ?: "",
                showMetrics = preferences[Keys.SHOW_METRICS] ?: false,
                metricsOpacity = (preferences[Keys.METRICS_OPACITY] ?: 60).coerceIn(0, 100),
                metricsRefreshMs = (preferences[Keys.METRICS_REFRESH_MS] ?: 500).coerceIn(100, 5000),
                displayBufferMs = (preferences[Keys.DISPLAY_BUFFER_MS] ?: 0).coerceIn(0, 5000),
                videoEncoder = preferences[Keys.VIDEO_ENCODER],
                audioEncoder = preferences[Keys.AUDIO_ENCODER],
                gamepadLayoutJson = preferences[Keys.GAMEPAD_LAYOUT_JSON],
                macrosJson = preferences[Keys.MACROS_JSON],
                // An explicitly empty set means "all controls disabled": only
                // fall back to the defaults when the key is absent.
                enabledControls = preferences[Keys.ENABLED_CONTROLS] ?: setOf(
                    "back", "home", "recents", "power", "volume_up", "volume_down",
                    "keyboard", "gamepad", "record_macro", "mouse", "rotate", 
                    "screenshot", "pull_folder", "recording", "disconnect"
                ),
                quickActions = (preferences[Keys.QUICK_ACTIONS] ?: "back,home,recents").split(",").filter { it.isNotEmpty() },
                pairedDevices = preferences[Keys.PAIRED_DEVICES] ?: emptySet()
            )
        }
    
    /**
     * Saves the last used connection.
     */
    suspend fun saveLastConnection(host: String, port: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.LAST_HOST] = host
            preferences[Keys.LAST_PORT] = port
        }
    }
    
    /**
     * Saves video settings.
     */
    suspend fun saveVideoSettings(maxSize: Int, bitrate: Int, maxFps: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.MAX_SIZE] = maxSize
            preferences[Keys.VIDEO_BITRATE] = bitrate
            preferences[Keys.MAX_FPS] = maxFps
        }
    }
    
    /**
     * Saves audio settings.
     */
    suspend fun saveAudioSettings(enabled: Boolean, duplicate: Boolean, bufferMs: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.ENABLE_AUDIO] = enabled
            preferences[Keys.AUDIO_DUP] = duplicate
            preferences[Keys.AUDIO_BUFFER_MS] = bufferMs
        }
    }
    
    /**
     * Saves display settings.
     */
    suspend fun saveDisplaySettings(showTouches: Boolean, stayAwake: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SHOW_TOUCHES] = showTouches
            preferences[Keys.STAY_AWAKE] = stayAwake
        }
    }
    
    /**
     * Updates all settings at once.
     */
    suspend fun updateSettings(settings: UserSettings) {
        context.dataStore.edit { preferences ->
            preferences[Keys.LAST_HOST] = settings.lastHost
            preferences[Keys.LAST_PORT] = settings.lastPort
            preferences[Keys.MAX_SIZE] = settings.maxSize
            preferences[Keys.VIDEO_BITRATE] = settings.videoBitrate
            preferences[Keys.MAX_FPS] = settings.maxFps
            preferences[Keys.VIDEO_CODEC] = settings.videoCodec.name
            preferences[Keys.AUDIO_CODEC] = settings.audioCodec.name
            preferences[Keys.ENABLE_AUDIO] = settings.enableAudio
            preferences[Keys.AUDIO_DUP] = settings.audioDup
            preferences[Keys.AUDIO_BUFFER_MS] = settings.audioBufferMs
            preferences[Keys.SHOW_TOUCHES] = settings.showTouches
            preferences[Keys.STAY_AWAKE] = settings.stayAwake
            preferences[Keys.PREFERRED_ADB_METHOD] = settings.preferredAdbMethod
            preferences[Keys.DISPLAY_ID] = settings.displayId
            settings.crop?.let { preferences[Keys.CROP] = it } ?: preferences.remove(Keys.CROP)
            preferences[Keys.POWER_OFF_ON_CLOSE] = settings.powerOffOnClose
            preferences[Keys.CLIPBOARD_AUTOSYNC] = settings.clipboardAutosync
            preferences[Keys.TURN_SCREEN_OFF] = settings.turnScreenOff
            preferences[Keys.VIDEO_SOURCE] = settings.videoSource
            settings.cameraId?.let { preferences[Keys.CAMERA_ID] = it } ?: preferences.remove(Keys.CAMERA_ID)
            settings.virtualDisplay?.let { preferences[Keys.VIRTUAL_DISPLAY] = it } ?: preferences.remove(Keys.VIRTUAL_DISPLAY)
            preferences[Keys.USE_DYNAMIC_COLOR] = settings.useDynamicColor
            preferences[Keys.THEME_MODE] = settings.themeMode
            preferences[Keys.CUSTOM_OPTIONS] = settings.customOptions
            preferences[Keys.SHOW_METRICS] = settings.showMetrics
            preferences[Keys.METRICS_OPACITY] = settings.metricsOpacity
            preferences[Keys.METRICS_REFRESH_MS] = settings.metricsRefreshMs
            preferences[Keys.DISPLAY_BUFFER_MS] = settings.displayBufferMs
            settings.videoEncoder?.let { preferences[Keys.VIDEO_ENCODER] = it } ?: preferences.remove(Keys.VIDEO_ENCODER)
            settings.audioEncoder?.let { preferences[Keys.AUDIO_ENCODER] = it } ?: preferences.remove(Keys.AUDIO_ENCODER)
            settings.gamepadLayoutJson?.let { preferences[Keys.GAMEPAD_LAYOUT_JSON] = it } ?: preferences.remove(Keys.GAMEPAD_LAYOUT_JSON)
            settings.macrosJson?.let { preferences[Keys.MACROS_JSON] = it } ?: preferences.remove(Keys.MACROS_JSON)
            preferences[Keys.ENABLED_CONTROLS] = settings.enabledControls
            preferences[Keys.QUICK_ACTIONS] = settings.quickActions.joinToString(",")
        }
    }
    
    /**
     * Adds a device name to the set of paired devices.
     */
    suspend fun addPairedDevice(deviceName: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[Keys.PAIRED_DEVICES] ?: emptySet()
            preferences[Keys.PAIRED_DEVICES] = current + deviceName
        }
    }
}

