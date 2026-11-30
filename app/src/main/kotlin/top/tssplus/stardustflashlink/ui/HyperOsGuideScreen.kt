package top.tssplus.stardustflashlink.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import top.tssplus.stardustflashlink.R

private const val MIUI_SECURITY = "com.miui.securitycenter"
private const val MIUI_POWERKEEPER = "com.miui.powerkeeper"

/**
 * HyperOS 保活引导页。
 *
 * 四项里有两项（自启动、省电策略）系统不开放查询，只能显示「无法检测，需手动确认」；
 * 另外两项（通知、电池优化）能查就实时查，所以页面上会用低频轮询刷新——
 * 用户跳去系统设置再回来时，狠狠补一次真相，而不是显示进页面那一刻的旧值。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyperOsGuideScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var notificationsOn by remember { mutableStateOf(notificationsEnabled(context)) }
    var batteryExempt by remember { mutableStateOf(ignoringBatteryOptimizations(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsOn = notificationsEnabled(context)
        if (!granted) {
            Toast.makeText(context, R.string.toast_notification_denied, Toast.LENGTH_SHORT).show()
        }
    }

    // 没有 lifecycle-runtime-compose，监听不到 ON_RESUME；用 1s 轮询换取「从系统设置回来状态自动更新」。
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            notificationsOn = notificationsEnabled(context)
            batteryExempt = ignoringBatteryOptimizations(context)
        }
    }

    BackHandler { onBack() }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.guide_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.guide_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            GuideItem(
                title = stringResource(R.string.guide_autostart_title),
                description = stringResource(R.string.guide_autostart_desc),
                status = stringResource(R.string.guide_state_uncheckable),
                statusColor = MaterialTheme.colorScheme.onSurfaceVariant,
                actionLabel = stringResource(R.string.action_open_settings),
                onAction = { openAutostartSettings(context) },
            )

            GuideItem(
                title = stringResource(R.string.guide_power_title),
                description = stringResource(R.string.guide_power_desc),
                status = stringResource(R.string.guide_state_uncheckable),
                statusColor = MaterialTheme.colorScheme.onSurfaceVariant,
                actionLabel = stringResource(R.string.action_open_settings),
                onAction = { openPowerSettings(context) },
            )

            GuideItem(
                title = stringResource(R.string.guide_notification_title),
                description = stringResource(R.string.guide_notification_desc),
                status = stringResource(
                    if (notificationsOn) R.string.guide_state_granted else R.string.guide_state_not_granted,
                ),
                statusColor = if (notificationsOn) SuccessGreen else MaterialTheme.colorScheme.error,
                actionLabel = if (notificationsOn) null else stringResource(R.string.action_grant_notification),
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openNotificationSettings(context)
                    }
                },
            )

            GuideItem(
                title = stringResource(R.string.guide_battery_title),
                description = stringResource(R.string.guide_battery_desc),
                status = stringResource(
                    if (batteryExempt) R.string.guide_state_exempted else R.string.guide_state_not_exempted,
                ),
                statusColor = if (batteryExempt) SuccessGreen else MaterialTheme.colorScheme.error,
                actionLabel = if (batteryExempt) null else stringResource(R.string.action_exempt_battery),
                onAction = { requestIgnoreBatteryOptimizations(context) },
            )
        }
    }
}

@Composable
private fun GuideItem(
    title: String,
    description: String,
    status: String,
    statusColor: Color,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = status,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = statusColor,
                )
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) { Text(actionLabel) }
                }
            }
        }
    }
}

/** 通知权限是否已给；minSdk 26，areNotificationsEnabled 从 24 起就有。 */
internal fun notificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

internal fun ignoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

/**
 * 状态页「还剩几项」：通知、电池优化实时查；
 * 自启动和省电策略系统不开放查询，恒算两项待用户手动确认。
 */
internal fun unhandledGuideItemCount(context: Context): Int {
    var count = 2
    if (!notificationsEnabled(context)) count++
    if (!ignoringBatteryOptimizations(context)) count++
    return count
}

private fun appDetailsIntent(context: Context): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )

private fun openAutostartSettings(context: Context) {
    val candidates = listOf(
        Intent().setComponent(
            ComponentName(MIUI_SECURITY, "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ),
        appDetailsIntent(context),
    )
    startFirstAvailable(context, candidates)
}

private fun openPowerSettings(context: Context) {
    // HyperOS 的「省电策略」页面在各版本里组件名不一样，逐个试；都打不开就退回应用详情页。
    val candidates = listOf(
        Intent().setComponent(
            ComponentName(MIUI_POWERKEEPER, "com.miui.powerkeeper.ui.PowerSettingActivity"),
        ),
        Intent().setComponent(
            ComponentName(MIUI_SECURITY, "com.miui.permcenter.settings.BatterySaverActivity"),
        ),
        appDetailsIntent(context),
    )
    startFirstAvailable(context, candidates)
}

private fun openNotificationSettings(context: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        appDetailsIntent(context),
    )
    startFirstAvailable(context, candidates)
}

private fun requestIgnoreBatteryOptimizations(context: Context) {
    val candidates = listOf(
        Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.fromParts("package", context.packageName, null),
        ),
        appDetailsIntent(context),
    )
    startFirstAvailable(context, candidates)
}

/** 逐个尝试候选 Intent，全部打不开才提示；厂商设置页缺失是常态，不能因此崩溃。 */
private fun startFirstAvailable(context: Context, candidates: List<Intent>) {
    for (intent in candidates) {
        try {
            context.startActivity(intent)
            return
        } catch (e: ActivityNotFoundException) {
            // 该 ROM 没有这个页面，继续试下一个候选
        } catch (e: SecurityException) {
            // 没权限打开，同样降级
        } catch (e: Exception) {
            // 厂商页面偶尔抛别的异常，一律降级
        }
    }
    Toast.makeText(context, R.string.toast_settings_missing, Toast.LENGTH_SHORT).show()
}
