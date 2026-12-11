package com.rebelyell

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.rebelyell.settings.AppSettings
import com.rebelyell.settings.SettingsStore
import com.rebelyell.settings.areNotificationsEnabled
import com.rebelyell.settings.hasAccessibilityServiceHeartbeat
import com.rebelyell.settings.hasRequestedPermission
import com.rebelyell.settings.isAccessibilityServiceAlive
import com.rebelyell.settings.isAccessibilityServiceEnabled
import com.rebelyell.settings.isOnboardingComplete
import com.rebelyell.settings.markPermissionRequested
import com.rebelyell.settings.setOnboardingComplete
import com.rebelyell.ui.OnboardingScreen
import com.rebelyell.ui.RebelYellTheme
import com.rebelyell.ui.SetupScreen
import com.rebelyell.ui.SetupStatus

class MainActivity : ComponentActivity() {

    private val settingsState = mutableStateOf(AppSettings())
    private val statusState = mutableStateOf(SetupStatus())
    private val microphoneBlockedState = mutableStateOf(false)
    private val notificationsBlockedState = mutableStateOf(false)
    private val accessibilityDroppedState = mutableStateOf(false)
    private val onboardingDoneState = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        settingsState.value = SettingsStore.load(this)
        onboardingDoneState.value = isOnboardingComplete(this)

        setContent {
            RebelYellTheme {
                val status = statusState.value
                val needsOnboarding = !status.allGranted || !onboardingDoneState.value
                if (needsOnboarding) {
                    OnboardingScreen(
                        status = status,
                        microphoneBlocked = microphoneBlockedState.value,
                        notificationsBlocked = notificationsBlockedState.value,
                        accessibilityDropped = accessibilityDroppedState.value,
                        onOpenAccessibility = { openAccessibilitySettings() },
                        onRequestMicrophone = { requestMicrophone() },
                        onRequestNotifications = { requestNotifications() },
                        onOpenAppSettings = { openAppSettings() },
                        onOpenNotificationSettings = { openNotificationSettings() },
                        onDone = {
                            setOnboardingComplete(this, true)
                            onboardingDoneState.value = true
                            Toast.makeText(
                                this,
                                "You can change permissions later in Rebel Yell.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                } else {
                    SetupScreen(
                        settings = settingsState.value,
                        status = status,
                        onSettingsChange = { settingsState.value = it },
                        onSave = { saveSettings(settingsState.value) },
                        onGrantMicrophone = { requestMicrophone() },
                        onGrantNotifications = { requestNotifications() },
                        onOpenAccessibility = { openAccessibilitySettings() },
                        onUpdateViaObtainium = { addToObtainium() },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The bubble can toggle smart dictation while this screen sits in the
        // background; keep the switch in sync without discarding other edits.
        val stored = SettingsStore.load(this)
        if (stored.smartDictation != settingsState.value.smartDictation) {
            settingsState.value = settingsState.value.copy(smartDictation = stored.smartDictation)
        }
        refreshStatus()
    }

    private fun saveSettings(settings: AppSettings) {
        SettingsStore.save(this, settings)
        settingsState.value = settings
        refreshStatus()
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
    }

    private fun refreshStatus() {
        val accessibilityEnabled = isAccessibilityServiceEnabled(this)
        val accessibilityAlive = accessibilityEnabled && isAccessibilityServiceAlive(this)
        statusState.value = SetupStatus(
            accessibility = accessibilityAlive,
            microphone = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED,
            notifications = areNotificationsEnabled(this),
        )
        accessibilityDroppedState.value = accessibilityEnabled &&
            hasAccessibilityServiceHeartbeat(this) &&
            !accessibilityAlive
        microphoneBlockedState.value = isPermanentlyDenied(Manifest.permission.RECORD_AUDIO)
        notificationsBlockedState.value = isPermanentlyDenied(
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    /**
     * A denied permission is treated as blocked once the system prompt was shown
     * and Android no longer offers it; the only way forward is app settings.
     */
    private fun isPermanentlyDenied(permission: String): Boolean {
        if (ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!hasRequestedPermission(this, permission)) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        return !shouldShowRequestPermissionRationale(permission)
    }

    private fun requestMicrophone() {
        markPermissionRequested(this, Manifest.permission.RECORD_AUDIO)
        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            markPermissionRequested(this, Manifest.permission.POST_NOTIFICATIONS)
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else {
            openNotificationSettings()
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent) }
            .onFailure { openAppSettings() }
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        startActivity(intent)
    }

    private fun openConsole() {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://console.soniox.com")),
        )
    }

    /**
     * Hands the repo to Obtainium as a source; Obtainium shows its Add App
     * confirmation, so the user does not have to paste the URL by hand.
     */
    private fun addToObtainium() {
        val config = """{"id":"com.rebelyell","url":"$REPO_URL","author":"gojoGS","name":"Rebel Yell"}"""
        val deepLink = Uri.parse("obtainium://app/${Uri.encode(config)}")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, deepLink))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "Install Obtainium to get updates for Rebel Yell.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}

private const val REPO_URL = "https://github.com/gojoGS/rebel-yell"
