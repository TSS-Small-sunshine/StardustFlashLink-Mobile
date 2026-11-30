package top.tssplus.stardustflashlink.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.LogEvents
import top.tssplus.stardustflashlink.core.LinkMetrics
import top.tssplus.stardustflashlink.core.LinkPhase
import top.tssplus.stardustflashlink.data.LogStore
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import top.tssplus.stardustflashlink.service.KeepAliveService
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 状态色：Material3 的色板里没有「成功」语义，自己补一个绿色。
 * HyperOsGuideScreen 的保活项状态也在用它，所以必须保持包级 internal 声明不变。
 */
internal val SuccessGreen = Color(0xFF16A34A)

/** 状态页要展示的配置摘要；Prefs 不是可观察对象，靠版本号一次性重读成不可变快照。 */
private data class ConfigSummary(
    val suffix: String,
    val intervalMinutes: Int,
    val activeProfile: String,
    val guardEnabled: Boolean,
    val guardRuleCount: Int,
)

/**
 * 状态页（仪表盘）：一眼看清「现在在线吗、连得稳不稳、下一步什么时候检查」。
 *
 * 数据全部来自 [LinkRuntime]（同进程状态机是唯一事实来源）+ 磁盘日志反推的连接质量；
 * 「下次检查」没有专门字段：重试中直接用 nextRetryAtMillis，在线时按「上次检查 + 巡检间隔」推算。
 */
