package com.gray.lantern

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.graphics.Color as AColor
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

const val MIC = "mic"

// Runs one evening mode or the music sync (mic or phone audio). Start/stop from the UI (foreground) or the notification.
@SuppressLint("MissingPermission") // callers check RECORD_AUDIO first
class Runner(private val app: Application, private val ble: Ble, private val store: Store) {
    var running by mutableStateOf<String?>(null); private set // a mode name, MIC, or null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    var syncMode by mutableStateOf(allSyncModes(store.syncModes).firstOrNull { it.name == store.syncSel } ?: PRESETS[0])
    var powered by mutableStateOf(true); private set // what the strip is really doing, for the On/Off button
    var projReq: Pair<Int, Intent>? = null // projection result handed to the service
    private var proj = CompletableDeferred<MediaProjection?>()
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

    fun setPower(on: Boolean) { powered = on; ble.send("p", if (on) Cmd.on() else Cmd.off()) }

    // Called by the service once it is foreground; null if the token was refused.
    fun attachProjection(mpm: MediaProjectionManager) {
        val r = projReq; projReq = null
        proj.complete(r?.let { runCatching { mpm.getMediaProjection(it.first, it.second) }.getOrNull() })
    }

    private fun begin(name: String, bright: Int, body: suspend CoroutineScope.() -> Unit, io: Boolean = false) {
        job?.cancel()
        running = name; last = -1
        if (!powered) setPower(true)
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
                if (c == null) { setPower(false); stop(); break }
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

    // Phone audio needs the projection token (from the activity) turned into a MediaProjection by the service,
    // which must already be foreground with the mediaProjection type; the job waits for it here.
    fun startSync(code: Int = 0, data: Intent? = null) {
        val phone = data != null
        val pj = CompletableDeferred<MediaProjection?>().also { proj = it }
        projReq = data?.let { code to it }
        begin(MIC, 100, {
            val mp = if (phone) withTimeoutOrNull(5000) { pj.await() } else null
            if (phone && mp == null) { withContext(Dispatchers.Main) { ble.note("Phone audio not granted"); stop() }; return@begin }
            val cb = object : MediaProjection.Callback() { override fun onStop() { scope.launch { stop() } } } // required on API 34+
            mp?.registerCallback(cb, Handler(Looper.getMainLooper()))
            val rate = 44100
            val rec = recorder(mp, rate)
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                rec?.release(); mp?.unregisterCallback(cb); mp?.stop()
                withContext(Dispatchers.Main) { ble.note(if (phone) "Phone audio capture unavailable" else "Microphone unavailable"); stop() }
                return@begin
            }
            val buf = ShortArray(1024) // samples are analysed and dropped, never stored
            val an = Analyzer(rate); val st = SyncState()
            var beat = false; var lastSend = 0L
            rec.startRecording()
            try {
                while (isActive) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) { withContext(Dispatchers.Main) { ble.note("Audio read failed"); stop() }; break }
                    if (n == 0) continue
                    val now = SystemClock.elapsedRealtime()
                    val a = an.feed(buf, n, now)
                    beat = beat || a.beat
                    if (now - lastSend < 50) continue
                    val dt = (now - lastSend).coerceAtMost(100); lastSend = now
                    val c = syncFrame(syncMode, st, a.copy(beat = beat), store.fade.map(::rgbOf), dt, store.psens / 4f)
                    beat = false
                    withContext(Dispatchers.Main) { push(scale(c, store.bright / 100f)) }
                }
            } finally {
                rec.stop(); rec.release()
                mp?.unregisterCallback(cb); mp?.stop() // unregister first so our own stop does not end the next run
            }
        }, io = true)
    }

    private fun recorder(mp: MediaProjection?, rate: Int): AudioRecord? = runCatching {
        val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096)
        val b = AudioRecord.Builder().setBufferSizeInBytes(size).setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
        )
        if (mp == null) b.setAudioSource(MediaRecorder.AudioSource.MIC)
        else b.setAudioPlaybackCaptureConfig(
            AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build(),
        )
        b.build()
    }.getOrNull()
}
