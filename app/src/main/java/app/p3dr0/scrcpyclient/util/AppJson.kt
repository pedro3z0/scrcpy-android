package app.p3dr0.scrcpyclient.util

import kotlinx.serialization.json.Json

/**
 * Shared JSON configuration for persisted data (settings, macros, layouts).
 *
 * Unknown keys are ignored so data written by a newer app version stays
 * readable, and defaults are encoded so that data remains complete when the
 * model gains new optional fields.
 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
