package com.gray.lantern

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

// Watches phone playback while the process is alive (app open or service running): offers to start sync when music starts,
// and stops a phone-audio or auto-started sync 10 s after playback ends.
class AutoSync(private val app: LanternApp) {
    private val am = app.getSystemService(AudioManager::class.java)
    private val h = Handler(Looper.getMainLooper())
    private var playing = false
    private var on = false
    private var offeredAt = -OFFER_GAP
    private val stopper = Runnable {
        val r = app.runner
        if (r.running == MIC && (r.phoneSource || r.autoStarted)) r.stop() // stop() puts the saved colour back
    }
    private val cb = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            val now = am.isMusicActive || configs.orEmpty().any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA || it.audioAttributes.usage == AudioAttributes.USAGE_GAME }
            if (now == playing) return
            playing = now
            if (now) { h.removeCallbacks(stopper); if (app.runner.running != MIC) offer() }
            else h.postDelayed(stopper, 10_000)
        }
    }

    fun enable(want: Boolean) {
        if (want == on) return
        on = want
        if (want) am.registerAudioPlaybackCallback(cb, h)
        else { am.unregisterAudioPlaybackCallback(cb); h.removeCallbacks(stopper); playing = false }
    }

    private fun offer() {
        if (!app.ble.connected) return
        val r = app.runner
        // A mic foreground service may only start while the app is visible; otherwise ask with a notification (consent is needed for phone audio anyway).
        if (app.visible && app.store.source == "mic" && app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            r.autoStarted = true; r.startSync(); return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - offeredAt < OFFER_GAP) return // play/pause flips would otherwise ping on every track
        offeredAt = now
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("lantern.auto", "Music detected", NotificationManager.IMPORTANCE_HIGH))
        val tap = PendingIntent.getActivity(
            app, 2, Intent(app, MainActivity::class.java).putExtra(MainActivity.START_SYNC, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(2, android.app.Notification.Builder(app, "lantern.auto")
            .setSmallIcon(R.drawable.ic_tile).setContentTitle("Music playing — tap to start sync")
            .setContentIntent(tap).setAutoCancel(true).build())
    }

    private companion object { const val OFFER_GAP = 15 * 60_000L }
}
