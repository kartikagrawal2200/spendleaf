package com.kapex.spend

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@Composable
fun SettingsScreen(state: AppState) {
    var doc by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = doc != null) { doc = null }
    when (doc) {
        "terms" -> DocScreen("Terms of Service", TERMS) { doc = null }
        "privacy" -> DocScreen("Privacy Policy", PRIVACY) { doc = null }
        else -> SettingsHome(state) { doc = it }
    }
}

@Composable
private fun SettingsHome(state: AppState, openDoc: (String) -> Unit) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showCameraExplainDialog by remember { mutableStateOf(false) }
    var showCameraDeniedSettingsDialog by remember { mutableStateOf(false) }
    var showCameraTurnedOffNote by remember { mutableStateOf(false) }
    var hasLegacyPerm by remember { mutableStateOf(LocalBackupManager.hasLegacyStoragePermission(context)) }
    var hasCameraPerm by remember { mutableStateOf(BillPhotoHelper.hasCameraPermission(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = BillPhotoHelper.hasCameraPermission(context)
                hasCameraPerm = granted
                if (!granted && state.billCameraEnabled) {
                    state.updateBillCameraEnabled(false)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (granted) {
            state.updateBillCameraEnabled(true)
            showCameraTurnedOffNote = false
        } else {
            state.updateBillCameraEnabled(false)
            val activity = context.findActivity()
            val permanentlyDenied = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
            if (permanentlyDenied) {
                showCameraDeniedSettingsDialog = true
            } else {
                Toast.makeText(context, "Camera permission denied. Bill photo camera stays off.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val effectiveCameraOn = state.billCameraEnabled && hasCameraPerm

    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.all { it }
        hasLegacyPerm = LocalBackupManager.hasLegacyStoragePermission(context)
        if (granted) {
            val saved = state.saveBackupNow()
            Toast.makeText(
                context,
                if (saved) "Backup saved to Documents/SpendLeaf/${LocalBackupManager.BACKUP_FILE_NAME}"
                else "Permission granted.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(context, "Storage permission is needed for auto-backup on Android 8/9.", Toast.LENGTH_LONG).show()
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = LocalBackupManager.saveBackupToUri(
                context,
                uri,
                state.expenses.toList(),
                state.currency,
                state.themeMode
            )
            Toast.makeText(
                context,
                if (ok) "Backup file saved." else "Could not save backup file.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val backup = LocalBackupManager.readBackupFromUri(context, uri)
            if (backup != null) {
                val restoredCount = state.restoreBackupData(backup)
                Toast.makeText(
                    context,
                    "Restored $restoredCount expenses from backup.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(context, "Selected file is not a valid SpendLeaf backup.", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            "Settings",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        SectionTitle("Appearance")
        SoftCard {
            val modes = listOf(
                THEME_WHITE to "White (default)",
                THEME_SYSTEM to "System default",
                THEME_LIGHT to "Light mode",
                THEME_DARK to "Dark mode"
            )
            modes.forEach { (mode, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { state.setTheme(mode) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        label,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp)
                    )
                    RadioButton(selected = state.themeMode == mode, onClick = { state.setTheme(mode) })
                }
            }
        }

        SectionTitle("Local Backup & Restore")
        SoftCard {
            val backupSubtitle = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyPerm) {
                "Tap to allow storage in Documents/SpendLeaf so data survives uninstall"
            } else {
                "Auto-saved in Documents/SpendLeaf/${LocalBackupManager.BACKUP_FILE_NAME}"
            }
            SettingRow(
                icon = Icons.Default.CheckCircle,
                title = "Save local backup now",
                subtitle = backupSubtitle,
                arrow = true
            ) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyPerm) {
                    legacyPermLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                } else {
                    val saved = state.saveBackupNow()
                    if (saved) {
                        Toast.makeText(
                            context,
                            "Saved to Documents/SpendLeaf/${LocalBackupManager.BACKUP_FILE_NAME}",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        createBackupLauncher.launch(LocalBackupManager.BACKUP_FILE_NAME)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(
                icon = Icons.Default.Refresh,
                title = "Restore from backup file",
                subtitle = "Pick spendleaf_backup.json from Documents/SpendLeaf after reinstall",
                arrow = true
            ) {
                restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
            }
        }

        SectionTitle("Preferences")
        SoftCard {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ShoppingCart, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Currency symbol",
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CURRENCIES.forEach { c ->
                        FilterChip(
                            selected = state.currency == c,
                            onClick = { state.changeCurrency(c) },
                            label = { Text(c) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(
                icon = Icons.Default.CheckCircle,
                title = "Monthly budget limit",
                subtitle = if (state.monthlyBudget > 0.0) money(state.currency, state.monthlyBudget) else "Not set",
                arrow = true
            ) { showBudgetDialog = true }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            // Online AI advice is opt-in. While this is off, nothing is ever sent over the internet.
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary)
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 16.dp)
                ) {
                    Text(
                        "AI budget advice (online)",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        if (state.aiConsent) "On: budget summaries are sent to Google Gemini through our server"
                        else "Off: everything stays on your device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.aiConsent,
                    onCheckedChange = { state.updateAiConsent(it) }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            // Optional bill photo camera. Off by default; never asks for permission anywhere else.
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.AccountBox, null, tint = MaterialTheme.colorScheme.primary)
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = 8.dp)
                ) {
                    Text(
                        "Bill photo camera",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        if (effectiveCameraOn) {
                            "On: photos stay only on this phone in private storage"
                        } else if (showCameraTurnedOffNote) {
                            "Off. Saved photos remain. You can remove camera permission in phone settings."
                        } else {
                            "Off: camera permission is not used"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = effectiveCameraOn,
                    onCheckedChange = { wantOn ->
                        if (wantOn) {
                            showCameraTurnedOffNote = false
                            showCameraExplainDialog = true
                        } else {
                            state.updateBillCameraEnabled(false)
                            showCameraTurnedOffNote = true
                        }
                    }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(
                icon = Icons.Default.Delete,
                title = "Delete all data",
                subtitle = "Remove every saved expense and bill photo from this device",
                tint = MaterialTheme.colorScheme.error
            ) { confirmDelete = true }
        }

        SectionTitle("Legal")
        SoftCard {
            SettingRow(Icons.Default.Info, "Terms of Service", null, arrow = true) { openDoc("terms") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.Lock, "Privacy Policy", null, arrow = true) { openDoc("privacy") }
        }

        SectionTitle("About")
        SoftCard {
            SettingRow(Icons.Default.Info, "App", "${Brand.APP}  •  v${Brand.VERSION}")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.Home, "Company", Brand.COMPANY)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.Home, "Parent company", Brand.PARENT)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.Person, "Founder", Brand.FOUNDER)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.Email, "Support", Brand.EMAIL, arrow = true) {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Brand.EMAIL}")).apply {
                    putExtra(Intent.EXTRA_SUBJECT, "${Brand.APP} support")
                }
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "No email app found. Write to ${Brand.EMAIL}", Toast.LENGTH_LONG).show()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.AccountBox, "LinkedIn", "Founder: ${Brand.FOUNDER}", arrow = true) {
                openWebLink(context, Brand.LINKEDIN_URL)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            SettingRow(Icons.Default.Favorite, "Follow on Instagram", "@kapex_tech", arrow = true) {
                openWebLink(context, Brand.INSTAGRAM_URL)
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "© 2026 ${Brand.COMPANY}\n${Brand.PARENT}",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showBudgetDialog) {
        BudgetLimitDialog(
            symbol = state.currency,
            currentLimit = state.monthlyBudget,
            onSave = { state.updateMonthlyBudget(it); showBudgetDialog = false },
            onRemove = { state.updateMonthlyBudget(0.0); showBudgetDialog = false },
            onDismiss = { showBudgetDialog = false }
        )
    }

    if (showCameraExplainDialog) {
        AlertDialog(
            onDismissRequest = { showCameraExplainDialog = false },
            title = { Text("Enable bill photo camera?") },
            text = {
                Text(
                    "SpendLeaf uses your camera only when you tap \"Add bill photo\" on the Home screen. " +
                        "Photos are saved only in private storage on this phone, are never uploaded, " +
                        "and are never sent to the AI advisor. You can turn this off at any time."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCameraExplainDialog = false
                        if (BillPhotoHelper.hasCameraPermission(context)) {
                            hasCameraPerm = true
                            state.updateBillCameraEnabled(true)
                        } else {
                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCameraExplainDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Not now")
                }
            }
        )
    }

    if (showCameraDeniedSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showCameraDeniedSettingsDialog = false },
            title = { Text("Camera permission is off") },
            text = {
                Text(
                    "Camera access was permanently denied in Android settings. " +
                        "To turn on bill photo capture, open App Settings and allow Camera."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCameraDeniedSettingsDialog = false
                        openAppSettings(context)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Open App Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCameraDeniedSettingsDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all data?") },
            text = {
                Text(
                    "All your saved expenses, every bill photo, and any temporary camera files will be " +
                        "permanently removed from this device. This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { state.clearAll(); confirmDelete = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDelete = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun Context.findActivity(): Activity? {
    var cur = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Unable to open app settings.", Toast.LENGTH_LONG).show()
    }
}

/** Opens a web link (LinkedIn, Instagram) in the browser or the matching app. Never crashes if nothing can open it. */
private fun openWebLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No browser found. Open: $url", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    arrow: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint)
        Column(
            Modifier
                .weight(1f)
                .padding(start = 16.dp)
        ) {
            Text(
                title,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (arrow) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DocScreen(title: String, sections: List<Pair<String, String>>, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            sections.forEach { (heading, body) ->
                if (heading.isNotEmpty()) {
                    Text(
                        heading,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}
