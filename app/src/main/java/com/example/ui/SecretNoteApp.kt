package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AppUpdateChecker
import com.example.data.UpdateCheckState
import com.example.eclipse.DynamicLabsScreen
import com.example.eclipse.MaintenanceGate
import com.example.ui.components.SecretNoteBackdrop
import com.example.ui.components.SecretNoteTopHeader
import com.example.ui.components.SolidUpdateDialog
import com.example.ui.screens.CreateNoteScreen
import com.example.ui.screens.LinkHubScreen
import com.example.ui.screens.OpenNoteScreen
import com.example.ui.screens.WebAppScreen
import com.example.ui.theme.LocalSecretNoteColors
import java.io.File

private data class NavDestination(
    val tab: SecretNoteTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(
        tab = SecretNoteTab.CREATE,
        labelRes = R.string.nav_create,
        selectedIcon = Icons.Rounded.Create,
        unselectedIcon = Icons.Outlined.Create,
        testTag = "nav_tab_create"
    ),
    NavDestination(
        tab = SecretNoteTab.OPEN,
        labelRes = R.string.nav_open,
        selectedIcon = Icons.Rounded.LockOpen,
        unselectedIcon = Icons.Outlined.LockOpen,
        testTag = "nav_tab_open"
    ),
    NavDestination(
        tab = SecretNoteTab.WEB_APP,
        labelRes = R.string.nav_web_app,
        selectedIcon = Icons.Rounded.Language,
        unselectedIcon = Icons.Outlined.Language,
        testTag = "nav_tab_web_app"
    ),
    NavDestination(
        tab = SecretNoteTab.LINK_HUB,
        labelRes = R.string.nav_sync,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_tab_link_hub"
    )
)

