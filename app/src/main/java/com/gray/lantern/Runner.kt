package com.gray.lantern

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.graphics.Color as AColor
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

const val MIC = "mic"
const val SCREEN = "screen"
private val WHITE = floatArrayOf(255f, 255f, 255f)

// Runs one evening mode or the music sync (mic or phone audio). Start/stop from the UI (foreground) or the notification.
@SuppressLint("MissingPermission") // callers check RECORD_AUDIO first
class Runner(private val app: Application, private val ble: Ble, private val store: Store) {
    var running by mutableStateOf<String?>(null); private set // a mode name, MIC, or null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    var live by mutableStateOf(LiveState()); private set // refreshed at most 10x/s by LiveTracker
    var bright by mutableIntStateOf(store.bright); private set
    var startedAt = 0L; private set // elapsedRealtime when the running mode began (Sunset progress)
    var palette by mutableStateOf(store.syncPal); private set
    var art by mutableStateOf<List<String>?>(null); private set // palette from the current track's cover, overrides [palette]
    private var palRgb = palette.map(::rgbOf)
    var autoName by mutableStateOf(""); private set // preset Auto is using right now
    var autoStarted = false // sync was started by AutoSync (it may also stop it)
    var phoneSource = false; private set
    private var pendingOn = false // tile asked for power on before the strip was connected
    var syncMode by mutableStateOf(pickableModes(store.syncModes).firstOrNull { it.name == store.syncSel } ?: PRESETS[0])
    var powered by mutableStateOf(true); private set // what the strip is really doing, for the On/Off button
    var projReq: Pair<Int, Intent>? = null // projection result handed to the service
    private var proj = CompletableDeferred<MediaProjection?>()
    private var last = -1 // last colour sent, packed RGB; only send on change

    init {
        // runs for the activity and the tile alike; after a reconnect the strip may have lost colour and brightness
        ble.onConnected = {
            if (running == null) sendSaved()
            else { last = -1; ble.send("b", Cmd.bright(store.bright)) }
            if (pendingOn) { pendingOn = false; setPower(true) }
        }
    }

    private fun rgbOf(hex: String) = AColor.parseColor(hex).let { floatArrayOf(AColor.red(it).toFloat(), AColor.green(it).toFloat(), AColor.blue(it).toFloat()) }

    private var holdUntil = 0L

    // A manual tap owns the strip for ~1 s: mode and sync frames wait so they cannot overwrite it.
    fun tap() { holdUntil = SystemClock.elapsedRealtime() + 1000; last = -1 }
    fun held() = SystemClock.elapsedRealtime() < holdUntil

    private fun push(c: FloatArray) {
        if (held()) return
        val r = c[0].roundToInt().coerceIn(0, 255)
        val g = c[1].roundToInt().coerceIn(0, 255)
        val b = c[2].roundToInt().coerceIn(0, 255)
        val k = r shl 16 or (g shl 8) or b
        if (k == last) return
        last = k
        ble.send("c", fixedColor(r, g, b))
    }

    // Sync brightness pulse. Same queue key as the brightness slider, so the newest value wins.
    private fun pulse(v: Int) { if (!held()) ble.send("b", Cmd.bright(v)) }

    fun setPower(on: Boolean) {
        powered = on; ble.send("p", if (on) Cmd.on() else Cmd.off())
        LanternTile.update(app as LanternApp)
    }

    fun connectAndPowerOn() { pendingOn = true; ble.connect() }

    // save = false while a slider/pad is still being dragged; the final call saves.
    fun changeBright(v: Int, save: Boolean = true) { tap(); bright = v; if (save) store.bright = v; ble.send("b", Cmd.bright(v)) }

    fun changePalette(l: List<String>) { store.syncPal = l; palette = l; refreshPal() }

    private fun refreshPal() { palRgb = (art ?: palette).map(::rgbOf) }

    fun applyArt(l: List<String>) { if (store.artPal) { art = l; refreshPal() } }

    fun useArt(on: Boolean) {
        store.artPal = on
        if (on) (app as LanternApp).art.start() else { art = null; refreshPal() }
    }

    // What a scene should remember: "" (static colour), "evening:Candle" or "sync:Pulse".
    fun modeId() = when (val r = running) { null, SCREEN -> ""; MIC -> "sync:${syncMode.name}"; else -> "evening:$r" }

    // Previous/next mode from the notification: sync modes switch live, evening modes restart.
    fun cycle(d: Int) {
        val r = running
        if (r == MIC) {
            val all = pickableModes(store.syncModes)
            syncMode = all[Math.floorMod(all.indexOfFirst { it.name == syncMode.name } + d, all.size)]
            store.syncSel = syncMode.name
        } else if (r != null && r != SCREEN) startMode(MODES[Math.floorMod(MODES.indexOf(r) + d, MODES.size)])
    }

