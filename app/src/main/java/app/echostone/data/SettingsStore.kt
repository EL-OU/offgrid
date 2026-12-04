package app.echostone.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val onboardingDone: Boolean = false,
    val displayName: String = "",
    val anonymous: Boolean = false,
    val askBeforeConnecting: Boolean = false,
    val relayForOthers: Boolean = true,
    val attachLocationToSos: Boolean = false,
    val bleEnabled: Boolean = true,
    val wifiDirectEnabled: Boolean = true,
    val wifiAwareEnabled: Boolean = true,
)

/** Small, non-secret preferences. Nothing here is personal beyond the optional display name. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("echostone_settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val settings: StateFlow<Settings> = state.asStateFlow()
    val current: Settings get() = state.value

    private fun load() = Settings(
        onboardingDone = prefs.getBoolean("onboardingDone", false),
        displayName = prefs.getString("displayName", "") ?: "",
        anonymous = prefs.getBoolean("anonymous", false),
        askBeforeConnecting = prefs.getBoolean("askBeforeConnecting", false),
        relayForOthers = prefs.getBoolean("relayForOthers", true),
        attachLocationToSos = prefs.getBoolean("attachLocationToSos", false),
        bleEnabled = prefs.getBoolean("bleEnabled", true),
        wifiDirectEnabled = prefs.getBoolean("wifiDirectEnabled", true),
        wifiAwareEnabled = prefs.getBoolean("wifiAwareEnabled", true),
    )

    fun update(transform: (Settings) -> Settings) {
        val s = transform(state.value)
        prefs.edit()
            .putBoolean("onboardingDone", s.onboardingDone)
            .putString("displayName", s.displayName)
            .putBoolean("anonymous", s.anonymous)
            .putBoolean("askBeforeConnecting", s.askBeforeConnecting)
            .putBoolean("relayForOthers", s.relayForOthers)
            .putBoolean("attachLocationToSos", s.attachLocationToSos)
            .putBoolean("bleEnabled", s.bleEnabled)
            .putBoolean("wifiDirectEnabled", s.wifiDirectEnabled)
            .putBoolean("wifiAwareEnabled", s.wifiAwareEnabled)
            .apply()
        state.value = s
    }

    fun clear() { prefs.edit().clear().apply(); state.value = Settings() }
}
