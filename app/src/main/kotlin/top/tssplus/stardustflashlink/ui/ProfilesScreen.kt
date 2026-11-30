package top.tssplus.stardustflashlink.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
 * 配置方案卡片内容（卡片外壳与分组标题由配置页的 SettingsGroup 提供）。
 *
 * 2.0.2.0 起方案不再占独立 tab，而是配置页第一张分组卡；[ProfilesScreen] 只保留旧签名。
 */
@Composable
internal fun ProfilesCard(
    onApplied: () -> Unit,
    onGoConfig: (() -> Unit)? = null,
    refreshTick: Int = 0,
    // 新建/删除方案后通知外层刷新索引副标题；应用方案走 onApplied（会回索引）。
    onChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val store = remember { ProfileStore(context) }

    // 方案册是持久化快照：只在首次进入 / refreshTick 变化时 load 一次（读 SharedPreferences + 解码），
    // 不在每次重组时重算。卡片内部改完后仍会显式重读一次（见 upsert/delete 回调）。
    var book by remember(refreshTick) { mutableStateOf(store.load()) }
    var activeName by remember(refreshTick) { mutableStateOf(prefs.activeProfile) }
    var autoSwitch by remember(refreshTick) { mutableStateOf(prefs.profilesAutoSwitch) }

    var showNewDialog by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var newSsids by rememberSaveable { mutableStateOf("") }
    var newErrors by remember { mutableStateOf(emptyList<String>()) }

    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var deleteName by rememberSaveable { mutableStateOf("") }

    // 摘要与按钮文案是纯字符串：按方案册/资源缓存，避免每次重组都重新拼串、重新查资源。
    val summaries = remember(book.entries, context) {
        val map = HashMap<String, String>(book.entries.size)
        for (profile in book.entries) map[profile.name] = profileSummary(context, profile)
        map
    }
    val labels = remember(context) {
        ProfileLabels(
            active = context.getString(R.string.profile_badge_active),
            auto = context.getString(R.string.profile_badge_auto),
            apply = context.getString(R.string.profile_action_apply),
            delete = context.getString(R.string.profile_action_delete),
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingRow(
            title = stringResource(R.string.profile_auto_switch),
            subtitle = stringResource(R.string.profile_auto_switch_hint),
            trailing = {
                Switch(
                    checked = autoSwitch,
                    onCheckedChange = { checked ->
                        autoSwitch = checked
                        prefs.profilesAutoSwitch = checked
                    },
                )
            },
        )
        ThinDivider()

        // 列表增删时让高度平滑过渡，避免方案多时整页跳一下。
        Column(modifier = Modifier.animateContentSize()) {
            if (book.entries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.profile_empty), style = MaterialTheme.typography.titleMedium)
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
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (profile in book.entries) {
                        ProfileItem(
                            profile = profile,
                            summary = summaries[profile.name].orEmpty(),
                            labels = labels,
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
                                    Toast.makeText(
                                        context,
                                        R.string.profile_toast_apply_failed,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            onDelete = {
                                deleteName = profile.name
                                showDeleteDialog = true
                            },
                        )
                    }
                }
            }
        }

        ThinDivider()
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
                .padding(vertical = 8.dp)
                .height(44.dp),
        ) { Text(stringResource(R.string.profile_action_new)) }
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
                    // 方案会同时快照「当前运营商」：宿舍走 @yd、校园内无后缀，切换方案自动带上。
                    Text(
                        text = stringResource(
                            R.string.profile_new_suffix,
                            suffixLabel(context, prefs.suffix),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        onChanged()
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
                        onChanged()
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
 * 与配置页共用同一套分组/卡片/设置行组件，避免两处样式漂移。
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsGroup(
            title = stringResource(R.string.profile_title),
            footnote = stringResource(R.string.profile_intro),
        ) {
            ProfilesCard(onApplied = {}, onGoConfig = onGoConfig)
        }
    }
}

/** 方案条目：灰底小卡里放名称/徽标/摘要/两个行内操作。摘要与按钮文案由外层缓存传入。 */
@Composable
private fun ProfileItem(
    profile: Profile,
    summary: String,
    labels: ProfileLabels,
    active: Boolean,
    onApply: () -> Unit,
    onDelete: () -> Unit,
) {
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
                if (active) Pill(labels.active, PillTone.Success)
                if (profile.matchSsids.isNotEmpty()) Pill(labels.auto, PillTone.Info)
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(labels.apply, PillTone.Info, onApply)
                PillButton(labels.delete, PillTone.Danger, onDelete)
            }
        }
    }
}

/**
 * 方案摘要。抽成普通函数（非 composable），这样外层能在 remember(entries) 里一次算好，
 * 不用每次重组都重新拼串。
 */
private fun profileSummary(context: Context, profile: Profile): String {
    val values = profile.values
    val gateway = context.getString(
        R.string.profile_summary_gateway,
        values.gateway.ifBlank { Prefs.DEFAULT_GATEWAY },
    )
    val interval = context.getString(R.string.profile_summary_interval, values.intervalMinutes)
    // 方案现在会带运营商后缀：宿舍 @yd、校园内无后缀（校园用户）。
    val suffix = if (values.suffix.isEmpty()) {
        context.getString(R.string.profile_suffix_campus)
    } else {
        values.suffix
    }
    val suffixText = context.getString(R.string.profile_summary_suffix, suffix)
    val guard = context.getString(
        if (values.guardEnabled) R.string.profile_summary_guard_on else R.string.profile_summary_guard_off,
    )
    val ssids = if (profile.matchSsids.isEmpty()) {
        context.getString(R.string.profile_summary_no_ssid)
    } else {
        context.getString(R.string.profile_summary_ssids, profile.matchSsids.size)
    }
    return listOf(gateway, interval, suffixText, guard, ssids).joinToString(" · ")
}

/** 方案卡片里固定出现的徽标 / 按钮文案，取一次给所有条目复用。 */
private data class ProfileLabels(
    val active: String,
    val auto: String,
    val apply: String,
    val delete: String,
)

/** Wi-Fi 白名单输入：逗号（含中文逗号）分隔，空项丢弃。 */
private fun parseSsidList(raw: String): List<String> =
    raw.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() }
