package grupotp.medcall.app.performance

/**
 * Reads the numbers the JavaScript runtime exposes, on Android (Hermes) and on the web (browser).
 * Every read returns null when the runtime does not offer it, instead of throwing.
 *
 * What each platform gives:
 * - Android: `HermesInternal.getInstrumentedStats()` gives the size of the Hermes heap, the memory
 *   the app's JavaScript (Kotlin bundle and React) is using. The memory of the whole process
 *   (images, native views, GPU buffers) is only visible from outside, with
 *   `adb shell dumpsys meminfo` (see `medcall/scripts/perf-adb.ps1`).
 * - Web: `performance.memory` gives the used JS heap and its limit, but only on Chromium browsers
 *   (Chrome, Edge, Samsung Internet). `navigator.deviceMemory` gives the device's RAM rounded to a
 *   power of two, and WebGL names the GPU. Firefox and Safari hide these.
 * - Neither platform lets JavaScript read the GPU's load. The monitor uses the time between frames
 *   instead, which grows when the GPU (or the UI thread) can't draw a frame in time.
 */
internal object RuntimeProbe {
    private val global: dynamic = js("globalThis")

    val runtimeName: String by lazy {
        when {
            global.HermesInternal != null -> "Hermes (Android)"
            jsTypeOf(global.navigator) != "undefined" && jsTypeOf(global.document) != "undefined" -> "Navegador (PWA)"
            else -> "JavaScript"
        }
    }

    /** Bytes the JavaScript heap is using now. */
    fun usedHeapBytes(): Double? = safely {
        val hermes = global.HermesInternal
        if (hermes != null && jsTypeOf(hermes.getInstrumentedStats) == "function") {
            val stats = hermes.getInstrumentedStats()
            number(stats.js_allocatedBytes) ?: number(stats.js_heapSize)
        } else {
            number(global.performance?.memory?.usedJSHeapSize)
        }
    }

    /** Bytes the JavaScript heap has reserved (Hermes) or may grow to (Chromium). */
    fun heapCapacityBytes(): Double? = safely {
        val hermes = global.HermesInternal
        if (hermes != null && jsTypeOf(hermes.getInstrumentedStats) == "function") {
            number(hermes.getInstrumentedStats().js_heapSize)
        } else {
            number(global.performance?.memory?.jsHeapSizeLimit)
        }
    }

    /** Garbage collections Hermes has run since the app started. */
    fun garbageCollections(): Double? = safely {
        val hermes = global.HermesInternal
        if (hermes != null && jsTypeOf(hermes.getInstrumentedStats) == "function") {
            number(hermes.getInstrumentedStats().js_numGCs)
        } else {
            null
        }
    }

    /** RAM of the device in GB, rounded by the browser. Web only. */
    fun deviceMemoryGb(): Double? = safely { number(global.navigator?.deviceMemory) }

    /** Name of the GPU, from WebGL's debug extension. Web only. */
    val gpuName: String? by lazy {
        safely {
            val document = global.document
            if (jsTypeOf(document) == "undefined" || document == null) return@safely null
            val canvas = document.createElement("canvas")
            val gl = canvas.getContext("webgl") ?: canvas.getContext("experimental-webgl")
            if (gl == null) return@safely null
            val info = gl.getExtension("WEBGL_debug_renderer_info")
            val name = if (info != null) gl.getParameter(info.UNMASKED_RENDERER_WEBGL) else gl.getParameter(gl.RENDERER)
            (name as? String)?.takeIf { it.isNotBlank() }
        }
    }

    /** Milliseconds from an arbitrary origin, with sub-millisecond precision where available. */
    fun now(): Double = safely { number(global.performance?.now()) } ?: (js("Date.now()") as Double)

    /** Calls [callback] before the next frame is drawn. Returns false where there are no frames. */
    fun requestFrame(callback: (Double) -> Unit): Boolean {
        if (jsTypeOf(global.requestAnimationFrame) != "function") return false
        global.requestAnimationFrame { _: dynamic -> callback(now()) }
        return true
    }

    private fun number(value: dynamic): Double? {
        if (jsTypeOf(value) != "number") return null
        val number = value as Double
        return if (number.isNaN()) null else number
    }

    private inline fun <T> safely(read: () -> T?): T? = try {
        read()
    } catch (_: Throwable) {
        null
    }
}
