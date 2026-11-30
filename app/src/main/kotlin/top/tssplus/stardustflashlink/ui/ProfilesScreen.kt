package top.tssplus.stardustflashlink.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.Profile
import top.tssplus.stardustflashlink.core.ProfileBook
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.data.ProfileStore
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import top.tssplus.stardustflashlink.service.KeepAliveService

/**
 * 配置方案卡片：2.0.2.0 起方案不再占独立 tab，而是配置页的第一张分组卡（对标 PC 配置页首段）。
 *
 * 独立成 composable 是为了「页」和「卡」两种容器复用同一套逻辑（[ProfilesScreen] 仍保留签名）。
 */
@Composable
internal fun ProfilesCard(
    onApplied: () -> Unit,
    onGoConfig: (() -> Unit)? = null,
    refreshTick: Int = 0,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val store = remember { ProfileStore(context) }

    // 方案册是持久化快照，改完统一 re-load，界面以 store 为准。
    var book by remember { mutableStateOf(store.load()) }
    var activeName by remember { mutableStateOf(prefs.activeProfile) }
    var autoSwitch by remember { mutableStateOf(prefs.profilesAutoSwitch) }

    var showNewDialog by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var newSsids by rememberSaveable { mutableStateOf("") }
    var newErrors by remember { mutableStateOf(emptyList<String>()) }

    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var deleteName by rememberSaveable { mutableStateOf("") }

    // 配置导入会整本替换方案册，但本卡片的状态是自己 remember 的：靠外部 tick 重读一次。
    LaunchedEffect(refreshTick) {
        book = store.load()
        activeName = prefs.activeProfile
        autoSwitch = prefs.profilesAutoSwitch
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (book.entries.isNotEmpty()) {
                    Pill(stringResource(R.string.profile_count, book.entries.size), PillTone.Info)
                }
            }
            Text(
                text = stringResource(R.string.profile_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ProfilesSwitchRow(
                title = stringResource(R.string.profile_auto_switch),
                checked = autoSwitch,
                onCheckedChange = { checked ->
                    autoSwitch = checked
                    prefs.profilesAutoSwitch = checked
                },
            )
            if (autoSwitch) {
                Text(
                    text = stringResource(R.string.profile_auto_switch_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (book.entries.isEmpty()) {
                Text(stringResource(R.string.profile_empty), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = stringResource(R.string.profile_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onGoConfig != null) {
                    OutlinedButton(onClick = onGoConfig, shape = CircleShape) {
                        Text(stringResource(R.string.profile_action_go_config))
                    }
                }
            } else {
                for (profile in book.entries) {
                    ProfileItem(
                        profile = profile,
                        active = profile.name == activeName,
                        onApply = {
                            if (store.activate(profile.name)) {
                                activeName = prefs.activeProfile
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.profile_toast_applied, profile.name),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                // 应用方案等价于改了当前配置：通知外层同步表单 / 状态页。
                                onApplied()
                                // 服务在跑就让它立刻用新方案重试一轮，不用等下一个周期。
                                if (LinkRuntime.running.value) {
                                    runCatching { KeepAliveService.retryNow(context) }
                                }
                            } else {
                                Toast.makeText(context, R.string.profile_toast_apply_failed, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDelete = {
                            deleteName = profile.name
                            showDeleteDialog = true
                        },
                    )
                }
            }

            Button(
                onClick = {
                    newName = ""
                    newSsids = ""
                    newErrors = emptyList()
                    showNewDialog = true
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) { Text(stringResource(R.string.profile_action_new)) }
        }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text(stringResource(R.string.profile_new_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(stringResource(R.string.profile_label_name)) },
                        singleLine = true,
                        supportingText = {
                            Text(stringResource(R.string.profile_hint_name, ProfileBook.MAX_NAME_LEN))
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newSsids,
                        onValueChange = { newSsids = it },
                        label = { Text(stringResource(R.string.profile_label_ssids)) },
                        singleLine = true,
                        supportingText = { Text(stringResource(R.string.profile_hint_ssids)) },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.profile_snapshot_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (newErrors.isNotEmpty()) {
                        Text(
                            text = newErrors.joinToString("；"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // 值取「当前配置」快照：方案是位置快照，不是另一套账号。
                    val errors = store.upsert(
                        newName,
                        prefs.toProfileValues(),
                        parseSsidList(newSsids),
                    )
                    if (errors.isEmpty()) {
                        book = store.load()
                        showNewDialog = false
                        newName = ""
                        newSsids = ""
                        newErrors = emptyList()
                        Toast.makeText(context, R.string.profile_toast_created, Toast.LENGTH_SHORT).show()
                    } else {
                        // 有错就不关闭对话框，用户改完名字可以直接重试。
                        newErrors = errors
                    }
                }) { Text(stringResource(R.string.profile_action_create)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNewDialog = false
                    newErrors = emptyList()
                }) { Text(stringResource(R.string.profile_action_cancel)) }
            },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.profile_delete_title)) },
            text = { Text(stringResource(R.string.profile_delete_message, deleteName)) },
            confirmButton = {
                TextButton(onClick = {
                    if (store.delete(deleteName)) {
                        book = store.load()
                        activeName = prefs.activeProfile
                        Toast.makeText(
                            context,
                            context.getString(R.string.profile_toast_deleted, deleteName),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        Toast.makeText(context, R.string.profile_toast_delete_failed, Toast.LENGTH_SHORT).show()
                    }
                    showDeleteDialog = false
                }) { Text(stringResource(R.string.profile_action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.profile_action_cancel))
                }
            },
        )
    }
}

/**
 * 独立方案页：新信息架构里方案已并入配置页，这个入口只为兼容旧调用点保留；
 * 保留同一张卡片，避免两处样式漂移。
 */
@Composable
fun ProfilesScreen(
    onGoConfig: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.profile_title))
        ProfilesCard(onApplied = {}, onGoConfig = onGoConfig)
    }
}

/** 方案条目：灰底小卡里放名称/徽标/摘要/两个行内操作。 */
@Composable
private fun ProfileItem(
    profile: Profile,
    active: Boolean,
    onApply: () -> Unit,
    onDelete: () -> Unit,
) {
    val values = profile.values
    // 摘要先在 composable 上下文里解析成字符串，避免在非 composable lambda 里取资源。
    val gatewayText = stringResource(
        R.string.profile_summary_gateway,
        values.gateway.ifBlank { Prefs.DEFAULT_GATEWAY },
    )
    val intervalText = stringResource(R.string.profile_summary_interval, values.intervalMinutes)
    val guardText = stringResource(
        if (values.guardEnabled) R.string.profile_summary_guard_on else R.string.profile_summary_guard_off,
    )
    val ssidsText = if (profile.matchSsids.isEmpty()) {
        stringResource(R.string.profile_summary_no_ssid)
    } else {
        stringResource(R.string.profile_summary_ssids, profile.matchSsids.size)
    }
    val summary = listOf(gatewayText, intervalText, guardText, ssidsText).joinToString(" · ")

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (active) Pill(stringResource(R.string.profile_badge_active), PillTone.Success)
                if (profile.matchSsids.isNotEmpty()) Pill(stringResource(R.string.profile_badge_auto), PillTone.Info)
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(R.string.profile_action_apply), PillTone.Info, onApply)
                PillButton(stringResource(R.string.profile_action_delete), PillTone.Danger, onDelete)
            }
        }
    }
}


/** 设置行：56dp 行高，标题左、开关右。 */
@Composable
private fun ProfilesSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Wi-Fi 白名单输入：逗号（含中文逗号）分隔，空项丢弃。 */
private fun parseSsidList(raw: String): List<String> =
    raw.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() }
