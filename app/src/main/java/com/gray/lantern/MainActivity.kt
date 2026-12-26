package com.gray.lantern

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.IntentSender
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// The accent follows the light; reading it here keeps colour frames from recomposing the whole app.
@Composable
private fun Accent(runner: Runner, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalAccent provides accentOf(runner.light), content = content)

// What the screens can ask the activity to do (permissions and consent dialogs live here).
class Ui(
    val connect: () -> Unit, val startMode: (String) -> Unit, val startSync: () -> Unit,
    val pair: () -> Unit, val pickPhoto: () -> Unit, val openListenerSettings: () -> Unit, val listenerGranted: () -> Boolean, val setAutoSync: (Boolean) -> Unit,
    val backup: () -> Unit, val restore: () -> Unit, val setShowLab: (Boolean) -> Unit,
)

class MainActivity : ComponentActivity() {
    private lateinit var ble: Ble
    private lateinit var runner: Runner
    private var pending: (() -> Unit)? = null
    private var showLab by mutableStateOf(true) // held here so Settings can hide the Lab tab at once
    private var gen by mutableIntStateOf(0) // bumped after a restore so the open screen re-reads the store
    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) ble.connect() else ble.note("Bluetooth permission denied")
    }
    // denied notifications only hide the notification; the mode still runs
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { pending?.invoke(); pending = null }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) pending?.invoke() else ble.note("Microphone permission denied")
        pending = null
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    // The system's pairing dialog lists nearby BLE devices without BLUETOOTH_SCAN or location; the result arrives in onAssociationCreated.
    private val askPair = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
    private fun pair() {
        val req = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothLeDeviceFilter.Builder().setScanFilter(ScanFilter.Builder().build()).build())
            .setSingleDevice(false).build()
        getSystemService(CompanionDeviceManager::class.java).associate(req, mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(sender: IntentSender) { askPair.launch(IntentSenderRequest.Builder(sender).build()) }
            override fun onAssociationCreated(info: AssociationInfo) {
                val m = info.deviceMacAddress?.toString()?.uppercase() ?: return
                ble.disconnect(); (application as LanternApp).store.mac = m
                ble.note("Paired $m"); connect()
            }
            override fun onFailure(error: CharSequence?) { ble.note("Pairing cancelled${error?.let { ": $it" } ?: ""}") }
        })
    }

    private fun connect() {
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)) ble.connect()
        else askPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    // The foreground service type connectedDevice needs BLUETOOTH_CONNECT, so connect first.
    private fun startMode(name: String) {
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) { ble.note("Connect first"); return }
        if (granted(Manifest.permission.POST_NOTIFICATIONS)) runner.startMode(name)
        else { pending = { runner.startMode(name) }; askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    private val askBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write((application as LanternApp).store.exportAll().toByteArray()) } }
            .onSuccess { ble.note("Backup saved") }.onFailure { ble.note("Could not save the backup") }
    }

    private val askRestore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val app = application as LanternApp
        val m = runCatching { // 1 MB cap: a bigger file is not ours
            val b = contentResolver.openInputStream(uri)!!.use { it.readNBytes(1_048_577) }
            if (b.size > 1_048_576) null else decodeBackup(String(b))
        }.getOrNull()
        if (m == null) { ble.note("Not a Lantern backup"); return@registerForActivityResult }
        app.store.importAll(m)
        app.store.migrate(updated = false)
        app.store.applyCmd(); ble.writeMode = app.store.writeMode; app.autoSync.enable(app.store.autoSync)
        runner.reload(); showLab = app.store.showLab; gen++
        ble.note("Restored backup")
    }

    private val askProjection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val d = it.data
        val screen = (application as LanternApp).store.source == "screen"
        if (it.resultCode == RESULT_OK && d != null) { if (screen) runner.startScreen(it.resultCode, d) else runner.startSync(it.resultCode, d) }
        else ble.note(if (screen) "Screen capture permission denied" else "Phone audio permission denied")
    }

    // Photo Picker needs no storage permission. The photo is shrunk to 32 x 32, its colours become the sync palette, then it is dropped.
    private val askPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { dec, _, _ ->
                dec.setTargetSize(32, 32); dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val px = IntArray(32 * 32)
            bmp.getPixels(px, 0, 32, 0, 0, 32, 32)
            val pal = extractPalette(px).map { "#%06X".format(it) }
            if (pal.size >= 2) runner.changePalette(pal) else ble.note("Not enough colour in that photo")
        }.onFailure { ble.note("Could not read that photo") }
    }

    // Phone audio and screen colour ask for screen-capture consent every time (the token is single use).
    private fun startSync() {
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) { ble.note("Connect first"); return }
        val source = (application as LanternApp).store.source
        if (source != "screen" && !granted(Manifest.permission.RECORD_AUDIO)) { pending = { startSync() }; askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        if (source == "mic") runner.startSync()
        else askProjection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    // "Music playing — tap to start sync" notification
    private fun handle(i: Intent?) {
        if (i?.getBooleanExtra(START_SYNC, false) == true && runner.running == null) {
            i.removeExtra(START_SYNC)
            getSystemService(NotificationManager::class.java).cancel(2)
            runner.autoStarted = true
            startSync()
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    override fun onStart() { super.onStart(); (application as LanternApp).setVisible(true); (application as LanternApp).updater.checkDaily() }
    override fun onStop() { super.onStop(); (application as LanternApp).setVisible(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as LanternApp
        ble = app.ble
        runner = app.runner
        val store = app.store
        val ui = Ui(
            ::connect, ::startMode, ::startSync, ::pair,
            { askPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            { app.art.granted() },
            { store.autoSync = it; app.autoSync.enable(it) },
            { askBackup.launch("lantern-backup.json") }, { askRestore.launch(arrayOf("application/json", "*/*")) },
            { store.showLab = it; showLab = it },
        )
        showLab = store.showLab
        handle(intent)
        // saved strip: connect straight away so the controls are live by the time the screen is up
        if (savedInstanceState == null && store.connectOnOpen && !ble.connected && granted(Manifest.permission.BLUETOOTH_CONNECT)) ble.connect()
        setContent {
            CompositionLocalProvider(LocalReduced provides reducedMotion()) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Cyan, onPrimary = Void, background = Void, onBackground = Frost,
                        surface = Raised, onSurface = Frost, outline = Edge,
                    ),
                ) {
                    var tab by rememberSaveable { mutableIntStateOf(store.startTab.takeIf { it != 3 || showLab } ?: 0) }
                    var page by rememberSaveable { mutableStateOf("") } // sub-page of Effects, Music or Settings
                    var glow by rememberSaveable { mutableStateOf(false) }
                    val go = { p: String -> page = p }
                    val back = { page = if (page.startsWith("edit:") || page.startsWith("tune:")) "styles" else "" }
                    val openGlow = { glow = true }
                    BackHandler(page.isNotEmpty()) { back() }
                    BackHandler(glow) { glow = false }
                    Accent(runner) {
                        Backdrop {
                            // cross-fade between pages; motion() snaps when animations are off. gen re-reads the store after a restore
                            key(gen) { Crossfade(tab to page, label = "tab", animationSpec = motion()) { (t, p) ->
                                // the glow screens run up under the status bar, the others start below it
                                val lamp = p.isEmpty() && t <= 2
                                Column(
                                    Modifier.fillMaxSize().then(if (lamp) Modifier else Modifier.statusBarsPadding())
                                        .verticalScroll(rememberScrollState()).then(if (lamp) Modifier.statusBarsPadding() else Modifier)
                                        .navigationBarsPadding().padding(MARGIN, if (lamp) 0.dp else 16.dp, MARGIN, 112.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    when (t) {
                                        0 -> HomeScreen(ble, store, runner, ui, openGlow)
                                        1 -> EffectsScreen(ble, store, runner, ui, p, go, back, openGlow)
                                        2 -> MusicScreen(store, runner, ui, p, go, back, openGlow)
                                        3 -> LabScreen(ble, store, runner)
                                        else -> SettingsScreen(ble, store, runner, ui, p, go, back)
                                    }
                                }
                            } }
                            // keeps the status bar readable over scrolled content
                            Box(Modifier.fillMaxWidth().background(Void.copy(alpha = 0.4f)).statusBarsPadding())
                            // scroll-edge fade: content dissolves under the floating bar instead of colliding with it
                            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Void.copy(alpha = 0.9f)))).navigationBarsPadding().height(96.dp))
                            NavBar(tab, (0..4).filter { it != 3 || showLab }, { tab = it; page = "" }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(MARGIN, 0.dp, MARGIN, 12.dp))
                            if (glow) GlowScreen(runner, store) { glow = false }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Measure.stop() // its listener is on this window
        if (isFinishing && runner.running == null) ble.disconnect()
    }

    companion object { const val START_SYNC = "startSync" }
}
