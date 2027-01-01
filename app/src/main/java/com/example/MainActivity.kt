package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppDestination
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.HomeExplorerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsHubScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.pro.*
import com.example.ui.screens.viewers.*
import com.example.ui.screens.whatsapp.WhatsAppSuiteScreen
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.OmniFilesTheme
import com.example.utils.ShortcutUtils

class MainActivity : FragmentActivity() {
    private val vm: OmniViewModel by viewModels()
    private var backgroundedAtMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShortcutIntent(intent)
        setContent {
            val state by vm.ui.collectAsStateWithLifecycle()
            OmniFilesTheme(
                accent = state.accent,
                useDynamicColor = state.useDynamicColor,
                pureOledBlack = state.pureOledBlack,
                useLightMode = state.useLightMode
            ) {
                OmniFilesRoot(vm = vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        if (intent?.action == ShortcutUtils.ACTION_OPEN_FOLDER) {
            val path = intent.getStringExtra(ShortcutUtils.EXTRA_FOLDER_PATH)
            if (!path.isNullOrBlank()) {
                vm.openFolderFromShortcut(path)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        backgroundedAtMs = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        if (backgroundedAtMs > 0L && System.currentTimeMillis() - backgroundedAtMs >= VAULT_AUTO_LOCK_MS) {
            vm.lockVault()
        }
        backgroundedAtMs = 0L
    }

    override fun onResume() {
        super.onResume()
        vm.onPermissionChanged()
    }

    companion object {
        private const val VAULT_AUTO_LOCK_MS = 60_000L
    }
}

@Composable
private fun OmniFilesRoot(vm: OmniViewModel) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.onPermissionChanged() }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val alreadyGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!alreadyGranted && !vm.prefs.notificationPermissionAsked) {
                vm.prefs.notificationPermissionAsked = true
                try {
                    runtimePermLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } catch (_: Throwable) {
                    // Gracefully degrade to onboarding banner without crashing
                }
            }
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        val actionLabel = when {
            state.lastCreatedPdfPath != null && msg.contains("OmniFiles_PDF") -> "Open PDF"
            state.lastTrashBatch.isNotEmpty() && msg.contains("Trash") -> "Undo"
            else -> null
        }
        val res = snackbarHostState.showSnackbar(msg, actionLabel = actionLabel, duration = SnackbarDuration.Short)
        if (res == SnackbarResult.ActionPerformed) {
            when (actionLabel) {
                "Open PDF" -> vm.openCreatedPdf()
                "Undo" -> vm.undoLastTrash()
            }
        }
        vm.clearSnackbar()
    }

    BackHandler(enabled = true) {
        if (!vm.handleBackPress(hasModalOpen = false)) {
            (context as? FragmentActivity)?.finish()
        }
    }

    val isTopLevel = state.destination is AppDestination.Home ||
        state.destination is AppDestination.Explorer ||
        state.destination is AppDestination.Tools ||
        state.destination is AppDestination.Vault

    val onRequestStoragePerm: () -> Unit = {
        try {
            runtimePermLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        } catch (_: Throwable) {
            vm.toast("Open system Settings to grant storage access")
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (isTopLevel) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    windowInsets = WindowInsets.navigationBars
                ) {
                    NavigationBarItem(
                        selected = state.destination is AppDestination.Home,
                        onClick = { vm.navigate(AppDestination.Home) },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = "Home") },
                        label = { Text("Home") },
                        modifier = Modifier.testTag("nav_home")
                    )
                    NavigationBarItem(
                        selected = state.destination is AppDestination.Explorer,
                        onClick = { vm.navigate(AppDestination.Explorer) },
                        icon = { Icon(Icons.Rounded.Folder, contentDescription = "Files") },
                        label = { Text("Files") },
                        modifier = Modifier.testTag("nav_files")
                    )
                    NavigationBarItem(
                        selected = state.destination is AppDestination.Tools,
                        onClick = { vm.navigate(AppDestination.Tools) },
                        icon = { Icon(Icons.Rounded.Handyman, contentDescription = "Tools") },
                        label = { Text("Tools") },
                        modifier = Modifier.testTag("nav_tools")
                    )
                    NavigationBarItem(
                        selected = state.destination is AppDestination.Vault,
                        onClick = { vm.navigate(AppDestination.Vault) },
                        icon = { Icon(Icons.Rounded.Lock, contentDescription = "Vault") },
                        label = { Text("Vault") },
                        modifier = Modifier.testTag("nav_vault")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (val dest = state.destination) {
                is AppDestination.Home -> HomeDashboardScreen(
                    state = state,
                    vm = vm,
                    onRequestRuntimePermission = onRequestStoragePerm
                )
                is AppDestination.Explorer -> HomeExplorerScreen(
                    state = state,
                    vm = vm,
                    onRequestRuntimePermission = onRequestStoragePerm
                )
                is AppDestination.Tools -> ToolsHubScreen(state = state, vm = vm)
                is AppDestination.Vault -> VaultScreen(state = state, vm = vm)
                is AppDestination.Settings -> SettingsScreen(state = state, vm = vm)
                is AppDestination.SocialCleaner -> SocialCleanerScreen(
                    state = state,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.WhatsAppSuite -> WhatsAppSuiteScreen(
                    onBack = { vm.popBack() }
                )
                is AppDestination.CategoryBrowser -> CategoryBrowserScreen(
                    title = dest.title,
                    state = state,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.PdfViewer -> PdfViewerScreen(
                    filePath = dest.filePath,
                    displayName = dest.displayName,
                    vaultId = dest.vaultId,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.CodeEditor -> CodeEditorScreen(
                    filePath = dest.filePath,
                    displayName = dest.displayName,
                    archivePath = dest.archivePath,
                    archiveEntry = dest.archiveEntry,
                    vaultId = dest.vaultId,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.HexViewer -> HexViewerScreen(
                    filePath = dest.filePath,
                    displayName = dest.displayName,
                    onBack = { vm.popBack() }
                )
                is AppDestination.MediaViewer -> MediaViewerScreen(
                    filePath = dest.filePath,
                    galleryPaths = dest.galleryPaths,
                    displayName = dest.displayName,
                    vaultId = dest.vaultId,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.ApkInspector -> ApkInspectorScreen(
                    filePath = dest.filePath,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.PdfStudio -> PdfStudioScreen(
                    initialPaths = dest.initialPaths,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.ExifCompressor -> ExifCompressorScreen(
                    initialPaths = dest.initialPaths,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.DiffViewer -> DiffViewerScreen(
                    leftPath = dest.leftPath,
                    rightPath = dest.rightPath,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.FolderSync -> FolderSyncScreen(
                    leftDir = dest.leftDir,
                    rightDir = dest.rightDir,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.SqliteViewer -> SqliteViewerScreen(
                    filePath = dest.filePath,
                    displayName = dest.displayName,
                    onBack = { vm.popBack() }
                )
                is AppDestination.CsvViewer -> CsvViewerScreen(
                    filePath = dest.filePath,
                    displayName = dest.displayName,
                    onBack = { vm.popBack() }
                )
                is AppDestination.MediaToolkit -> MediaToolkitScreen(
                    filePath = dest.filePath,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.SplitterShredder -> SplitterShredderScreen(
                    initialPaths = dest.initialPaths,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.AutoPilot -> AutoPilotScreen(
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.InstalledApps -> com.example.ui.screens.InstalledAppsScreen(
                    state = state,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
                is AppDestination.TrashBin -> com.example.ui.screens.TrashBinScreen(
                    state = state,
                    vm = vm,
                    onBack = { vm.popBack() }
                )
            }
        }
    }
}
