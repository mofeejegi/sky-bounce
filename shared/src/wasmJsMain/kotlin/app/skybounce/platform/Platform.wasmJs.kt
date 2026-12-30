@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.skybounce.platform

private fun storageGet(key: String): String? = js("(function(){try{return window.localStorage.getItem(key)}catch(e){return null}})()")
private fun storageSet(key: String, value: String) { js("(function(){try{window.localStorage.setItem(key,value)}catch(e){}})()") }
private fun coarsePointer(): Boolean = js("(function(){try{return window.matchMedia('(pointer: coarse)').matches}catch(e){return false}})()")

actual fun createStore(): KeyValueStore = object : KeyValueStore {
    override fun get(key: String): String? = storageGet(key)
    override fun put(key: String, value: String) = storageSet(key, value)
}

actual val isTouchPlatform: Boolean = coarsePointer()

private fun lessMotion(): Boolean = js("(function(){try{return window.matchMedia('(prefers-reduced-motion: reduce)').matches}catch(e){return false}})()")
actual fun deviceLessMotion(): Boolean = lessMotion()

actual val artDownloads: Boolean = true

private fun showProblem(text: String) { js("(function(){try{window.__skyProblem(text)}catch(e){}})()") }

actual fun reportProblem(where: String, problem: Throwable): Boolean {
    // the first lines of the call stack say which drawing call it was; the rest is the browser's own frames
    val stack = runCatching { problem.stackTraceToString() }.getOrDefault("")
        .lineSequence().map { it.trim() }.filter { it.isNotEmpty() && "Can't wrap" !in it }.take(14)
        .joinToString(" < ") { it.removePrefix("at ").substringBefore("@").substringBefore(" (").take(90) }
    showProblem("${problem::class.simpleName}: ${problem.message}\nin $where\n$stack")
    return true
}

private fun readStart(): Int = js("(typeof window.__skyStart === 'number' ? window.__skyStart : -1)")
private fun readSkip(): Int = js("(typeof window.__skySkip === 'number' ? window.__skySkip : -1)")
private fun writeStat(text: String) { js("window.__skyStat = text") }

actual fun debugSkip(): Int = readSkip()
actual fun debugStart(): Int = readStart()
actual fun debugStat(text: String) = writeStat(text)

private fun readEvent(): Boolean = js("(window.__skyEvent === true)")
actual fun eventStart(): Boolean = readEvent()

private fun crowdOpen() { js("(function(){try{window.__skyCrowd.open()}catch(e){}})()") }
private fun crowdShow(state: String) { js("(function(){try{window.__skyCrowd.show(state)}catch(e){}})()") }

actual fun crowdWindow(): CrowdWindow? = object : CrowdWindow {
    override fun open() = crowdOpen()
    override fun show(state: String) = crowdShow(state)
}
