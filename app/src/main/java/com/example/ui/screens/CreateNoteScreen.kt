package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ImageQualityPreset
import com.example.data.MediaAttachmentHelper
import com.example.eclipse.RemoteBannerCard
import com.example.ui.SecretNoteUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.NoServerBadge
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSecretNoteColors
import kotlinx.coroutines.delay

@Composable
fun CreateNoteScreen(
    uiState: SecretNoteUiState,
    onMessageChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onAddPhotos: (List<Uri>) -> Unit,
    onRemovePhoto: (String) -> Unit,
    onQualityPresetChange: (ImageQualityPreset) -> Unit,
    onBlurDefaultChange: (Boolean) -> Unit,
    onExpireHoursChange: (Int) -> Unit,
    onClearForm: () -> Unit,
    onGenerateLink: () -> Unit,
    onShareGdropFile: ((Intent) -> Unit, (String) -> Unit) -> Unit,
    onPreviewLink: () -> Unit,
    onOpenLinkHub: () -> Unit,
    onDismissRemoteBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val useBanglish = uiState.settings.useBanglish
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current
    var passwordVisible by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MediaAttachmentHelper.MAX_ATTACHMENTS)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddPhotos(uris)
        }
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2000)
            copiedFeedback = false
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = extended.inputSurface,
        unfocusedContainerColor = extended.inputSurface,
        focusedBorderColor = colorScheme.primary,
        unfocusedBorderColor = extended.glassBorder,
        errorBorderColor = colorScheme.error,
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
        // Eclipse Core Remote Banner Card at the top of Home screen when enabled
        AnimatedVisibility(
            visible = uiState.eclipseConfig.banner.enabled && !uiState.remoteBannerDismissed
        ) {
            RemoteBannerCard(
                banner = uiState.eclipseConfig.banner,
                onDismiss = onDismissRemoteBanner
            )
        }

        // Active Link Target Pill + Privacy Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NoServerBadge()

            Surface(
                shape = CircleShape,
                color = extended.inputSurface,
                border = BorderStroke(1.dp, extended.glassBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .testTag("active_base_url_chip")
                    .clickable(onClick = onOpenLinkHub)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = extended.emerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = uiState.settings.shortLabel(useBanglish),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Composer Card
        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (useBanglish) R.string.label_message_banglish else R.string.label_message_english
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${uiState.messageInput.length} chars",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    if (uiState.messageInput.isNotEmpty() || uiState.attachedDrafts.isNotEmpty()) {
                        IconButton(
                            onClick = onClearForm,
                            modifier = Modifier.testTag("clear_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.cd_clear_input),
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.messageInput,
                onValueChange = onMessageChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("message_input_field"),
                placeholder = {
                    Text(
                        text = stringResource(
                            if (useBanglish) R.string.hint_message_banglish else R.string.hint_message_english
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                },
                minLines = 4,
                maxLines = 8,
                isError = uiState.showCreateEmptyError,
                supportingText = if (uiState.showCreateEmptyError) {
                    {
                        Text(
                            text = stringResource(
                                if (useBanglish) R.string.error_empty_message_banglish else R.string.error_empty_message_english
                            ),
                            color = extended.roseLight
                        )
                    }
                } else null,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors
            )

            // Attach Photos (Zero-Permission Android Photo Picker + EXIF Stripped)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.attach_photos_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${uiState.attachedDrafts.size}/${MediaAttachmentHelper.MAX_ATTACHMENTS}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = if (uiState.attachedDrafts.isNotEmpty()) extended.emerald else colorScheme.onSurfaceVariant
                    )
                }

                if (uiState.attachedDrafts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        uiState.attachedDrafts.forEach { draft ->
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, extended.glassBorderStrong, RoundedCornerShape(14.dp))
                            ) {
                                Image(
                                    bitmap = draft.previewBitmap,
                                    contentDescription = draft.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .minimumInteractiveComponentSize()
                                        .padding(4.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .clickable { onRemovePhoto(draft.id) }
                                        .testTag("remove_photo_${draft.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_remove_photo),
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !uiState.isProcessingPhotos &&
                        uiState.attachedDrafts.size < MediaAttachmentHelper.MAX_ATTACHMENTS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("attach_photos_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, extended.glassBorderStrong)
                ) {
                    if (uiState.isProcessingPhotos) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = extended.primaryBright
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Stripping EXIF & optimizing…",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = null,
                            tint = extended.primaryBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (uiState.attachedDrafts.isEmpty()) {
                                stringResource(R.string.btn_attach_photos)
                            } else {
                                "Add More Photos (${MediaAttachmentHelper.MAX_ATTACHMENTS - uiState.attachedDrafts.size} left)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.primaryBright
                        )
                    }
                }

                AnimatedVisibility(visible = uiState.photoAttachError != null) {
                    Text(
                        text = uiState.photoAttachError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.roseLight,
                        modifier = Modifier.testTag("photo_attach_error_text")
                    )
                }

                // Image Quality Preset Selector (shown when photos attached)
                AnimatedVisibility(visible = uiState.attachedDrafts.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ImageQualityPreset.entries.forEach { preset ->
                            val selected = uiState.imageQualityPreset == preset
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) colorScheme.primaryContainer else extended.inputSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) extended.primaryBright else extended.glassBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onQualityPresetChange(preset) }
                                    .testTag("quality_preset_${preset.id}")
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) extended.primaryBright else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Blur-to-Reveal & Auto-Expire Privacy Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(extended.inputSurface)
                    .border(1.dp, extended.glassBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = extended.accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.toggle_blur_reveal),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.toggle_blur_reveal_sub),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = uiState.blurDefault,
                        onCheckedChange = onBlurDefaultChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colorScheme.primary
                        ),
                        modifier = Modifier.testTag("blur_default_switch")
                    )
                }

                HorizontalDivider(color = extended.glassBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = extended.amberLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.label_auto_expire),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurface
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(24 to "24h", 72 to "72h", 0 to "Never").forEach { (hours, label) ->
                            val selected = uiState.expireHours == hours
                            Surface(
                                shape = CircleShape,
                                color = if (selected) colorScheme.primaryContainer else Color.Transparent,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) extended.primaryBright else extended.glassBorder
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { onExpireHoursChange(hours) }
                                    .testTag("expire_chip_$hours")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) extended.primaryBright else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Optional Password Section
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (useBanglish) R.string.label_password_banglish else R.string.label_password_english
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                if (useBanglish) R.string.label_password_sub_banglish else R.string.label_password_sub_english
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }

                    val hasPass = uiState.passwordInput.isNotEmpty()
                    Surface(
                        shape = CircleShape,
                        color = if (hasPass) extended.amberContainer else extended.inputSurface,
                        border = BorderStroke(
                            1.dp,
                            if (hasPass) extended.amberLight.copy(alpha = 0.45f) else extended.glassBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (hasPass) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (hasPass) extended.amberLight else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (hasPass) "Locked" else "Direct",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasPass) extended.amberLight else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.passwordInput,
                    onValueChange = onPasswordChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_input_field"),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(
                                if (useBanglish) R.string.hint_password_banglish else R.string.hint_password_english
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.testTag("toggle_create_password_visibility")
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(R.string.cd_toggle_password),
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors
                )
            }

            // Relay Error Banner with Direct Offline .gdrop Fallback
            AnimatedVisibility(visible = uiState.relayUploadError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(extended.amberContainer)
                        .border(1.dp, extended.amber.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = extended.amberLight,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = uiState.relayUploadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.amberLight
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onShareGdropFile(
                                { shareIntent -> context.startActivity(shareIntent) },
                                { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("fallback_share_gdrop_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.amberLight.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = extended.amberLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_share_gdrop_instead),
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.amberLight
                        )
                    }
                }
            }

            // Primary Generate CTA
            Button(
                onClick = onGenerateLink,
                enabled = !uiState.isGeneratingDrop && !uiState.isProcessingPhotos,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("generate_link_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                if (uiState.isGeneratingDrop) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_generating_drop),
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_generate_link),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Animated Generated Drop Output Card
        AnimatedVisibility(
            visible = uiState.generatedLink != null,
            enter = fadeIn() + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
            exit = fadeOut()
        ) {
            val link = uiState.generatedLink.orEmpty()
            val whatsAppPrefix = stringResource(R.string.whatsapp_share_prefix)

            GlassCard(
                borderColor = extended.emerald.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = extended.emerald,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(
                                if (useBanglish) R.string.status_link_ready_banglish else R.string.status_link_ready_english
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = extended.emerald
                        )
                    }
                    if (uiState.generatedMediaCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = extended.emeraldContainer
                        ) {
                            Text(
                                text = "${uiState.generatedMediaCount} photo${if (uiState.generatedMediaCount > 1) "s" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.emerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Monospace Link Box + Copy Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = link,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(extended.inputSurface)
                            .border(1.dp, extended.glassBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .testTag("generated_link_text")
                    )

                    Button(
                        onClick = {
                            copyToClipboard(context, "GhostDrop Link", link)
                            copiedFeedback = true
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("copy_link_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (copiedFeedback) extended.emeraldDark else colorScheme.surfaceVariant,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_link),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (copiedFeedback) R.string.btn_copied else R.string.btn_copy),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Direct WhatsApp Share CTA
                Button(
                    onClick = {
                        shareOnWhatsApp(context, "$whatsAppPrefix$link")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("share_whatsapp_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extended.emeraldDark,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_share_whatsapp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                // Offline .gdrop File Share CTA
                OutlinedButton(
                    onClick = {
                        onShareGdropFile(
                            { shareIntent -> context.startActivity(shareIntent) },
                            { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_gdrop_file_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, extended.glassBorderStrong)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = extended.accentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_share_gdrop_file),
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.accentCyan
                    )
                }

                HorizontalDivider(color = extended.glassBorder)

                // Secondary Actions: Share Anywhere & Test Open inside App
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            sharePlainText(context, "$whatsAppPrefix$link", "Share GhostDrop Link")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_anywhere_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.glassBorder)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_share_more),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onPreviewLink,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("preview_generated_link_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.glassBorderStrong)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = extended.primaryBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_preview_link),
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.primaryBright,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

internal fun shareOnWhatsApp(context: Context, fullMessage: String) {
    val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        setPackage("com.whatsapp")
        putExtra(Intent.EXTRA_TEXT, fullMessage)
    }
    try {
        context.startActivity(whatsappIntent)
    } catch (_: Exception) {
        val waUri = Uri.parse("https://wa.me/?text=${Uri.encode(fullMessage)}")
        val browserIntent = Intent(Intent.ACTION_VIEW, waUri)
        try {
            context.startActivity(browserIntent)
        } catch (_: Exception) {
            sharePlainText(context, fullMessage, "Share GhostDrop")
        }
    }
}

internal fun sharePlainText(context: Context, text: String, chooserTitle: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(sendIntent, chooserTitle))
}
