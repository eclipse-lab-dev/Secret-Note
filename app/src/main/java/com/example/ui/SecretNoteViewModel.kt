package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppUpdateChecker
import com.example.data.AttachedMediaDraft
import com.example.data.DecodedMediaItem
import com.example.data.DecryptV2Result
import com.example.data.EncodedDraftMeta
import com.example.data.EncryptedRelayClient
import com.example.data.ImageQualityPreset
import com.example.data.LinkSettings
import com.example.data.LinkSettingsRepository
import com.example.data.MediaAttachmentHelper
import com.example.data.ParsedVaultInput
import com.example.data.RemoteUpdateInfo
import com.example.data.SecretNoteCodec
import com.example.data.SecretPayload
import com.example.data.ShareLinkMode
import com.example.data.UnlockResult
import com.example.data.UpdateCheckState
import com.example.data.VaultNoteBundle
import com.example.eclipse.EclipseAppConfig
import com.example.eclipse.EclipseRemoteManager
import com.example.ui.theme.AppThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SecretNoteTab {
    CREATE,
    OPEN,
    WEB_APP,
    LINK_HUB
}

sealed interface OpenMessageState {
    data object Idle : OpenMessageState
    data object LoadingRelay : OpenMessageState
    data object InvalidLink : OpenMessageState
    data object Expired : OpenMessageState

    data class Locked(
        val v1Payload: SecretPayload? = null,
        val v2EnvelopeBytes: ByteArray? = null,
        val fragmentKey: String? = null,
        val passwordInput: String = "",
        val showWrongPasswordError: Boolean = false
    ) : OpenMessageState {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Locked) return false
            return v1Payload == other.v1Payload &&
                (v2EnvelopeBytes contentEquals other.v2EnvelopeBytes) &&
                fragmentKey == other.fragmentKey &&
                passwordInput == other.passwordInput &&
                showWrongPasswordError == other.showWrongPasswordError
        }

        override fun hashCode(): Int {
            var result = v1Payload?.hashCode() ?: 0
            result = 31 * result + (v2EnvelopeBytes?.contentHashCode() ?: 0)
            result = 31 * result + (fragmentKey?.hashCode() ?: 0)
            result = 31 * result + passwordInput.hashCode()
            result = 31 * result + showWrongPasswordError.hashCode()
            return result
        }
    }

    data class Unlocked(
        val message: String,
        val wasPasswordProtected: Boolean,
        val mediaItems: List<DecodedMediaItem> = emptyList(),
        val createdAtMs: Long = 0L,
        val expireHours: Int = 0,
        val blurDefault: Boolean = true,
        val isRevealed: Boolean = false
    ) : OpenMessageState
}

