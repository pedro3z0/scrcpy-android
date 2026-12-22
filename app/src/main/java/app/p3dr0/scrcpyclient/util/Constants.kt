package app.p3dr0.scrcpyclient.util

/**
 * Constants used throughout the scrcpy client.
 */
object Constants {
    /**
     * scrcpy server version spoken by this client.
     * Generated at build time from the `scrcpy` git submodule (meson.build),
     * so client and server never drift apart.
     */
    val SCRCPY_SERVER_VERSION: String = app.p3dr0.scrcpyclient.BuildConfig.SCRCPY_SERVER_VERSION

    /** Default scrcpy server port. */
    const val DEFAULT_PORT = 27183
    
    /** Default video bitrate (8 Mbps). */
    const val DEFAULT_VIDEO_BITRATE = 8_000_000
    
    /** Default max resolution (0 = no limit). */
    const val DEFAULT_MAX_SIZE = 0
    
    /** Default max FPS (0 = no limit). */
    const val DEFAULT_MAX_FPS = 0
    
    /** Control message max size (256KB). */
    const val CONTROL_MSG_MAX_SIZE = 1 shl 18
    
    /** Device message max size (256KB). */
    const val DEVICE_MSG_MAX_SIZE = 1 shl 18
    
    /** Device name field length in bytes. */
    const val DEVICE_NAME_FIELD_LENGTH = 64
    
    /** Frame header size in bytes. */
    const val FRAME_HEADER_SIZE = 12

    /** Sanity cap for a single video/audio packet (64 MB). */
    const val MAX_PACKET_SIZE = 64 * 1024 * 1024
    
    /** Codec metadata size for video: codec id only since scrcpy 4.0 (size comes in session packets). */
    const val VIDEO_CODEC_META_SIZE = 4
    
    /** Codec metadata size for audio (4 bytes). */
    const val AUDIO_CODEC_META_SIZE = 4
    
    /** Packet flag: session metadata packet (video stream, carries width/height). */
    const val PACKET_FLAG_SESSION = 1L shl 63

    /** Packet flag: configuration packet. */
    const val PACKET_FLAG_CONFIG = 1L shl 62
    
    /** Packet flag: key frame. */
    const val PACKET_FLAG_KEY_FRAME = 1L shl 61
    
    /** PTS mask (61 bits). */
    const val PTS_MASK = (1L shl 61) - 1
    
    /** Mouse pointer ID. */
    const val POINTER_ID_MOUSE = -1L
    
    /** Generic finger pointer ID. */
    const val POINTER_ID_GENERIC_FINGER = -2L
    
    /** Virtual finger pointer ID (pinch-to-zoom). */
    const val POINTER_ID_VIRTUAL_FINGER = -3L
    
    /** Inject text max length (bytes, enforced by the server). */
    const val INJECT_TEXT_MAX_LENGTH = 300

    /** Clipboard text max length (bytes): message max size minus the header. */
    const val CLIPBOARD_TEXT_MAX_LENGTH = CONTROL_MSG_MAX_SIZE - 14
    
    /** Socket read timeout in milliseconds. */
    const val SOCKET_TIMEOUT_MS = 30_000
    
    /** Connection retry delay in milliseconds. */
    const val RETRY_DELAY_MS = 1000L
}

