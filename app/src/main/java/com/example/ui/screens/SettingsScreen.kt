package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.ListDensity
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*

@Composable
fun SettingsScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    modifier: Modifier = Modifier
) {
    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.addSafGrant(uri)
    }
    var repoInput by remember(state.githubRepoOverride) {
        mutableStateOf(state.githubRepoOverride.ifBlank { BuildConfig.GITHUB_REPO })
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.popBack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
            }
        }

        item {
            SettingsCard("Appearance & Eye Comfort") {
                Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !state.useLightMode,
                        onClick = { vm.setUseLightMode(false) },
                        leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Slate & Sage Dark") },
                        modifier = Modifier.testTag("theme_dark_chip")
                    )
                    FilterChip(
                        selected = state.useLightMode,
                        onClick = { vm.setUseLightMode(true) },
                        leadingIcon = { Icon(Icons.Rounded.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Warm Light") },
                        modifier = Modifier.testTag("theme_light_chip")
                    )
                }
                SettingSwitch("Dynamic Wallpaper Colors (Android 12+)", state.useDynamicColor) { vm.setDynamicColor(it) }
                if (!state.useLightMode) {
                    Text("Accent Color", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OmniAccent.entries.forEach { preset ->
                            val selected = state.accent == preset && !state.useDynamicColor
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) preset.container else MaterialTheme.colorScheme.surfaceVariant)
                                    .border(
                                        1.dp,
                                        if (selected) preset.primary else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { vm.setDynamicColor(false); vm.setAccent(preset) }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(14.dp).clip(CircleShape).background(preset.primary))
                                Spacer(Modifier.width(6.dp))
                                Text(preset.label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Text("List Density", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListDensity.entries.forEach { density ->
                        FilterChip(
                            selected = state.listDensity == density,
                            onClick = { vm.setListDensity(density) },
                            label = { Text(density.label) }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard("Explorer & Safety") {
                SettingSwitch("Swipe rows to delete", state.swipeActionsEnabled) { vm.setSwipeActionsEnabled(it) }
                SettingSwitch("Show hidden files (dotfiles)", state.showHiddenFiles) { vm.setShowHidden(it) }
                SettingSwitch("Move deletions to Recycle Bin (.OmniTrash)", state.useTrashOnDelete) { vm.setUseTrash(it) }
                OutlinedButton(
                    onClick = { safLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.FolderSpecial, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Grant Folder Access (Android/data, SD)")
                }
                if (state.safGrants.isNotEmpty()) {
                    Text(
                        "${state.safGrants.size} folder grant(s) active",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            SettingsCard("GitHub Releases Auto-Updater") {
                Text(
                    "Installed: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("GitHub repo (owner/repo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.setGithubRepoOverride(repoInput); vm.toast("Saved repo") }) {
                        Text("Save")
                    }
                    Button(
                        onClick = { vm.setGithubRepoOverride(repoInput); vm.checkForUpdates(true) },
                        enabled = !state.isCheckingUpdate,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (state.isCheckingUpdate) "Checking…" else "Check for Updates")
                    }
                }
                if (state.updateStatusMessage.isNotEmpty()) {
                    Text(state.updateStatusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.isDownloadingUpdate) {
                    LinearProgressIndicator(progress = { state.updateDownloadProgress }, modifier = Modifier.fillMaxWidth())
                }
                if (state.updateInfo?.isNewer == true && !state.isDownloadingUpdate) {
                    Button(
                        onClick = { vm.downloadAndInstallUpdate() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Download & Install v${state.updateInfo.versionName}")
                    }
                }
            }
        }

        item {
            SettingsCard("Performance & Cache") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Thumbnail Cache (max 16 MB RGB_565)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        vm.thumbnailLoader.clearCache()
                        vm.toast("Thumbnail cache cleared")
                    }) { Text("Clear") }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        content()
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
