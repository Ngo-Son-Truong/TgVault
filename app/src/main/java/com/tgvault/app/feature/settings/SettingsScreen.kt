package com.tgvault.app.feature.settings

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgvault.app.BuildConfig
import com.tgvault.app.R
import com.tgvault.app.RootViewModel
import com.tgvault.app.core.crypto.CryptoScheme
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.components.TgPrimaryButton
import com.tgvault.app.core.designsystem.components.TgSecondaryButton
import com.tgvault.app.core.designsystem.liquidBackdrop
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.domain.model.DriveConfig
import com.tgvault.app.feature.settings.SettingsViewModel.BackupMessage

/**
 * Cài đặt — các section: Bảo mật (M7-4/7-5), Sao lưu index (M8-5).
 * Mỗi section là composable riêng tự giữ state dialog (giữ độ phức tạp thấp — detekt).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    rootViewModel: RootViewModel =
        hiltViewModel(
            viewModelStoreOwner = checkNotNull(LocalActivity.current) as ComponentActivity,
        ),
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    var showMbbankQr by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().liquidBackdrop().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            LargeTopAppBar(
                title = {
                    // Header theo thiết kế Stitch: "Cài đặt" + phiên bản mono nhỏ
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineLarge)
                        Spacer(Modifier.width(Spacing.x2))
                        Text(
                            "v" + BuildConfig.VERSION_NAME,
                            style = TgTextStyles.monoSm,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors =
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.x4),
            verticalArrangement = Arrangement.spacedBy(Spacing.x6),
        ) {
            // Redesign Stitch: nhóm theo section có icon; Bảo mật gộp E2E + Khoá app
            SettingsCard(Icons.Rounded.Lock, R.string.set_security) {
                EncryptionSection(viewModel, config)
                Spacer(Modifier.height(Spacing.x3))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(Spacing.x3))
                AppLockSection(viewModel, config)
            }
            SettingsCard(Icons.Rounded.CloudSync, R.string.set_backup) {
                BackupSection(viewModel, config)
            }
            SettingsCard(Icons.Rounded.Speed, R.string.set_tdlib) {
                TdlibSection(viewModel, config)
            }
            SettingsCard(Icons.Rounded.SystemUpdate, R.string.set_update) {
                UpdateSection(rootViewModel, viewModel, config)
            }
            SettingsCard(Icons.Rounded.Favorite, R.string.donate_section_title) {
                DonationSection(onSelect = { showMbbankQr = true })
            }
            SettingsCard(Icons.Rounded.Info, R.string.set_about) {
                AboutSection()
            }
        }
    }

    if (showMbbankQr) {
        DonationQrDialog(onDismiss = { showMbbankQr = false })
    }
}

/** Card nhóm cài đặt: header icon tonal + tiêu đề, nội dung bên dưới. */
@Composable
private fun SettingsCard(
    icon: ImageVector,
    titleRes: Int,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(24.dp), elevation = 5.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(Modifier.padding(Spacing.x4)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier =
                        Modifier
                            .size(SETTINGS_ICON_BADGE_DP.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(SETTINGS_ICON_DP.dp),
                    )
                }
                Spacer(Modifier.width(Spacing.x3))
                Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(Spacing.x3))
            content()
        }
    }
}

private const val SETTINGS_ICON_BADGE_DP = 36
private const val SETTINGS_ICON_DP = 20

// ---------------- Tăng tốc MTProto (TDLib) ----------------

