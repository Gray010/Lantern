package com.gray.lantern

import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

// Lab's speed and battery reading: frame times of the app's window and the battery current. Nothing runs while it is off.
object Measure {
    var on by mutableStateOf(false); private set
    var result by mutableStateOf(""); private set
    private val h = Handler(Looper.getMainLooper())
    private var window: Window? = null
    private var battery: BatteryManager? = null
    private var t0 = 0L
    private var frames = 0; private var totalNs = 0L; private var slow = 0
    private var sumMa = 0L; private var samples = 0

    private val onFrame = Window.OnFrameMetricsAvailableListener { _, m, _ ->
        val ns = m.getMetric(FrameMetrics.TOTAL_DURATION)
        frames++; totalNs += ns; if (ns > 16_700_000) slow++
    }

    private val sample = object : Runnable {
        override fun run() {
            val v = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: return
            // meant to be microamps, but some phones give milliamps; the sign differs too. MIN_VALUE = not supported
            if (v != Int.MIN_VALUE && v != 0) { val a = abs(v); sumMa += if (a > 20_000) a / 1000 else a; samples++ }
            h.postDelayed(this, 5000)
        }
    }

    fun start(w: Window, b: BatteryManager) {
        if (on) return
        on = true; result = ""; window = w; battery = b; t0 = SystemClock.elapsedRealtime()
        frames = 0; totalNs = 0; slow = 0; sumMa = 0; samples = 0
        w.addOnFrameMetricsAvailableListener(onFrame, h)
        h.post(sample)
    }

    // The reading, or "" if it was not running.
    fun stop(): String {
        if (!on) return ""
        on = false
        window?.removeOnFrameMetricsAvailableListener(onFrame); window = null
        h.removeCallbacks(sample); battery = null
        val ms = if (frames > 0) totalNs / 1e6 / frames else 0.0
        val over = if (frames > 0) slow * 100.0 / frames else 0.0
        val ma = if (samples > 0) "${sumMa / samples} mA" else "not available"
        result = "%d frames, average %.1f ms, %.1f%% over 16.7 ms; battery %s over %.1f min".format(frames, ms, over, ma, (SystemClock.elapsedRealtime() - t0) / 60_000.0)
        return result
    }
}
