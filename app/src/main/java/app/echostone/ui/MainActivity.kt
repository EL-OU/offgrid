package app.echostone.ui

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import app.echostone.ui.theme.EchoTheme

class MainActivity : FragmentActivity() {
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingRoute.value = intent?.getStringExtra(EXTRA_ROUTE)
        setContent { EchoTheme { app.echostone.ui.components.AppBackground { EchoRoot(pendingRoute) } } }
    }

    override fun onStart() {
        super.onStart()
        app.echostone.ui.features.AppLock.onStart((application as app.echostone.EchoStoneApp).container.settings.current.appLock)
    }

    override fun onStop() {
        super.onStop()
        app.echostone.ui.features.AppLock.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingRoute.value = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object { const val EXTRA_ROUTE = "route" }
}
