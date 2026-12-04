package app.echostone.service

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.echostone.EchoStoneApp
import app.echostone.transport.Permissions
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps radios and the router alive while the app is in the background
 * (foreground service of type connectedDevice, with a permanent notification).
 * Started only after the user granted the radio permissions.
 */
class MeshService : LifecycleService() {

    override fun onCreate() {
        super.onCreate()
        val container = (application as EchoStoneApp).container
        val notification = container.notifier.serviceNotification(0, 0)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        try {
            ServiceCompat.startForeground(this, Notifier.ID_SERVICE, notification, type)
        } catch (e: Exception) {
            // Android 14+ refuses connectedDevice services without the radio permissions.
            stopSelf(); return
        }
        container.startMesh()
        lifecycleScope.launch {
            combine(container.transports.nearbyCount, container.mesh.neighbors) { nearby, n -> nearby to n.size }
                .collect { (nearby, connected) -> container.notifier.updateService(maxOf(nearby, connected), connected) }
        }
        // During a call, also declare microphone/camera use so audio keeps flowing if the screen turns off.
        lifecycleScope.launch {
            container.calls.state.collect { s ->
                if (Build.VERSION.SDK_INT < 30) return@collect
                var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                if (s.phase == app.echostone.call.CallPhase.ACTIVE) {
                    if (Permissions.granted(this@MeshService, android.Manifest.permission.RECORD_AUDIO)) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    if (s.cameraOn && Permissions.granted(this@MeshService, android.Manifest.permission.CAMERA)) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                runCatching { ServiceCompat.startForeground(this@MeshService, Notifier.ID_SERVICE, container.notifier.serviceNotification(0, container.mesh.neighbors.value.size), t) }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            (application as EchoStoneApp).container.stopMesh()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RESTART_RADIOS) (application as EchoStoneApp).container.transports.restart()
        return START_STICKY
    }

    override fun onDestroy() {
        (application as EchoStoneApp).container.stopMesh()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "app.echostone.STOP"
        private const val ACTION_RESTART_RADIOS = "app.echostone.RESTART_RADIOS"

        fun start(context: Context) {
            if (Permissions.missing(context).any { it.startsWith("android.permission.BLUETOOTH") || it.contains("LOCATION") }) return
            ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java))
        }

        fun restartRadios(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java).setAction(ACTION_RESTART_RADIOS))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MeshService::class.java).setAction(ACTION_STOP))
        }
    }
}
