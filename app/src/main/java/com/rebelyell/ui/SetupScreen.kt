package com.rebelyell.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rebelyell.settings.AppSettings
import com.rebelyell.settings.SettingsStore
import com.rebelyell.settings.languageSummary
import com.rebelyell.settings.supportedLanguages

data class SetupStatus(
    val accessibility: Boolean = false,
    val microphone: Boolean = false,
    val notifications: Boolean = false,
) {
    val allGranted: Boolean get() = accessibility && microphone && notifications
}

@Composable
fun SetupScreen(
    settings: AppSettings,
    status: SetupStatus,
    onSettingsChange: (AppSettings) -> Unit,
    onSave: () -> Unit,
    onGrantMicrophone: () -> Unit,
    onGrantNotifications: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onUpdateViaObtainium: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .imePadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Hero() }

            item {
                SectionCard(
                    title = "Setup",
                ) {
                    StatusRow(
                        icon = Icons.Filled.AccessibilityNew,
                        title = "Accessibility service",
                        granted = status.accessibility,
                        actionLabel = if (status.accessibility) "Manage" else "Enable",
                        onAction = onOpenAccessibility,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    StatusRow(
                        icon = Icons.Filled.Mic,
                        title = "Microphone",
                        granted = status.microphone,
                        actionLabel = "Grant",
                        onAction = onGrantMicrophone,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    StatusRow(
                        icon = Icons.Filled.Notifications,
                        title = "Notifications",
                        granted = status.notifications,
                        actionLabel = "Allow",
                        onAction = onGrantNotifications,
                    )
                }
            }

            item {
                SectionCard(
                    title = "Provider Settings",
                ) {
                    ApiKeyField(settings, onSettingsChange)
                    Spacer(Modifier.height(10.dp))
                    LanguagePicker(settings, onSettingsChange)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Pick one or more. Soniox biases toward them and still recognizes mixed-language speech.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(14.dp))
                    var termsText by rememberSaveable {
                        mutableStateOf(settings.terms.joinToString(", "))
                    }
                    OutlinedTextField(
                        value = termsText,
                        onValueChange = {
                            termsText = it
                            onSettingsChange(
                                settings.copy(terms = SettingsStore.parseTerms(it)),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Dictionary terms") },
                        placeholder = { Text("Names, brands, jargon") },
                        minLines = 2,
                        shape = RoundedCornerShape(14.dp),
                    )

                    Spacer(Modifier.height(10.dp))
                    ToggleRow(
                        title = "Smart dictation",
                        subtitle = "Removes fillers, stutters and self-corrections with Gemini.",
                        checked = settings.smartDictation,
                        onCheckedChange = {
                            onSettingsChange(settings.copy(smartDictation = it))
                        },
                    )
                    if (settings.smartDictation) {
                        Spacer(Modifier.height(10.dp))
                        GeminiKeyField(settings, onSettingsChange)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Each transcript is sent to Gemini Flash-Lite after you stop.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    ToggleRow(
                        title = "Show the bubble",
                        checked = settings.enabled,
                        onCheckedChange = {
                            onSettingsChange(settings.copy(enabled = it))
                        },
                    )

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        enabled = settings.isConfigured,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Save settings", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    OutlinedButton(
                        onClick = onUpdateViaObtainium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Update via Obtainium", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Adds gojoGS/rebel-yell as a source, so new builds arrive there.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

        }
    }
}

@Composable
private fun Hero() {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "Rebel Yell",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}


@Composable
private fun SectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun StatusRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        if (granted) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF14351F),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF6BE38A),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF6BE38A),
                    )
                }
            }
        } else {
            TextButton(onClick = onAction) {
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ApiKeyField(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    SecretField(
        value = settings.apiKey,
        label = "Soniox API key",
        placeholder = "Paste your key",
        onValueChange = { onSettingsChange(settings.copy(apiKey = it.trim())) },
    )
}

@Composable
private fun GeminiKeyField(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    SecretField(
        value = settings.geminiApiKey,
        label = "Gemini API key",
        placeholder = "Paste your key",
        onValueChange = { onSettingsChange(settings.copy(geminiApiKey = it.trim())) },
    )
}

@Composable
private fun SecretField(
    value: String,
    label: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    var visible by rememberSaveable(label) { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        leadingIcon = {
            Icon(Icons.Filled.Key, contentDescription = null)
        },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (visible) "Hide key" else "Show key",
                )
            }
        },
        singleLine = true,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Next,
        ),
        shape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LanguagePicker(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(Icons.Filled.Language, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(
                languageSummary(settings.languages),
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            supportedLanguages.forEach { language ->
                val selected = language.code in settings.languages
                DropdownMenuItem(
                    text = { Text(language.label) },
                    leadingIcon = {
                        // The row handles the toggle; a live checkbox would
                        // eat the click and leave the menu open inconsistently.
                        Checkbox(checked = selected, onCheckedChange = null)
                    },
                    onClick = {
                        val next = if (selected) {
                            settings.languages - language.code
                        } else {
                            settings.languages + language.code
                        }
                        // At least one hint keeps the default deterministic;
                        // clearing all would silently switch to auto-detect.
                        if (next.isNotEmpty()) {
                            onSettingsChange(settings.copy(languages = next))
                        }
                    },
                )
            }
        }
    }
}

@Preview(name = "Setup – configured", device = PHONE)
@Composable
private fun SetupReadyPreview() {
    RebelYellTheme {
        SetupScreen(
            settings = AppSettings(
                apiKey = "snx_preview_key",
                geminiApiKey = "gemini_preview_key",
                languages = listOf("hu"),
                terms = listOf("Rebel Yell", "Soniox", "dictation"),
                smartDictation = true,
            ),
            status = SetupStatus(accessibility = true, microphone = true, notifications = true),
            onSettingsChange = {},
            onSave = noop,
            onGrantMicrophone = noop,
            onGrantNotifications = noop,
            onOpenAccessibility = noop,
            onUpdateViaObtainium = noop,
        )
    }
}

private val noop: () -> Unit = {}
private const val PHONE = "spec:width=412dp,height=1500dp"


