package com.gray.lantern

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper

// One Ble, Store and Runner shared by the activity, the service and the tile.
class LanternApp : Application() {
    val ble by lazy { Ble(this, { visible }) { store.mac } }
    val store by lazy { Store(getSharedPreferences("lantern.v1", Context.MODE_PRIVATE)) }
    val runner by lazy { Runner(this, ble, store) }
    val art by lazy { Art(this) }
    val autoSync by lazy { AutoSync(this) }
    val updater by lazy { Updater(this) }
    var visible = false // MainActivity is on screen; set it through [setVisible]
        private set
    private val h = Handler(Looper.getMainLooper())
    private val idle = Runnable { if (!visible && runner.running == null) ble.disconnect() }

    fun setVisible(v: Boolean) { visible = v; if (v) ble.retick(); checkIdle() }

    // Nothing on screen and nothing running: let the BLE link go after the idle time set in Settings (5 minutes by default) (the tile reconnects on tap).
    fun checkIdle() { h.removeCallbacks(idle); if (!visible && runner.running == null) if (store.idleMin > 0) h.postDelayed(idle, store.idleMin * 60_000L) }

    override fun onCreate() {
        super.onCreate()
        val info = packageManager.getPackageInfo(packageName, 0)
        store.migrate(updated = info.lastUpdateTime != info.firstInstallTime)
        store.applyCmd(); ble.writeMode = store.writeMode
        if (store.autoSync) autoSync.enable(true)
    }
}