    // Put the strip back to the user's saved static colour and brightness.
    private fun sendSaved() {
        last = -1
        val c = rgbOf(store.color)
        ble.send("c", fixedColor(c[0].toInt(), c[1].toInt(), c[2].toInt()))
        ble.send("b", Cmd.bright(store.bright))
    }

    // Called by the service once it is foreground; null if the token was refused.
    fun attachProjection(mpm: MediaProjectionManager) {
        val r = projReq; projReq = null
        proj.complete(r?.let { runCatching { mpm.getMediaProjection(it.first, it.second) }.getOrNull() })
    }

    private fun begin(name: String, body: suspend CoroutineScope.() -> Unit, io: Boolean = false) {
        job?.cancel()
        running = name; last = -1; startedAt = SystemClock.elapsedRealtime()
        if (!powered) setPower(true)
        ble.send("b", Cmd.bright(store.bright))
        job = scope.launch(if (io) Dispatchers.IO else Dispatchers.Main, block = body)
        app.startForegroundService(Intent(app, LanternService::class.java)) // reads [running] for the service type
    }

    // restore = false when the mode already switched the strip off itself (Sunset end).
    fun stop(restore: Boolean = true) {
        job?.cancel(); job = null
        if (running != null) {
            running = null; live = LiveState(); autoName = ""; autoStarted = false; phoneSource = false
            app.stopService(Intent(app, LanternService::class.java))
            if (restore) sendSaved()
        }
    }

