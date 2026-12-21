package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.LinkSettings
import com.example.data.ShareLinkMode
import com.example.data.UpdateCheckState
import com.example.ui.SecretNoteUiState
import com.example.ui.components.GlassCard
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSecretNoteColors
import kotlinx.coroutines.delay

@Composable
fun LinkHubScreen(
    uiState: SecretNoteUiState,
    onSelectTheme: (AppThemeId) -> Unit,
    onToggleScreenPrivacy: (Boolean) -> Unit,
    onModeChange: (ShareLinkMode) -> Unit,
    onAppLinkUrlChange: (String) -> Unit,
    onGithubUserChange: (String) -> Unit,
    onGithubRepoChange: (String) -> Unit,
    onCustomUrlChange: (String) -> Unit,
    onSaveSettings: () -> Unit,
    onDraftShareTemplateChange: (String) -> Unit,
    onSelectShareTemplatePreset: (String) -> Unit,
    onResetShareTemplate: () -> Unit,
    onSaveShareTemplate: () -> Unit,
    onOpenLabs: () -> Unit,
    onCheckForUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onInstallApk: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val useBanglish = uiState.settings.useBanglish
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current
    var htmlCopiedBanner by remember { mutableStateOf(false) }
    var showWebExport by remember { mutableStateOf(false) }

    LaunchedEffect(htmlCopiedBanner) {
        if (htmlCopiedBanner) {
            delay(2800)
            htmlCopiedBanner = false
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = extended.inputSurface,
        unfocusedContainerColor = extended.inputSurface,
        focusedBorderColor = colorScheme.primary,
        unfocusedBorderColor = extended.glassBorder,
        focusedTextColor = colorScheme.onSurface,
        unfocusedTextColor = colorScheme.onSurface,
        cursorColor = extended.primaryBright
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. 2-Theme Switcher Card (Obsidian Blue & AMOLED Ghost only — persisted in DataStore)
        GlassCard(borderColor = extended.glassBorderStrong) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = extended.primaryBright,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_theme_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppThemeId.entries.forEach { themeOption ->
                    ThemeSwitcherTile(
                        themeOption = themeOption,
                        selected = uiState.settings.themeId == themeOption,
                        onClick = { onSelectTheme(themeOption) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 1b. Screen Privacy (FLAG_SECURE) Card
        GlassCard(borderColor = extended.glassBorder) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(extended.emeraldContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = extended.emerald,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_privacy_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_privacy_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = uiState.settings.screenPrivacyEnabled,
                    onCheckedChange = onToggleScreenPrivacy,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = extended.emeraldDark
                    ),
                    modifier = Modifier.testTag("screen_privacy_switch")
                )
            }
        }

        // 1c. Customizable Share Message Template Card
        GlassCard(borderColor = extended.glassBorderStrong) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = null,
                        tint = extended.accentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.settings_share_message_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_share_message_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            // Quick 1-Tap Preset Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinkSettings.SHARE_MESSAGE_PRESETS.forEach { (presetLabel, presetTemplate) ->
                    val selected = uiState.draftShareTemplate.trim() == presetTemplate.trim()
                    Surface(
                        shape = CircleShape,
                        color = if (selected) colorScheme.primaryContainer else extended.inputSurface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) extended.primaryBright else extended.glassBorder
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onSelectShareTemplatePreset(presetTemplate) }
                            .testTag("share_template_preset_${presetLabel.lowercase().replace(" ", "_")}")
                    ) {
                        Text(
                            text = presetLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) extended.primaryBright else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = uiState.draftShareTemplate,
                onValueChange = onDraftShareTemplateChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_share_template_input"),
                minLines = 3,
                maxLines = 5,
                supportingText = {
                    Text(
                        text = stringResource(R.string.settings_share_message_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors
            )

            // Live Preview Box
            val sampleLink = "${uiState.previewDraftBaseUrl.ifBlank { LinkSettings.DEFAULT_WEB_BASE_URL }}#v2=GD2..."
            val renderedPreview = LinkSettings.formatShareMessage(uiState.draftShareTemplate, sampleLink)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(extended.inputSurface)
                    .border(1.dp, extended.glassBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "WHATSAPP LIVE PREVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.emerald
                )
                Text(
                    text = renderedPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurface,
                    modifier = Modifier.testTag("share_template_live_preview")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onResetShareTemplate,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("reset_share_template_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, extended.glassBorder)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_reset_default),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = onSaveShareTemplate,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_share_template_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_save_template),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }

            AnimatedVisibility(visible = uiState.shareTemplateSavedBanner) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(extended.emeraldContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("share_template_saved_banner")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = extended.emerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_share_message_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.emerald
                    )
                }
            }
        }

        // 2. Eclipse Core Dynamic Labs Card (lists active labsModules when enabled)
        if (uiState.eclipseConfig.hasLabsModules) {
            val activeModules = uiState.eclipseConfig.activeLabsModules
            GlassCard(borderColor = extended.glassBorderStrong) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Science,
                                contentDescription = null,
                                tint = extended.accentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.eclipse_labs_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.eclipse_labs_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${activeModules.size} live",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = extended.accentCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Button(
                    onClick = onOpenLabs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_open_labs_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Science,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_open_labs),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // 3. In-App Silent Auto-Update Checker & Live Web Reader Card
        GlassCard(borderColor = extended.glassBorder) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            R.string.version_label,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                        color = extended.emerald,
                        modifier = Modifier.testTag("settings_version_text")
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = extended.emeraldContainer,
                    border = BorderStroke(1.dp, extended.emerald.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = extended.emerald,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            when (val update = uiState.updateState) {
                is UpdateCheckState.UpdateAvailable -> {
                    Button(
                        onClick = onOpenUpdateDialog,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_download_update_apk_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.emeraldDark,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${stringResource(R.string.update_download_install)} (v${update.info.latestVersionName})",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                is UpdateCheckState.Downloading -> {
                    Button(
                        onClick = onOpenUpdateDialog,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_downloading_update_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.emeraldDark,
                            contentColor = Color.White
                        )
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Downloading Update (${update.progressPercent}%)…",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                is UpdateCheckState.ReadyToInstall -> {
                    Button(
                        onClick = { onInstallApk(update.apkFilePath) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_install_update_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.emeraldDark,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.InstallMobile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${stringResource(R.string.update_ready_install)} (v${update.info.latestVersionName})",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                is UpdateCheckState.Checking -> {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_update_loading_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.glassBorder)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = extended.primaryBright
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.update_checking),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    OutlinedButton(
                        onClick = onCheckForUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_for_update_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.emerald.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = extended.emerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.update_check_button),
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.emerald
                        )
                    }

                    if (update is UpdateCheckState.UpToDate) {
                        Text(
                            text = stringResource(R.string.update_up_to_date, update.currentVersionName),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.emerald,
                            modifier = Modifier.testTag("update_status_up_to_date")
                        )
                    } else if (update is UpdateCheckState.Error) {
                        Text(
                            text = stringResource(R.string.update_check_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.error,
                            modifier = Modifier.testTag("update_status_error")
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    val targetUrl = uiState.settings.resolveBaseUrl(
                        uiState.eclipseConfig.remoteDefaultWebReaderUrl()
                    ).ifBlank { LinkSettings.DEFAULT_WEB_BASE_URL }
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                        )
                    } catch (_: Exception) {
                        // Ignore if no browser available
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("test_live_web_link_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, extended.glassBorderStrong)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = extended.primaryBright,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (useBanglish) "Live Web Link Check Koro (Browser)" else "Open Live Web Page in Browser",
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.primaryBright
                )
            }
        }

        // 4. Share Format Selector Card
        GlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.sync_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.sync_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeOptionTile(
                    title = stringResource(R.string.mode_custom_url),
                    icon = Icons.Rounded.Lock,
                    selected = uiState.draftMode == ShareLinkMode.CUSTOM_URL,
                    onClick = { onModeChange(ShareLinkMode.CUSTOM_URL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_default_link_button")
                )
                ModeOptionTile(
                    title = stringResource(R.string.mode_app_link),
                    icon = Icons.Rounded.Smartphone,
                    selected = uiState.draftMode == ShareLinkMode.APP_DEEP_LINK,
                    onClick = { onModeChange(ShareLinkMode.APP_DEEP_LINK) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_app_link_button")
                )
                ModeOptionTile(
                    title = stringResource(R.string.mode_secret_code),
                    icon = Icons.Rounded.Tag,
                    selected = uiState.draftMode == ShareLinkMode.SECRET_CODE,
                    onClick = { onModeChange(ShareLinkMode.SECRET_CODE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_secret_code_button")
                )
            }

            when (uiState.draftMode) {
                ShareLinkMode.CUSTOM_URL -> {
                    val effectiveDefaultUrl = uiState.eclipseConfig.remoteDefaultWebReaderUrl()
                        ?: LinkSettings.DEFAULT_WEB_BASE_URL
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = extended.inputSurface,
                        border = BorderStroke(1.dp, extended.emerald.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("default_link_locked_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.label_custom_url),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = extended.primaryBright
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = extended.emeraldContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = extended.emerald,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = if (uiState.eclipseConfig.remoteDefaultWebReaderUrl() != null) "REMOTE" else "GITHUB PAGES",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = extended.emerald
                                        )
                                    }
                                }
                            }

                            Text(
                                text = effectiveDefaultUrl,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                ShareLinkMode.APP_DEEP_LINK -> {
                    OutlinedTextField(
                        value = uiState.draftAppLinkUrl,
                        onValueChange = onAppLinkUrlChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_link_url_input"),
                        singleLine = true,
                        label = {
                            Text(if (useBanglish) "App Link (Unlocked / Editable)" else "App Link (Editable)")
                        },
                        placeholder = { Text("ghostdrop://open") },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = extended.primaryBright,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors
                    )
                }

                ShareLinkMode.SECRET_CODE -> {
                    Text(
                        text = if (useBanglish) {
                            "Chhoto encrypted code (#v2=...) banabe — WhatsApp chat-e clean dekhabe!"
                        } else {
                            "Creates a compact AES-256-GCM encrypted code (#v2=...) that stays clean in chats."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live Link Preview Box
            val previewOutput = if (uiState.draftMode == ShareLinkMode.SECRET_CODE) {
                "#v2=GD2..."
            } else {
                "${uiState.previewDraftBaseUrl}#v2=GD2..."
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(extended.inputSurface)
                    .border(1.dp, extended.glassBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.primaryBright
                )
                Text(
                    text = previewOutput,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("preview_base_url_text")
                )
            }

            Button(
                onClick = onSaveSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_link_settings_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.btn_save_link_settings),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            AnimatedVisibility(visible = uiState.settingsSavedBanner) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(extended.emeraldContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("settings_saved_banner")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = extended.emerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.saved_confirmation),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.emerald
                    )
                }
            }
        }

        // 5. Collapsible Optional Web HTML Export Card
        GlassCard(borderColor = extended.glassBorder) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showWebExport = !showWebExport }
                    .testTag("toggle_optional_web_export"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = extended.primaryBright,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (useBanglish) "Optional: Web HTML Export" else "Optional: Export Web HTML",
                            style = MaterialTheme.typography.titleSmall,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (useBanglish) "Pore web-e host korte chaile use koro" else "Only needed if you later host a web page",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                Icon(
                    imageVector = if (showWebExport) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = showWebExport) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val html = loadBundledWebHtml(context)
                                if (html.isNotEmpty()) {
                                    copyToClipboard(context, "GhostDrop index.html", html)
                                    htmlCopiedBanner = true
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("copy_web_html_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, extended.glassBorder)
                        ) {
                            Icon(
                                imageVector = if (htmlCopiedBanner) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = if (htmlCopiedBanner) extended.emerald else extended.primaryBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_copy_web_html),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val html = loadBundledWebHtml(context)
                                if (html.isNotEmpty()) {
                                    sharePlainText(context, html, "Export GhostDrop index.html")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("share_web_html_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, extended.glassBorder)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = extended.primaryBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_share_web_html),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AnimatedVisibility(visible = htmlCopiedBanner) {
                        Text(
                            text = stringResource(R.string.html_copied_msg),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.emerald
                        )
                    }
                }
            }
        }

        // 6. Clean About Card at the bottom
        GlassCard(borderColor = extended.glassBorder) {
            Text(
                text = stringResource(R.string.settings_about_title),
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.onSurface
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colorScheme.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("creator_credit_badge")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = extended.accentCyan,
                    modifier = Modifier.size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.creator_credit),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            R.string.version_label,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun ThemeSwitcherTile(
    themeOption: AppThemeId,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colorScheme.primaryContainer else extended.inputSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) extended.primaryBright else extended.glassBorder
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("theme_option_${themeOption.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(themeOption.previewBg)
                            .border(1.5.dp, themeOption.previewAccent, CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(themeOption.previewAccent)
                    )
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(themeOption.previewSecondaryAccent)
                    )
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = themeOption.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = themeOption.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ModeOptionTile(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colorScheme.primaryContainer else extended.inputSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) extended.primaryBright else extended.glassBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) extended.primaryBright else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun loadBundledWebHtml(context: Context): String {
    return try {
        context.assets.open("index.html").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}