data class SecretNoteUiState(
    val activeTab: SecretNoteTab = SecretNoteTab.CREATE,
    val showLabsScreen: Boolean = false,
    // Create tab state
    val messageInput: String = "",
    val passwordInput: String = "",
    val attachedDrafts: List<AttachedMediaDraft> = emptyList(),
    val draftMetas: Map<String, EncodedDraftMeta> = emptyMap(),
    val isEstimatingSizes: Boolean = false,
    val isProcessingPhotos: Boolean = false,
    val photoAttachError: String? = null,
    val imageQualityPreset: ImageQualityPreset = ImageQualityPreset.COMPACT_1080,
    val blurDefault: Boolean = true,
    val expireHours: Int = 24,
    val showCreateEmptyError: Boolean = false,
    val isGeneratingDrop: Boolean = false,
    val relayUploadError: String? = null,
    val generatedFragmentBody: String? = null,
    val generatedLink: String? = null,
    val generatedHasPassword: Boolean = false,
    val generatedMediaCount: Int = 0,
    val generatedGdropBytes: ByteArray? = null,
    val perDropShareMessage: String = "",
    val perDropSavedAsDefault: Boolean = false,
    // Open tab state
    val linkInput: String = "",
    val openState: OpenMessageState = OpenMessageState.Idle,
    // Persisted DataStore settings + draft inputs for Link Hub
    val settings: LinkSettings = LinkSettings(),
    val draftMode: ShareLinkMode = ShareLinkMode.CUSTOM_URL,
    val draftAppLinkUrl: String = SecretNoteCodec.DEFAULT_APP_BASE_URL,
    val draftGithubUser: String = LinkSettings.DEFAULT_GITHUB_USERNAME,
    val draftGithubRepo: String = "Secret-Note",
    val draftCustomUrl: String = LinkSettings.DEFAULT_WEB_BASE_URL,
    val settingsSavedBanner: Boolean = false,
    val draftShareTemplate: String = LinkSettings.DEFAULT_SHARE_MESSAGE_TEMPLATE,
    val shareTemplateSavedBanner: Boolean = false,
    // Eclipse Core Remote Control
    val eclipseConfig: EclipseAppConfig = EclipseAppConfig(),
    val isRefreshingRemote: Boolean = false,
    val remoteBannerDismissed: Boolean = false,
    // In-app silent APK downloader & updater
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val showUpdateDialog: Boolean = false
) {
    val activeBaseUrl: String
        get() = settings.resolveBaseUrl(eclipseConfig.remoteDefaultWebReaderUrl())

    val estimatedEncryptedBundleBytes: Long
        get() = MediaAttachmentHelper.estimateEncryptedBundleBytes(
            metas = draftMetas.values,
            textLength = messageInput.trim().length
        )

    val isPayloadNearRelayLimit: Boolean
        get() = attachedDrafts.isNotEmpty() &&
            estimatedEncryptedBundleBytes >= MediaAttachmentHelper.RELAY_WARNING_THRESHOLD_BYTES

    val previewDraftBaseUrl: String
        get() = LinkSettings(
            mode = draftMode,
            appLinkUrl = draftAppLinkUrl,
            githubUsername = draftGithubUser,
            githubRepo = draftGithubRepo,
            customBaseUrl = LinkSettings.DEFAULT_WEB_BASE_URL,
            useBanglish = settings.useBanglish,
            themeId = settings.themeId,
            screenPrivacyEnabled = settings.screenPrivacyEnabled,
            shareMessageTemplate = draftShareTemplate
        ).resolveBaseUrl(eclipseConfig.remoteDefaultWebReaderUrl())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SecretNoteUiState) return false
        return activeTab == other.activeTab &&
            showLabsScreen == other.showLabsScreen &&
            messageInput == other.messageInput &&
            passwordInput == other.passwordInput &&
            attachedDrafts == other.attachedDrafts &&
            draftMetas == other.draftMetas &&
            isEstimatingSizes == other.isEstimatingSizes &&
            isProcessingPhotos == other.isProcessingPhotos &&
            photoAttachError == other.photoAttachError &&
            imageQualityPreset == other.imageQualityPreset &&
            blurDefault == other.blurDefault &&
            expireHours == other.expireHours &&
            showCreateEmptyError == other.showCreateEmptyError &&
            isGeneratingDrop == other.isGeneratingDrop &&
            relayUploadError == other.relayUploadError &&
            generatedFragmentBody == other.generatedFragmentBody &&
            generatedLink == other.generatedLink &&
            generatedHasPassword == other.generatedHasPassword &&
            generatedMediaCount == other.generatedMediaCount &&
            (generatedGdropBytes contentEquals other.generatedGdropBytes) &&
            perDropShareMessage == other.perDropShareMessage &&
            perDropSavedAsDefault == other.perDropSavedAsDefault &&
            linkInput == other.linkInput &&
            openState == other.openState &&
            settings == other.settings &&
            draftMode == other.draftMode &&
            draftAppLinkUrl == other.draftAppLinkUrl &&
            draftGithubUser == other.draftGithubUser &&
            draftGithubRepo == other.draftGithubRepo &&
            draftCustomUrl == other.draftCustomUrl &&
            settingsSavedBanner == other.settingsSavedBanner &&
            draftShareTemplate == other.draftShareTemplate &&
            shareTemplateSavedBanner == other.shareTemplateSavedBanner &&
            eclipseConfig == other.eclipseConfig &&
            isRefreshingRemote == other.isRefreshingRemote &&
            remoteBannerDismissed == other.remoteBannerDismissed &&
            updateState == other.updateState &&
            showUpdateDialog == other.showUpdateDialog
    }

    override fun hashCode(): Int {
        var result = activeTab.hashCode()
        result = 31 * result + showLabsScreen.hashCode()
        result = 31 * result + messageInput.hashCode()
        result = 31 * result + passwordInput.hashCode()
        result = 31 * result + attachedDrafts.hashCode()
        result = 31 * result + draftMetas.hashCode()
        result = 31 * result + isEstimatingSizes.hashCode()
        result = 31 * result + isProcessingPhotos.hashCode()
        result = 31 * result + (photoAttachError?.hashCode() ?: 0)
        result = 31 * result + imageQualityPreset.hashCode()
        result = 31 * result + blurDefault.hashCode()
        result = 31 * result + expireHours
        result = 31 * result + showCreateEmptyError.hashCode()
        result = 31 * result + isGeneratingDrop.hashCode()
        result = 31 * result + (relayUploadError?.hashCode() ?: 0)
        result = 31 * result + (generatedFragmentBody?.hashCode() ?: 0)
        result = 31 * result + (generatedLink?.hashCode() ?: 0)
        result = 31 * result + generatedHasPassword.hashCode()
        result = 31 * result + generatedMediaCount
        result = 31 * result + (generatedGdropBytes?.contentHashCode() ?: 0)
        result = 31 * result + perDropShareMessage.hashCode()
        result = 31 * result + perDropSavedAsDefault.hashCode()
        result = 31 * result + linkInput.hashCode()
        result = 31 * result + openState.hashCode()
        result = 31 * result + settings.hashCode()
        result = 31 * result + draftMode.hashCode()
        result = 31 * result + draftAppLinkUrl.hashCode()
        result = 31 * result + draftGithubUser.hashCode()
        result = 31 * result + draftGithubRepo.hashCode()
        result = 31 * result + draftCustomUrl.hashCode()
        result = 31 * result + settingsSavedBanner.hashCode()
        result = 31 * result + draftShareTemplate.hashCode()
        result = 31 * result + shareTemplateSavedBanner.hashCode()
        result = 31 * result + eclipseConfig.hashCode()
        result = 31 * result + isRefreshingRemote.hashCode()
        result = 31 * result + remoteBannerDismissed.hashCode()
        result = 31 * result + updateState.hashCode()
        result = 31 * result + showUpdateDialog.hashCode()
        return result
    }
}

class SecretNoteViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LinkSettingsRepository(application.applicationContext)
    private val eclipseRemoteManager = EclipseRemoteManager(application.applicationContext)

    private val _uiState = MutableStateFlow(
        SecretNoteUiState(eclipseConfig = eclipseRemoteManager.config.value)
    )
    val uiState: StateFlow<SecretNoteUiState> = _uiState.asStateFlow()

    private var hasInitializedDrafts = false
    private var metaCalculationJob: Job? = null

    @Volatile
    private var lastAutoUpdateCheckMs: Long = 0L

    init {
        viewModelScope.launch {
            repository.settingsFlow.collect { savedSettings ->
                _uiState.update { current ->
                    val remoteUrl = current.eclipseConfig.remoteDefaultWebReaderUrl()
                    val updatedLink = current.generatedFragmentBody?.let { frag ->
                        SecretNoteCodec.buildV2ShareLink(savedSettings.resolveBaseUrl(remoteUrl), frag)
                    }
                    if (!hasInitializedDrafts) {
                        hasInitializedDrafts = true
                        current.copy(
                            settings = savedSettings,
                            draftMode = savedSettings.mode,
                            draftAppLinkUrl = savedSettings.appLinkUrl,
                            draftGithubUser = savedSettings.githubUsername,
                            draftGithubRepo = savedSettings.githubRepo,
                            draftCustomUrl = LinkSettings.DEFAULT_WEB_BASE_URL,
                            draftShareTemplate = savedSettings.shareMessageTemplate,
                            generatedLink = updatedLink
                        )
                    } else {
                        current.copy(
                            settings = savedSettings,
                            generatedLink = updatedLink
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            eclipseRemoteManager.config.collect { remoteConfig ->
                _uiState.update { current ->
                    val bannerChanged = remoteConfig.banner != current.eclipseConfig.banner
                    val updatedLink = current.generatedFragmentBody?.let { frag ->
                        SecretNoteCodec.buildV2ShareLink(
                            current.settings.resolveBaseUrl(remoteConfig.remoteDefaultWebReaderUrl()),
                            frag
                        )
                    }
                    current.copy(
                        eclipseConfig = remoteConfig,
                        generatedLink = updatedLink,
                        remoteBannerDismissed = if (bannerChanged) false else current.remoteBannerDismissed
                    )
                }
            }
        }

        viewModelScope.launch {
            eclipseRemoteManager.isRefreshing.collect { refreshing ->
                _uiState.update { it.copy(isRefreshingRemote = refreshing) }
            }
        }

        refreshEclipseRemote(force = true)
        checkForAppUpdate(silent = true)
    }

    fun onAppResume() {
        refreshEclipseRemote(force = false)
        val now = System.currentTimeMillis()
        if ((now - lastAutoUpdateCheckMs) >= UPDATE_RESUME_COOLDOWN_MS) {
            checkForAppUpdate(silent = true)
        }
    }

    // --- Eclipse Core Remote Control & Labs ---

    fun refreshEclipseRemote(force: Boolean = false) {
        viewModelScope.launch {
            eclipseRemoteManager.refresh(force = force)
        }
    }

    fun dismissRemoteBanner() {
        _uiState.update { it.copy(remoteBannerDismissed = true) }
    }

    fun openLabs() {
        if (_uiState.value.eclipseConfig.hasLabsModules) {
            _uiState.update { it.copy(showLabsScreen = true) }
        }
    }

    fun closeLabs() {
        _uiState.update { it.copy(showLabsScreen = false) }
    }

    // --- In-App Silent APK Downloader & Updater ---

    fun checkForAppUpdate(silent: Boolean = false) {
        val currentState = _uiState.value.updateState
        if (currentState is UpdateCheckState.Downloading || currentState is UpdateCheckState.Checking) return

        lastAutoUpdateCheckMs = System.currentTimeMillis()
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(updateState = UpdateCheckState.Checking) }
            }
            val result = AppUpdateChecker.checkForUpdate()
            _uiState.update { current ->
                when {
                    result is UpdateCheckState.UpdateAvailable -> current.copy(
                        updateState = result,
                        showUpdateDialog = true
                    )
                    silent -> current.copy(updateState = UpdateCheckState.Idle)
                    else -> current.copy(updateState = result)
                }
            }
        }
    }

    fun openUpdateDialog() {
        val state = _uiState.value.updateState
        if (state is UpdateCheckState.UpdateAvailable ||
            state is UpdateCheckState.Downloading ||
            state is UpdateCheckState.ReadyToInstall
        ) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun dismissUpdateDialog() {
        if (_uiState.value.updateState is UpdateCheckState.Downloading) return
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun downloadUpdateApk(info: RemoteUpdateInfo) {
        if (_uiState.value.updateState is UpdateCheckState.Downloading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showUpdateDialog = true,
                    updateState = UpdateCheckState.Downloading(
                        info = info,
                        progressPercent = 0,
                        downloadedMb = 0f,
                        totalMb = 0f
                    )
                )
            }
            val result = AppUpdateChecker.downloadApkSilently(
                context = getApplication(),
                info = info
            ) { percent, downloadedMb, totalMb ->
                _uiState.update { current ->
                    if (current.updateState is UpdateCheckState.Downloading) {
                        current.copy(
                            updateState = UpdateCheckState.Downloading(
                                info = info,
                                progressPercent = percent,
                                downloadedMb = downloadedMb,
                                totalMb = totalMb
                            )
                        )
                    } else {
                        current
                    }
                }
            }

            result.fold(
                onSuccess = { apkFile ->
                    _uiState.update {
                        it.copy(
                            showUpdateDialog = true,
                            updateState = UpdateCheckState.ReadyToInstall(
                                info = info,
                                apkFilePath = apkFile.absolutePath
                            )
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            showUpdateDialog = false,
                            updateState = UpdateCheckState.Error(
                                err.message ?: "Failed to download APK update"
                            )
                        )
                    }
                }
            )
        }
    }

    // --- Navigation & Preferences ---

    fun selectTab(tab: SecretNoteTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                showLabsScreen = false,
                settingsSavedBanner = false,
                shareTemplateSavedBanner = false
            )
        }
    }

    fun toggleLanguage() {
        val nextValue = !_uiState.value.settings.useBanglish
        viewModelScope.launch {
            repository.setUseBanglish(nextValue)
        }
    }

    fun selectTheme(themeId: AppThemeId) {
        viewModelScope.launch {
            repository.setThemeId(themeId)
        }
    }

    fun setScreenPrivacyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setScreenPrivacyEnabled(enabled)
        }
    }

    // --- Create Tab Actions ---

    fun updateMessageInput(value: String) {
        _uiState.update {
            it.copy(
                messageInput = value,
                showCreateEmptyError = false,
                relayUploadError = null
            )
        }
    }

    fun updatePasswordInput(value: String) {
        _uiState.update { it.copy(passwordInput = value, relayUploadError = null) }
    }

    fun addPickedImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val existingCount = _uiState.value.attachedDrafts.size
        val remainingSlots = (MediaAttachmentHelper.MAX_ATTACHMENTS - existingCount).coerceAtLeast(0)
        if (remainingSlots == 0) return

        val toLoad = uris.take(remainingSlots)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessingPhotos = true,
                    photoAttachError = null,
                    showCreateEmptyError = false,
                    relayUploadError = null
                )
            }
            val appCtx = getApplication<Application>().applicationContext
            val processed = toLoad.mapNotNull { uri ->
                MediaAttachmentHelper.processPickedImage(appCtx, uri)
            }
            val failedCount = toLoad.size - processed.size
            val updatedDrafts = (_uiState.value.attachedDrafts + processed)
                .take(MediaAttachmentHelper.MAX_ATTACHMENTS)
            val activePreset = _uiState.value.imageQualityPreset
            _uiState.update { current ->
                current.copy(
                    attachedDrafts = updatedDrafts,
                    isProcessingPhotos = false,
                    photoAttachError = if (failedCount > 0) {
                        "Could not read $failedCount photo${if (failedCount > 1) "s" else ""}. Try another image."
                    } else {
                        null
                    }
                )
            }
            refreshDraftMetas(updatedDrafts, activePreset)
        }
    }

    fun removeAttachedImage(draftId: String) {
        val updatedDrafts = _uiState.value.attachedDrafts.filterNot { it.id == draftId }
        val activePreset = _uiState.value.imageQualityPreset
        _uiState.update { current ->
            current.copy(
                attachedDrafts = updatedDrafts,
                draftMetas = current.draftMetas - draftId,
                photoAttachError = null,
                relayUploadError = null
            )
        }
        if (updatedDrafts.isEmpty()) {
            metaCalculationJob?.cancel()
            _uiState.update { it.copy(isEstimatingSizes = false, draftMetas = emptyMap()) }
        } else {
            refreshDraftMetas(updatedDrafts, activePreset)
        }
    }

    fun setQualityPreset(preset: ImageQualityPreset) {
        val drafts = _uiState.value.attachedDrafts
        _uiState.update { it.copy(imageQualityPreset = preset) }
        if (drafts.isNotEmpty()) {
            refreshDraftMetas(drafts, preset)
        }
    }

    private fun refreshDraftMetas(
        drafts: List<AttachedMediaDraft>,
        preset: ImageQualityPreset
    ) {
        metaCalculationJob?.cancel()
        if (drafts.isEmpty()) {
            _uiState.update { it.copy(draftMetas = emptyMap(), isEstimatingSizes = false) }
            return
        }
        metaCalculationJob = viewModelScope.launch {
            _uiState.update { it.copy(isEstimatingSizes = true) }
            val metas = MediaAttachmentHelper.computeDraftMetas(drafts, preset)
            _uiState.update { current ->
                if (current.imageQualityPreset == preset && current.attachedDrafts.map { it.id } == drafts.map { it.id }) {
                    current.copy(draftMetas = metas, isEstimatingSizes = false)
                } else {
                    current.copy(isEstimatingSizes = false)
                }
            }
        }
    }

    fun setBlurDefault(enabled: Boolean) {
        _uiState.update { it.copy(blurDefault = enabled) }
    }

    fun setExpireHours(hours: Int) {
        _uiState.update { it.copy(expireHours = hours) }
    }

    fun clearCreateForm() {
        metaCalculationJob?.cancel()
        _uiState.update {
            it.copy(
                messageInput = "",
                passwordInput = "",
                attachedDrafts = emptyList(),
                draftMetas = emptyMap(),
                isEstimatingSizes = false,
                isProcessingPhotos = false,
                photoAttachError = null,
                showCreateEmptyError = false,
                isGeneratingDrop = false,
                relayUploadError = null,
                generatedFragmentBody = null,
                generatedLink = null,
                generatedHasPassword = false,
                generatedMediaCount = 0,
                generatedGdropBytes = null,
                perDropShareMessage = "",
                perDropSavedAsDefault = false
            )
        }
    }

    fun generateShareLink() {
        val current = _uiState.value
        if (current.isGeneratingDrop || current.isProcessingPhotos) return

        val trimmedMessage = current.messageInput.trim()
        if (trimmedMessage.isEmpty() && current.attachedDrafts.isEmpty()) {
            _uiState.update { it.copy(showCreateEmptyError = true) }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showCreateEmptyError = false,
                    isGeneratingDrop = true,
                    relayUploadError = null
                )
            }

            try {
                val mediaItems = if (current.attachedDrafts.isNotEmpty()) {
                    MediaAttachmentHelper.encodeDraftsToMediaItems(
                        drafts = current.attachedDrafts,
                        preset = current.imageQualityPreset
                    )
                } else {
                    emptyList()
                }

                val bundle = VaultNoteBundle(
                    version = 2,
                    text = trimmedMessage,
                    createdAt = System.currentTimeMillis(),
                    expireHours = current.expireHours,
                    blurDefault = current.blurDefault,
                    media = mediaItems
                )

                // Self-contained .gdrop envelope (password or direct-open mode)
                val gdropBytes = withContext(Dispatchers.IO) {
                    SecretNoteCodec.encryptV2Bundle(bundle, password = current.passwordInput, fragmentKey = null)
                }

                if (mediaItems.isEmpty()) {
                    // Text-only v2 inline URL fragment (#v2=...)
                    val fragBody = "v2=${SecretNoteCodec.base64UrlEncode(gdropBytes)}"
                    val link = SecretNoteCodec.buildV2ShareLink(current.activeBaseUrl, fragBody)
                    val prefilledCaption = LinkSettings.formatShareMessage(
                        template = current.settings.shareMessageTemplate,
                        link = link
                    )
                    _uiState.update {
                        it.copy(
                            isGeneratingDrop = false,
                            generatedFragmentBody = fragBody,
                            generatedLink = link,
                            generatedHasPassword = current.passwordInput.isNotEmpty(),
                            generatedMediaCount = 0,
                            generatedGdropBytes = gdropBytes,
                            perDropShareMessage = prefilledCaption,
                            perDropSavedAsDefault = false
                        )
                    }
                } else {
                    // With attached photos -> encrypt and upload ONLY opaque AES-256-GCM ciphertext
                    val fragmentKey = if (current.passwordInput.isEmpty()) {
                        SecretNoteCodec.generateRandomKeyToken()
                    } else {
                        null
                    }
                    val relayEnvelope = withContext(Dispatchers.IO) {
                        SecretNoteCodec.encryptV2Bundle(
                            bundle = bundle,
                            password = current.passwordInput,
                            fragmentKey = fragmentKey
                        )
                    }

                    val uploadResult = EncryptedRelayClient.uploadEncryptedBlob(relayEnvelope)
                    uploadResult.fold(
                        onSuccess = { uploaded ->
                            val fragBody = EncryptedRelayClient.buildRelayFragment(uploaded, fragmentKey)
                            val link = SecretNoteCodec.buildV2ShareLink(current.activeBaseUrl, fragBody)
                            val prefilledCaption = LinkSettings.formatShareMessage(
                                template = current.settings.shareMessageTemplate,
                                link = link
                            )
                            _uiState.update {
                                it.copy(
                                    isGeneratingDrop = false,
                                    relayUploadError = null,
                                    generatedFragmentBody = fragBody,
                                    generatedLink = link,
                                    generatedHasPassword = current.passwordInput.isNotEmpty(),
                                    generatedMediaCount = mediaItems.size,
                                    generatedGdropBytes = gdropBytes,
                                    perDropShareMessage = prefilledCaption,
                                    perDropSavedAsDefault = false
                                )
                            }
                        },
                        onFailure = { err ->
                            // Preserve the encrypted .gdrop bytes so offline .gdrop sharing still works immediately
                            _uiState.update {
                                it.copy(
                                    isGeneratingDrop = false,
                                    relayUploadError = err.message
                                        ?: "Upload failed. Use 'Share as Offline .gdrop File Instead'.",
                                    generatedGdropBytes = gdropBytes,
                                    generatedMediaCount = mediaItems.size,
                                    generatedHasPassword = current.passwordInput.isNotEmpty()
                                )
                            }
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGeneratingDrop = false,
                        relayUploadError = e.message ?: "Encryption failed."
                    )
                }
            }
        }
    }

    fun exportAndShareGdropFile(
        useOriginalUncompressed: Boolean = false,
        onIntentReady: (Intent) -> Unit,
        onError: (String) -> Unit
    ) {
        val current = _uiState.value
        val existingBytes = current.generatedGdropBytes
        if (!useOriginalUncompressed && existingBytes != null) {
            viewModelScope.launch {
                MediaAttachmentHelper.createGdropShareIntent(getApplication(), existingBytes).fold(
                    onSuccess = onIntentReady,
                    onFailure = { onError(it.message ?: "Failed to prepare .gdrop file") }
                )
            }
            return
        }

        val trimmedMessage = current.messageInput.trim()
        if (trimmedMessage.isEmpty() && current.attachedDrafts.isEmpty()) {
            _uiState.update { it.copy(showCreateEmptyError = true) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingDrop = true, showCreateEmptyError = false) }
            try {
                val mediaItems = when {
                    current.attachedDrafts.isEmpty() -> emptyList()
                    useOriginalUncompressed -> MediaAttachmentHelper.encodeDraftsOriginalToMediaItems(
                        context = getApplication(),
                        drafts = current.attachedDrafts
                    )
                    else -> MediaAttachmentHelper.encodeDraftsToMediaItems(
                        drafts = current.attachedDrafts,
                        preset = current.imageQualityPreset
                    )
                }
                val bundle = VaultNoteBundle(
                    version = 2,
                    text = trimmedMessage,
                    createdAt = System.currentTimeMillis(),
                    expireHours = current.expireHours,
                    blurDefault = current.blurDefault,
                    media = mediaItems
                )
                val gdropBytes = withContext(Dispatchers.IO) {
                    SecretNoteCodec.encryptV2Bundle(bundle, password = current.passwordInput, fragmentKey = null)
                }
                _uiState.update {
                    it.copy(
                        isGeneratingDrop = false,
                        generatedGdropBytes = gdropBytes,
                        generatedMediaCount = mediaItems.size,
                        generatedHasPassword = current.passwordInput.isNotEmpty()
                    )
                }
                MediaAttachmentHelper.createGdropShareIntent(getApplication(), gdropBytes).fold(
                    onSuccess = onIntentReady,
                    onFailure = { onError(it.message ?: "Failed to share .gdrop file") }
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(isGeneratingDrop = false) }
                onError(e.message ?: "Encryption failed")
            }
        }
    }

    fun previewGeneratedLink() {
        val current = _uiState.value
        val link = current.generatedLink
        if (!link.isNullOrBlank()) {
            decodeAndOpen(link, switchToOpenTab = true)
            return
        }
        val gdropBytes = current.generatedGdropBytes ?: return
        openV2EnvelopeBytes(
            envelopeBytes = gdropBytes,
            fragmentKey = null,
            displayInput = "GhostDrop_Preview.gdrop",
            switchToOpenTab = true
        )
    }

    // --- Open / Decode Tab Actions ---

    fun updateLinkInput(value: String) {
        _uiState.update {
            it.copy(
                linkInput = value,
                openState = if (it.openState is OpenMessageState.InvalidLink || it.openState is OpenMessageState.Expired) {
                    OpenMessageState.Idle
                } else {
                    it.openState
                }
            )
        }
    }

    fun decodeCurrentInput() {
        decodeAndOpen(_uiState.value.linkInput, switchToOpenTab = false)
    }

    fun handleIncomingSharedOrDeepLink(rawContent: String) {
        if (rawContent.isBlank()) return
        decodeAndOpen(rawContent, switchToOpenTab = true)
    }

    fun handleIncomingGdropUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTab = SecretNoteTab.OPEN,
                    showLabsScreen = false,
                    linkInput = uri.lastPathSegment ?: "Drop.gdrop",
                    openState = OpenMessageState.LoadingRelay
                )
            }
            val rawBytes = MediaAttachmentHelper.readBytesFromUri(getApplication(), uri)
            if (rawBytes == null) {
                _uiState.update { it.copy(openState = OpenMessageState.InvalidLink) }
                return@launch
            }
            val envelopeBytes = EncryptedRelayClient.unwrapEnvelopeBytes(rawBytes)
            if (!SecretNoteCodec.isV2BinaryEnvelope(envelopeBytes)) {
                _uiState.update { it.copy(openState = OpenMessageState.InvalidLink) }
                return@launch
            }
            openV2EnvelopeBytes(
                envelopeBytes = envelopeBytes,
                fragmentKey = null,
                displayInput = uri.lastPathSegment ?: "Drop.gdrop",
                switchToOpenTab = true
            )
        }
    }

    private fun decodeAndOpen(rawInput: String, switchToOpenTab: Boolean) {
        when (val parsed = SecretNoteCodec.inspectInput(rawInput)) {
            is ParsedVaultInput.Invalid -> {
                _uiState.update {
                    it.copy(
                        activeTab = if (switchToOpenTab) SecretNoteTab.OPEN else it.activeTab,
                        showLabsScreen = false,
                        linkInput = rawInput,
                        openState = OpenMessageState.InvalidLink
                    )
                }
            }

            is ParsedVaultInput.V1 -> {
                val nextOpenState = if (parsed.payload.isPasswordProtected) {
                    OpenMessageState.Locked(v1Payload = parsed.payload)
                } else {
                    OpenMessageState.Unlocked(
                        message = parsed.payload.message,
                        wasPasswordProtected = false,
                        blurDefault = false,
                        isRevealed = true
                    )
                }
                _uiState.update {
                    it.copy(
                        activeTab = if (switchToOpenTab) SecretNoteTab.OPEN else it.activeTab,
                        showLabsScreen = false,
                        linkInput = rawInput,
                        openState = nextOpenState
                    )
                }
            }

            is ParsedVaultInput.V2Inline -> {
                openV2EnvelopeBytes(
                    envelopeBytes = parsed.envelopeBytes,
                    fragmentKey = null,
                    displayInput = rawInput,
                    switchToOpenTab = switchToOpenTab
                )
            }

            is ParsedVaultInput.RelayBlob -> {
                viewModelScope.launch {
                    _uiState.update {
                        it.copy(
                            activeTab = if (switchToOpenTab) SecretNoteTab.OPEN else it.activeTab,
                            showLabsScreen = false,
                            linkInput = rawInput,
                            openState = OpenMessageState.LoadingRelay
                        )
                    }
                    val blobResult = EncryptedRelayClient.downloadEncryptedBlob(parsed.info)
                    blobResult.fold(
                        onSuccess = { envelopeBytes ->
                            if (!SecretNoteCodec.isV2BinaryEnvelope(envelopeBytes)) {
                                _uiState.update { it.copy(openState = OpenMessageState.InvalidLink) }
                            } else {
                                openV2EnvelopeBytes(
                                    envelopeBytes = envelopeBytes,
                                    fragmentKey = parsed.info.fragmentKey,
                                    displayInput = rawInput,
                                    switchToOpenTab = switchToOpenTab
                                )
                            }
                        },
                        onFailure = {
                            _uiState.update { it.copy(openState = OpenMessageState.InvalidLink) }
                        }
                    )
                }
            }
        }
    }

    private fun openV2EnvelopeBytes(
        envelopeBytes: ByteArray,
        fragmentKey: String?,
        displayInput: String,
        switchToOpenTab: Boolean
    ) {
        if (SecretNoteCodec.requiresPasswordPrompt(envelopeBytes)) {
            _uiState.update {
                it.copy(
                    activeTab = if (switchToOpenTab) SecretNoteTab.OPEN else it.activeTab,
                    showLabsScreen = false,
                    linkInput = displayInput,
                    openState = OpenMessageState.Locked(
                        v2EnvelopeBytes = envelopeBytes,
                        fragmentKey = fragmentKey
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTab = if (switchToOpenTab) SecretNoteTab.OPEN else it.activeTab,
                    showLabsScreen = false,
                    linkInput = displayInput,
                    openState = OpenMessageState.LoadingRelay
                )
            }
            val result = withContext(Dispatchers.IO) {
                SecretNoteCodec.decryptV2Envelope(envelopeBytes, passwordOrKey = fragmentKey)
            }
            applyV2DecryptResult(result, envelopeBytes, fragmentKey)
        }
    }

    fun updateUnlockPassword(value: String) {
        _uiState.update { current ->
            val locked = current.openState as? OpenMessageState.Locked ?: return@update current
            current.copy(
                openState = locked.copy(
                    passwordInput = value,
                    showWrongPasswordError = false
                )
            )
        }
    }

    fun attemptUnlock() {
        val current = _uiState.value
        val locked = current.openState as? OpenMessageState.Locked ?: return

        locked.v1Payload?.let { v1 ->
            when (val result = SecretNoteCodec.unlock(v1, locked.passwordInput)) {
                is UnlockResult.Unlocked -> {
                    _uiState.update {
                        it.copy(
                            openState = OpenMessageState.Unlocked(
                                message = result.plaintext,
                                wasPasswordProtected = true,
                                blurDefault = false,
                                isRevealed = true
                            )
                        )
                    }
                }
                is UnlockResult.WrongPassword -> {
                    _uiState.update {
                        it.copy(openState = locked.copy(showWrongPasswordError = true))
                    }
                }
            }
            return
        }

        val v2Bytes = locked.v2EnvelopeBytes ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                SecretNoteCodec.decryptV2Envelope(v2Bytes, passwordOrKey = locked.passwordInput)
            }
            applyV2DecryptResult(result, v2Bytes, locked.fragmentKey)
        }
    }

    private suspend fun applyV2DecryptResult(
        result: DecryptV2Result,
        envelopeBytes: ByteArray,
        fragmentKey: String?
    ) {
        when (result) {
            is DecryptV2Result.PasswordRequired -> {
                _uiState.update {
                    it.copy(
                        openState = OpenMessageState.Locked(
                            v2EnvelopeBytes = envelopeBytes,
                            fragmentKey = fragmentKey
                        )
                    )
                }
            }
            is DecryptV2Result.WrongPassword -> {
                _uiState.update { current ->
                    val locked = current.openState as? OpenMessageState.Locked
                    current.copy(
                        openState = locked?.copy(showWrongPasswordError = true)
                            ?: OpenMessageState.Locked(
                                v2EnvelopeBytes = envelopeBytes,
                                fragmentKey = fragmentKey,
                                showWrongPasswordError = true
                            )
                    )
                }
            }
            is DecryptV2Result.Expired -> {
                _uiState.update { it.copy(openState = OpenMessageState.Expired) }
            }
            is DecryptV2Result.InvalidFormat -> {
                _uiState.update { it.copy(openState = OpenMessageState.InvalidLink) }
            }
            is DecryptV2Result.Success -> {
                val decodedMedia = MediaAttachmentHelper.decodeMediaItemsInMemory(result.bundle.media)
                _uiState.update {
                    it.copy(
                        openState = OpenMessageState.Unlocked(
                            message = result.bundle.text,
                            wasPasswordProtected = result.wasPasswordProtected,
                            mediaItems = decodedMedia,
                            createdAtMs = result.bundle.createdAt,
                            expireHours = result.bundle.expireHours,
                            blurDefault = result.bundle.blurDefault,
                            isRevealed = !result.bundle.blurDefault
                        )
                    )
                }
            }
        }
    }

    fun toggleMediaReveal() {
        _uiState.update { current ->
            val unlocked = current.openState as? OpenMessageState.Unlocked ?: return@update current
            current.copy(openState = unlocked.copy(isRevealed = !unlocked.isRevealed))
        }
    }

    fun resetOpenView() {
        _uiState.update {
            it.copy(
                linkInput = "",
                openState = OpenMessageState.Idle
            )
        }
    }

    fun writeNewMessageFromReader() {
        metaCalculationJob?.cancel()
        _uiState.update {
            it.copy(
                activeTab = SecretNoteTab.CREATE,
                messageInput = "",
                passwordInput = "",
                attachedDrafts = emptyList(),
                draftMetas = emptyMap(),
                isEstimatingSizes = false,
                isProcessingPhotos = false,
                photoAttachError = null,
                showCreateEmptyError = false,
                isGeneratingDrop = false,
                relayUploadError = null,
                generatedFragmentBody = null,
                generatedLink = null,
                generatedHasPassword = false,
                generatedMediaCount = 0,
                generatedGdropBytes = null,
                perDropShareMessage = "",
                perDropSavedAsDefault = false,
                linkInput = "",
                openState = OpenMessageState.Idle
            )
        }
    }

    // --- Customizable Share Message Template Actions ---

    fun updateDraftShareTemplate(value: String) {
        _uiState.update {
            it.copy(
                draftShareTemplate = value,
                shareTemplateSavedBanner = false
            )
        }
    }

    fun selectShareTemplatePreset(template: String) {
        _uiState.update {
            it.copy(
                draftShareTemplate = template,
                shareTemplateSavedBanner = false
            )
        }
    }

    fun resetDraftShareTemplate() {
        _uiState.update {
            it.copy(
                draftShareTemplate = LinkSettings.DEFAULT_SHARE_MESSAGE_TEMPLATE,
                shareTemplateSavedBanner = false
            )
        }
    }

    fun saveShareMessageTemplate() {
        val template = _uiState.value.draftShareTemplate
            .trim()
            .ifEmpty { LinkSettings.DEFAULT_SHARE_MESSAGE_TEMPLATE }
        viewModelScope.launch {
            repository.setShareMessageTemplate(template)
            _uiState.update {
                it.copy(
                    draftShareTemplate = template,
                    shareTemplateSavedBanner = true
                )
            }
        }
    }

    fun updatePerDropShareMessage(value: String) {
        _uiState.update {
            it.copy(
                perDropShareMessage = value,
                perDropSavedAsDefault = false
            )
        }
    }

    fun savePerDropCaptionAsDefault() {
        val current = _uiState.value
        val link = current.generatedLink.orEmpty()
        val extracted = LinkSettings.extractTemplateFromMessage(
            editedMessage = current.perDropShareMessage,
            link = link
        )
        viewModelScope.launch {
            repository.setShareMessageTemplate(extracted)
            _uiState.update {
                it.copy(
                    draftShareTemplate = extracted,
                    perDropSavedAsDefault = true
                )
            }
        }
    }

    // --- Link Hub / Settings Actions ---

    fun updateDraftMode(mode: ShareLinkMode) {
        _uiState.update { it.copy(draftMode = mode, settingsSavedBanner = false) }
    }

    fun updateDraftGithubUser(value: String) {
        _uiState.update { it.copy(draftGithubUser = value, settingsSavedBanner = false) }
    }

    fun updateDraftGithubRepo(value: String) {
        _uiState.update { it.copy(draftGithubRepo = value, settingsSavedBanner = false) }
    }

    fun updateDraftAppLinkUrl(value: String) {
        _uiState.update { it.copy(draftAppLinkUrl = value, settingsSavedBanner = false) }
    }

    fun updateDraftCustomUrl(value: String) {
        // Default Link is permanently locked to DEFAULT_WEB_BASE_URL
    }

    fun saveLinkSettings() {
        val current = _uiState.value
        viewModelScope.launch {
            repository.saveLinkConfig(
                mode = current.draftMode,
                appLinkUrl = current.draftAppLinkUrl,
                githubUsername = current.draftGithubUser,
                githubRepo = current.draftGithubRepo
            )
            _uiState.update { it.copy(settingsSavedBanner = true) }
        }
    }

    companion object {
        private const val UPDATE_RESUME_COOLDOWN_MS = 30L * 60L * 1000L
    }
}