@Composable
private fun TdlibSection(
    viewModel: SettingsViewModel,
    config: DriveConfig?,
) {
    var apiId by remember(config?.tdlibApiId) {
        mutableStateOf(config?.tdlibApiId?.toString().orEmpty())
    }
    var apiHash by remember(config?.tdlibApiHash) {
        mutableStateOf(config?.tdlibApiHash.orEmpty())
    }
    val enabled = config?.tdlibEnabled == true

    Text(
        stringResource(R.string.set_tdlib_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x2))
    if (enabled) {
        Text(
            stringResource(R.string.set_tdlib_on),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(Spacing.x2))
        TgSecondaryButton(onClick = { viewModel.saveTdlibSettings(apiId, apiHash, false) }) {
            Text(stringResource(R.string.set_tdlib_disable))
        }
    } else {
        OutlinedTextField(
            value = apiId,
            onValueChange = { apiId = it },
            label = { Text(stringResource(R.string.set_tdlib_api_id)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.x2))
        OutlinedTextField(
            value = apiHash,
            onValueChange = { apiHash = it },
            label = { Text(stringResource(R.string.set_tdlib_api_hash)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.x2))
        TgPrimaryButton(
            onClick = { viewModel.saveTdlibSettings(apiId, apiHash, true) },
            enabled = apiId.trim().toIntOrNull() != null && apiHash.isNotBlank(),
        ) {
            Text(stringResource(R.string.set_tdlib_enable))
        }
    }
}

// ---------------- Cập nhật trong app (kiểm tra thủ công) ----------------

@Composable
private fun UpdateSection(
    rootViewModel: RootViewModel,
    viewModel: SettingsViewModel,
    config: DriveConfig?,
) {
    val checking by rootViewModel.checkingUpdate.collectAsStateWithLifecycle()
    val result by rootViewModel.updateCheckResult.collectAsStateWithLifecycle()
    val failReason by rootViewModel.updateCheckReason.collectAsStateWithLifecycle()
    val betaChannel = config?.updateBetaChannel == true

    // Kết quả kiểm tra thủ công tự ẩn sau vài giây
    LaunchedEffect(result) {
        if (result != null) {
            kotlinx.coroutines.delay(UPDATE_RESULT_MESSAGE_MS)
            rootViewModel.consumeUpdateCheckResult()
        }
    }

    Text(
        stringResource(R.string.set_update_current, BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x2))

    // Kênh cập nhật: chính thức / beta — đổi kênh xong kiểm tra ngay theo kênh đó
    Text(
        stringResource(R.string.set_update_channel),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x2))
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = !betaChannel,
            onClick = {
                viewModel.setUpdateBetaChannel(false)
                rootViewModel.checkForUpdate(manual = true, betaChannel = false)
            },
            label = { Text(stringResource(R.string.set_channel_stable)) },
        )
        Spacer(Modifier.width(Spacing.x2))
        FilterChip(
            selected = betaChannel,
            onClick = {
                viewModel.setUpdateBetaChannel(true)
                rootViewModel.checkForUpdate(manual = true, betaChannel = true)
            },
            label = { Text(stringResource(R.string.set_channel_beta)) },
        )
    }
    if (betaChannel) {
        Spacer(Modifier.height(Spacing.x2))
        Text(
            stringResource(R.string.set_channel_beta_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(Spacing.x2))

    Row(verticalAlignment = Alignment.CenterVertically) {
        TgSecondaryButton(
            onClick = { rootViewModel.checkForUpdate(manual = true) },
            enabled = !checking,
        ) {
            Text(stringResource(R.string.set_update_check))
        }
        if (checking) {
            Spacer(Modifier.width(Spacing.x3))
            CircularProgressIndicator(
                modifier = Modifier.size(UPDATE_SPINNER_DP.dp),
                strokeWidth = 2.dp,
            )
        }
    }
    result?.let { r ->
        Spacer(Modifier.height(Spacing.x2))
        Text(
            stringResource(
                when (r) {
                    RootViewModel.UpdateCheckResult.UP_TO_DATE -> R.string.set_update_latest
                    RootViewModel.UpdateCheckResult.FAILED -> R.string.set_update_failed
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Lý do chi tiết (HTTP code / rate-limit / host) — giúp chẩn đoán khi lỗi lại xảy ra
        if (r == RootViewModel.UpdateCheckResult.FAILED && !failReason.isNullOrBlank()) {
            Text(
                failReason.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
            )
        }
    }
}

private const val UPDATE_RESULT_MESSAGE_MS = 4_000L
private const val UPDATE_SPINNER_DP = 20

// ---------------- Mã hoá đầu-cuối (M7-4) ----------------

@Composable
private fun EncryptionSection(
    viewModel: SettingsViewModel,
    config: DriveConfig?,
) {
    val cryptoConfigured by viewModel.cryptoConfigured.collectAsStateWithLifecycle()
    val encryptionError by viewModel.encryptionError.collectAsStateWithLifecycle()
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var showDisableDialog by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.set_encryption),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.set_encryption_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = config?.encryptionEnabled == true,
            onCheckedChange = { wantOn ->
                if (wantOn) {
                    if (cryptoConfigured) {
                        viewModel.enableEncryptionExisting()
                    } else {
                        showPassphraseDialog = true
                    }
                } else {
                    showDisableDialog = true
                }
            },
        )
    }

    if (showPassphraseDialog) {
        PassphraseDialog(
            errorShown = encryptionError,
            onConfirm = {
                viewModel.enableEncryptionWithPassphrase(it)
                showPassphraseDialog = false
            },
            onDismiss = { showPassphraseDialog = false },
        )
    }

    if (showDisableDialog) {
        AlertDialog(
            onDismissRequest = { showDisableDialog = false },
            title = { Text(stringResource(R.string.set_encryption_disable_title)) },
            text = { Text(stringResource(R.string.set_encryption_disable_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.disableEncryption()
                        showDisableDialog = false
                    },
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

// ---------------- Khoá app (M7-5) ----------------

@Composable
private fun AppLockSection(
    viewModel: SettingsViewModel,
    config: DriveConfig?,
) {
    var showSetPinDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showTimeoutDialog by remember { mutableStateOf(false) }
    var showDisableLockDialog by remember { mutableStateOf(false) }
    val wrongOldPin by viewModel.wrongOldPin.collectAsStateWithLifecycle()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.set_applock),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.set_applock_toggle_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = config?.appLockEnabled == true,
            onCheckedChange = { wantOn ->
                if (wantOn) showSetPinDialog = true else showDisableLockDialog = true
            },
        )
    }
    if (config?.appLockEnabled == true) {
        Spacer(Modifier.height(Spacing.x2))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.set_applock_timeout),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { showTimeoutDialog = true }) {
                Text(timeoutLabel(config?.appLockTimeoutSec ?: 60))
            }
        }
        TextButton(onClick = { showChangePinDialog = true }) {
            Text(stringResource(R.string.set_applock_change_pin))
        }
    }

    if (showSetPinDialog) {
        PinSetDialog(
            title = stringResource(R.string.set_applock_pin_title),
            onConfirm = {
                viewModel.enableAppLock(it)
                showSetPinDialog = false
            },
            onDismiss = { showSetPinDialog = false },
        )
    }
    if (showChangePinDialog) {
        PinChangeDialog(
            wrongOld = wrongOldPin,
            onConfirm = { old, new ->
                viewModel.changePin(old, new)
                showChangePinDialog = false
            },
            onDismiss = { showChangePinDialog = false },
        )
    }
    if (showTimeoutDialog) {
        val options =
            listOf(
                5 to stringResource(R.string.set_applock_timeout_immediately),
                60 to stringResource(R.string.set_applock_timeout_1m),
                300 to stringResource(R.string.set_applock_timeout_5m),
                600 to stringResource(R.string.set_applock_timeout_10m),
            )
        AlertDialog(
            onDismissRequest = { showTimeoutDialog = false },
            title = { Text(stringResource(R.string.set_applock_timeout)) },
            text = {
                Column {
                    options.forEach { (sec, label) ->
                        TextButton(
                            onClick = {
                                viewModel.setLockTimeout(sec)
                                showTimeoutDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimeoutDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (showDisableLockDialog) {
        AlertDialog(
            onDismissRequest = { showDisableLockDialog = false },
            title = { Text(stringResource(R.string.set_applock_disable_title)) },
            text = { Text(stringResource(R.string.set_applock_disable_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.disableAppLock()
                        showDisableLockDialog = false
                    },
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableLockDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

// ---------------- Sao lưu / khôi phục index (M8-5) ----------------

@Composable
private fun BackupSection(
    viewModel: SettingsViewModel,
    config: DriveConfig?,
) {
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val backupMessage by viewModel.backupMessage.collectAsStateWithLifecycle()
    val restoreNeedsPassphrase by viewModel.restoreNeedsPassphrase.collectAsStateWithLifecycle()
    var showRestoreConfirm by remember { mutableStateOf(false) }

    val lastBackup = config?.lastIndexBackupAt
    Text(
        if (lastBackup != null) {
            stringResource(
                R.string.set_backup_last,
                java.text.DateFormat
                    .getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                    .format(java.util.Date(lastBackup)),
            )
        } else {
            stringResource(R.string.set_backup_never)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x2))
    Row {
        TgPrimaryButton(onClick = viewModel::backupNow, enabled = !backupBusy) {
            Text(stringResource(R.string.set_backup_now))
        }
        Spacer(Modifier.weight(1f))
        TgSecondaryButton(
            onClick = { showRestoreConfirm = true },
            enabled = !backupBusy,
        ) {
            Text(stringResource(R.string.set_backup_restore))
        }
    }
    if (backupBusy) {
        Spacer(Modifier.height(Spacing.x2))
        androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    backupMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::consumeBackupMessage,
            text = {
                Text(
                    when (msg) {
                        SettingsViewModel.BackupMessage.BACKUP_OK -> stringResource(R.string.backup_ok)
                        SettingsViewModel.BackupMessage.BACKUP_FAIL -> stringResource(R.string.backup_fail)
                        SettingsViewModel.BackupMessage.RESTORE_OK -> stringResource(R.string.restore_ok)
                        SettingsViewModel.BackupMessage.RESTORE_NOT_FOUND -> stringResource(R.string.restore_not_found)
                        SettingsViewModel.BackupMessage.RESTORE_WRONG_PASS ->
                            stringResource(
                                R.string.restore_wrong_pass,
                            )
                        SettingsViewModel.BackupMessage.RESTORE_FAIL -> stringResource(R.string.restore_fail)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::consumeBackupMessage) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text(stringResource(R.string.set_backup_restore_confirm_title)) },
            text = { Text(stringResource(R.string.set_backup_restore_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreConfirm = false
                        viewModel.restoreNow()
                    },
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (restoreNeedsPassphrase) {
        RestorePassphraseDialog(viewModel)
    }
}

@Composable
private fun RestorePassphraseDialog(viewModel: SettingsViewModel) {
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = viewModel::restoreCancelPassphrase,
        title = { Text(stringResource(R.string.set_backup_passphrase_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.set_backup_passphrase_hint),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(Spacing.x2))
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TgPrimaryButton(
                onClick = { viewModel.restoreNow(pass.toCharArray()) },
                enabled = pass.length >= CryptoScheme.MIN_PASSPHRASE_CHARS,
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::restoreCancelPassphrase) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

// ---------------- Chung ----------------

@Composable
private fun timeoutLabel(sec: Int): String =
    when (sec) {
        in 0..29 -> stringResource(R.string.set_applock_timeout_immediately)
        in 30..179 -> stringResource(R.string.set_applock_timeout_1m)
        in 180..419 -> stringResource(R.string.set_applock_timeout_5m)
        else -> stringResource(R.string.set_applock_timeout_10m)
    }

/** Dialog đặt PIN lần đầu (4–8 chữ số, nhập lại khớp). */
@Composable
private fun PinSetDialog(
    title: String,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val mismatch = confirm.isNotEmpty() && confirm != pin
    val canConfirm = pin.length in 4..8 && pin == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                PinField(
                    value = pin,
                    onChange = { pin = it },
                    label = stringResource(R.string.lock_pin_hint),
                )
                Spacer(Modifier.height(Spacing.x2))
                PinField(
                    value = confirm,
                    onChange = { confirm = it },
                    label = stringResource(R.string.set_applock_pin_confirm),
                    isError = mismatch,
                )
                if (mismatch) {
                    Text(
                        stringResource(R.string.set_applock_pin_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TgPrimaryButton(onClick = { onConfirm(pin.toCharArray()) }, enabled = canConfirm) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Dialog đổi PIN: PIN hiện tại + PIN mới (nhập lại). */
@Composable
private fun PinChangeDialog(
    wrongOld: Boolean,
    onConfirm: (old: CharArray, new: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val mismatch = confirm.isNotEmpty() && confirm != newPin
    val canConfirm = oldPin.isNotEmpty() && newPin.length in 4..8 && newPin == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_applock_change_pin)) },
        text = {
            Column {
                PinField(
                    value = oldPin,
                    onChange = { oldPin = it },
                    label = stringResource(R.string.set_applock_old_pin),
                    isError = wrongOld,
                )
                if (wrongOld) {
                    Text(
                        stringResource(R.string.set_applock_wrong_old),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(Spacing.x2))
                PinField(
                    value = newPin,
                    onChange = { newPin = it },
                    label = stringResource(R.string.set_applock_pin_title),
                )
                Spacer(Modifier.height(Spacing.x2))
                PinField(
                    value = confirm,
                    onChange = { confirm = it },
                    label = stringResource(R.string.set_applock_pin_confirm),
                    isError = mismatch,
                )
                if (mismatch) {
                    Text(
                        stringResource(R.string.set_applock_pin_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TgPrimaryButton(
                onClick = { onConfirm(oldPin.toCharArray(), newPin.toCharArray()) },
                enabled = canConfirm,
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun PinField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(8)) },
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        isError = isError,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Dialog đặt passphrase lần đầu (SPEC §12: cảnh báo + nhập lại + tick xác nhận). */
@Composable
private fun PassphraseDialog(
    errorShown: Boolean,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var acknowledged by remember { mutableStateOf(false) }
    val mismatch = confirm.isNotEmpty() && confirm != passphrase
    val canConfirm =
        passphrase.length >= CryptoScheme.MIN_PASSPHRASE_CHARS && passphrase == confirm && acknowledged

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.onb_enc_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.onb_enc_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(Spacing.x3))
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text(stringResource(R.string.onb_enc_passphrase)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Spacing.x2))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.onb_enc_passphrase_confirm)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    isError = mismatch,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mismatch) {
                    Text(
                        stringResource(R.string.onb_enc_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (errorShown) {
                    Text(
                        stringResource(R.string.set_encryption_wrong_pass),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(
                        checked = acknowledged,
                        onCheckedChange = { acknowledged = it },
                    )
                    Text(
                        stringResource(R.string.onb_enc_ack),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TgPrimaryButton(onClick = { onConfirm(passphrase.toCharArray()) }, enabled = canConfirm) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

// ---------------- Ủng hộ tác giả ----------------

@Composable
private fun DonationSection(onSelect: () -> Unit) {
    Text(
        stringResource(R.string.donate_description),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x3))
    TgSecondaryButton(onClick = onSelect, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.AccountBalance, contentDescription = null)
        Spacer(Modifier.width(Spacing.x2))
        Text(stringResource(R.string.donate_mbbank))
    }
}

@Composable
private fun DonationQrDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().liquidBackdrop()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.x4, vertical = Spacing.x3),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.donate_qr_title, stringResource(R.string.donate_mbbank)),
                            style = MaterialTheme.typography.headlineLarge,
                        )
                        Text(
                            stringResource(R.string.donate_mbbank_qr_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.liquidGlass(CircleShape, elevation = 2.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }
                Spacer(Modifier.height(Spacing.x3))
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .liquidGlass(RoundedCornerShape(24.dp), elevation = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.qr_support_mbbank),
                        contentDescription = stringResource(R.string.donate_mbbank_qr_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(Spacing.x2),
                    )
                }
                Spacer(Modifier.height(Spacing.x3))
                Text(
                    stringResource(R.string.donate_thanks),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// ---------------- Giới thiệu & giấy phép (M10-6) ----------------

@Composable
private fun AboutSection() {
    var showLicenses by remember { mutableStateOf(false) }
    Text(
        stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x2))
    Text(
        stringResource(R.string.about_tagline),
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(Spacing.x2))
    Text(
        stringResource(R.string.about_risk_body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.x3))
    TgSecondaryButton(
        onClick = { showLicenses = true },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.about_licenses))
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            title = { Text(stringResource(R.string.about_licenses)) },
            text = { Text(stringResource(R.string.about_licenses_body)) },
        )
    }
}
