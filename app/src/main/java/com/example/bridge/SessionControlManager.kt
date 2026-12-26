package com.example.bridge

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class SessionControlManager(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_session_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.notif_channel_session_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showSessionNotification(session: ActiveSessionInfo) {
        ensureChannel()
        if (!hasNotificationPermission()) return

        val returnIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val returnPending = PendingIntent.getActivity(
            context,
            101,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val resetDpiIntent = Intent(context, SessionControlReceiver::class.java).apply {
            action = SessionControlReceiver.ACTION_RESET_DPI
            putExtra(SessionControlReceiver.EXTRA_PACKAGE_NAME, session.packageName)
        }
        val resetDpiPending = PendingIntent.getBroadcast(
            context,
            102,
            resetDpiIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val forceStopIntent = Intent(context, SessionControlReceiver::class.java).apply {
            action = SessionControlReceiver.ACTION_FORCE_STOP
            putExtra(SessionControlReceiver.EXTRA_PACKAGE_NAME, session.packageName)
        }
        val forceStopPending = PendingIntent.getBroadcast(
            context,
            103,
            forceStopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dpiText = if (session.appliedDpi > 0) "${session.appliedDpi} DPI" else "系统默认"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.notif_session_title, session.displayName))
            .setContentText(context.getString(R.string.notif_session_body, session.strategyLabel, dpiText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(returnPending)
            .addAction(0, context.getString(R.string.action_back_to_launcher), returnPending)
            .addAction(0, "恢复 DPI", resetDpiPending)
            .addAction(0, context.getString(R.string.action_force_stop), forceStopPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    fun dismissSessionNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    companion object {
        const val CHANNEL_ID = "questbridge_session_control"
        const val NOTIFICATION_ID = 3099
    }
}
