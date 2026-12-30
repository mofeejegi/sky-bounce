package app.skybounce.platform

import platform.Foundation.NSUserDefaults
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

actual fun createStore(): KeyValueStore = object : KeyValueStore {
    override fun get(key: String): String? = NSUserDefaults.standardUserDefaults.stringForKey(key)
    override fun put(key: String, value: String) = NSUserDefaults.standardUserDefaults.setObject(value, key)
}

actual val isTouchPlatform: Boolean = true

actual fun deviceLessMotion(): Boolean = UIAccessibilityIsReduceMotionEnabled()

actual val artDownloads: Boolean = false

actual fun reportProblem(where: String, problem: Throwable): Boolean = false

actual fun debugSkip(): Int = -1
actual fun debugStart(): Int = -1
actual fun debugStat(text: String) {}

actual fun eventStart(): Boolean = false
actual fun crowdWindow(): CrowdWindow? = null
