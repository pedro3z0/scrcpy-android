package app.p3dr0.scrcpyclient.data.model

import kotlinx.serialization.Serializable

@Serializable
data class GamepadLayout(
    val portrait: Map<String, ButtonProperties> = emptyMap(),
    val landscape: Map<String, ButtonProperties> = emptyMap()
) {
    companion object {
        val DEFAULT = GamepadLayout(
            portrait = mapOf(
                "stick_left" to ButtonProperties(0.15f, 0.85f, 1.2f),
                "stick_right" to ButtonProperties(0.85f, 0.85f, 1.2f),
                "dpad" to ButtonProperties(0.15f, 0.65f, 1.0f),
                "abxy" to ButtonProperties(0.85f, 0.65f, 1.0f)
            ),
            landscape = mapOf(
                "stick_left" to ButtonProperties(0.1f, 0.75f, 1.2f),
                "stick_right" to ButtonProperties(0.9f, 0.75f, 1.2f),
                "dpad" to ButtonProperties(0.1f, 0.45f, 1.0f),
                "abxy" to ButtonProperties(0.9f, 0.45f, 1.0f)
            )
        )
    }
}


@Serializable
data class ButtonProperties(
    val x: Float,
    val y: Float,
    val scale: Float = 1.0f,
    val opacity: Float = 0.8f,
    val visible: Boolean = true
)