@Composable
fun SecretNoteApp(
    viewModel: SecretNoteViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val extended = LocalSecretNoteColors.current

    var pendingInstallApkPath by remember { mutableStateOf<String?>(null) }
    var lastAutoTriggeredApkPath by remember { mutableStateOf<String?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val path = pendingInstallApkPath
        if (path != null && canInstallApks(context)) {
            pendingInstallApkPath = null
            launchApkInstaller(context, File(path))
        }
    }

    fun requestInstallApk(apkPath: String) {
        val file = File(apkPath)
        if (!file.exists()) return
        if (canInstallApks(context)) {
            launchApkInstaller(context, file)
        } else {
            pendingInstallApkPath = apkPath
            Toast.makeText(
                context,
                context.getString(R.string.update_permission_needed),
                Toast.LENGTH_LONG
            ).show()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                )
                try {
                    unknownSourcesLauncher.launch(settingsIntent)
                } catch (_: Exception) {
                    // Settings activity unavailable on this device
                }
            }
        }
    }

    // Automatically launch package installer when silent APK download completes
    val readyState = uiState.updateState as? UpdateCheckState.ReadyToInstall
    LaunchedEffect(readyState?.apkFilePath) {
        val apkPath = readyState?.apkFilePath ?: return@LaunchedEffect
        if (apkPath != lastAutoTriggeredApkPath) {
            lastAutoTriggeredApkPath = apkPath
            requestInstallApk(apkPath)
        }
    }

    // Root MaintenanceGate (full-screen solid blocking screen when maintenance == true)
    MaintenanceGate(
        config = uiState.eclipseConfig,
        isRefreshing = uiState.isRefreshingRemote,
        onRetry = { viewModel.refreshEclipseRemote(force = true) }
    ) {
        // Root Solid Opaque Update Dialog (no Chrome needed)
        if (uiState.showUpdateDialog) {
            SolidUpdateDialog(
                updateState = uiState.updateState,
                onDismiss = viewModel::dismissUpdateDialog,
                onStartDownload = viewModel::downloadUpdateApk,
                onInstallApk = ::requestInstallApk
            )
        }

        // Dynamic Labs sandboxed WebView screen launched from Settings / LinkHub
        if (uiState.showLabsScreen && uiState.eclipseConfig.hasLabsModules) {
            DynamicLabsScreen(
                modules = uiState.eclipseConfig.activeLabsModules,
                onBack = viewModel::closeLabs,
                modifier = modifier
            )
            return@MaintenanceGate
        }

        BackHandler(
            enabled = uiState.activeTab != SecretNoteTab.CREATE || uiState.openState !is OpenMessageState.Idle
        ) {
            when {
                uiState.activeTab == SecretNoteTab.OPEN && uiState.openState !is OpenMessageState.Idle -> {
                    viewModel.resetOpenView()
                }
                uiState.activeTab != SecretNoteTab.CREATE -> {
                    viewModel.selectTab(SecretNoteTab.CREATE)
                }
            }
        }

        SecretNoteBackdrop(modifier = modifier) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                if (useRail) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                    ) {
                        NavigationRail(
                            containerColor = extended.navBarSurface.copy(alpha = 0.94f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Destinations.forEach { dest ->
                                val selected = uiState.activeTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = extended.primaryBright,
                                        selectedTextColor = extended.primaryBright,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            SecretNoteMainContent(
                                uiState = uiState,
                                viewModel = viewModel,
                                onInstallApk = ::requestInstallApk,
                                modifier = Modifier.widthIn(max = 600.dp)
                            )
                        }
                    }
                } else {
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        bottomBar = {
                            NavigationBar(
                                containerColor = extended.navBarSurface,
                                windowInsets = WindowInsets.navigationBars,
                                tonalElevation = 0.dp
                            ) {
                                Destinations.forEach { dest ->
                                    val selected = uiState.activeTab == dest.tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(dest.tab) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(dest.labelRes),
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = extended.primaryBright,
                                            selectedTextColor = extended.primaryBright,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            SecretNoteMainContent(
                                uiState = uiState,
                                viewModel = viewModel,
                                onInstallApk = ::requestInstallApk,
                                modifier = Modifier.widthIn(max = 600.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecretNoteMainContent(
    uiState: SecretNoteUiState,
    viewModel: SecretNoteViewModel,
    onInstallApk: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        SecretNoteTopHeader(
            useBanglish = uiState.settings.useBanglish,
            onToggleLanguage = viewModel::toggleLanguage
        )

        Spacer(modifier = Modifier.height(14.dp))

        AnimatedContent(
            targetState = uiState.activeTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "tab_content_transition",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { tab ->
            when (tab) {
                SecretNoteTab.CREATE -> CreateNoteScreen(
                    uiState = uiState,
                    onMessageChange = viewModel::updateMessageInput,
                    onPasswordChange = viewModel::updatePasswordInput,
                    onAddPhotos = viewModel::addPickedImages,
                    onRemovePhoto = viewModel::removeAttachedImage,
                    onQualityPresetChange = viewModel::setQualityPreset,
                    onBlurDefaultChange = viewModel::setBlurDefault,
                    onExpireHoursChange = viewModel::setExpireHours,
                    onClearForm = viewModel::clearCreateForm,
                    onGenerateLink = viewModel::generateShareLink,
                    onShareGdropFile = { useOriginal, onIntentReady, onError ->
                        viewModel.exportAndShareGdropFile(
                            useOriginalUncompressed = useOriginal,
                            onIntentReady = onIntentReady,
                            onError = onError
                        )
                    },
                    onPerDropShareMessageChange = viewModel::updatePerDropShareMessage,
                    onSaveCaptionAsDefault = viewModel::savePerDropCaptionAsDefault,
                    onPreviewLink = viewModel::previewGeneratedLink,
                    onOpenLinkHub = { viewModel.selectTab(SecretNoteTab.LINK_HUB) },
                    onDismissRemoteBanner = viewModel::dismissRemoteBanner
                )

                SecretNoteTab.OPEN -> OpenNoteScreen(
                    uiState = uiState,
                    onLinkInputChange = viewModel::updateLinkInput,
                    onDecodeClick = viewModel::decodeCurrentInput,
                    onOpenGdropUri = viewModel::handleIncomingGdropUri,
                    onUnlockPasswordChange = viewModel::updateUnlockPassword,
                    onAttemptUnlock = viewModel::attemptUnlock,
                    onToggleMediaReveal = viewModel::toggleMediaReveal,
                    onResetOpen = viewModel::resetOpenView,
                    onWriteNewMessage = viewModel::writeNewMessageFromReader
                )

                SecretNoteTab.WEB_APP -> WebAppScreen(
                    activeBaseUrl = uiState.activeBaseUrl,
                    useBanglish = uiState.settings.useBanglish
                )

                SecretNoteTab.LINK_HUB -> LinkHubScreen(
                    uiState = uiState,
                    onSelectTheme = viewModel::selectTheme,
                    onToggleScreenPrivacy = viewModel::setScreenPrivacyEnabled,
                    onModeChange = viewModel::updateDraftMode,
                    onAppLinkUrlChange = viewModel::updateDraftAppLinkUrl,
                    onGithubUserChange = viewModel::updateDraftGithubUser,
                    onGithubRepoChange = viewModel::updateDraftGithubRepo,
                    onCustomUrlChange = viewModel::updateDraftCustomUrl,
                    onSaveSettings = viewModel::saveLinkSettings,
                    onDraftShareTemplateChange = viewModel::updateDraftShareTemplate,
                    onSelectShareTemplatePreset = viewModel::selectShareTemplatePreset,
                    onResetShareTemplate = viewModel::resetDraftShareTemplate,
                    onSaveShareTemplate = viewModel::saveShareMessageTemplate,
                    onOpenLabs = viewModel::openLabs,
                    onCheckForUpdate = { viewModel.checkForAppUpdate(silent = false) },
                    onOpenUpdateDialog = viewModel::openUpdateDialog,
                    onInstallApk = onInstallApk
                )
            }
        }
    }
}

private fun canInstallApks(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        true
    }
}

private fun launchApkInstaller(context: Context, apkFile: File) {
    try {
        val intent = AppUpdateChecker.buildInstallIntent(context, apkFile)
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open package installer.", Toast.LENGTH_SHORT).show()
    }
}
