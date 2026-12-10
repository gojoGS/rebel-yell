package com.rebelyell.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class OnboardingStep(
    val icon: ImageVector,
    val title: String,
    val body: String,
    val footnote: String,
    val action: String,
)

private val steps = listOf(
    OnboardingStep(
        icon = Icons.Filled.AccessibilityNew,
        title = "Turn on the bubble",
        body = "Android won't let Rebel Yell enable its accessibility service by itself. " +
            "Open Settings, turn on “Rebel Yell bubble”, then come back here.",
        footnote = "The service only reads the text field you focus and types the transcript. " +
            "It is skipped in password fields.",
        action = "Open accessibility settings",
    ),
    OnboardingStep(
        icon = Icons.Filled.Mic,
        title = "Allow the microphone",
        body = "Rebel Yell records only while the bubble is red, and streams that audio to " +
            "Soniox for transcription.",
        footnote = "Nothing is recorded in the background between dictations.",
        action = "Allow microphone",
    ),
    OnboardingStep(
        icon = Icons.Filled.Notifications,
        title = "Allow notifications",
        body = "Android shows the microphone indicator as a notification, and dictation " +
            "errors land here too.",
        footnote = "Without notifications the recording indicator is hidden and errors " +
            "are easy to miss.",
        action = "Allow notifications",
    ),
)

@Composable
fun OnboardingScreen(
    status: SetupStatus,
    microphoneBlocked: Boolean,
    notificationsBlocked: Boolean,
    accessibilityDropped: Boolean = false,
    onOpenAccessibility: () -> Unit,
    onRequestMicrophone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onDone: () -> Unit,
) {
    val step = when {
        !status.accessibility -> 0
        !status.microphone -> 1
        !status.notifications -> 2
        else -> 3
    }

    val accessibilityStep = if (accessibilityDropped) {
        steps[0].copy(
            body = "The service is still listed as on in Settings, but Android dropped it — " +
                "memory cleaners (MIUI's OneKeyClean does this) and killed processes leave " +
                "it broken until it is toggled. Open Settings, turn “Rebel Yell bubble” " +
                "off and on again, then come back.",
            footnote = "Rebooting the phone also brings the bubble back.",
        )
    } else {
        steps[0]
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Header(step)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (step == 3) {
                        Finished()
                    } else {
                        StepBody(if (step == 0) accessibilityStep else steps[step])
                    }
                }
            }

            Column {
                when (step) {
                    0 -> PrimaryButton(steps[0].action, onOpenAccessibility)

                    1 -> if (microphoneBlocked) {
                        PrimaryButton("Open app settings", onOpenAppSettings)
                        TextButton(
                            onClick = onRequestMicrophone,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Try the permission prompt again") }
                    } else {
                        PrimaryButton(steps[1].action, onRequestMicrophone)
                    }

                    2 -> if (notificationsBlocked) {
                        PrimaryButton("Open notification settings", onOpenNotificationSettings)
                    } else {
                        PrimaryButton(steps[2].action, onRequestNotifications)
                    }

                    else -> PrimaryButton("Start dictating", onDone)
                }

                if (step < 3) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (step == 0) {
                            "The bubble appears once all three steps are done."
                        } else {
                            "Step ${step + 1} of 3 — Rebel Yell stays locked until all " +
                                "permissions are granted."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(step: Int) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "Rebel Yell",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (step == 3) "Ready" else "${step + 1} / 3",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))
        LinearProgressIndicator(
            progress = { (step + 1) / 4f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

@Composable
private fun StepBody(step: OnboardingStep) {
    Column {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                step.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(46.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            step.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            step.body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 23.sp,
        )
        Spacer(Modifier.height(22.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                step.footnote,
                modifier = Modifier.padding(14.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun Finished() {
    Column {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(46.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "You're all set",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Focus a text field in any app and tap the floating bubble to dictate. " +
                "Drag the bubble anywhere; long-press it to reopen Rebel Yell.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 23.sp,
        )
    }
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}
