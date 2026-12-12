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

// Keeps the process alive while a mode or mic sync runs with the screen off.
class LanternService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val runner = (application as LanternApp).runner
        if (intent?.action == STOP) { runner.stop(); stopSelf(); return START_NOT_STICKY }

        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("lantern", "Lantern", NotificationManager.IMPORTANCE_LOW),
        )
        val mode = runner.running
        val stop = PendingIntent.getService(this, 0, Intent(this, LanternService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "lantern")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Lantern: ${if (mode == MIC) "music sync" else mode} running")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Stop", stop).build())
            .build()
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (mode == MIC) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (runner.projReq != null) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        startForeground(1, n, type)
        // getMediaProjection is only allowed once we are foreground with the mediaProjection type
        if (runner.projReq != null) runner.attachProjection(getSystemService(MediaProjectionManager::class.java))
        if (mode == null) stopSelf() // stopped before we got going
        return START_NOT_STICKY
    }

    companion object { const val STOP = "com.gray.lantern.STOP" }
}