@Composable
fun StatusScreen(
    onGoConfig: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenAbout: () -> Unit,
    configVersion: Int,
    guideReturnTick: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val logStore = remember(context) { LogStore(context) }
    val snapshot by LinkRuntime.snapshot.collectAsState()
    val running by LinkRuntime.running.collectAsState()

    // Prefs 不是可观察对象，靠上游传下来的版本号重读「是否已配置」与配置摘要。
    val configured = remember(configVersion) { prefs.isConfigured }
    // 引导页回来才重算一次；查询本身很便宜，但没必要每帧都查。
    val pendingGuideItems = remember(guideReturnTick) { unhandledGuideItemCount(context) }
    val timeFormat = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm:ss") }
    val shortTimeFormat = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm") }
    val none = stringResource(R.string.value_none)
    val schemeNone = stringResource(R.string.status_value_none)
    val errorNone = stringResource(R.string.status_value_error_none)
    // 版本号只读一次包信息，放 remember 里，别让每次重组都碰 PackageManager。
    val versionName = remember { appVersionName(context) }

    // SSID 需要运行时权限：13+ 用「附近设备」，8–12 用定位。
    // 没有它，方案自动切换与网络位置守卫都拿不到 Wi-Fi 名（系统只返回 <unknown ssid>）。
    val wifiPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }
    var wifiPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, wifiPermission) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> wifiPermissionGranted = granted }

    val config = remember(configVersion) {
        val guard = prefs.guardConfig()
        ConfigSummary(
            suffix = prefs.suffix,
            intervalMinutes = prefs.intervalMinutes,
            activeProfile = prefs.activeProfile,
            guardEnabled = guard.enabled,
            guardRuleCount = guard.ssids.size + guard.subnets.size,
        )
    }

    // 指标是「读文件 + 解析日志」的重活，必须离开主线程；失败一律降级成「数据还不够」。
    var metrics by remember { mutableStateOf<LinkMetrics.Summary?>(null) }
    var metricsLoaded by remember { mutableStateOf(false) }
    var lastErrorLine by remember { mutableStateOf("") }
    var hasCrash by remember { mutableStateOf(false) }
    LaunchedEffect(configVersion) {
        metricsLoaded = false
        // 读文件 + 逐行解析都可能在几千行量级，统一丢到 IO 线程，避免进页面时掉帧。
        // 崩溃记录一并在这次 IO 里查，省得页面再多一次主线程外调度。
        val (summary, latestError, crash) = withContext(Dispatchers.IO) {
            try {
                val lines = logStore.allLines()
                Triple(
                    LinkMetrics.summarize(lines, System.currentTimeMillis()),
                    latestErrorLine(lines),
                    logStore.lastCrashFile() != null,
                )
            } catch (t: Throwable) {
                Triple(null, "", false)
            }
        }
        metrics = summary
        lastErrorLine = latestError
        hasCrash = crash
        metricsLoaded = true
    }

    // 倒计时自带的每秒 tick 收在 NextCheckCountdown 内部，父页面不再持有时钟状态。
    fun formatOrNone(millis: Long): String =
        if (millis <= 0L) none
        else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFormat)

    fun formatShort(millis: Long): String =
        if (millis <= 0L) none
        else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(shortTimeFormat)

    val summary = metrics
    val uptimePct = summary?.uptimePct
    val avgRecoverMs = summary?.avgRecoverMs
    val uptimeText = if (uptimePct != null) {
        stringResource(R.string.metrics_uptime_value, uptimePct)
    } else {
        none
    }
    val reloginText = if (summary != null) {
        stringResource(R.string.metrics_count_value, summary.relogin)
    } else {
        none
    }
    val recoverText = if (avgRecoverMs != null) {
        stringResource(R.string.metrics_recover_value, avgRecoverMs / 1000.0)
    } else {
        none
    }
    // 有错误才给「去日志页筛 ERROR」的副标题；没有错误时这张卡不该暗示有线索。
    val lastErrorHint = if (lastErrorLine.isNotBlank()) {
        stringResource(R.string.status_kpi_error_hint)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandHeader(versionName = versionName)

        HeroCard(
            phase = snapshot.phase,
            userIp = snapshot.userIp,
            ssid = snapshot.ssid,
            acName = snapshot.acName,
            gateway = snapshot.gateway.ifBlank { prefs.gateway },
            lastCheckText = formatOrNone(snapshot.lastCheckAtMillis),
            configured = configured,
            onLogin = {
                KeepAliveService.retryNow(context)
                Toast.makeText(context, R.string.toast_retry_sent, Toast.LENGTH_SHORT).show()
            },
        )

        if (!configured) {
            HintCard(
                icon = Icons.Default.Warning,
                tone = PillTone.Danger,
                text = stringResource(R.string.hint_not_configured),
                actionLabel = stringResource(R.string.action_go_config),
                onAction = onGoConfig,
            )
        }

        if (!running) {
            HintCard(
                icon = Icons.Default.Info,
                tone = PillTone.Info,
                text = stringResource(R.string.hint_service_not_running),
                actionLabel = stringResource(R.string.action_start_keepalive),
                onAction = { KeepAliveService.start(context) },
            )
        }

        if (!wifiPermissionGranted) {
            HintCard(
                icon = Icons.Default.Warning,
                tone = PillTone.Info,
                text = stringResource(R.string.hint_wifi_permission),
                actionLabel = stringResource(R.string.action_grant_wifi),
                onAction = { wifiPermissionLauncher.launch(wifiPermission) },
            )
        }

        KpiGrid(
            uptimeText = uptimeText,
            reloginText = reloginText,
            recoverText = recoverText,
            lastCheckText = formatShort(snapshot.lastCheckAtMillis),
            lastErrorText = lastErrorLine.ifBlank { errorNone },
            lastErrorHint = lastErrorHint,
            retryAtMillis = snapshot.nextRetryAtMillis,
            lastCheckAtMillis = snapshot.lastCheckAtMillis,
            running = running,
            intervalMinutes = config.intervalMinutes,
            none = none,
        )

        MetricsCard(metrics = summary, loaded = metricsLoaded)

        // 上次运行崩溃过：放在保活卡上方，提醒用户去日志页筛 CRASH。
        if (hasCrash) {
            CrashHintCard()
        }

        KeepAliveCard(
            running = running,
            configured = configured,
            pendingGuideItems = pendingGuideItems,
            onToggle = { enabled ->
                if (enabled) KeepAliveService.start(context) else KeepAliveService.stop(context)
            },
            onOpenGuide = onOpenGuide,
        )

        ConfigSummaryCard(
            config = config,
            schemeNone = schemeNone,
            onGoConfig = onGoConfig,
            onOpenProfiles = onOpenProfiles,
        )
    }
}

/** 品牌头：logo + 应用名 + 副标题 + 版本号药丸（对标 PC Web UI 左上角）。 */
@Composable
private fun BrandHeader(versionName: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandLogo(size = 40.dp, corner = 12.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.status_brand_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (versionName.isNotEmpty()) {
            Pill(text = stringResource(R.string.about_version_value, versionName), tone = PillTone.Neutral)
        }
    }
}

