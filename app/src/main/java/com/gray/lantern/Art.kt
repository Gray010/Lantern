package com.gray.lantern

import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService

// Needs no code of its own: having it enabled in Settings lets MediaSessionManager.getActiveSessions() work for us.
class ArtListener : NotificationListenerService() {
    override fun onListenerConnected() { (application as LanternApp).art.start() }
}

// Reads the current track's cover from the active media sessions and turns it into a sync palette. The bitmap is never stored.
class Art(private val app: LanternApp) {
    private val msm = app.getSystemService(MediaSessionManager::class.java)
    private val comp = ComponentName(app, ArtListener::class.java)
    private val h = Handler(Looper.getMainLooper())
    private val hooked = HashMap<MediaSession.Token, MediaController>()
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { hook(it.orEmpty()) }
    private var listening = false
    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = update(metadata)
    }

    fun granted() = app.getSystemService(android.app.NotificationManager::class.java).isNotificationListenerAccessGranted(comp)

    fun start() {
        if (!app.store.artPal || !granted()) return
        runCatching {
            if (!listening) { msm.addOnActiveSessionsChangedListener(sessions, comp, h); listening = true }
            hook(msm.getActiveSessions(comp))
        }
    }

    fun stop() {
        if (listening) { msm.removeOnActiveSessionsChangedListener(sessions); listening = false }
        hook(emptyList())
    }

    // Follows the active sessions: callbacks on ended sessions are removed, so their controllers are not kept.
    private fun hook(cs: List<MediaController>) {
        val now = cs.associateBy { it.sessionToken }
        hooked.keys.filter { it !in now }.forEach { hooked.remove(it)?.unregisterCallback(cb) }
        now.forEach { (t, c) ->
            if (hooked.putIfAbsent(t, c) == null) c.registerCallback(cb, h)
            update(c.metadata)
        }
    }

    private fun update(md: MediaMetadata?) {
        val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) ?: return
        runCatching {
            val px = IntArray(32 * 32)
            Bitmap.createScaledBitmap(bmp, 32, 32, true).getPixels(px, 0, 32, 0, 0, 32, 32)
            val pal = extractPalette(px).map { "#%06X".format(it) }
            if (pal.size >= 2) app.runner.applyArt(pal)
        }
    }
}
