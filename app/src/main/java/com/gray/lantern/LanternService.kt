package com.gray.lantern

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.projection.MediaProjectionManager
import android.os.IBinder

// Keeps the process alive while a mode, music sync or screen sync runs with the screen off.
class LanternService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val runner = (application as LanternApp).runner
        val nm = getSystemService(NotificationManager::class.java)
        val action = intent?.action
        if (action == STOP) { runner.stop(); stopSelf(); return START_NOT_STICKY }
        if (action != null) { // notification buttons: change things, refresh the text, stay foreground as we are
            when (action) {
                PREV -> runner.cycle(-1)
                NEXT -> runner.cycle(1)
                DOWN -> runner.changeBright((runner.bright - 10).coerceAtLeast(1))
                UP -> runner.changeBright((runner.bright + 10).coerceAtMost(100))
            }
            if (runner.running == null) stopSelf() else nm.notify(1, build(runner))
            return START_NOT_STICKY
        }

        nm.createNotificationChannel(NotificationChannel("lantern", "Lantern", NotificationManager.IMPORTANCE_LOW))
        val mode = runner.running
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (mode == MIC) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (runner.projReq != null) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        startForeground(1, build(runner), type)
        // getMediaProjection is only allowed once we are foreground with the mediaProjection type
        if (runner.projReq != null) runner.attachProjection(getSystemService(MediaProjectionManager::class.java))
        if (mode == null) stopSelf() // stopped before we got going
        return START_NOT_STICKY
    }

    private fun act(action: String, label: String, icon: Int, req: Int) = Notification.Action.Builder(
        Icon.createWithResource(this, icon), label,
        PendingIntent.getService(this, req, Intent(this, LanternService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
    ).build()

    private fun build(runner: Runner): Notification {
        val what = when (val m = runner.running) {
            MIC -> "music sync · ${runner.syncMode.name}${if (runner.autoName.isNotEmpty()) " → ${runner.autoName}" else ""}"
            SCREEN -> "screen colour"
            else -> m ?: ""
        }
        val nb = Notification.Builder(this, "lantern")
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("Lantern: $what running")
            .setContentText("Brightness ${runner.bright}%")
            .setOngoing(true)
        if (!(application as LanternApp).store.notifControls) return nb.build()
        return nb
            .addAction(act(PREV, "Previous mode", android.R.drawable.ic_media_previous, 1))
            .addAction(act(NEXT, "Next mode", android.R.drawable.ic_media_next, 2))
            .addAction(act(DOWN, "Brightness −", android.R.drawable.arrow_down_float, 3))
            .addAction(act(UP, "Brightness +", android.R.drawable.arrow_up_float, 4))
            .addAction(act(STOP, "Stop", android.R.drawable.ic_menu_close_clear_cancel, 0))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1, 4)) // media style shows all five buttons
            .build()
    }

    companion object {
        const val STOP = "com.gray.lantern.STOP"
        const val PREV = "com.gray.lantern.PREV"
        const val NEXT = "com.gray.lantern.NEXT"
        const val DOWN = "com.gray.lantern.DOWN"
        const val UP = "com.gray.lantern.UP"
    }
}
