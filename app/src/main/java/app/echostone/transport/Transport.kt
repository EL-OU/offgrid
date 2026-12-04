package app.echostone.transport

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.echostone.core.mesh.TransportKind
import kotlinx.coroutines.flow.StateFlow

enum class TransportState {
    /** Hardware or Android version cannot do this. */
    UNSUPPORTED,
    DISABLED_BY_USER,
    /** Bluetooth / Wi-Fi switched off. */
    RADIO_OFF,
    MISSING_PERMISSION,
    STARTING,
    RUNNING,
    ERROR,
}

data class TransportStatus(
    val kind: TransportKind,
    val state: TransportState,
    /** Nearby Echo Stone devices currently heard on this radio (real sightings, never estimated). */
    val discovered: Int = 0,
    val detail: String? = null,
)

interface Transport {
    val kind: TransportKind
    val status: StateFlow<TransportStatus>
    fun start()
    fun stop()
}

object Permissions {
    /** Runtime permissions the mesh needs on this Android version. */
    fun required(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= 31) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
            add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Android 10-12: BLE scanning, Wi-Fi Direct and Wi-Fi Aware discovery require location permission.
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun optionalLocation() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun granted(context: Context, p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    fun missing(context: Context) = required().filter { !granted(context, it) }

    fun hasBle(context: Context) =
        if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT).all { granted(context, it) }
        else granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasWifiP2p(context: Context) =
        if (Build.VERSION.SDK_INT >= 33) granted(context, Manifest.permission.NEARBY_WIFI_DEVICES)
        else granted(context, Manifest.permission.ACCESS_FINE_LOCATION)
}
