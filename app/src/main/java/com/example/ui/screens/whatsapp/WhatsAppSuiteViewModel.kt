package com.example.ui.screens.whatsapp

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.OmniPrefs
import com.example.data.whatsapp.BackedUpMediaItem
import com.example.data.whatsapp.WaMediaType
import com.example.data.whatsapp.WhatsAppIntentHelper
import com.example.data.whatsapp.WhatsAppMediaBackupManager
import com.example.data.whatsapp.WhatsAppMessageRecord
import com.example.data.whatsapp.WhatsAppMessageStore
import com.example.data.whatsapp.WhatsAppNotificationService
import com.example.data.whatsapp.WhatsAppStatusItem
import com.example.data.whatsapp.WhatsAppStatusRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WhatsAppSuiteUiState(
    val hasStatusAccess: Boolean = false,
    val hasNotificationAccess: Boolean = false,
    val hasWhatsApp: Boolean = false,
    val hasWhatsAppBusiness: Boolean = false,
    // Statuses
    val statuses: List<WhatsAppStatusItem> = emptyList(),
    val isLoadingStatuses: Boolean = false,
    // Messages
    val messages: List<WhatsAppMessageRecord> = emptyList(),
    val messageQuery: String = "",
    // Backup
    val autoBackupEnabled: Boolean = false,
    val backupCapMb: Int = 50,
    val backupIncludeSent: Boolean = false,
    val backupPhotosEnabled: Boolean = true,
    val backupVoiceEnabled: Boolean = true,
    val backupVideosEnabled: Boolean = false,
    val backedUpItems: List<BackedUpMediaItem> = emptyList(),
    val backupUsedBytes: Long = 0L,
    val isScanningBackup: Boolean = false,
    // Feedback
    val bannerMessage: String? = null
)

class WhatsAppSuiteViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = OmniPrefs(app)
    val statusRepo = WhatsAppStatusRepository(app, prefs)
    val messageStore = WhatsAppMessageStore(app)
    val backupManager: WhatsAppMediaBackupManager =
        (app as? com.example.OmniFilesApp)?.waBackupManager ?: WhatsAppMediaBackupManager(app, prefs)

    private val _ui = MutableStateFlow(WhatsAppSuiteUiState())
    val ui: StateFlow<WhatsAppSuiteUiState> = _ui.asStateFlow()

    init {
        refreshPermissionsAndStatus()
        loadMessages()
        loadBackups()
        viewModelScope.launch {
            WhatsAppMessageStore.revision.collect {
                loadMessages()
            }
        }
        viewModelScope.launch {
            backupManager.changes.collect {
                loadBackups()
            }
        }
        if (prefs.waAutoBackupEnabled) {
            backupManager.startWatching()
            scanMediaBackupNow(silent = true)
        }
    }

    fun refreshPermissionsAndStatus() {
        val ctx = getApplication<Application>()
        val hasStatus = statusRepo.hasStatusAccess()
        val hasNotif = WhatsAppNotificationService.isNotificationAccessEnabled(ctx)
        val hasWa = WhatsAppIntentHelper.hasWhatsApp(ctx)
        val hasW4b = WhatsAppIntentHelper.hasWhatsAppBusiness(ctx)
        _ui.update {
            it.copy(
                hasStatusAccess = hasStatus,
                hasNotificationAccess = hasNotif,
                hasWhatsApp = hasWa,
                hasWhatsAppBusiness = hasW4b,
                autoBackupEnabled = prefs.waAutoBackupEnabled,
                backupCapMb = prefs.waBackupCapMb,
                backupIncludeSent = prefs.waBackupIncludeSent,
                backupPhotosEnabled = prefs.waBackupPhotosEnabled,
                backupVoiceEnabled = prefs.waBackupVoiceEnabled,
                backupVideosEnabled = prefs.waBackupVideosEnabled
            )
        }
        refreshStatuses()
    }

    fun onStatusTreePicked(uri: Uri?) {
        if (uri == null) return
        val ctx = getApplication<Application>()
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            ctx.contentResolver.takePersistableUriPermission(uri, flags)
            prefs.addWaStatusTreeUri(uri.toString())
            _ui.update { it.copy(hasStatusAccess = true, bannerMessage = "Status folder connected") }
            refreshStatuses()
        }.onFailure {
            _ui.update { it.copy(bannerMessage = "Could not persist folder permission") }
        }
    }

    fun refreshStatuses() {
        if (_ui.value.isLoadingStatuses) return
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingStatuses = true) }
            val items = statusRepo.loadStatuses()
            _ui.update {
                it.copy(
                    statuses = items,
                    isLoadingStatuses = false,
                    hasStatusAccess = statusRepo.hasStatusAccess()
                )
            }
        }
    }

    fun saveStatus(item: WhatsAppStatusItem) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = WhatsAppIntentHelper.saveMediaToGallery(
                context = ctx,
                sourceFile = item.file,
                sourceUri = item.contentUri,
                displayName = item.name,
                mediaType = item.mediaType,
                subFolderName = "OmniFiles Status"
            )
            _ui.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { folder -> "Saved to $folder" },
                        onFailure = { err -> err.message ?: "Save failed" }
                    )
                )
            }
        }
    }

    fun setMessageQuery(query: String) {
        _ui.update { it.copy(messageQuery = query) }
        loadMessages(query)
    }

    fun loadMessages(query: String = _ui.value.messageQuery) {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) { messageStore.queryMessages(search = query) }
            _ui.update { it.copy(messages = rows) }
        }
    }

    fun deleteMessageGroup(groupKey: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { messageStore.deleteGroup(groupKey) }
            loadMessages()
        }
    }

    fun clearAllMessages() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { messageStore.clearAll() }
            _ui.update { it.copy(messages = emptyList(), bannerMessage = "Message history cleared") }
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        prefs.waAutoBackupEnabled = enabled
        _ui.update { it.copy(autoBackupEnabled = enabled) }
        backupManager.syncWatcherState()
        if (enabled) {
            scanMediaBackupNow(silent = false)
        }
    }

    fun setBackupCapMb(capMb: Int) {
        prefs.waBackupCapMb = capMb
        _ui.update { it.copy(backupCapMb = capMb) }
        viewModelScope.launch {
            val pruned = backupManager.enforceCapNow()
            loadBackups()
            if (pruned > 0) {
                _ui.update { it.copy(bannerMessage = "Freed space by removing $pruned oldest file(s)") }
            }
        }
    }

    fun setIncludeSent(include: Boolean) {
        prefs.waBackupIncludeSent = include
        _ui.update { it.copy(backupIncludeSent = include) }
        if (prefs.waAutoBackupEnabled) {
            backupManager.startWatching()
            scanMediaBackupNow(silent = true)
        } else {
            loadBackups()
        }
    }

    fun setBackupTypeEnabled(type: WaMediaType, enabled: Boolean) {
        when (type) {
            WaMediaType.PHOTO -> {
                prefs.waBackupPhotosEnabled = enabled
                _ui.update { it.copy(backupPhotosEnabled = enabled) }
            }
            WaMediaType.VOICE -> {
                prefs.waBackupVoiceEnabled = enabled
                _ui.update { it.copy(backupVoiceEnabled = enabled) }
            }
            WaMediaType.VIDEO -> {
                prefs.waBackupVideosEnabled = enabled
                _ui.update { it.copy(backupVideosEnabled = enabled) }
            }
        }
        if (prefs.waAutoBackupEnabled) {
            backupManager.startWatching()
            if (enabled) scanMediaBackupNow(silent = true) else loadBackups()
        } else {
            loadBackups()
        }
    }

    fun scanMediaBackupNow(silent: Boolean = false) {
        if (_ui.value.isScanningBackup) return
        viewModelScope.launch {
            _ui.update { it.copy(isScanningBackup = true) }
            val copied = backupManager.scanAndBackupNewFiles()
            loadBackups()
            _ui.update {
                it.copy(
                    isScanningBackup = false,
                    bannerMessage = when {
                        silent -> it.bannerMessage
                        copied > 0 -> "Backed up $copied new media file(s)"
                        else -> "Backup is up to date"
                    }
                )
            }
        }
    }

    fun loadBackups() {
        viewModelScope.launch {
            val list = backupManager.listBackedUpMedia()
            val used = backupManager.getUsedBytes()
            _ui.update { it.copy(backedUpItems = list, backupUsedBytes = used) }
        }
    }

    fun restoreBackup(item: BackedUpMediaItem) {
        viewModelScope.launch {
            val res = backupManager.restoreToGallery(item)
            _ui.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { folder -> "Restored to $folder" },
                        onFailure = { err -> err.message ?: "Restore failed" }
                    )
                )
            }
        }
    }

    fun deleteBackup(item: BackedUpMediaItem) {
        viewModelScope.launch {
            backupManager.deleteBackupItem(item)
            loadBackups()
            _ui.update { it.copy(bannerMessage = "Removed from backup") }
        }
    }

    fun clearAllBackups() {
        viewModelScope.launch {
            val count = backupManager.clearAllBackups()
            loadBackups()
            _ui.update { it.copy(bannerMessage = "Cleared $count backed-up file(s)") }
        }
    }

    fun clearBanner() {
        _ui.update { it.copy(bannerMessage = null) }
    }

    fun showToast(msg: String) {
        _ui.update { it.copy(bannerMessage = msg) }
    }

    fun countBackups(type: WaMediaType): Int = _ui.value.backedUpItems.count { it.mediaType == type }

    override fun onCleared() {
        if (!prefs.waAutoBackupEnabled) {
            backupManager.stopWatching()
        }
        super.onCleared()
    }
}
