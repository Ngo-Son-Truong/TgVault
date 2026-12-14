package com.tgvault.app.feature.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgvault.app.R
import com.tgvault.app.RootViewModel
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.components.TgSecondaryButton
import com.tgvault.app.domain.model.SetupGap

/**
 * Popup hướng dẫn thiết lập — hiện MỖI lần mở app khi thiếu bot/kênh hoặc api_id/api_hash
 * ([RootViewModel.setupGuideVisible]): hướng dẫn tạo bot, lấy id kênh, lấy API ID/Hash.
 * "Để sau" chỉ đóng trong phiên này (mở lại lần sau); nhập đủ cấu hình thì tắt vĩnh viễn.
 */
@Composable
fun SetupGuideDialog(
    rootViewModel: RootViewModel,
    onOpenSettings: () -> Unit,
) {
    val visible by rootViewModel.setupGuideVisible.collectAsStateWithLifecycle()
    val gaps by rootViewModel.setupGuideGaps.collectAsStateWithLifecycle()
    if (!visible) return

    AlertDialog(
        onDismissRequest = { rootViewModel.dismissSetupGuide() },
        title = { Text(stringResource(R.string.setup_guide_title)) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    stringResource(R.string.setup_guide_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (SetupGap.BOT_CHANNEL in gaps) {
                    GuideSection(
                        title = stringResource(R.string.setup_guide_c1_title),
                        steps =
                            listOf(
                                stringResource(R.string.setup_guide_c1_step1),
                                stringResource(R.string.setup_guide_c1_step2),
                                stringResource(R.string.setup_guide_c1_step3),
                            ),
                        missing = stringResource(R.string.setup_guide_c1_missing),
                    ) {
                        TgSecondaryButton(onClick = { rootViewModel.restartConnectionSetup() }) {
                            Text(stringResource(R.string.setup_guide_setup_connection))
                        }
                    }
                }
                if (SetupGap.MTPROTO in gaps) {
                    GuideSection(
                        title = stringResource(R.string.setup_guide_c2_title),
                        steps =
                            listOf(
                                stringResource(R.string.setup_guide_c2_step1),
                                stringResource(R.string.setup_guide_c2_step2),
                                stringResource(R.string.setup_guide_c2_step3),
                            ),
                        missing = stringResource(R.string.setup_guide_c2_missing),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onOpenSettings() }) {
                Text(stringResource(R.string.setup_guide_open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = { rootViewModel.dismissSetupGuide() }) {
                Text(stringResource(R.string.setup_guide_later))
            }
        },
    )
}

/** Một nhóm hướng dẫn: tiêu đề + các bước đánh số + cảnh báo còn thiếu (+ nút bổ sung). */
@Composable
private fun GuideSection(
    title: String,
    steps: List<String>,
    missing: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Spacer(Modifier.height(Spacing.x4))
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(Spacing.x2))
    steps.forEach { step ->
        Text("• $step", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(Spacing.x1))
    }
    Spacer(Modifier.height(Spacing.x1))
    Text(
        missing,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
    if (trailing != null) {
        Spacer(Modifier.height(Spacing.x2))
        trailing.invoke()
    }
}
