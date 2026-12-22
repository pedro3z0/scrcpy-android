package app.p3dr0.scrcpyclient.data.model

/**
 * Video codec identifiers matching scrcpy protocol.
 * Values correspond to codec IDs sent in video socket metadata.
 */
enum class VideoCodec(
    val id: Int,
    val mimeType: String
) {
    H264(0x68323634, "video/avc"),      // "h264" as u32
    H265(0x68323635, "video/hevc"),     // "h265" as u32
    AV1(0x00617631, "video/av01"),      // "av1\0" as u32
    VP8(0x00767038, "video/x-vnd.on2.vp8"), // "vp8\0" as u32
    VP9(0x00767039, "video/x-vnd.on2.vp9"); // "vp9\0" as u32
    
    companion object {
        /**
         * Finds codec by its protocol ID.
         * @throws IllegalArgumentException if codec ID is unknown.
         */
        fun fromId(id: Int): VideoCodec = entries.find { it.id == id }
            ?: throw IllegalArgumentException("Unknown video codec ID: 0x${id.toString(16)}")
    }
}

/**
 * Audio codec identifiers matching scrcpy protocol.
 * Values correspond to codec IDs sent in audio socket metadata.
 */
enum class AudioCodec(
    val id: Int,
    val mimeType: String
) {
    OPUS(0x6f707573, "audio/opus"),     // "opus" as u32
    AAC(0x00616163, "audio/mp4a-latm"), // "aac\0" as u32
    FLAC(0x666c6163, "audio/flac"),     // "flac" as u32
    RAW(0x00726177, "audio/raw");       // "raw\0" as u32
    
    companion object {
        /**
         * Finds codec by its protocol ID.
         * @throws IllegalArgumentException if codec ID is unknown.
         */
        fun fromId(id: Int): AudioCodec = entries.find { it.id == id }
            ?: throw IllegalArgumentException("Unknown audio codec ID: 0x${id.toString(16)}")
    }
}

