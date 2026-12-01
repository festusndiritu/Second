package dev.mizzenmast.second

import android.content.Intent
import android.content.IntentSender
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.mizzenmast.second.data.Settings
import dev.mizzenmast.second.data.ThemeMode
import dev.mizzenmast.second.ui.LockScreen
import dev.mizzenmast.second.ui.SecondScreen
import dev.mizzenmast.second.ui.buildUnlockPromptInfo
import dev.mizzenmast.second.ui.theme.SecondTheme

/**
 * FragmentActivity rather than ComponentActivity because BiometricPrompt needs
 * a fragment host.
 *
 * Lock rules, in one place:
 *  - The app locks whenever it leaves the foreground (screen off, home, app
 *    switcher), except for a few seconds after we hand off to something we
 *    asked for ourselves: the QR scanner, a file picker, Google's consent.
 *  - Rotation and other configuration changes never lock; the lock state is
 *    carried across the recreate.
 *  - The system prompt is shown on launch and again on every resume while
 *    locked. The lock screen also has an Unlock button, so a prompt that was
 *    cancelled or killed by the screen turning off is never a dead end.
 */
class MainActivity : FragmentActivity() {

    private lateinit var settings: Settings

    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)
    private var dynamicColor by mutableStateOf(false)
    private var locked by mutableStateOf(false)
    private var foreground by mutableStateOf(true)

    /** An otpauth:// link we were opened with, held until the list can act on it. */
    private var incomingUri by mutableStateOf<String?>(null)

    private var prompt: BiometricPrompt? = null
    private var authenticating = false

    /** Set when the user backs out of the prompt, so we don't nag them straight back in. */
    private var autoPromptSuppressed = false

    private var externalFlowAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        settings = Settings(this)
        readSettings()

        // Survive rotation / theme changes without re-locking, but still start
        // locked on a genuine cold start.
        locked = savedInstanceState?.getBoolean(STATE_LOCKED)
            ?: settings.appLockEnabled

        if (savedInstanceState == null) incomingUri = otpauthFrom(intent)

        setContent {
            val systemDark = isSystemInDarkTheme()
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // Status/navigation bar icons must follow the in-app theme, not
            // the system one, or "Light" on a dark phone gives white icons on
            // a pale background.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(NAV_LIGHT_SCRIM, NAV_DARK_SCRIM) { dark }
                )
                onDispose { }
            }

            SecondTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Crossfade(targetState = locked, label = "lock") { isLocked ->
                        if (isLocked) {
                            LockScreen(onUnlock = { requestUnlock(auto = false) })
                        } else {
                            // Not composed while locked: nothing to reach by
                            // touch or screen reader, and no timers running.
                            SecondScreen(
                                settings = settings,
                                foreground = foreground,
                                incomingUri = incomingUri,
                                onIncomingHandled = { incomingUri = null },
                                onSettingsChanged = ::readSettings
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LOCKED, locked)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        otpauthFrom(intent)?.let { incomingUri = it }
    }

    override fun onStart() {
        super.onStart()
        foreground = true
    }

    override fun onResume() {
        super.onResume()
        if (locked) requestUnlock(auto = true)
    }

    override fun onStop() {
        super.onStop()
        foreground = false
        authenticating = false
        autoPromptSuppressed = false

        val leavingForOurOwnFlow =
            SystemClock.elapsedRealtime() - externalFlowAt < EXTERNAL_FLOW_GRACE_MS

        if (settings.appLockEnabled && !isChangingConfigurations && !leavingForOurOwnFlow) {
            locked = true
        }
    }

    /**
     * Call right before starting something that takes the user out of the app
     * on our behalf. It only suppresses locking for a few seconds, so a launch
     * that never actually leaves can't switch the lock off for later.
     */
    fun beginExternalFlow() {
        externalFlowAt = SystemClock.elapsedRealtime()
    }

    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        beginExternalFlow()
        super.startActivityForResult(intent, requestCode, options)
    }

    @Suppress("DEPRECATION")
    override fun startIntentSenderForResult(
        intent: IntentSender,
        requestCode: Int,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
        options: Bundle?
    ) {
        beginExternalFlow()
        super.startIntentSenderForResult(
            intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options
        )
    }

    /**
     * [auto] is the prompt we raise ourselves on resume; a tap on Unlock is
     * [auto] = false and always goes through, even if we think one is still up
     * (that belief is exactly what goes stale when the screen turns off).
     */
    private fun requestUnlock(auto: Boolean) {
        if (!locked) return
        if (auto && (authenticating || autoPromptSuppressed)) return

        prompt?.cancelAuthentication()
        authenticating = true
        autoPromptSuppressed = false

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authenticating = false
                locked = false
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authenticating = false
                if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    autoPromptSuppressed = true
                }
            }
        }

        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback)
        runCatching { prompt?.authenticate(buildUnlockPromptInfo()) }
            .onFailure { authenticating = false }
    }

    private fun otpauthFrom(intent: Intent?): String? =
        intent?.dataString?.takeIf { it.startsWith("otpauth:", ignoreCase = true) }

    private fun readSettings() {
        themeMode = settings.themeMode
        dynamicColor = settings.dynamicColor
        applySecureFlag()
    }

    private fun applySecureFlag() {
        if (settings.blockScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private companion object {
        const val STATE_LOCKED = "locked"
        const val EXTERNAL_FLOW_GRACE_MS = 5_000L

        // Same values enableEdgeToEdge() uses by default for 3-button navigation.
        val NAV_LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val NAV_DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