/** hero 卡：状态药丸 + 本机 IP + SSID/AC 药丸 + 右侧大圆「立即登录」。 */
@Composable
private fun HeroCard(
    phase: LinkPhase,
    userIp: String,
    ssid: String,
    acName: String,
    gateway: String,
    lastCheckText: String,
    configured: Boolean,
    onLogin: () -> Unit,
) {
    // animateContentSize：SSID/AC 出现或消失时卡片高度平滑过渡，不会「跳一格」。
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.status_hero_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AnimatedPill(text = phaseLabel(phase), tone = phaseTone(phase))
                }
                if (userIp.isBlank()) {
                    // 还没拿到本机 IP 时不要画一个巨型「—」，那看起来像坏了。
                    Text(
                        text = stringResource(R.string.status_ip_unknown),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = userIp,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ssid.isNotBlank()) {
                        Pill(text = stringResource(R.string.status_chip_ssid, ssid), tone = PillTone.Neutral)
                    }
                    if (acName.isNotBlank()) {
                        Pill(text = stringResource(R.string.status_chip_ac, acName), tone = PillTone.Neutral)
                    }
                }
                Text(
                    text = stringResource(R.string.status_hero_meta, gateway, lastCheckText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // 72dp 大圆按钮：主操作只有一个，做成参照设计里的「大圆播放键」形态。
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = if (configured) 1f else 0.35f),
                    )
                    .clickable(enabled = configured, onClick = onLogin),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.action_login),
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/** 2 列 KPI 小卡：在线率 / 掉线重登 / 平均恢复 / 上次检查 / 上次错误 / 下次检查。 */
@Composable
private fun KpiGrid(
    uptimeText: String,
    reloginText: String,
    recoverText: String,
    lastCheckText: String,
    lastErrorText: String,
    lastErrorHint: String?,
    retryAtMillis: Long,
    lastCheckAtMillis: Long,
    running: Boolean,
    intervalMinutes: Int,
    none: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KpiCard(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.metrics_uptime),
            value = uptimeText,
        )
        KpiCard(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.metrics_relogin),
            value = reloginText,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KpiCard(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.metrics_recover),
            value = recoverText,
        )
        KpiCard(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.label_last_check),
            value = lastCheckText,
            compact = true,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KpiCard(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.status_kpi_last_error),
            value = lastErrorText,
            compact = true,
            maxLines = 2,
            footnote = lastErrorHint,
        )
        KpiCardSlot(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.status_kpi_next_check),
        ) {
            NextCheckCountdown(
                retryAtMillis = retryAtMillis,
                lastCheckAtMillis = lastCheckAtMillis,
                running = running,
                intervalMinutes = intervalMinutes,
                none = none,
            )
        }
    }
}

@Composable
private fun KpiCard(
    modifier: Modifier,
    label: String,
    value: String,
    compact: Boolean = false,
    maxLines: Int = 1,
    footnote: String? = null,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = modifier, shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = if (compact) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.headlineMedium
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (footnote != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 和 KpiCard 同款外观，但 value 位置放组件（倒计时需要自己持有每秒状态）。 */
@Composable
private fun KpiCardSlot(
    modifier: Modifier,
    label: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = modifier, shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            content()
        }
    }
}

/**
 * 下次检查倒计时。
 *
 * nowMillis 放在这个小组件内部：每秒只重组这一行文本，
 * 不会把整页十几张卡一起标脏 —— 这是状态页顺滑的关键。
 */
