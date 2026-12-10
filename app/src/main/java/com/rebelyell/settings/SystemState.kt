package com.rebelyell.settings

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.rebelyell.service.DictationAccessibilityService

fun isAccessibilityServiceEnabled(context: Context): Boolean {
    // The service entry survives a process kill, but the master toggle is turned
    // off. Without this check the setup screen claims the service is on while
    // Android has already dropped it (MIUI's cleaner is a common trigger).
    val accessibilityEnabled = Settings.Secure.getInt(
        context.contentResolver,
        Settings.Secure.ACCESSIBILITY_ENABLED,
        0,
    ) == 1
    if (!accessibilityEnabled) return false
    val raw = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    val expected = ComponentName(context, DictationAccessibilityService::class.java)
    return raw.split(':').any { entry ->
        ComponentName.unflattenFromString(entry) == expected
    }
}

/**
 * The service writes a timestamp while it is bound, so the UI can tell
 * "enabled in settings" from "actually running". A killed process leaves the
 * last timestamp behind, and it goes stale.
 */
fun isAccessibilityServiceAlive(context: Context): Boolean {
    val last = prefs(context).getLong(KEY_ACCESSIBILITY_HEARTBEAT, 0L)
    if (last == 0L) return false
    val age = System.currentTimeMillis() - last
    return age in 0..HEARTBEAT_TIMEOUT_MS
}

/** True once the service has reported in at least once, so a fresh enable is not called "dropped". */
fun hasAccessibilityServiceHeartbeat(context: Context): Boolean =
    prefs(context).getLong(KEY_ACCESSIBILITY_HEARTBEAT, 0L) != 0L

fun markAccessibilityServiceAlive(context: Context) {
    prefs(context)
        .edit()
        .putLong(KEY_ACCESSIBILITY_HEARTBEAT, System.currentTimeMillis())
        .apply()
}

fun markAccessibilityServiceStopped(context: Context) {
    prefs(context).edit().remove(KEY_ACCESSIBILITY_HEARTBEAT).apply()
}

fun areNotificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

fun isMicrophoneGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

/** The bubble and dictation stay off until onboarding is complete. */
fun isReadyToDictate(context: Context): Boolean =
    isMicrophoneGranted(context) && areNotificationsEnabled(context)

/**
 * Whether the system dialog for a permission was shown at least once, so a
 * later denial can be treated as "blocked, send the user to Settings".
 */
fun hasRequestedPermission(context: Context, permission: String): Boolean =
    prefs(context).getBoolean("asked_$permission", false)

fun markPermissionRequested(context: Context, permission: String) {
    prefs(context).edit().putBoolean("asked_$permission", true).apply()
}

fun isOnboardingComplete(context: Context): Boolean =
    prefs(context).getBoolean("onboarding_complete", false)

fun setOnboardingComplete(context: Context, complete: Boolean) {
    prefs(context).edit().putBoolean("onboarding_complete", complete).apply()
}

private fun prefs(context: Context) =
    context.getSharedPreferences("rebel_yell_settings", Context.MODE_PRIVATE)

private const val KEY_ACCESSIBILITY_HEARTBEAT = "accessibility_heartbeat"
private const val HEARTBEAT_TIMEOUT_MS = 120_000L
