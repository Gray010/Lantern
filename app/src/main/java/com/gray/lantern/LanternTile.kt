package com.gray.lantern

import android.Manifest
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

// Quick Settings tile: tap toggles the strip (connecting first if needed), long-press opens the app (QS_TILE_PREFERENCES on MainActivity).
class LanternTile : TileService() {
    override fun onStartListening() = refresh()

    override fun onClick() {
        val app = application as LanternApp
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) { openApp(); return }
        if (app.store.tileAction == "last") { lastMode(app); refresh(); return }
        // the link may have been dropped while idle with the strip still on, so toggle the last known state either way
        if (!app.ble.connected) app.runner.connectAndSetPower(!app.runner.powered) else app.runner.setPower(!app.runner.powered)
        refresh()
    }

    // Risk: some Android versions may refuse starting a foreground service from a tile click; then we open the app instead.
    private fun lastMode(app: LanternApp) {
        val m = app.store.lastMode
        if (app.runner.running != null) app.runner.stop()
        else if (m.isEmpty()) openApp()
        else runCatching { if (app.ble.connected) app.runner.startMode(m) else app.runner.connectAndStartMode(m) }.onFailure { openApp() }
    }

    private fun refresh() {
        val app = application as LanternApp
        qsTile?.apply { state = if (app.runner.powered) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
    }

    @Suppress("DEPRECATION") // the Intent overload is the only one before API 34
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }

    companion object {
        fun update(app: LanternApp) = TileService.requestListeningState(app, ComponentName(app, LanternTile::class.java))
    }
}