@Composable
private fun NextCheckCountdown(
    retryAtMillis: Long,
    lastCheckAtMillis: Long,
    running: Boolean,
    intervalMinutes: Int,
    none: String,
) {
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val targetMillis = when {
        retryAtMillis > nowMillis -> retryAtMillis
        running && lastCheckAtMillis > 0L -> lastCheckAtMillis + intervalMinutes * 60_000L
        else -> 0L
    }
    Text(
        text = if (targetMillis > nowMillis) formatCountdown(targetMillis - nowMillis) else none,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 连接质量卡：数字 + 一行说明（柱状图暂不做，先把能解释清楚的信息给足）。 */
@Composable
private fun MetricsCard(metrics: LinkMetrics.Summary?, loaded: Boolean) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = MaterialTheme.shapes.large) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.metrics_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            when {
                !loaded -> Text(
                    text = stringResource(R.string.metrics_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                metrics == null || metrics.checks == 0 -> Text(
                    text = stringResource(R.string.metrics_not_enough),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> {
                    // 在线率 / 掉线重登 / 平均恢复已经在上面 KPI 卡里了，这里只给「样本量」与来源，
                    // 避免同一组数字在一页里出现两遍（用户反馈过「信息重复、位置很怪」）。
                    val checks = metrics?.checks ?: 0
                    val skip = metrics?.skip ?: 0
                    val fail = metrics?.fail ?: 0
                    Text(
                        text = stringResource(R.string.metrics_source),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = stringResource(
                            R.string.status_metrics_summary_line,
                            checks,
                            skip,
                            fail,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCell(modifier: Modifier, label: String, value: String) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 保活卡：常驻服务开关 + HyperOS 设置入口（含未处理项计数）。 */
@Composable
private fun KeepAliveCard(
    running: Boolean,
    configured: Boolean,
    pendingGuideItems: Int,
    onToggle: (Boolean) -> Unit,
    onOpenGuide: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.status_service_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(
                            if (running) R.string.status_service_running else R.string.status_service_stopped,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = running,
                    onCheckedChange = onToggle,
                    enabled = configured || running,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(start = 52.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenGuide)
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.guide_card_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.guide_card_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pendingGuideItems > 0) {
                    Pill(
                        text = stringResource(R.string.guide_pending_count, pendingGuideItems),
                        tone = PillTone.Danger,
                    )
                } else {
                    Pill(text = stringResource(R.string.guide_all_done), tone = PillTone.Success)
                }
            }
        }
    }
}

/** 配置摘要卡：手机屏放不下配置页，先在这里给出「当前生效的是什么」，点开再去改。 */
@Composable
private fun ConfigSummaryCard(
    config: ConfigSummary,
    schemeNone: String,
    onGoConfig: () -> Unit,
    onOpenProfiles: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onGoConfig),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.status_card_config),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            InfoRow(
                label = stringResource(R.string.status_label_suffix),
                value = if (config.suffix.isEmpty()) stringResource(R.string.status_suffix_none) else config.suffix,
            )
            InfoRow(
                label = stringResource(R.string.status_label_interval),
                value = stringResource(R.string.status_value_interval, config.intervalMinutes),
            )
            InfoRow(
                label = stringResource(R.string.status_label_scheme),
                value = config.activeProfile.ifBlank { schemeNone },
            )
            InfoRow(
                label = stringResource(R.string.status_label_guard),
                value = if (config.guardEnabled) {
                    stringResource(R.string.status_guard_on, config.guardRuleCount)
                } else {
                    stringResource(R.string.status_guard_off)
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                PillButton(
                    text = stringResource(R.string.status_open_profiles),
                    tone = PillTone.Info,
                    onClick = onOpenProfiles,
                )
            }
        }
    }
}

/** 上次崩溃提示卡：不跳转（AppScaffold 没给回调），只把「去哪看」说清楚。 */
@Composable
private fun CrashHintCard() {
    Card(shape = MaterialTheme.shapes.large) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.status_crash_card_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.status_crash_card_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 提示卡：一个图标 + 一句话 + 一个药丸动作。 */
@Composable
private fun HintCard(
    icon: ImageVector,
    tone: PillTone,
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val (fg, _) = pillColors(tone)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = MaterialTheme.shapes.large) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = fg,
            )
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            PillButton(text = actionLabel, tone = tone, onClick = onAction)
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
            modifier = Modifier.weight(1.6f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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

/** 状态 pill 语义：在线绿、进行中/重试蓝、需要处理红、未启动灰。 */
private fun phaseTone(phase: LinkPhase): PillTone = when (phase) {
    LinkPhase.ONLINE -> PillTone.Success
    LinkPhase.DISCOVERING, LinkPhase.LOGGING_IN, LinkPhase.RETRYING -> PillTone.Info
    LinkPhase.ERROR -> PillTone.Danger
    LinkPhase.IDLE -> PillTone.Neutral
}

/** 从日志里找最近一条 ERROR，给 KPI「上次错误」用；找不到就空串。 */
private fun latestErrorLine(lines: List<String>): String {
    for (index in lines.indices.reversed()) {
        val event = LogEvents.parse(lines[index]) ?: continue
        if (event.level.equals("ERROR", ignoreCase = true)) return event.text
    }
    return ""
}

private fun appVersionName(context: Context): String =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

/** mm:ss 倒计时；纯数字，不需要走 strings。 */
private fun formatCountdown(remainingMillis: Long): String {
    val totalSeconds = (remainingMillis / 1000L).coerceAtLeast(0L)
    return String.format(Locale.ROOT, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

