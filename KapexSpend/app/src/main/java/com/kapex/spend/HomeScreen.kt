package com.kapex.spend

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun HomeScreen(
    state: AppState,
    onOpenCalendar: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenAdvisor: () -> Unit,
    onAddExpense: () -> Unit,
    onEditExpense: (Expense) -> Unit
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    val thisMonth = YearMonth.from(today)
    val monthStart = thisMonth.atDay(1)
    val monthEnd = thisMonth.atEndOfMonth()
    val symbol = state.currency

    val todayStats = computePeriodStats(state.expenses, today, today, thisMonth)
    val monthStats = computePeriodStats(state.expenses, monthStart, monthEnd, thisMonth)
    val recentBills = state.expenses
        .sortedWith(compareByDescending<Expense> { it.epochDay }.thenByDescending { it.id })
        .take(10)

    val scope = rememberCoroutineScope()
    var showExportDialog by remember { mutableStateOf(false) }
    var hasLegacyPerm by remember { mutableStateOf(LocalBackupManager.hasLegacyStoragePermission(context)) }
    var hasCameraPerm by remember { mutableStateOf(BillPhotoHelper.hasCameraPermission(context)) }
    var pendingTempFile by remember { mutableStateOf<File?>(null) }
    var previewTempFile by remember { mutableStateOf<File?>(null) }
    var savingPhoto by remember { mutableStateOf(false) }
    var fullPhotoPath by remember { mutableStateOf<String?>(null) }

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

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingTempFile
        pendingTempFile = null
        if (success && file != null && file.exists() && file.length() > 0L) {
            previewTempFile = file
        } else {
            BillPhotoHelper.deleteTempFile(file)
        }
    }

    fun launchCameraCapture() {
        if (!BillPhotoHelper.hasCameraPermission(context)) {
            hasCameraPerm = false
            state.updateBillCameraEnabled(false)
            return
        }
        try {
            val file = BillPhotoHelper.createTempCaptureFile(context)
            val uri = BillPhotoHelper.getTempCaptureUri(context, file)
            pendingTempFile = file
            takePictureLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            BillPhotoHelper.deleteTempFile(pendingTempFile)
            pendingTempFile = null
            Toast.makeText(context, "No camera app available on this device.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            BillPhotoHelper.deleteTempFile(pendingTempFile)
            pendingTempFile = null
            Toast.makeText(context, "Could not open camera.", Toast.LENGTH_LONG).show()
        }
    }

    val showAddBillPhotoButton = state.billCameraEnabled && hasCameraPerm

    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.all { it }
        hasLegacyPerm = LocalBackupManager.hasLegacyStoragePermission(context)
        if (granted) {
            val restored = state.tryAutoRestoreNow()
            if (restored) {
                Toast.makeText(
                    context,
                    "Restored ${state.expenses.size} expenses from Documents/SpendLeaf.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                state.saveBackupNow()
                Toast.makeText(
                    context,
                    "Local backup enabled in Documents/SpendLeaf.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val restoreFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val backup = LocalBackupManager.readBackupFromUri(context, uri)
            if (backup != null) {
                val count = state.restoreBackupData(backup)
                Toast.makeText(context, "Restored $count expenses from backup.", Toast.LENGTH_LONG).show()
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
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    Brand.APP,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "Offline personal expense tracker",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { showExportDialog = true },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Default.Share,
                    contentDescription = "Export this month",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // On Android 8/9 (e.g. Samsung Galaxy M10), prompt gently for local storage permission
        // so Documents/SpendLeaf/spendleaf_backup.json persists automatically across uninstall/reinstall.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyPerm) {
            Spacer(Modifier.height(12.dp))
            SoftCard {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Keep data if app is deleted or reinstalled",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Allow local storage so SpendLeaf keeps an automatic backup in Documents/SpendLeaf on your phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            legacyPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_EXTERNAL_STORAGE,
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                                )
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Enable Auto Local Backup")
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Hero card for this month's total
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "Spent this month",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    money(symbol, monthStats.total),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    buildPeriodSummarySentence(
                        DashboardPeriod.THIS_MONTH,
                        symbol,
                        monthStats,
                        monthStart,
                        monthEnd
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard(Modifier.weight(1f)) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Today",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        money(symbol, todayStats.total),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${todayStats.expenseCount} ${if (todayStats.expenseCount == 1) "entry" else "entries"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            SoftCard(Modifier.weight(1f)) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Monthly avg / day",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        money(symbol, monthStats.monthlyAverage),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${thisMonth.lengthOfMonth()} days in month",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Monthly budget: limit, amount left, safe spend per day. Works offline.
        BudgetCard(state = state, onOpenAdvisor = onOpenAdvisor)

        Spacer(Modifier.height(16.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onAddExpense,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Expense")
            }
            OutlinedButton(
                onClick = onOpenCalendar,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Calendar")
            }
        }

        if (showAddBillPhotoButton) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { launchCameraCapture() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add bill photo")
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onOpenDashboard,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
        ) {
            Text("Open Analytics Dashboard")
        }

        SectionTitle("Recent expenses")
        SoftCard {
            if (recentBills.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "No expenses yet. Tap + to add one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { restoreFileLauncher.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Restore Local Backup")
                    }
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        "Date",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                    Text(
                        "Bill / Note",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Amount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                recentBills.forEachIndexed { idx, e ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onEditExpense(e) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatShortDate(LocalDate.ofEpochDay(e.epochDay)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(if (e.photoPath != null) 62.dp else 88.dp)
                        )
                        if (e.photoPath != null) {
                            BillPhotoThumbnail(
                                photoPath = e.photoPath,
                                size = 36.dp,
                                onClick = { fullPhotoPath = e.photoPath }
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Text(
                                e.note.ifBlank { if (e.photoPath != null) "Bill photo" else e.category },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (e.note.isNotBlank() || e.photoPath != null) {
                                Text(
                                    e.category,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val amountLabel = formatExpenseAmount(symbol, e)
                        Text(
                            amountLabel,
                            style = if (e.amount <= 0.0) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (e.amount <= 0.0) FontWeight.Medium else FontWeight.SemiBold,
                            color = if (e.amount <= 0.0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (idx < recentBills.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }

    if (showExportDialog) {
        ExportOptionsDialog(
            rangeLabel = "${formatUserDate(monthStart)} – ${formatUserDate(monthEnd)}",
            onDismiss = { showExportDialog = false },
            onExportCsv = { exportAndShareCsv(context, state.expenses, symbol, monthStart, monthEnd) },
            onExportPdf = { exportAndSharePdf(context, state.expenses, symbol, monthStart, monthEnd) }
        )
    }

    previewTempFile?.let { file ->
        PhotoPreviewDialog(
            tempFile = file,
            saving = savingPhoto,
            onRetake = {
                BillPhotoHelper.deleteTempFile(file)
                previewTempFile = null
                launchCameraCapture()
            },
            onSave = {
                savingPhoto = true
                scope.launch {
                    val savedPath = withContext(Dispatchers.IO) {
                        BillPhotoHelper.saveCompressedPhoto(context, file)
                    }
                    savingPhoto = false
                    previewTempFile = null
                    if (savedPath != null) {
                        state.add(
                            epochDay = LocalDate.now().toEpochDay(),
                            amount = 0.0,
                            category = CATEGORIES.last(),
                            note = "",
                            photoPath = savedPath
                        )
                        Toast.makeText(context, "Bill photo saved.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Could not save bill photo.", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onCancel = {
                BillPhotoHelper.deleteTempFile(file)
                previewTempFile = null
            }
        )
    }

    fullPhotoPath?.let { path ->
        FullPhotoDialog(
            photoPath = path,
            onDismiss = { fullPhotoPath = null }
        )
    }
}
