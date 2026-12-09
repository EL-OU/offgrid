package app.echostone.ui.features

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.echostone.location.LocationHelper

/** Compass heading in degrees (0 = north), from the rotation-vector sensor. Null if the phone has no compass. */
@Composable
fun rememberHeading(): State<Float?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val rot = FloatArray(9); val orient = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, orient)
                val deg = ((Math.toDegrees(orient[0].toDouble()) + 360) % 360).toFloat()
                val prev = state.value
                // light smoothing so the arrow doesn't jitter
                state.value = if (prev == null) deg else { val d = ((deg - prev + 540) % 360) - 180; (prev + d * 0.2f + 360) % 360 }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    return state
}

/** Live GPS position while the screen is visible (GPS works offline). */
@SuppressLint("MissingPermission")
@Composable
fun rememberMyLocation(): State<Location?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Location?>(null) }
    DisposableEffect(Unit) {
        val lm = context.getSystemService(LocationManager::class.java)
        val listener = LocationListener { state.value = it }
        if (lm != null && LocationHelper.hasPermission(context)) {
            runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }
                .getOrNull()?.let { state.value = it }
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)) {
                    runCatching { lm.requestLocationUpdates(p, 2_000L, 1f, listener, Looper.getMainLooper()) }
                }
            }
        }
        onDispose { runCatching { lm?.removeUpdates(listener) } }
    }
    return state
}

/** Distance (m) and initial bearing (deg from north) from [from] to a lat/lon. */
fun distanceAndBearing(from: Location, lat: Double, lon: Double): Pair<Float, Float> {
    val out = FloatArray(2)
    Location.distanceBetween(from.latitude, from.longitude, lat, lon, out)
    return out[0] to ((out[1] + 360) % 360)
}

fun formatDistance(m: Float): String = when {
    m < 1000 -> "${m.toInt()} m"
    else -> "%.1f km".format(m / 1000)
}
