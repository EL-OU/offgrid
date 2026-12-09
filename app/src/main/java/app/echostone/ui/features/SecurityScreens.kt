package app.echostone.ui.features

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.echostone.EchoStoneApp
import app.echostone.R
import app.echostone.transport.Permissions
import app.echostone.ui.art.EchoLogo
import app.echostone.ui.components.AppBackground
import app.echostone.ui.components.GradientButton
import app.echostone.ui.theme.Cyan
import app.echostone.ui.theme.Muted
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors

// ------------------------------------------------------------------ QR codes

fun qrBitmap(text: String, size: Int = 720): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val px = IntArray(size * size) { i -> if (m[i % size, i / size]) AColor.rgb(7, 19, 33) else AColor.WHITE }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

@Composable
fun MyQrScreen(onBack: () -> Unit) {
    val c = (LocalContext.current.applicationContext as EchoStoneApp).container
    val s by c.settings.settings.collectAsStateWithLifecycle()
    val bmp = remember { qrBitmap(c.identity.public.toContactCode()) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        BackHeader(stringResource(R.string.my_qr), onBack)
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(300.dp).clip(RoundedCornerShape(32.dp)).background(androidx.compose.ui.graphics.Color.White).padding(18.dp)) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(20.dp))
        Text(s.displayName.ifBlank { stringResource(R.string.anonymous) }, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.my_qr_help), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
    }
}

/** Scans an Echo Stone contact QR with the camera (decoding is fully on-device). */
@Composable
fun ScanQrScreen(onBack: () -> Unit, onScanned: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(Permissions.granted(context, Manifest.permission.CAMERA)) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) perm.launch(Manifest.permission.CAMERA) }
    var done by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        BackHeader(stringResource(R.string.scan_qr), onBack)
        if (granted) {
            val previewView = remember { PreviewView(context) }
            val executor = remember { Executors.newSingleThreadExecutor() }
            DisposableEffect(Unit) {
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    val reader = QRCodeReader()
                    analysis.setAnalyzer(executor) { img ->
                        try {
                            val plane = img.planes[0]
                            val buf = plane.buffer; val data = ByteArray(buf.remaining()); buf.get(data)
                            val src = PlanarYUVLuminanceSource(data, plane.rowStride, img.height, 0, 0, img.width, img.height, false)
                            val text = runCatching { reader.decode(BinaryBitmap(HybridBinarizer(src))).text }.getOrNull()
                            if (text != null && text.startsWith("echostone:") && !done) {
                                done = true
                                ContextCompat.getMainExecutor(context).execute { onScanned(text) }
                            }
                        } finally { img.close() }
                    }
                    runCatching { provider.unbindAll(); provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
                }, ContextCompat.getMainExecutor(context))
                onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }; executor.shutdown() }
            }
            Box(Modifier.padding(24.dp).size(300.dp).clip(RoundedCornerShape(32.dp)).border(3.dp, Cyan, RoundedCornerShape(32.dp))) {
                AndroidView({ previewView }, Modifier.fillMaxSize())
            }
            Text(stringResource(R.string.scan_qr_help), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
        } else {
            Text(stringResource(R.string.camera_needed), color = Muted, modifier = Modifier.padding(24.dp))
        }
    }
}

// ------------------------------------------------------------------ app lock

object AppLock {
    val locked = MutableStateFlow(false)
    private var backgroundAt = 0L
    fun onStop() { backgroundAt = System.currentTimeMillis() }
    /** Locks when the app returns after 30 s in the background (or on cold start). */
    fun onStart(enabled: Boolean) {
        if (enabled && (backgroundAt == 0L || System.currentTimeMillis() - backgroundAt > 30_000)) locked.value = true
    }

    fun available(activity: FragmentActivity) =
        BiometricManager.from(activity).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onSuccess() }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(activity.getString(R.string.unlock_title))
                .setSubtitle(activity.getString(R.string.app_name))
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build(),
        )
    }
}

@Composable
fun LockScreen() {
    val activity = LocalContext.current as FragmentActivity
    LaunchedEffect(Unit) { AppLock.authenticate(activity) { AppLock.locked.value = false } }
    AppBackground(rings = true) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            EchoLogo(96.dp)
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.app_locked), style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.weight(1f))
            GradientButton(stringResource(R.string.unlock_title), Modifier.fillMaxWidth()) {
                AppLock.authenticate(activity) { AppLock.locked.value = false }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** Turns the lock on only after a successful unlock, so nobody can lock themselves out. */
fun enableAppLock(activity: FragmentActivity, onEnabled: () -> Unit) {
    if (!AppLock.available(activity)) {
        Toast.makeText(activity, R.string.lock_needs_screen_lock, Toast.LENGTH_LONG).show(); return
    }
    AppLock.authenticate(activity, onEnabled)
}
