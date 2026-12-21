package dev.watchlink.app

internal object CameraCommandPolicy {
    private val acceptedActions = setOf("shutter", "lens_front", "lens_back")
    private val acceptedDelaysSeconds = setOf(0, 3, 10)

    fun accepts(action: String, delaySeconds: Int): Boolean = when (action) {
        "shutter" -> delaySeconds in acceptedDelaysSeconds
        "lens_front", "lens_back" -> delaySeconds == 0
        else -> false
    }
}
