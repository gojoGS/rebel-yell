package com.rebelyell.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.rebelyell.settings.AppSettings

private const val PHONE = "spec:width=412dp,height=915dp"

private val noop: () -> Unit = {}

@Preview(name = "Onboarding 1/3 – accessibility", device = PHONE)
@Composable
private fun OnboardingAccessibilityPreview() {
    RebelYellTheme {
        OnboardingScreen(
            status = SetupStatus(),
            microphoneBlocked = false,
            notificationsBlocked = false,
            onOpenAccessibility = noop,
            onRequestMicrophone = noop,
            onRequestNotifications = noop,
            onOpenAppSettings = noop,
            onOpenNotificationSettings = noop,
            onDone = noop,
        )
    }
}

@Preview(name = "Onboarding 2/3 – microphone", device = PHONE)
@Composable
private fun OnboardingMicrophonePreview() {
    RebelYellTheme {
        OnboardingScreen(
            status = SetupStatus(accessibility = true),
            microphoneBlocked = false,
            notificationsBlocked = false,
            onOpenAccessibility = noop,
            onRequestMicrophone = noop,
            onRequestNotifications = noop,
            onOpenAppSettings = noop,
            onOpenNotificationSettings = noop,
            onDone = noop,
        )
    }
}

@Preview(name = "Onboarding 2/3 – microphone blocked", device = PHONE)
@Composable
private fun OnboardingMicrophoneBlockedPreview() {
    RebelYellTheme {
        OnboardingScreen(
            status = SetupStatus(accessibility = true),
            microphoneBlocked = true,
            notificationsBlocked = false,
            onOpenAccessibility = noop,
            onRequestMicrophone = noop,
            onRequestNotifications = noop,
            onOpenAppSettings = noop,
            onOpenNotificationSettings = noop,
            onDone = noop,
        )
    }
}

@Preview(name = "Onboarding 3/3 – notifications", device = PHONE)
@Composable
private fun OnboardingNotificationsPreview() {
    RebelYellTheme {
        OnboardingScreen(
            status = SetupStatus(accessibility = true, microphone = true),
            microphoneBlocked = false,
            notificationsBlocked = false,
            onOpenAccessibility = noop,
            onRequestMicrophone = noop,
            onRequestNotifications = noop,
            onOpenAppSettings = noop,
            onOpenNotificationSettings = noop,
            onDone = noop,
        )
    }
}

@Preview(name = "Onboarding – ready", device = PHONE)
@Composable
private fun OnboardingReadyPreview() {
    RebelYellTheme {
        OnboardingScreen(
            status = SetupStatus(accessibility = true, microphone = true, notifications = true),
            microphoneBlocked = false,
            notificationsBlocked = false,
            onOpenAccessibility = noop,
            onRequestMicrophone = noop,
            onRequestNotifications = noop,
            onOpenAppSettings = noop,
            onOpenNotificationSettings = noop,
            onDone = noop,
        )
    }
}

@Preview(name = "Setup – new install", device = PHONE)
@Composable
private fun SetupFreshPreview() {
    RebelYellTheme {
        SetupScreen(
            settings = AppSettings(apiKey = "snx_preview_key"),
            status = SetupStatus(),
            onSettingsChange = {},
            onSave = noop,
            onGrantMicrophone = noop,
            onGrantNotifications = noop,
            onOpenAccessibility = noop,
            onUpdateViaObtainium = noop,
        )
    }
}