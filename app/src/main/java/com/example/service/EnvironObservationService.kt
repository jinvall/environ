package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * User-controlled foreground service for persistent environmental observation.
 * Respects Android 14+ foregroundServiceType="dataSync" and exposes explicit stop action.
 */
class EnvironObservationService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            isRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val modeLabel = intent?.getStringExtra(EXTRA_MODE_LABEL) ?: "Balanced"
        isRunning = true
        startForeground(NOTIFICATION_ID, buildNotification("Observing ($modeLabel) — Tap to inspect"))
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "ENVIRON Observation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active environmental sensor observation status"
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, EnvironObservationService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ENVIRON Observatory Active")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "environ_observation_channel"
        const val NOTIFICATION_ID = 1042
        const val ACTION_STOP = "com.example.environ.STOP_OBSERVATION"
        const val EXTRA_MODE_LABEL = "mode_label"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context, modeLabel: String) {
            val intent = Intent(context, EnvironObservationService::class.java).apply {
                putExtra(EXTRA_MODE_LABEL, modeLabel)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EnvironObservationService::class.java))
            isRunning = false
        }
    }
}