    fun startMode(name: String) {
        val w = when (name) {
            "Candle" -> Wander(CANDLE, 0.35f, 0.35f)
            "Fireplace" -> Wander(FIRE, 0.5f, 0.6f)
            "Lava lamp" -> Wander(LAVA, 0.04f, 0.1f)
            else -> null
        }
        val t0 = SystemClock.elapsedRealtime()
        begin(name, {
            while (isActive) {
                val c = frame(name, w, (SystemClock.elapsedRealtime() - t0) / 1000f)
                if (c == null) { setPower(false); stop(false); break }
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
        phoneSource = phone
        begin(MIC, {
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
            val buf = ShortArray(HOP) // samples are analysed and dropped, never stored
            val an = Analyzer(); val st = SyncState(); val lt = LiveTracker("${if (phone) "Phone" else "Mic"} ${rate / 1000.0} kHz")
            var beat = false; var lastSend = 0L; var lastFrame = 0L; var beatAt = 0L
            var lastC = -1; var lastB = -1; var brightTurn = false
            val dd = DropDetector(); var burstUntil = 0L
            val picker = AutoPicker(); var chosen = PRESETS.first { it.name == picker.current }
            var autoAt = SystemClock.elapsedRealtime() + 2000
            var sumL = 0f; var sumB = 0f; var sumM = 0f; var sumT = 0f; var cnt = 0
            rec.startRecording()
            if (store.stripDraws) withContext(Dispatchers.Main) {
                ble.send("m", Cmd.mic(false)) // the phone is the ear, not the controller mic
                if (store.stripFx >= 0) ble.send("mf", Cmd.micFx(store.stripFx))
            }
            try {
                while (isActive) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) { withContext(Dispatchers.Main) { ble.note("Audio read failed"); stop() }; break }
                    if (n == 0) continue
                    val now = SystemClock.elapsedRealtime()
                    an.lookahead = lookFrames(store.syncDelayMs)
                    val a = an.feed(buf, n, now) ?: continue
                    beat = beat || a.beat
                    if (a.beat) { lt.beat(now); beatAt = now }
                    if (store.drops && dd.feed(now, a.level, a.bass)) burstUntil = now + 250 // short white burst on the drop
                    val auto = syncMode.name == AUTO.name
                    if (auto) {
                        sumL += a.level; sumB += a.bass; sumM += a.mid; sumT += a.treble; cnt++
                        if (now >= autoAt) { // AutoPicker itself holds a preset for 16 s and wants a big change
                            val tot = (sumB + sumM + sumT).coerceAtLeast(1e-6f)
                            chosen = PRESETS.first { it.name == picker.pick(lt.bpm(), sumL / cnt, sumB / tot, sumT / tot, now) }
                            autoAt = now + 2000; sumL = 0f; sumB = 0f; sumM = 0f; sumT = 0f; cnt = 0
                        }
                    }
                    // 20 sends/s at most. Just before the next predicted beat the slot is kept free so the beat goes out at once.
                    val period = if (a.tempo > 0f) 60000f / a.tempo else 0f
                    val reserved = period > 0f && beatAt > 0 && now > beatAt + period - 50 && now < beatAt + period + 25
                    if (now - lastSend < 50 || (reserved && !beat)) continue
                    val dt = (now - lastFrame).coerceIn(1, 100); lastFrame = now
                    val trim = trimOf(store.psens)
                    val frame = syncFrame(if (auto) chosen else syncMode, st, a.copy(beat = beat), palRgb, dt, trim)
                    val c = if (now < burstUntil) WHITE else frame
                    val env = if (now < burstUntil) 1f else st.env
                    val ls = lt.frame(now, a, packRgb(scale(c, env)), (a.level * trim).coerceIn(0f, 1f), st.quiet, an.gain.peak)
                    if (store.stripDraws) { // the strip draws the effect from one music frame per slot, no brightness pulses
                        val m = scale(c, env)
                        val f = ColorFix.apply(m[0].roundToInt().coerceIn(0, 255), m[1].roundToInt().coerceIn(0, 255), m[2].roundToInt().coerceIn(0, 255))
                        val k = f[0] shl 16 or (f[1] shl 8) or f[2]
                        beat = false
                        withContext(Dispatchers.Main) {
                            if (k != lastC && !held()) { lastC = k; lastSend = now; ble.send("c", Cmd.music(f[0], f[1], f[2])) }
                            autoName = if (auto) chosen.name else ""; if (ls != null) live = ls
                        }
                        continue
                    }
                    // Hue stays pure; the pulse is the strip's brightness. One write per slot: colour and brightness take turns.
                    val packed = packRgb(c)
                    val bv = (store.bright * env).roundToInt().coerceIn(0, 100)
                    val newC = packed != lastC
                    val newB = bv != lastB && (abs(bv - lastB) >= 3 || bv == 0 || bv == store.bright)
                    val sendB = newB && (!newC || beat || brightTurn)
                    if (newB && newC) brightTurn = !sendB
                    if (sendB) lastB = bv
                    if (newC && !sendB) lastC = packed
                    beat = false
                    if (sendB || newC) lastSend = now // only real writes use up a slot
                    withContext(Dispatchers.Main) {
                        if (sendB) pulse(bv) else if (newC) push(c)
                        autoName = if (auto) chosen.name else ""; if (ls != null) live = ls
                    }
                }
            } finally {
                rec.stop(); rec.release()
                mp?.unregisterCallback(cb); mp?.stop() // unregister first so our own stop does not end the next run
            }
        }, io = true)
    }

    // Screen colour: a tiny VirtualDisplay, averaged with a saturation boost, eased, ~15 fps. Pixels are used and dropped.
    fun startScreen(code: Int, data: Intent) {
        val pj = CompletableDeferred<MediaProjection?>().also { proj = it }
        projReq = code to data
        begin(SCREEN, {
            val mp = withTimeoutOrNull(5000) { pj.await() }
            if (mp == null) { withContext(Dispatchers.Main) { ble.note("Screen capture not granted"); stop() }; return@begin }
            val cb = object : MediaProjection.Callback() { override fun onStop() { scope.launch { stop() } } }
            mp.registerCallback(cb, Handler(Looper.getMainLooper()))
            val dm = app.resources.displayMetrics
            val w = 48; val h = (w * dm.heightPixels / dm.widthPixels).coerceIn(16, 128) // keeps the screen's shape
            val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
            val vd = mp.createVirtualDisplay("lantern", w, h, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, null)
            val px = IntArray(w * h); val lt = LiveTracker("Screen ${w}x$h")
            var cur: FloatArray? = null
            try {
                while (isActive) {
                    delay(66)
                    val img = reader.acquireLatestImage() ?: continue
                    try {
                        val pl = img.planes[0]; val b = pl.buffer
                        for (y in 0 until h) for (x in 0 until w) {
                            val o = y * pl.rowStride + x * pl.pixelStride // RGBA bytes
                            px[y * w + x] = (0xFF shl 24) or ((b.get(o).toInt() and 255) shl 16) or ((b.get(o + 1).toInt() and 255) shl 8) or (b.get(o + 2).toInt() and 255)
                        }
                    } finally { img.close() }
                    val c = screenColor(px).let { n -> cur?.let { mix(it, n, 0.35f) } ?: n }
                    cur = c
                    val ls = lt.frame(SystemClock.elapsedRealtime(), Audio(0f, 0f, 0f, 0f, false), packRgb(c), 1f, 0f, 1f)
                    withContext(Dispatchers.Main) { push(c); if (ls != null) live = ls }
                }
            } finally {
                vd.release(); reader.close()
                mp.unregisterCallback(cb); mp.stop()
            }
        }, io = true)
    }

    private fun recorder(mp: MediaProjection?, rate: Int): AudioRecord? = runCatching {
        val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096)
        val b = AudioRecord.Builder().setBufferSizeInBytes(size).setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
        )
        // Plain MIC gets Samsung's noise suppression, which removes the bass the beat tracker needs.
        if (mp == null) b.setAudioSource(
            if (app.getSystemService(AudioManager::class.java).getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") MediaRecorder.AudioSource.UNPROCESSED
            else MediaRecorder.AudioSource.VOICE_RECOGNITION,
        )
        else b.setAudioPlaybackCaptureConfig(
            AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build(),
        )
        b.build()
    }.getOrNull()
}
