// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.ui.list

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.muelli.kabelwacht.R
import com.github.muelli.kabelwacht.appContainer
import com.github.muelli.kabelwacht.data.TunnelProfile
import com.github.muelli.kabelwacht.data.TunnelSearch
import com.github.muelli.kabelwacht.notification.TunnelNotifier
import com.github.muelli.kabelwacht.ui.AppViewModelProvider
import com.github.muelli.kabelwacht.ui.UiMessage
import com.github.muelli.kabelwacht.ui.rememberNotificationPermissionState
import com.github.muelli.kabelwacht.ui.theme.MaxContentWidth
import com.github.muelli.kabelwacht.util.confirmDeviceCredential
import com.github.muelli.kabelwacht.util.copyPublicKey
import com.github.muelli.kabelwacht.vpn.TunnelStatistics
import com.github.muelli.kabelwacht.vpn.automation.BackgroundLocation
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunnelListScreen(
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    onImport: () -> Unit,
    onConditions: (String) -> Unit = {},
    viewModel: TunnelListViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val container = context.appContainer

    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val invalidProfiles by viewModel.invalidProfiles.collectAsStateWithLifecycle()
    val activeTunnel by viewModel.activeTunnel.collectAsStateWithLifecycle()
    val alwaysOnTunnel by viewModel.alwaysOnTunnel.collectAsStateWithLifecycle(initialValue = null)
    val conditions by viewModel.conditions.collectAsStateWithLifecycle()
    val statistics by viewModel.statistics.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    // The background grant is made in Android's settings: read it again on return.
    var hasBackgroundLocation by remember { mutableStateOf(BackgroundLocation.isGranted(context)) }
    // Profiles may change on disk (adb push, backup restore): re-read them on resume.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onResume()
        hasBackgroundLocation = BackgroundLocation.isGranted(context)
    }

    val snackbarHostState = remember { SnackbarHostState() }

    // Show the wg-quick text from an import in the edit screen for naming/review —
    // unless it is an exact re-import of a stored profile, which just gets a notice.
    fun receiveImport(raw: String) {
        val duplicate = viewModel.duplicateOf(raw)
        if (duplicate != null) {
            viewModel.showMessage(UiMessage(R.string.import_duplicate, duplicate))
        } else {
            container.pendingImport = raw
            onImport()
        }
    }

    // --- QR scanning (zxing-android-embedded, no Google Play Services) ---
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { receiveImport(it) }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) scanLauncher.launch(qrScanOptions(resources.getString(R.string.scan_qr_prompt)))
        else viewModel.showMessage(UiMessage(R.string.camera_permission_required))
    }
    fun startScan() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) scanLauncher.launch(qrScanOptions(resources.getString(R.string.scan_qr_prompt)))
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // --- File import (.conf) ---
    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) viewModel.showMessage(UiMessage(R.string.file_read_failed))
            else receiveImport(text)
        }
    }

    // --- Notifications: the connected tunnel becomes the always-on target, whose
    // failure to start is reported by notification; offer the prompt once ---
    val notificationPermission = rememberNotificationPermissionState()
    val scope = rememberCoroutineScope()
    fun offerNotificationsOnce() {
        if (notificationPermission.granted) return
        scope.launch {
            if (container.settings.claimNotificationPrompt()) notificationPermission.request()
        }
    }

    // --- VPN consent, then activate ---
    // Only the name is kept, so it survives activity recreation.
    var pendingToggleOn by rememberSaveable { mutableStateOf<String?>(null) }
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val profile = pendingToggleOn?.let(viewModel::profile)
        pendingToggleOn = null
        if (result.resultCode == Activity.RESULT_OK && profile != null) {
            viewModel.setActive(profile, up = true)
            offerNotificationsOnce()
        } else {
            viewModel.showMessage(UiMessage(R.string.vpn_permission_required))
        }
    }
    fun connect(profile: TunnelProfile) {
        val intent = viewModel.consentIntent()
        if (intent == null) {
            viewModel.setActive(profile, up = true)
            offerNotificationsOnce()
        } else {
            pendingToggleOn = profile.name
            consentLauncher.launch(intent)
        }
    }

    fun toggle(profile: TunnelProfile, up: Boolean) {
        if (!up) {
            viewModel.setActive(profile, up = false)
            return
        }
        connect(profile)
    }

    message?.let { msg ->
        val text = msg.resolve()
        androidx.compose.runtime.LaunchedEffect(msg) {
            snackbarHostState.showSnackbar(text)
            viewModel.clearMessage()
        }
    }

    // --- Export (wg-quick format): warning dialog -> device auth -> SAF write ---
    var toExport by remember { mutableStateOf<TunnelProfile?>(null) }
    var pendingExport by remember { mutableStateOf<TunnelProfile?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val profile = pendingExport
        pendingExport = null
        if (uri != null && profile != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()
                    ?.use { it.write(profile.config.toWgQuickString()) }
                    ?: error("no stream")
            }.isSuccess
            viewModel.showMessage(
                if (ok) UiMessage(R.string.export_done, profile.name)
                else UiMessage(R.string.export_failed),
            )
        }
    }
    fun exportAfterAuth(profile: TunnelProfile) {
        confirmDeviceCredential(
            context,
            resources.getString(R.string.export_auth_title),
            resources.getString(R.string.export_auth_subtitle, profile.name),
        ) { authenticated ->
            if (authenticated) {
                pendingExport = profile
                exportLauncher.launch("${profile.name}.conf")
            } else {
                viewModel.showMessage(UiMessage(R.string.export_auth_failed))
            }
        }
    }

    var addMenuOpen by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<TunnelProfile?>(null) }
    var invalidToDelete by remember { mutableStateOf<String?>(null) }

    // Leaving the search collapses it (before falling through to the system back).
    BackHandler(enabled = viewModel.searchActive) { viewModel.closeSearch() }
    val searchFocus = remember { FocusRequester() }
    // The screen itself holds focus so hardware-keyboard shortcuts work without
    // a prior tap; opening the search hands focus to its text field and closing
    // it hands focus back.
    val screenFocus = remember { FocusRequester() }
    LaunchedEffect(viewModel.searchActive) {
        val target = if (viewModel.searchActive) searchFocus else screenFocus
        runCatching { target.requestFocus() }
    }

    Scaffold(
        modifier = Modifier
            .focusRequester(screenFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && event.key == Key.F -> {
                        viewModel.openSearch()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.N -> {
                        onCreate()
                        true
                    }
                    event.isCtrlPressed && event.key in TUNNEL_NUMBER_KEYS -> {
                        // Ctrl+1..9 switches the n-th tunnel of the list as shown, like its switch.
                        val shownNow = TunnelSearch.filter(profiles, viewModel.searchQuery)
                        shownNow.getOrNull(TUNNEL_NUMBER_KEYS.indexOf(event.key))?.let {
                            toggle(it, up = activeTunnel != it.name)
                        }
                        true
                    }
                    event.key == Key.Escape && viewModel.searchActive -> {
                        viewModel.closeSearch()
                        true
                    }
                    else -> false
                }
            },
        topBar = {
            TopAppBar(
                title = {
                    if (viewModel.searchActive) {
                        TextField(
                            value = viewModel.searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            placeholder = { Text(stringResource(R.string.search_placeholder)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocus),
                        )
                    } else {
                        EasterEggTitle()
                    }
                },
                actions = {
                    if (viewModel.searchActive) {
                        IconButton(onClick = viewModel::closeSearch) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close_search),
                            )
                        }
                    } else {
                        // A search over a handful of tunnels is noise (same threshold
                        // as the repository landing page).
                        if (profiles.size >= SEARCH_MIN_TUNNELS) {
                            IconButton(onClick = viewModel::openSearch) {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = stringResource(R.string.search_tunnels),
                                )
                            }
                        }
                        IconButton(onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                        }) {
                            Icon(
                                Icons.Outlined.Shield,
                                contentDescription = stringResource(R.string.always_on_settings),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { addMenuOpen = true }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_tunnel))
                }
                DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.scan_qr)) },
                        leadingIcon = { Icon(Icons.Outlined.QrCodeScanner, null) },
                        onClick = { addMenuOpen = false; startScan() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.import_file)) },
                        leadingIcon = { Icon(Icons.Outlined.FileOpen, null) },
                        onClick = { addMenuOpen = false; fileLauncher.launch(arrayOf("*/*")) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.create_blank)) },
                        leadingIcon = { Icon(Icons.Filled.Add, null) },
                        onClick = { addMenuOpen = false; onCreate() },
                    )
                }
            }
        },
    ) { padding ->
        val shown = remember(profiles, viewModel.searchQuery) {
            TunnelSearch.filter(profiles, viewModel.searchQuery)
        }
        if (profiles.isEmpty() && invalidProfiles.isEmpty()) {
            EmptyState(padding)
        } else if (shown.isEmpty() && invalidProfiles.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.no_search_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = MaxContentWidth)
                        .fillMaxWidth(),
                ) {
                    items(shown, key = { it.name }) { profile ->
                        TunnelRow(
                            profile = profile,
                            isActive = activeTunnel == profile.name,
                            statistics = statistics?.takeIf { it.tunnelName == profile.name },
                            isAlwaysOn = alwaysOnTunnel == profile.name,
                            hasConditions = conditions[profile.name]?.enabled == true,
                            wifiRuleAtRisk = BackgroundLocation.ruleAtRisk(
                                Build.VERSION.SDK_INT,
                                conditions[profile.name]?.usesWifiName == true,
                                hasBackgroundLocation,
                            ),
                            onToggle = { up -> toggle(profile, up) },
                            onClick = { onEdit(profile.name) },
                            onEditClick = { onEdit(profile.name) },
                            onConditionsClick = { onConditions(profile.name) },
                            onCopyPublicKeyClick = {
                                val key = profile.config.`interface`.keyPair.publicKey.toBase64()
                                val label = resources.getString(R.string.field_public_key)
                                if (copyPublicKey(context, label, key)) {
                                    viewModel.showMessage(UiMessage(R.string.public_key_copied))
                                }
                            },
                            onExportClick = { toExport = profile },
                            onDeleteClick = { toDelete = profile },
                        )
                        HorizontalDivider()
                    }
                    items(invalidProfiles, key = { "invalid:$it" }) { name ->
                        ListItem(
                            headlineContent = { Text(name) },
                            supportingContent = {
                                Text(
                                    stringResource(R.string.invalid_profile_label),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            trailingContent = {
                                androidx.compose.material3.IconButton(onClick = { invalidToDelete = name }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    invalidToDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { invalidToDelete = null },
            title = { Text(stringResource(R.string.delete_tunnel_title)) },
            text = { Text(stringResource(R.string.delete_tunnel_message, name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteInvalid(name)
                    invalidToDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { invalidToDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    toExport?.let { profile ->
        AlertDialog(
            onDismissRequest = { toExport = null },
            title = { Text(stringResource(R.string.export_warning_title)) },
            text = { Text(stringResource(R.string.export_warning_message)) },
            confirmButton = {
                TextButton(onClick = {
                    toExport = null
                    exportAfterAuth(profile)
                }) { Text(stringResource(R.string.export_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { toExport = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    toDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_tunnel_title)) },
            text = { Text(stringResource(R.string.delete_tunnel_message, profile.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(profile)
                    toDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/**
 * The app title, with a small easter egg: five quick taps in a row toast the
 * app version. No ripple, so nothing hints at it.
 */
@Composable
private fun EasterEggTitle() {
    val context = LocalContext.current
    val resources = LocalResources.current
    var taps by remember { mutableStateOf(0) }
    var lastTap by remember { mutableStateOf(0L) }
    Text(
        stringResource(R.string.app_name),
        modifier = Modifier
            // Not part of keyboard traversal: with the ripple suppressed a focus
            // stop here would be invisible, and the egg stays a touch gesture.
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                val now = SystemClock.uptimeMillis()
                taps = if (now - lastTap <= TAP_WINDOW_MS) taps + 1 else 1
                lastTap = now
                if (taps >= EASTER_EGG_TAPS) {
                    taps = 0
                    val version = context.packageManager
                        .getPackageInfo(context.packageName, 0).versionName
                    Toast.makeText(
                        context,
                        resources.getString(R.string.version_toast, version),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
    )
}

private const val EASTER_EGG_TAPS = 5
private const val TAP_WINDOW_MS = 2000L

/** Below this many tunnels the search icon stays hidden — filtering adds nothing. */
private const val SEARCH_MIN_TUNNELS = 4

@Composable
private fun EmptyState(padding: PaddingValues) {
    Box(
        modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.empty_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TunnelRow(
    profile: TunnelProfile,
    isActive: Boolean,
    statistics: TunnelStatistics?,
    isAlwaysOn: Boolean,
    hasConditions: Boolean,
    wifiRuleAtRisk: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
    onConditionsClick: () -> Unit,
    onCopyPublicKeyClick: () -> Unit,
    onExportClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier
            .clickable(onClick = onClick)
            // Hardware keyboard: Delete on a focused row asks to delete it
            // (the same confirmation dialog as the menu action).
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Delete) {
                    onDeleteClick()
                    true
                } else {
                    false
                }
            },
        headlineContent = { Text(profile.name) },
        supportingContent = {
            val summary = profileEndpoint(profile) ?: stringResource(R.string.no_endpoint)
            val parts = buildList {
                add(summary)
                if (isAlwaysOn) add(stringResource(R.string.always_on_label))
                if (hasConditions) add(stringResource(R.string.auto_label))
            }
            Column {
                Text(
                    parts.joinToString(" · "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (wifiRuleAtRisk) {
                    Text(
                        stringResource(R.string.background_location_row_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.clickable(onClick = onConditionsClick),
                    )
                }
                if (isActive && statistics != null) {
                    Text(
                        TunnelNotifier.statisticsLine(LocalContext.current, statistics),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = isActive, onCheckedChange = onToggle)
                Box {
                    androidx.compose.material3.IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_actions))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.run_conditions)) },
                            onClick = { menuOpen = false; onConditionsClick() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit)) },
                            onClick = { menuOpen = false; onEditClick() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.copy_public_key)) },
                            onClick = { menuOpen = false; onCopyPublicKeyClick() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export)) },
                            onClick = { menuOpen = false; onExportClick() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            onClick = { menuOpen = false; onDeleteClick() },
                        )
                    }
                }
            }
        },
    )
}

/** One-line summary: the first peer's endpoint, or null if none is set. */
private fun profileEndpoint(profile: TunnelProfile): String? =
    profile.config.peers.firstOrNull()?.endpoint?.orElse(null)?.toString()

private fun qrScanOptions(prompt: String) = ScanOptions().apply {
    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    setPrompt(prompt)
    setBeepEnabled(false)
    setOrientationLocked(false)
}

/** The keys that, with Ctrl, switch the first nine tunnels of the list. */
internal val TUNNEL_NUMBER_KEYS = listOf(
    Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine,
)
