package app.skybounce.platform

import java.util.prefs.Preferences

actual fun createStore(): KeyValueStore = object : KeyValueStore {
    private val prefs get() = Preferences.userRoot().node("app/skybounce")
    override fun get(key: String): String? = runCatching { prefs.get(key, null) }.getOrNull()
    override fun put(key: String, value: String) { runCatching { prefs.put(key, value); prefs.flush() } }
}

actual val isTouchPlatform: Boolean = false

actual fun deviceLessMotion(): Boolean = false

actual val artDownloads: Boolean = false

actual fun reportProblem(where: String, problem: Throwable): Boolean = false

actual fun debugSkip(): Int = -1
actual fun debugStart(): Int = -1
actual fun debugStat(text: String) {}

actual fun eventStart(): Boolean = System.getProperty("skybounce.event") == "true"
actual fun crowdWindow(): CrowdWindow? = null
