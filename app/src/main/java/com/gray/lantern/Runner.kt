package com.gray.lantern

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.graphics.Color as AColor
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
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
    // The exact pattern number playing on the controller. Not part of [running]: the phone does no work for it.
    var pattern by mutableStateOf<Int?>(store.pattern.takeIf { findPattern(it) != null }); private set
    // The Patterns style's locked pattern; null = Lantern picks.
    var lock by mutableStateOf(store.syncPattern.takeIf { findPattern(it) != null }); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    var live by mutableStateOf(LiveState()); private set // refreshed at most 10x/s by LiveTracker
    var bright by mutableIntStateOf(store.bright); private set
    var palette by mutableStateOf(store.syncPal); private set
    var art by mutableStateOf<List<String>?>(null); private set // palette from the current track's cover, overrides [palette]
    private var palRgb = palette.map(::rgbOf)
    private var beatRgb = palRgb // the same colours as beat styles step through them, see beatPalette()
    var autoPatterns by mutableStateOf(store.autoPatterns); private set
    @Volatile private var autoPats: Map<Section, List<String>> = emptyMap() // read by the sync loop
    var flashy by mutableStateOf(store.flashy); private set
    // built-ins as tuned, then own styles; and what Auto may use of them. All read by the sync loop.
    @Volatile private var styles: List<SyncMode> = emptyList()
    @Volatile private var styleNames: Set<String> = emptySet()
    @Volatile private var styleParts: Map<Section, List<String>> = emptyMap()
    @Volatile private var patSuited: Map<Section, List<String>> = emptyMap() // the Patterns style's table, read by the sync loop
    var autoName by mutableStateOf(""); private set // preset Auto is using, or pattern Patterns is playing
    var autoSection by mutableStateOf(Section.GROOVE); private set
    var light by mutableIntStateOf(packRgb(rgbOf(store.color))); private set // colour last sent, for the on-screen glow
    var autoStarted = false // sync was started by AutoSync (it may also stop it)
    var phoneSource = false; private set
    private var pendingPower: Boolean? = null // tile asked for on/off before the strip was connected
    private var pendingMode: String? = null // tile asked for the last mode before the strip was connected
    private val main = Handler(Looper.getMainLooper())
    // Evening modes tick on a timer; without this the CPU sleeps with the screen off and the light freezes.
    private val wake = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lantern:mode").apply { setReferenceCounted(false) }
    private var selected by mutableStateOf(pickableModes(store.syncModes).firstOrNull { it.name == store.syncSel } ?: PRESETS[0])
    var syncMode: SyncMode
        get() = selected
        set(v) { if (v.name != selected.name) holding = false; selected = v }
    var holding by mutableStateOf(false); private set // "Keep this" on the Music screen
    var powered by mutableStateOf(true); private set // what the strip is really doing, for the On/Off button
    var projReq: Pair<Int, Intent>? = null // projection result handed to the service
    private var proj = CompletableDeferred<MediaProjection?>()
    private var last = -1 // last colour sent, packed RGB; only send on change
    @Volatile private var reconnected = false // the sync loop must send its pattern again
    private var patterned = false // a sync pattern is on the strip; main thread only

    init {
        refreshPal() // fills autoPats
        restyle()
        // runs for the activity and the tile alike; after a reconnect the strip may have lost colour and brightness
        ble.onConnected = {
            if (running == null) { if (store.onConnect != "none") sendSaved(); if (store.onConnect == "on" && pendingPower == null) setPower(true) }
            else { last = -1; reconnected = true; ble.send("b", Cmd.bright(store.bright)) }
            pendingPower?.let { pendingPower = null; setPower(it) }
            pendingMode?.let { pendingMode = null; runCatching { startMode(it) } }
            (app as LanternApp).checkIdle() // a tile tap connects from the background
        }
    }

    private fun rgbOf(hex: String) = AColor.parseColor(hex).let { floatArrayOf(AColor.red(it).toFloat(), AColor.green(it).toFloat(), AColor.blue(it).toFloat()) }

    private fun push(c: FloatArray) {
        val r = c[0].roundToInt().coerceIn(0, 255)
        val g = c[1].roundToInt().coerceIn(0, 255)
        val b = c[2].roundToInt().coerceIn(0, 255)
        val k = r shl 16 or (g shl 8) or b
        if (k == last) return
        last = k
        light = k
        ble.send("c", Cmd.color(r, g, b))
    }

    // Order matters: brightness goes ahead of the pattern, and PatternSync holds everything else back after it.
    private fun sendStep(s: Step, rgb: Int) {
        light = rgb
        s.bright?.let { ble.send("b", Cmd.bright(it)) }
        s.pattern?.let { ble.send("c", Cmd.effect(it)); last = -1; patterned = true }
        s.speed?.let { ble.send("sp", Cmd.speed(it)) }
    }

    // Put the pattern speed and brightness back to the user's settings. The new colour goes first: it ends the pattern, so nothing blinks.
    private fun leavePatterns() {
        patterned = false
        ble.send("sp", Cmd.speed(store.fspeed))
        ble.send("b", Cmd.bright(store.bright))
    }

    fun lockPattern(id: Int?) {
        if (id != null && findPattern(id) == null) return
        lock = id; store.syncPattern = id ?: -1
    }

    fun holdStyle(on: Boolean) { holding = on }

    fun setPower(on: Boolean) {
        powered = on; ble.send("p", if (on) Cmd.on() else Cmd.off())
        LanternTile.update(app as LanternApp)
    }

    fun connectAndSetPower(on: Boolean) { pendingPower = on; powered = on; ble.connect() }

    fun connectAndStartMode(name: String) { pendingMode = name; ble.connect() }

    private fun keep(id: Int?) { pattern = id; store.pattern = id ?: -1 }

    private fun sendPattern(id: Int, p: Pattern) {
        light = packRgb(patternStripes(p)[0])
        // "c" on purpose: colour and pattern replace each other in the queue, so the last tap wins
        ble.send("c", Cmd.effect(id))
    }

    // No brightness or speed after it: patterns did not play when speed followed straight on.
    fun playPattern(id: Int) {
        val p = findPattern(id) ?: return
        if (running != null) stop() // not for another pattern: stop() would flash the saved colour
        keep(id)
        if (!powered) setPower(true)
        sendPattern(id, p)
    }

    // After a restore: re-read everything cached from the store and put the saved colour back.
    fun reload() {
        val saved = store.pattern // read first: stop() clears it
        stop(); pendingPower = null; pendingMode = null
        keep(saved.takeIf { findPattern(it) != null })
        bright = store.bright; palette = store.syncPal
        lock = store.syncPattern.takeIf { findPattern(it) != null }
        syncMode = pickableModes(store.syncModes).firstOrNull { it.name == store.syncSel } ?: PRESETS[0]
        autoPatterns = store.autoPatterns; flashy = store.flashy
        useArt(store.artPal); refreshPal(); restyle()
        if (ble.connected) sendSaved()
    }

    fun changeBright(v: Int) {
        bright = v; store.bright = v
        // while a pattern plays the sync loop sends it, so nothing lands right after a pattern command
        if (!patterned) ble.send("b", Cmd.bright(v))
    }

    fun changePalette(l: List<String>) { store.syncPal = l; palette = l; refreshPal() }

    private fun refreshPal() {
        palRgb = (art ?: palette).map(::rgbOf)
        beatRgb = beatPalette(palRgb)
        autoPats = if (autoPatterns) patternsFor(palRgb, flashy) else emptyMap()
        patSuited = patternSuited(flashy)
    }

    // After a style is tuned, saved or deleted: the running sync follows at once.
    fun restyle() {
        styles = tunedPresets(store.tuned) + store.syncModes
        styleNames = styles.map { it.name }.toSet()
        styleParts = suitedOf(styles)
    }

    fun useAutoPatterns(on: Boolean) { store.autoPatterns = on; autoPatterns = on; refreshPal() }

    fun useFlashy(on: Boolean) { store.flashy = on; flashy = on; refreshPal() }

    fun applyArt(l: List<String>) { if (store.artPal) { art = l; refreshPal() } }

    fun useArt(on: Boolean) {
        store.artPal = on
        if (on) (app as LanternApp).art.start() else { (app as LanternApp).art.stop(); art = null; refreshPal() }
    }

    // What a scene should remember: "" (static colour), "evening:Candle", "sync:Pulse" or "pattern:39".
    fun modeId() = when (val r = running) { null -> pattern?.let { "pattern:$it" } ?: ""; SCREEN -> ""; MIC -> "sync:${syncMode.name}"; else -> "evening:$r" }

    // Previous/next mode from the notification: sync modes switch live, evening modes restart.
    fun cycle(d: Int) {
        val r = running
        if (r == MIC) {
            val all = pickableModes(store.syncModes)
            syncMode = all[Math.floorMod(all.indexOfFirst { it.name == syncMode.name } + d, all.size)]
            store.syncSel = syncMode.name
        } else if (r != null && r != SCREEN) startMode(MODES[Math.floorMod(MODES.indexOf(r) + d, MODES.size)])
    }

    // Put the strip back to the user's pattern or saved static colour, and brightness.
    fun sendSaved() {
        last = -1
        val id = pattern
        val p = id?.let(::findPattern)
        if (id != null && p != null) {
            ble.send("b", Cmd.bright(store.bright))
            sendPattern(id, p)
            return
        }
        val c = rgbOf(store.color)
        light = packRgb(c)
        ble.send("b", Cmd.bright(store.bright)) // first: whatever replaces the colour under "c" must be last, or a pattern may not start
        ble.send("c", Cmd.color(c[0].toInt(), c[1].toInt(), c[2].toInt()))
    }

    // A static colour picked by the user: ends whatever is running.
    fun showColor(hex: String) {
        stop(); light = packRgb(rgbOf(hex)); ble.send("c", colorCmd(hex))
    }

    // Called by the service once it is foreground; null if the token was refused.
    fun attachProjection(mpm: MediaProjectionManager) {
        val r = projReq; projReq = null
        proj.complete(r?.let { runCatching { mpm.getMediaProjection(it.first, it.second) }.getOrNull() })
    }

    private fun begin(name: String, body: suspend CoroutineScope.() -> Unit, io: Boolean = false) {
        job?.cancel()
        if (patterned) ble.send("sp", Cmd.speed(store.fspeed)) // e.g. an evening scene started over a sync pattern
        patterned = false
        keep(null)
        running = name; last = -1; holding = false // a new run has to pick a style first
        if (!powered) setPower(true)
        ble.send("b", Cmd.bright(store.bright))
        ble.fast(io) // io = music or screen sync
        if (io) wake.release() else wake.acquire(12 * 3_600_000L) // shortcut: 12 h cap, so a forgotten Candle cannot hold the CPU for days
        job = scope.launch(if (io) Dispatchers.IO else Dispatchers.Main, block = body)
        app.startForegroundService(Intent(app, LanternService::class.java)) // reads [running] for the service type
    }

    fun stop() {
        job?.cancel(); job = null
        wake.release(); ble.fast(false)
        holding = false
        if (running != null || pattern != null) {
            if (patterned) ble.send("sp", Cmd.speed(store.fspeed)) // before sendSaved(), which ends the pattern
            patterned = false
            keep(null) // before sendSaved(), so it sends the colour
            running = null; live = LiveState(); autoName = ""; autoStarted = false; phoneSource = false
            app.stopService(Intent(app, LanternService::class.java))
            sendSaved()
        }
        (app as LanternApp).checkIdle()
    }

    fun startMode(name: String) {
        if (name !in MODES) return // e.g. a scene saved with a mode that was since removed
        store.lastMode = name
        val w = when (name) {
            "Candle" -> Wander(CANDLE, 0.35f, 0.35f)
            "Fireplace" -> Wander(FIRE, 0.5f, 0.6f)
            "Lava lamp" -> Wander(LAVA, 0.04f, 0.1f)
            else -> null
        }
        val t0 = SystemClock.elapsedRealtime()
        val ms = 1000L / store.modeRate // read once per start
        begin(name, {
            while (isActive) {
                push(frame(name, w, (SystemClock.elapsedRealtime() - t0) / 1000f))
                delay(ms)
            }
        })
    }

    private fun frame(name: String, w: Wander?, t: Float): FloatArray {
        val sp = store.mspeed / 40f
        return when (name) {
            "Slow fade" -> cyc(store.fade.map(::rgbOf), t * sp / 6)
            "Breathing" -> scale(rgbOf(store.color), 0.12f + 0.88f * sin(t * sp * PI.toFloat() / 4).pow(2))
            "Ocean" -> mix(OCEAN_A, OCEAN_B, (sin(t * sp * 0.6f) + sin(t * sp * 0.23f)) / 4 + 0.5f)
            "Aurora" -> cyc(AURORA, t * sp / 8)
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
            val buf = ShortArray(1024) // samples are analysed and dropped, never stored
            val tempo = AubioTempo.create(rate) // null if the native library is missing
            val an = Analyzer(rate, tempo); val lt = LiveTracker("${if (phone) "Phone" else "Mic"} ${rate / 1000.0} kHz")
            val pacer = Pacer(1000L / store.syncRate) // read once per start
            var due = 0L // when the last post goes out; never moves back, so posts cannot overtake each other
            // The checks drop a post that lands after stop() or a restarted sync. Phone audio is captured before a Bluetooth speaker plays it, so posts wait.
            fun post(body: () -> Unit) {
                due = maxOf(due, SystemClock.uptimeMillis() + if (phone) store.lightDelay else 0)
                main.postAtTime({ if (isActive && running == MIC) body() }, due)
            }
            var beat = false; var kick = false; var snare = false; var hat = false; var lastSend = 0L
            val dd = DropDetector(); var burstUntil = 0L
            val dj = AutoDj(); val engine = SyncEngine()
            val pdj = AutoDj(suited = patSuited); val ps = PatternSync()
            var style = syncMode.name
            var wasPat = false
            var posted = -1
            rec.startRecording()
            try {
                while (isActive) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) { withContext(Dispatchers.Main) { ble.note("Audio read failed"); stop() }; break }
                    if (n == 0) continue
                    val now = SystemClock.elapsedRealtime()
                    val a = an.feed(buf, n, now)
                    beat = beat || a.beat
                    if (a.beat && !a.guess) lt.beat(now) // the tempo comes from heard beats only
                    kick = kick || a.kick; snare = snare || a.snare; hat = hat || a.hat
                    val drop = dd.feed(now, a.level, a.bass)
                    val sm = syncMode
                    val auto = sm.name == AUTO.name
                    val pat = sm.name == PATTERN_STYLE.name
                    val bpm = an.bpm().takeIf { it > 0f } ?: lt.bpm().toFloat() // aubio when locked on, else the median beat gap
                    val locked = lock
                    val energy = store.autoEnergy; val pace = store.autoPace // read live
                    if (auto) { dj.energy = energy; dj.pace = pace; dj.patterns = autoPats; dj.suited = styleParts; dj.own = styleNames; dj.hold = holding; dj.feed(now, a.copy(bpm = bpm), drop) }
                    if (pat) {
                        pdj.energy = energy; pdj.pace = pace; pdj.suited = patSuited; pdj.lock = locked?.let(::findPattern); pdj.hold = holding
                        pdj.feed(now, a.copy(bpm = bpm), drop)
                    }
                    val djPat = if (auto && dj.style !in styleNames) PATTERNS.firstOrNull { it.name == dj.style } else null // Auto picked a pattern
                    val onPat = pat || djPat != null
                    if (drop && onPat) beat = true // a drop is a full-brightness hit
                    if (drop && store.drops && !onPat) burstUntil = now + 600 // white burst on the drop; a colour would end a pattern
                    if (!pacer.ready(now)) continue
                    val dt = (now - lastSend).coerceAtMost(100); lastSend = now
                    val trim = trimOf(store.psens)
                    var input = a.copy(beat = beat, kick = kick, snare = snare, hat = hat, bpm = bpm)
                    if (auto) dj.climb(now)?.let { input = input.copy(swing = 0.8f * it + 0.2f * a.swing) }
                    if (sm.name != style) { style = sm.name; posted = -1 }
                    val left = wasPat && !onPat
                    if (onPat != wasPat) { ps.reset(); posted = -1 }
                    wasPat = onPat
                    if (reconnected) { reconnected = false; ps.reset() }
                    val act = if (pat) pdj else dj
                    val sec = act.section
                    val want = when {
                        !pat -> djPat?.inDirection(dj.reverse)
                        locked == null && pdj.changes == 0 -> null
                        else -> PATTERNS.first { it.name == pdj.style }.let { if (locked == null) it.inDirection(pdj.reverse) else it.sameWay(locked, pdj.reverse) }
                    }
                    // both engines run every frame, so silence and fades carry over between styles and patterns
                    val played = ps.frame(now, want, input, sec, act.climb(now), bright, dt, trim)
                    val step = if (onPat) played else null
                    val pt = want?.let(::findPattern)
                    val named = if (auto) dj.style else sm.name
                    val mode = if (onPat) PRESETS[0] else styles.firstOrNull { it.name == named } ?: if (auto) PRESETS[0] else sm
                    // nothing visible to crossfade from after a pattern, so cut
                    val col = engine.frame(mode, input, palRgb, if (auto) dj.changes else 0, dt, trim, cut = !auto || dj.cut || left, beatPal = beatRgb)
                    // on a pattern the colour only drives the on-screen lamp and the live stats; null until a pattern is chosen
                    val c = if (step == null) (if (now < burstUntil) WHITE else col) else pt?.let { scale(patternStripes(it)[0], step.env) }
                    beat = false; kick = false; snare = false; hat = false
                    val k = if (c != null) packRgb(c) else light
                    val nm = if (onPat) pt?.name ?: "" else if (auto) dj.style else ""
                    val ls = lt.frame(now, a, k, (a.level * trim).coerceIn(0f, 1f), if (onPat) ps.quiet else engine.quiet, an.gain.peak)
                    val cmds = step != null && (step.pattern != null || step.bright != null || step.speed != null) // never dropped
                    // hop to main only on change
                    if (cmds || left || k != posted || ls != null || nm != autoName || sec != autoSection) {
                        posted = k
                        post {
                            if (left) last = -1
                            if (step != null) sendStep(step, k) else if (c != null) push(c)
                            if (left) leavePatterns()
                            autoName = nm; autoSection = sec; if (ls != null) live = ls
                        }
                    }
                }
            } finally {
                rec.stop(); rec.release(); tempo?.close()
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
            var cur: FloatArray? = null; var posted = -1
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
                    val k = packRgb(c)
                    val ls = lt.frame(SystemClock.elapsedRealtime(), Audio(0f, 0f, 0f, 0f, false), k, 1f, 0f, 1f)
                    if (k != posted || ls != null) { posted = k; main.post { if (running == SCREEN) { push(c); if (ls != null) live = ls } } }
                }
            } finally {
                vd?.release(); reader.close()
                mp.unregisterCallback(cb); mp.stop()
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
