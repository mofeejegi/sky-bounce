package app.skybounce.platform

import android.content.Context

/** Set once from the Activity before the UI is composed. */
object AndroidPlatform {
    @Volatile var appContext: Context? = null
}

actual fun createStore(): KeyValueStore = object : KeyValueStore {
    private val prefs get() = AndroidPlatform.appContext?.getSharedPreferences("skybounce", Context.MODE_PRIVATE)
    // `all` is used so the old integer best score reads back as text instead of throwing
    override fun get(key: String): String? = runCatching { prefs?.all?.get(key)?.toString() }.getOrNull()
    override fun put(key: String, value: String) { runCatching { prefs?.edit()?.putString(key, value)?.apply() } }
}

actual val isTouchPlatform: Boolean = true

actual val artDownloads: Boolean = false

actual fun reportProblem(where: String, problem: Throwable): Boolean = false

actual fun debugSkip(): Int = -1
actual fun debugStart(): Int = -1
actual fun debugStat(text: String) {}

actual fun eventStart(): Boolean = false
actual fun crowdWindow(): CrowdWindow? = null
