package com.gray.lantern

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.graphics.Color as AColor
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val MIC = "mic"

// Runs one evening mode or the phone-mic sync. Start/stop from the UI (foreground) or the notification.
@SuppressLint("MissingPermission") // callers check RECORD_AUDIO first
class Runner(private val app: Application, private val ble: Ble, private val store: Store) {
    var running by mutableStateOf<String?>(null); private set // a mode name, MIC, or null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var last = -1 // last colour sent, packed RGB; only send on change

    private fun rgbOf(hex: String) = AColor.parseColor(hex).let { floatArrayOf(AColor.red(it).toFloat(), AColor.green(it).toFloat(), AColor.blue(it).toFloat()) }

    private fun push(c: FloatArray) {
        val r = c[0].roundToInt().coerceIn(0, 255)
        val g = c[1].roundToInt().coerceIn(0, 255)
        val b = c[2].roundToInt().coerceIn(0, 255)
        val k = r shl 16 or (g shl 8) or b
        if (k == last) return
        last = k
        ble.send("c", Cmd.color(r, g, b))
    }

    private fun begin(name: String, bright: Int, body: suspend CoroutineScope.() -> Unit, io: Boolean = false) {
        job?.cancel()
        running = name; last = -1
        ble.send("b", Cmd.bright(bright))
        job = scope.launch(if (io) Dispatchers.IO else Dispatchers.Main, block = body)
        app.startForegroundService(Intent(app, LanternService::class.java)) // reads [running] for the service type
    }

    fun stop() {
        job?.cancel(); job = null
        if (running != null) { running = null; app.stopService(Intent(app, LanternService::class.java)) }
    }

    // Colour and brightness may have been reset by a reconnect.
    fun onReconnect() { last = -1; ble.send("b", Cmd.bright(if (running == MIC) 100 else store.bright)) }

    fun startMode(name: String) {
        val w = when (name) {
            "Candle" -> Wander(CANDLE, 0.35f, 0.35f)
            "Fireplace" -> Wander(FIRE, 0.5f, 0.6f)
            "Lava lamp" -> Wander(LAVA, 0.04f, 0.1f)
            else -> null
        }
        val t0 = SystemClock.elapsedRealtime()
        begin(name, store.bright, {
            while (isActive) {
                val c = frame(name, w, (SystemClock.elapsedRealtime() - t0) / 1000f)
                if (c == null) { ble.send("p", Cmd.off()); stop(); break }
                push(c)
                delay(100)
            }
        })
    }

    private fun frame(name: String, w: Wander?, t: Float): FloatArray? {
        val sp = store.mspeed / 40f
        return when (name) {
            "Slow fade" -> cyc(store.fade.map(::rgbOf), t * sp / 6)
            "Breathing" -> scale(rgbOf(store.color), 0.12f + 0.88f * sin(t * sp * PI.toFloat() / 4).pow(2))
            "Ocean" -> mix(OCEAN_A, OCEAN_B, (sin(t * sp * 0.6f) + sin(t * sp * 0.23f)) / 4 + 0.5f)
            "Aurora" -> cyc(AURORA, t * sp / 8)
            "Sunset" -> { val d = store.sunsetMin * 60f; if (t >= d) null else cyc(SUNSET, t / d * 3) }
            "Breathing guide" -> scale(rgbOf(store.color), 0.08f + 0.92f * guideLevel(t))
            else -> w!!.next()
        }
    }

    fun startMic() = begin(MIC, 100, {
        val rate = 44100
        val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096)
        val rec = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            withContext(Dispatchers.Main) { ble.note("Microphone unavailable"); stop() }
            return@begin
        }
        val buf = ShortArray(1024) // samples are analysed and dropped, never stored
        var avg = 0.01f; var beat = 0; var lastBeat = 0L; var lastSend = 0L
        rec.startRecording()
        try {
            while (isActive) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) { withContext(Dispatchers.Main) { ble.note("Microphone read failed"); stop() }; break }
                if (n == 0) continue
                var s = 0.0
                for (i in 0 until n) { val x = buf[i] / 32768.0; s += x * x }
                val r = sqrt(s / n).toFloat()
                val now = SystemClock.elapsedRealtime()
                avg = avg * 0.96f + r * 0.04f
                if (r > avg * 1.5f && r > 0.01f && now - lastBeat > 250) { beat++; lastBeat = now }
                if (now - lastSend < 50) continue
                lastSend = now
                val pal = store.fade
                val lvl = (r * (store.psens / 4f)).coerceIn(0.06f, 1f)
                val c = scale(rgbOf(pal[beat % pal.size]), lvl * store.bright / 100f)
                withContext(Dispatchers.Main) { push(c) }
            }
        } finally { rec.stop(); rec.release() }
    }, io = true)
}
