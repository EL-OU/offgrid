package app.echostone.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.echostone.R
import app.echostone.ui.MainActivity

class Notifier(private val context: Context) {
    private val nm = NotificationManagerCompat.from(context)

    init {
        val sys = context.getSystemService(NotificationManager::class.java)
        sys.createNotificationChannel(
            NotificationChannel(CH_SERVICE, context.getString(R.string.channel_service), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        sys.createNotificationChannel(NotificationChannel(CH_MESSAGES, context.getString(R.string.channel_messages), NotificationManager.IMPORTANCE_HIGH))
        sys.createNotificationChannel(
            NotificationChannel(CH_SOS, context.getString(R.string.channel_sos), NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 200, 600, 200, 600)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
                setBypassDnd(true)
            },
        )
        sys.createNotificationChannel(
            NotificationChannel(CH_CALLS, context.getString(R.string.channel_calls), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
        )
        sys.createNotificationChannel(NotificationChannel(CH_REQUESTS, context.getString(R.string.channel_requests), NotificationManager.IMPORTANCE_HIGH))
    }

    private fun openApp(route: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            route?.let { putExtra(MainActivity.EXTRA_ROUTE, it) }
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun canPost() = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun serviceNotification(nearby: Int, connected: Int): Notification =
        NotificationCompat.Builder(context, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(context.getString(R.string.service_title))
            .setContentText(context.getString(R.string.service_text, nearby, connected))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(null, 1))
            .addAction(0, context.getString(R.string.service_stop), android.app.PendingIntent.getService(
                context, 7, android.content.Intent(context, MeshService::class.java).setAction(MeshService.ACTION_STOP),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
            .build()

    fun updateService(nearby: Int, connected: Int) {
        if (canPost()) runCatching { nm.notify(ID_SERVICE, serviceNotification(nearby, connected)) }
    }

    fun showMessage(conversationId: String, title: String, text: String?) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(context, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(title)
            .setContentText(text ?: context.getString(R.string.new_message))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openApp("chat/$conversationId", conversationId.hashCode()))
            .build()
        runCatching { nm.notify(conversationId.hashCode(), n) }
    }

    fun showSos(packetId: String, sender: String?, message: String, hops: Int) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(context, CH_SOS)
            .setSmallIcon(R.drawable.ic_stat_sos)
            .setColor(0xFFD32F2F.toInt())
            .setContentTitle(context.getString(R.string.sos_notification_title, sender ?: context.getString(R.string.unknown_person)))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$message\n" + context.getString(R.string.hops_away, hops)))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp("emergency", packetId.hashCode()))
            .build()
        runCatching { nm.notify(packetId.hashCode(), n) }
    }

    fun showConnectionRequest(name: String) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(context, CH_REQUESTS)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(context.getString(R.string.connection_request_title))
            .setContentText(context.getString(R.string.connection_request_text, name))
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .setContentIntent(openApp("nearby", 7))
            .build()
        runCatching { nm.notify(ID_REQUEST, n) }
    }

    fun showIncomingCall(name: String, video: Boolean) {
        if (!canPost()) return
        val open = openApp("call", 9)
        val n = NotificationCompat.Builder(context, CH_CALLS)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(context.getString(if (video) R.string.incoming_video_call else R.string.incoming_voice_call))
            .setContentText(name)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .build()
        runCatching { nm.notify(ID_CALL, n) }
    }

    fun showCheckInReminder(minutesLeft: Int) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(context, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(context.getString(R.string.checkin_reminder_title))
            .setContentText(context.getString(R.string.checkin_reminder_text, minutesLeft))
            .setOnlyAlertOnce(true).setAutoCancel(true)
            .setContentIntent(openApp("checkin", 11))
            .build()
        runCatching { nm.notify(ID_CHECKIN, n) }
    }

    fun cancelIncomingCall() = nm.cancel(ID_CALL)

    companion object {
        const val CH_CALLS = "calls"
        const val ID_CALL = 1003
        const val ID_CHECKIN = 1004
        const val CH_SERVICE = "mesh_service"
        const val CH_MESSAGES = "messages"
        const val CH_SOS = "sos_alerts"
        const val CH_REQUESTS = "connection_requests"
        const val ID_SERVICE = 1001
        const val ID_REQUEST = 1002
    }
}
