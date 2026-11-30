package top.tssplus.stardustflashlink.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.LinkPhase
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import top.tssplus.stardustflashlink.service.KeepAliveService
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 状态色：Material3 的色板里没有「成功」语义，自己补一个绿色。 */
internal val SuccessGreen = Color(0xFF16A34A)

/**
 * 状态页：一眼看清「现在在线吗」，以及为什么不在线。
 *
 * 数据全部来自 [LinkRuntime]，不向服务要 Intent 数据：服务和 Activity 同进程，状态机是唯一事实来源。
 */
@Composable
fun StatusScreen(
    onGoConfig: () -> Unit,
    onOpenGuide: () -> Unit,
    configVersion: Int,
    guideReturnTick: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val snapshot by LinkRuntime.snapshot.collectAsState()
    val running by LinkRuntime.running.collectAsState()

    // Prefs 不是可观察对象，靠上游传下来的版本号重读「是否已配置」。
    val configured = remember(configVersion) { prefs.isConfigured }
    // 引导页回来才重算一次；查询本身很便宜，但没必要每帧都查。
    val pendingGuideItems = remember(guideReturnTick) { unhandledGuideItemCount(context) }
    val versionName = remember { appVersionName(context) }
    val timeFormat = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm:ss") }
    val none = stringResource(R.string.value_none)

    fun formatOrNone(millis: Long): String =
        if (millis <= 0L) none
        else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFormat)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.app_name_full), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (versionName.isEmpty()) stringResource(R.string.app_name_full)
            else stringResource(R.string.status_version, versionName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // 大状态卡：phase 决定文案和颜色，detail 说明「正在干什么 / 为什么」
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.status_label_phase),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = phaseLabel(snapshot.phase),
                    style = MaterialTheme.typography.headlineMedium,
                    color = phaseColor(snapshot.phase),
                )
                Text(
                    text = snapshot.detail.ifBlank { none },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (snapshot.attempts > 0) {
                    Text(
                        text = stringResource(R.string.status_attempts, snapshot.attempts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        if (!configured) {
            HintCard(
                icon = Icons.Default.Warning,
                iconTint = MaterialTheme.colorScheme.error,
                text = stringResource(R.string.hint_not_configured),
                actionLabel = stringResource(R.string.action_go_config),
                onAction = onGoConfig,
            )
        }

        if (!running) {
            HintCard(
                icon = Icons.Default.Info,
                iconTint = MaterialTheme.colorScheme.primary,
                text = stringResource(R.string.hint_service_not_running),
                actionLabel = null,
                onAction = null,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                modifier = Modifier.weight(1f),
                enabled = configured,
                onClick = {
                    KeepAliveService.retryNow(context)
                    Toast.makeText(context, R.string.toast_retry_sent, Toast.LENGTH_SHORT).show()
                },
            ) { Text(stringResource(R.string.action_login)) }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = running || configured,
                onClick = {
                    if (running) KeepAliveService.stop(context) else KeepAliveService.start(context)
                },
            ) {
                Text(stringResource(if (running) R.string.action_stop_keepalive else R.string.action_start_keepalive))
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.label_connection_info), style = MaterialTheme.typography.titleSmall)
                InfoRow(stringResource(R.string.label_gateway), snapshot.gateway.ifBlank { prefs.gateway })
                InfoRow(stringResource(R.string.label_user_ip), snapshot.userIp.ifBlank { none })
                InfoRow(stringResource(R.string.label_ac_name), snapshot.acName.ifBlank { none })
                InfoRow(stringResource(R.string.label_ssid), snapshot.ssid.ifBlank { none })
                InfoRow(stringResource(R.string.label_last_check), formatOrNone(snapshot.lastCheckAtMillis))
                InfoRow(stringResource(R.string.label_online_since), formatOrNone(snapshot.onlineSinceMillis))
            }
        }

        // HyperOS 保活入口：这里只负责「还剩几项」，具体操作进引导页
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenGuide),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.guide_card_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = stringResource(R.string.guide_card_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = if (pendingGuideItems > 0) {
                        stringResource(R.string.guide_pending_count, pendingGuideItems)
                    } else {
                        stringResource(R.string.guide_all_done)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (pendingGuideItems > 0) MaterialTheme.colorScheme.error else SuccessGreen,
                )
            }
        }
    }
}

@Composable
private fun phaseLabel(phase: LinkPhase): String = stringResource(
    when (phase) {
        LinkPhase.IDLE -> R.string.phase_idle
        LinkPhase.DISCOVERING -> R.string.phase_discovering
        LinkPhase.LOGGING_IN -> R.string.phase_logging_in
        LinkPhase.ONLINE -> R.string.phase_online
        LinkPhase.RETRYING -> R.string.phase_retrying
        LinkPhase.ERROR -> R.string.phase_error
    },
)

@Composable
private fun phaseColor(phase: LinkPhase): Color = when (phase) {
    LinkPhase.ONLINE -> SuccessGreen
    LinkPhase.DISCOVERING, LinkPhase.LOGGING_IN -> Color(0xFF2563EB)
    LinkPhase.RETRYING -> Color(0xFFEA580C)
    LinkPhase.ERROR -> MaterialTheme.colorScheme.error
    LinkPhase.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun HintCard(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint)
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            modifier = Modifier.weight(2f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
        )
    }
}

private fun appVersionName(context: Context): String =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
