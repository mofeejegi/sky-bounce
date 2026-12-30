package app.skybounce.platform

import android.content.Context
import android.provider.Settings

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

/** ("Remove animations" sets the length of every animation to nothing.) */
actual fun deviceLessMotion(): Boolean = runCatching {
    Settings.Global.getFloat(AndroidPlatform.appContext!!.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

actual val artDownloads: Boolean = false

actual fun reportProblem(where: String, problem: Throwable): Boolean = false

actual fun debugSkip(): Int = -1
actual fun debugStart(): Int = -1
actual fun debugStat(text: String) {}

actual fun eventStart(): Boolean = false
actual fun crowdWindow(): CrowdWindow? = null
