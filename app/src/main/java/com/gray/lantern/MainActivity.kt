package com.gray.lantern

import android.Manifest
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// What the screens can ask the activity to do (permissions and consent dialogs live here).
class Ui(val connect: () -> Unit, val startMode: (String) -> Unit, val startSync: () -> Unit)

class MainActivity : ComponentActivity() {
    private lateinit var ble: Ble
    private lateinit var runner: Runner
    private var pending: (() -> Unit)? = null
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

    private val askProjection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val d = it.data
        if (it.resultCode == RESULT_OK && d != null) runner.startSync(it.resultCode, d) else ble.note("Phone audio permission denied")
    }

    // Phone audio asks for screen-capture consent every time (the token is single use).
    private fun startSync() {
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) { ble.note("Connect first"); return }
        if (!granted(Manifest.permission.RECORD_AUDIO)) { pending = { startSync() }; askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!(application as LanternApp).store.phoneAudio) runner.startSync()
        else askProjection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as LanternApp
        ble = app.ble
        runner = app.runner
        val store = app.store
        val ui = Ui(::connect, ::startMode, ::startSync)
        setContent {
            CompositionLocalProvider(LocalReduced provides reducedMotion()) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Cyan, onPrimary = Void, background = Void, onBackground = Frost,
                        surface = Color(0xFF1B1340), onSurface = Frost, outline = Edge,
                    ),
                ) {
                    var tab by remember { mutableIntStateOf(0) }
                    Backdrop {
                        key(tab) {
                            Column(
                                Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
                                    .padding(16.dp, 18.dp, 16.dp, 100.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                when (tab) {
                                    0 -> HomeScreen(ble, store, runner, ui)
                                    1 -> EffectsScreen(store, runner, ui)
                                    2 -> MusicScreen(ble, store, runner, ui)
                                    else -> LabScreen(ble, store)
                                }
                            }
                        }
                        NavBar(tab, { tab = it }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 12.dp))
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && runner.running == null) ble.disconnect()
    }
}
