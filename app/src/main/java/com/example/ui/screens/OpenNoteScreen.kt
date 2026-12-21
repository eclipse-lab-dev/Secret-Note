package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.DecodedMediaItem
import com.example.data.MediaAttachmentHelper
import com.example.ui.OpenMessageState
import com.example.ui.SecretNoteUiState
import com.example.ui.components.GlassCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSecretNoteColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OpenNoteScreen(
    uiState: SecretNoteUiState,
    onLinkInputChange: (String) -> Unit,
    onDecodeClick: () -> Unit,
    onOpenGdropUri: (Uri) -> Unit,
    onUnlockPasswordChange: (String) -> Unit,
    onAttemptUnlock: () -> Unit,
    onToggleMediaReveal: () -> Unit,
    onResetOpen: () -> Unit,
    onWriteNewMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val useBanglish = uiState.settings.useBanglish
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current

    var fullscreenMedia by remember { mutableStateOf<DecodedMediaItem?>(null) }
    var pendingSafSaveMedia by remember { mutableStateOf<DecodedMediaItem?>(null) }

    val openGdropLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onOpenGdropUri(uri)
        }
    }

    val createDocumentSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg")
    ) { destUri ->
        val media = pendingSafSaveMedia
        pendingSafSaveMedia = null
        if (destUri != null && media != null) {
            scope.launch {
                val ok = runCatching {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(media.rawBytes)
                        out.flush()
                    } != null
                }.getOrDefault(false)
                Toast.makeText(
                    context,
                    if (ok) context.getString(R.string.saved_gallery_success) else "Could not save photo.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun requestSaveMedia(item: DecodedMediaItem) {
        scope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val saved = MediaAttachmentHelper.saveToGalleryMediaStore(context, item)
                Toast.makeText(
                    context,
                    if (saved) context.getString(R.string.saved_gallery_success) else "Failed to save photo.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                pendingSafSaveMedia = item
                createDocumentSafLauncher.launch(item.name)
            }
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

    fullscreenMedia?.let { media ->
        FullscreenZoomMediaDialog(
            media = media,
            onSave = { requestSaveMedia(media) },
            onDismiss = { fullscreenMedia = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (
            uiState.openState is OpenMessageState.Idle ||
            uiState.openState is OpenMessageState.InvalidLink ||
            uiState.openState is OpenMessageState.Expired
        ) {
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.open_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            if (useBanglish) R.string.open_subtitle_banglish else R.string.open_subtitle_english
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = uiState.linkInput,
                    onValueChange = onLinkInputChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_link_input_field"),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.hint_paste_link),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        )
                    },
                    minLines = 3,
                    maxLines = 5,
                    isError = uiState.openState is OpenMessageState.InvalidLink ||
                        uiState.openState is OpenMessageState.Expired,
                    supportingText = when (uiState.openState) {
                        is OpenMessageState.InvalidLink -> {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = extended.roseLight,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            if (useBanglish) R.string.error_invalid_link_banglish else R.string.error_invalid_link_english
                                        ),
                                        color = extended.roseLight
                                    )
                                }
                            }
                        }
                        is OpenMessageState.Expired -> {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.TimerOff,
                                        contentDescription = null,
                                        tint = extended.roseLight,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.error_expired_drop),
                                        color = extended.roseLight
                                    )
                                }
                            }
                        }
                        else -> null
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val pasted = readClipboardText(context)
                            if (!pasted.isNullOrBlank()) {
                                onLinkInputChange(pasted)
                            }
                        },
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("paste_clipboard_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, extended.glassBorder),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.cd_paste_clipboard),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_paste),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Button(
                        onClick = onDecodeClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("decode_link_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.btn_open_secret),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                // Open Local .gdrop / .vnote File CTA
                OutlinedButton(
                    onClick = {
                        openGdropLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_gdrop_file_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, extended.glassBorderStrong)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = extended.accentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_open_gdrop),
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.accentCyan
                    )
                }
            }
        }

        AnimatedContent(
            targetState = uiState.openState,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "open_state_transition"
        ) { state ->
            when (state) {
                is OpenMessageState.Idle,
                is OpenMessageState.InvalidLink,
                is OpenMessageState.Expired -> {
                    GlassCard(
                        containerColor = extended.inputSurface,
                        borderColor = extended.glassBorder
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    tint = extended.primaryBright,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = if (useBanglish) "Direct Share & .gdrop Support" else "Direct Share & .gdrop Ready",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = if (useBanglish) {
                                        "WhatsApp theke kono GhostDrop link, .gdrop file, ba ghostdrop:// link tap korle ekhane direct khule jabe."
                                    } else {
                                        "Share any GhostDrop link or .gdrop file directly from WhatsApp, or tap a ghostdrop:// link to open locally."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is OpenMessageState.LoadingRelay -> {
                    GlassCard(borderColor = extended.glassBorderStrong) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                                color = extended.primaryBright
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Fetching & decrypting zero-knowledge bundle…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface
                            )
                        }
                    }
                }

                is OpenMessageState.Locked -> {
                    LockedVaultCard(
                        state = state,
                        useBanglish = useBanglish,
                        fieldColors = fieldColors,
                        onPasswordChange = onUnlockPasswordChange,
                        onUnlockClick = onAttemptUnlock,
                        onCancel = onResetOpen
                    )
                }

                is OpenMessageState.Unlocked -> {
                    DecodedMessageCard(
                        state = state,
                        onCopyMessage = { copyToClipboard(context, "GhostDrop Message", state.message) },
                        onToggleReveal = onToggleMediaReveal,
                        onOpenFullscreen = { item -> fullscreenMedia = item },
                        onSaveToGallery = ::requestSaveMedia,
                        onWriteNew = onWriteNewMessage,
                        onCloseAndClear = onResetOpen
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun LockedVaultCard(
    state: OpenMessageState.Locked,
    useBanglish: Boolean,
    fieldColors: TextFieldColors,
    onPasswordChange: (String) -> Unit,
    onUnlockClick: () -> Unit,
    onCancel: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current
    var passwordVisible by remember { mutableStateOf(false) }

    GlassCard(borderColor = extended.amber.copy(alpha = 0.45f)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(extended.amberContainer)
                .border(1.dp, extended.amber.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(extended.amber.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = extended.amberLight,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = stringResource(
                    if (useBanglish) R.string.locked_title_banglish else R.string.locked_title_english
                ),
                style = MaterialTheme.typography.titleMedium,
                color = extended.amberLight,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(
                    if (useBanglish) R.string.locked_subtitle_banglish else R.string.locked_subtitle_english
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        OutlinedTextField(
            value = state.passwordInput,
            onValueChange = onPasswordChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("unlock_password_input"),
            singleLine = true,
            isError = state.showWrongPasswordError,
            placeholder = {
                Text(
                    text = stringResource(
                        if (useBanglish) R.string.hint_unlock_password_banglish else R.string.hint_unlock_password_english
                    ),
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
            keyboardActions = KeyboardActions(
                onDone = { onUnlockClick() }
            ),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(R.string.cd_toggle_password),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors
        )

        AnimatedVisibility(visible = state.showWrongPasswordError) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("wrong_password_error")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = extended.roseLight,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(
                        if (useBanglish) R.string.error_wrong_password_banglish else R.string.error_wrong_password_english
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.roseLight
                )
            }
        }

        Button(
            onClick = onUnlockClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("unlock_message_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colorScheme.primary,
                contentColor = colorScheme.onPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.LockOpen,
                contentDescription = null,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.btn_unlock),
                style = MaterialTheme.typography.labelLarge
            )
        }

        TextButton(
            onClick = onCancel,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag("cancel_unlock_button")
        ) {
            Text(
                text = stringResource(R.string.btn_close_message),
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DecodedMessageCard(
    state: OpenMessageState.Unlocked,
    onCopyMessage: () -> Unit,
    onToggleReveal: () -> Unit,
    onOpenFullscreen: (DecodedMediaItem) -> Unit,
    onSaveToGallery: (DecodedMediaItem) -> Unit,
    onWriteNew: () -> Unit,
    onCloseAndClear: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val extended = LocalSecretNoteColors.current
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2000)
            copiedFeedback = false
        }
    }

    GlassCard(borderColor = extended.glassBorderStrong) {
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
                    imageVector = Icons.Rounded.MarkEmailRead,
                    contentDescription = null,
                    tint = extended.primaryBright,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.read_badge).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = extended.primaryBright
                )
                if (state.wasPasswordProtected) {
                    Surface(
                        shape = CircleShape,
                        color = extended.emeraldContainer
                    ) {
                        Text(
                            text = "Unlocked",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.emerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (state.message.isNotBlank()) {
                TextButton(
                    onClick = {
                        onCopyMessage()
                        copiedFeedback = true
                    },
                    modifier = Modifier.testTag("copy_decoded_message_button")
                ) {
                    Icon(
                        imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_message),
                        tint = if (copiedFeedback) extended.emerald else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(if (copiedFeedback) R.string.btn_copied else R.string.btn_copy_text),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (copiedFeedback) extended.emerald else colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.expireHours > 0) {
            Surface(
                shape = CircleShape,
                color = extended.amberContainer,
                border = BorderStroke(1.dp, extended.amber.copy(alpha = 0.35f))
            ) {
                Text(
                    text = "Auto-expires ${state.expireHours}h after creation",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.amberLight,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (state.message.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(extended.inputSurface)
                    .border(1.dp, extended.glassBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorScheme.onSurface,
                    modifier = Modifier.testTag("decoded_message_text")
                )
            }
        }

        // In-Memory Decrypted Media Gallery with Privacy Shield Blur-to-Reveal
        if (state.mediaItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = extended.accentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${state.mediaItems.size} Private Photo${if (state.mediaItems.size > 1) "s" else ""}",
                            style = MaterialTheme.typography.titleSmall,
                            color = colorScheme.onSurface
                        )
                    }

                    OutlinedButton(
                        onClick = onToggleReveal,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("toggle_media_reveal_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.glassBorderStrong),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = extended.primaryBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (state.isRevealed) R.string.btn_hide else R.string.btn_reveal),
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.primaryBright
                        )
                    }
                }

                state.mediaItems.forEachIndexed { index, item ->
                    var isHoldingPeek by remember(item.name) { mutableStateOf(false) }
                    val showClear = state.isRevealed || isHoldingPeek

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(extended.inputSurface)
                            .border(1.dp, extended.glassBorder, RoundedCornerShape(16.dp)),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 320.dp)
                                .pointerInput(showClear, item) {
                                    detectTapGestures(
                                        onPress = {
                                            if (!state.isRevealed) {
                                                isHoldingPeek = true
                                                tryAwaitRelease()
                                                isHoldingPeek = false
                                            }
                                        },
                                        onTap = {
                                            if (state.isRevealed) {
                                                onOpenFullscreen(item)
                                            }
                                        }
                                    )
                                }
                                .testTag("decoded_media_item_$index")
                        ) {
                            Image(
                                bitmap = if (showClear) item.imageBitmap else item.blurredBitmap,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .then(
                                        if (!showClear && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            Modifier.blur(20.dp)
                                        } else {
                                            Modifier
                                        }
                                    )
                            )

                            if (!showClear) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.72f),
                                        border = BorderStroke(1.dp, extended.glassBorderStrong)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.VisibilityOff,
                                                contentDescription = null,
                                                tint = extended.accentCyan,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.privacy_peek_hint),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            } else if (state.isRevealed) {
                                IconButton(
                                    onClick = { onOpenFullscreen(item) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fullscreen,
                                        contentDescription = stringResource(R.string.cd_fullscreen_photo),
                                        tint = Color.White
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { onSaveToGallery(item) },
                                modifier = Modifier.testTag("save_gallery_button_$index")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = extended.emerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.btn_save_gallery),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.emerald
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onCloseAndClear,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("lock_clear_message_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, extended.glassBorder)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.btn_close_message),
                    style = MaterialTheme.typography.labelMedium
                )
            }

            Button(
                onClick = onWriteNew,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("write_new_message_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.btn_write_new),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun FullscreenZoomMediaDialog(
    media: DecodedMediaItem,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
        ) {
            Image(
                bitmap = media.imageBitmap,
                contentDescription = media.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(media) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            if (newScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSave,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_save_gallery),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_dismiss_update),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

private fun readClipboardText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
