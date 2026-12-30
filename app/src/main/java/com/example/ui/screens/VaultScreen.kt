package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.model.AppDestination
import com.example.data.model.FileCategory
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils

@Composable
fun VaultScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Enforce FLAG_SECURE strictly inside the Private Vault
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.EnhancedEncryption, contentDescription = null, tint = EmeraldMint)
            Spacer(Modifier.width(10.dp))
            Text("Private Vault", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (state.isVaultUnlocked) {
                TextButton(onClick = { vm.lockVault() }) { Text("Lock") }
            }
        }
        Text(
            "AES-256-GCM hardware-encrypted storage · Screenshots blocked inside Vault",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(Modifier.height(20.dp))

        if (!state.isVaultUnlocked) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(OledSurfaceContainer)
                    .border(1.dp, OledOutlineVariant, RoundedCornerShape(20.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = EmeraldMint)
                Text(
                    if (state.hasVaultPin) "Unlock your Vault" else "Create a Vault PIN",
                    style = MaterialTheme.typography.titleLarge
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8) { pin = it.filter(Char::isDigit); errorMsg = "" } },
                    label = { Text(if (state.hasVaultPin) "Enter PIN" else "Choose 4–8 digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg.isNotEmpty()) {
                    Text(errorMsg, color = CoralRed, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = {
                        if (pin.length < 4) {
                            errorMsg = "PIN must be at least 4 digits"
                        } else if (!state.hasVaultPin) {
                            vm.setVaultPin(pin)
                            pin = ""
                        } else if (vm.unlockVaultWithPin(pin)) {
                            pin = ""
                        } else {
                            errorMsg = "Incorrect PIN"
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(if (state.hasVaultPin) "Unlock" else "Set PIN & Enter")
                }

                if (state.hasVaultPin && context is FragmentActivity) {
                    val canBio = BiometricManager.from(context)
                        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                        BiometricManager.BIOMETRIC_SUCCESS
                    if (canBio) {
                        OutlinedButton(onClick = {
                            val prompt = BiometricPrompt(
                                context,
                                ContextCompat.getMainExecutor(context),
                                object : BiometricPrompt.AuthenticationCallback() {
                                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                        vm.unlockVaultBiometric()
                                    }
                                }
                            )
                            val info = BiometricPrompt.PromptInfo.Builder()
                                .setTitle("Unlock OmniFiles Vault")
                                .setSubtitle("Authenticate to access encrypted files")
                                .setNegativeButtonText("Use PIN")
                                .build()
                            prompt.authenticate(info)
                        }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Use Biometrics")
                        }
                    }
                }
            }
        } else if (state.vaultEntries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(56.dp), tint = TextMuted)
                    Spacer(Modifier.height(10.dp))
                    Text("Vault is empty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Select any file in Explorer → Move to Private Vault.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.vaultEntries, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OledSurfaceContainer)
                            .border(1.dp, OledOutlineVariant, RoundedCornerShape(14.dp))
                            .clickable {
                                when (entry.category) {
                                    FileCategory.PDF -> vm.navigate(AppDestination.PdfViewer(entry.originalPath, entry.originalName, vaultId = entry.id))
                                    FileCategory.IMAGE -> vm.navigate(AppDestination.MediaViewer(entry.originalPath, listOf(entry.originalPath), entry.originalName, vaultId = entry.id))
                                    FileCategory.CODE, FileCategory.OTHER -> vm.navigate(AppDestination.CodeEditor(entry.originalPath, entry.originalName, vaultId = entry.id))
                                    else -> vm.toast("Tap Restore to open this file type")
                                }
                            }
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldMint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.originalName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${FormatUtils.formatSize(entry.originalSize)} · In-memory view", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        IconButton(onClick = { vm.restoreVaultEntry(entry) }) {
                            Icon(Icons.Rounded.Restore, contentDescription = "Restore", tint = EmeraldMint)
                        }
                        IconButton(onClick = { vm.deleteVaultEntry(entry) }) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete", tint = CoralRed)
                        }
                    }
                }
            }
        }
    }
}
