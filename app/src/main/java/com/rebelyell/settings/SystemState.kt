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
    val raw = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    val expected = ComponentName(context, DictationAccessibilityService::class.java)
    return raw.split(':').any { entry ->
        ComponentName.unflattenFromString(entry) == expected
    }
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
