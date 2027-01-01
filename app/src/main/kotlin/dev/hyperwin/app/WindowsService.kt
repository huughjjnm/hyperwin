package dev.hyperwin.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log

/**
 * A foreground service while Windows runs. Android silences the microphone of an app in the
 * background unless a service of type microphone runs, and the service also keeps the app, and so
 * the VM, from being put away while the user is elsewhere. Type mediaPlayback covers Windows' sound.
 *
 * The service outlives a VM restart. The app starts the next VM right away, so stopping the service
 * and asking for another one in the gap only adds a deadline Android may miss while the phone is
 * busy booting that VM (issue #3: Start menu -> Restart, then the app was killed for a
 * startForegroundService() that did not call startForeground() in time).
 */
class WindowsService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        val ok = becomeForeground()
        pending = false
        if (ok) foreground = true
        if (app == null) {     // stopped before Android got here
            foreground = false
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            foreground = false
            pending = false
        }
        super.onDestroy()
    }

    /** Puts up the ongoing notification and becomes foreground with the types the permissions allow. */
    private fun becomeForeground(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.misc_notification_channel_windows), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.misc_notification_title_windows))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        val media = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        val type = if (GuestAudio.micPermitted(this)) media or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else media
        return runCatching { startForeground(NOTE_ID, note, type); true }.getOrElse { microphone ->
            Log.w(TAG, "foreground with the microphone refused", microphone)
            runCatching { startForeground(NOTE_ID, note, media); true }.getOrElse { refused ->
                Log.w(TAG, "foreground service refused", refused)
                false
            }
        }
    }

    companion object {
        private const val TAG = "HyperWin"
        private const val CHANNEL = "windows"
        private const val NOTE_ID = 1
        @Volatile private var app: Context? = null
        @Volatile private var pending = false        // startForegroundService sent, onStartCommand not in yet
        @Volatile private var foreground = false     // up as a foreground service
        @Volatile private var instance: WindowsService? = null

        /** When the VM starts, while the app is in front. No-op while the service already runs. */
        fun start(ctx: Context) {
            val c = ctx.applicationContext
            app = c
            if (foreground || pending) return
            pending = true
            runCatching { c.startForegroundService(Intent(c, WindowsService::class.java)) }
                .onFailure { pending = false; Log.w(TAG, "could not start the foreground service", it) }
        }

        /** Again with the service types the permissions allow now. */
        fun refresh(ctx: Context) {
            if (app == null) return
            val s = instance
            if (s != null && foreground) {
                // Already up: renew the types in place. Asking Android for another start would only arm its deadline again.
                s.mainExecutor.execute { if (foreground && instance === s) s.becomeForeground() }
            } else start(ctx)
        }

        fun stop() {
            val c = app
            app = null
            // Stopping a service before its startForeground() crashes the app, so then it stops itself.
            if (pending || c == null) return
            foreground = false
            runCatching { c.stopService(Intent(c, WindowsService::class.java)) }
        }
    }
}
