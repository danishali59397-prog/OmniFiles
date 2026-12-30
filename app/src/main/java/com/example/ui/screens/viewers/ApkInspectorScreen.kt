package com.example.ui.screens.viewers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ApkMetadata
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun ApkInspectorScreen(
    filePath: String,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var metadata by remember { mutableStateOf<ApkMetadata?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var installStatus by remember { mutableStateOf("") }
    var extractObb by remember { mutableStateOf(true) }
    var isInstalling by remember { mutableStateOf(false) }

    LaunchedEffect(filePath) {
        vm.apkManager.inspectApkOrBundle(filePath)
            .onSuccess { metadata = it }
            .onFailure { errorMsg = it.message ?: "Failed to inspect APK" }
    }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text("Package Inspector", style = MaterialTheme.typography.titleLarge)
        }

        when {
            errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(errorMsg!!, color = CoralRed)
            }
            metadata == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = EmeraldMint)
            }
            else -> {
                val meta = metadata!!
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(OledSurfaceContainer)
                                .border(1.dp, EmeraldMint.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CatApk.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Android, contentDescription = null, tint = CatApk, modifier = Modifier.size(34.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(meta.appName, style = MaterialTheme.typography.titleLarge)
                                Text(meta.packageName, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "v${meta.versionName} (${meta.versionCode}) · ${FormatUtils.formatSize(meta.fileSize)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldMint
                                )
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(OledSurfaceContainer)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Technical Details", style = MaterialTheme.typography.titleMedium)
                            DetailLine("Format", if (meta.isSplitBundle) "Split Bundle (${meta.bundleEntries.size} APKs)" else "Standard APK")
                            DetailLine("Min SDK", if (meta.minSdk > 0) "API ${meta.minSdk}" else "—")
                            DetailLine("Target SDK", if (meta.targetSdk > 0) "API ${meta.targetSdk}" else "—")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = CobaltBlue, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("SHA-256 Certificate Fingerprint", style = MaterialTheme.typography.labelLarge, color = CobaltBlue)
                            }
                            Text(meta.sha256CertFingerprint, fontFamily = JetBrainsMonoFont, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                    }

                    if (meta.obbEntries.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(OledSurfaceContainer)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Extract ${meta.obbEntries.size} bundled OBB file(s)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                Switch(checked = extractObb, onCheckedChange = { extractObb = it })
                            }
                        }
                    }

                    if (meta.permissions.isNotEmpty()) {
                        item { Text("Requested Permissions (${meta.permissions.size})", style = MaterialTheme.typography.titleMedium) }
                        items(meta.permissions) { perm ->
                            Text(
                                perm.substringAfterLast('.'),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(OledSurfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().background(OledSurface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (installStatus.isNotEmpty()) {
                        Text(installStatus, style = MaterialTheme.typography.labelMedium, color = EmeraldMint)
                    }
                    Button(
                        onClick = {
                            if (!vm.apkManager.canInstallPackages()) {
                                vm.apkManager.openInstallPermissionSettings()
                                vm.toast("Allow installing unknown apps, then tap Install again")
                                return@Button
                            }
                            isInstalling = true
                            scope.launch {
                                vm.apkManager.installPackageOrBundle(filePath, extractObb) { status ->
                                    installStatus = status
                                }.onFailure { err ->
                                    installStatus = err.message ?: "Install error"
                                }
                                isInstalling = false
                            }
                        },
                        enabled = !isInstalling,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Icon(Icons.Rounded.InstallMobile, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isInstalling) "Installing…" else "Install Package", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium)
    }
}
