package top.tssplus.stardustflashlink.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.AccountSuffix
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.data.ConfigIO
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.data.ProfileStore
import top.tssplus.stardustflashlink.data.TestConnection
import top.tssplus.stardustflashlink.service.KeepAliveService

/** 配置 tab 的页面栈：索引页 + 9 个独立子页（不引 navigation，一个枚举就够）。 */
private enum class ConfigPage {
    Index, Account, Server, Interval, Guard, Terminal, Profile, Appearance, KeepAlive, Backup,
}

/**
 * 配置页：对标 FlClash「工具 / 设置」—— 打开是设置索引，点行进独立子页，返回统一回索引。
 *
 * 保存语义：账户子页要「保存配置」；其余子页改动即写 Prefs 并 onSaved()（立即生效）；
 * 方案子页应用方案后回索引；导入成功也回索引。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    // 索引副标题的刷新计数：任何子页改了 Prefs 都 ++，索引页 remember(refreshTick) 重读。
    var refreshTick by remember { mutableStateOf(0) }
    var page by rememberSaveable { mutableStateOf(ConfigPage.Index) }

    // 子页写 Prefs 后的统一出口：本地刷新置数 + 通知外层（状态页 configVersion）。
    fun notifyChanged() {
        refreshTick++
        onSaved()
    }

    BackHandler(enabled = page != ConfigPage.Index) { page = ConfigPage.Index }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (page == ConfigPage.Index) {
            SettingsIndexPage(
                prefs = prefs,
                refreshTick = refreshTick,
                onOpen = { target -> page = target },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SubpageHeader(title = pageTitle(page), onBack = { page = ConfigPage.Index })
                when (page) {
                    ConfigPage.Account -> AccountPage(
                        prefs = prefs,
                        onDone = {
                            notifyChanged()
                            page = ConfigPage.Index
                        },
                    )

                    ConfigPage.Server -> ServerPage(prefs = prefs, onChanged = { notifyChanged() })

                    ConfigPage.Interval -> IntervalPage(prefs = prefs, onChanged = { notifyChanged() })

                    ConfigPage.Guard -> GuardPage(prefs = prefs, onChanged = { notifyChanged() })

                    ConfigPage.Terminal -> TerminalPage(prefs = prefs, onChanged = { notifyChanged() })

                    ConfigPage.Profile -> ProfilePage(
                        refreshTick = refreshTick,
                        onChanged = { notifyChanged() },
                        onDone = {
                            notifyChanged()
                            page = ConfigPage.Index
                        },
                    )

                    ConfigPage.Appearance -> AppearancePage(prefs = prefs, onChanged = { notifyChanged() })

                    ConfigPage.KeepAlive -> KeepAlivePage(prefs = prefs, onChanged = { notifyChanged() })

                    ConfigPage.Backup -> BackupPage(
                        onImported = {
                            notifyChanged()
                            page = ConfigPage.Index
                        },
                    )

                    ConfigPage.Index -> Unit
                }
            }
        }
    }
}

@Composable
private fun pageTitle(page: ConfigPage): String = when (page) {
    ConfigPage.Account -> stringResource(R.string.cfg_section_account)
    ConfigPage.Server -> stringResource(R.string.cfg_section_network)
    ConfigPage.Interval -> stringResource(R.string.cfg_page_interval)
    ConfigPage.Guard -> stringResource(R.string.cfg_page_guard)
    ConfigPage.Terminal -> stringResource(R.string.label_terminal_type)
    ConfigPage.Profile -> stringResource(R.string.profile_title)
    ConfigPage.Appearance -> stringResource(R.string.cfg_page_appearance)
    ConfigPage.KeepAlive -> stringResource(R.string.cfg_page_keepalive)
    ConfigPage.Backup -> stringResource(R.string.cfg_section_backup)
    ConfigPage.Index -> stringResource(R.string.cfg_title_settings)
}

/** 子页顶部：44dp 圆形返回键 + 页面标题（与关于/免责声明页同一套样式）。 */
@Composable
private fun SubpageHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 与关于/免责声明页的返回键同款：44dp 圆底 + 22dp ArrowBack。
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(text = title, style = MaterialTheme.typography.titleLarge)
    }
}

// ---------------------------------------------------------------------------
// 索引页
// ---------------------------------------------------------------------------

@Composable
private fun SettingsIndexPage(
    prefs: Prefs,
    refreshTick: Int,
    onOpen: (ConfigPage) -> Unit,
) {
    val context = LocalContext.current
    // 副标题必须读「当前 Prefs」：任何子页保存/应用方案/导入后 refreshTick++ 触发重读。
    val subtitles = remember(refreshTick, context) { buildIndexSubtitles(context, prefs) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PageTitle(stringResource(R.string.cfg_title_settings))

        IndexGroup(title = stringResource(R.string.cfg_group_account)) {
            IndexRow(
                icon = Icons.Default.Person,
                title = stringResource(R.string.cfg_section_account),
                subtitle = subtitles.account,
                onClick = { onOpen(ConfigPage.Account) },
            )
            IndexDivider()
            IndexRow(
                icon = Icons.Default.Settings,
                title = stringResource(R.string.cfg_section_network),
                subtitle = subtitles.server,
                onClick = { onOpen(ConfigPage.Server) },
            )
        }

        IndexGroup(title = stringResource(R.string.cfg_group_automation)) {
            IndexRow(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.cfg_page_interval),
                subtitle = subtitles.interval,
                onClick = { onOpen(ConfigPage.Interval) },
            )
            IndexDivider()
            IndexRow(
                icon = Icons.Default.Warning,
                title = stringResource(R.string.cfg_page_guard),
                subtitle = subtitles.guard,
                onClick = { onOpen(ConfigPage.Guard) },
            )
            IndexDivider()
            IndexRow(
                icon = Icons.Default.Phone,
                title = stringResource(R.string.label_terminal_type),
                subtitle = subtitles.terminal,
                onClick = { onOpen(ConfigPage.Terminal) },
            )
        }

        IndexGroup(title = stringResource(R.string.cfg_group_location)) {
            IndexRow(
                icon = Icons.Default.Star,
                title = stringResource(R.string.profile_title),
                subtitle = subtitles.profile,
                onClick = { onOpen(ConfigPage.Profile) },
            )
        }

        IndexGroup(title = stringResource(R.string.cfg_group_appearance)) {
            IndexRow(
                icon = Icons.Default.Build,
                title = stringResource(R.string.cfg_page_appearance),
                subtitle = subtitles.appearance,
                onClick = { onOpen(ConfigPage.Appearance) },
            )
        }

        IndexGroup(title = stringResource(R.string.cfg_group_keepalive)) {
            IndexRow(
                icon = Icons.Default.Notifications,
                title = stringResource(R.string.cfg_page_keepalive),
                subtitle = subtitles.keepAlive,
                onClick = { onOpen(ConfigPage.KeepAlive) },
            )
        }

        IndexGroup(title = stringResource(R.string.cfg_group_data)) {
            IndexRow(
                icon = Icons.Default.Share,
                title = stringResource(R.string.cfg_section_backup),
                subtitle = subtitles.backup,
                onClick = { onOpen(ConfigPage.Backup) },
            )
        }
    }
}

@Composable
private fun IndexGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupHeader(title)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            // 参照设计是无阴影纯色卡片；默认 1dp 抬升会脏掉背景。
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column { content() }
        }
    }
}

/** 索引行：40dp 圆角图标底 + 17sp 标题 + 当前值副标题 + chevron，行高 64dp。 */
@Composable
private fun IndexRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 索引行分隔线：左缩进到「图标 40dp + 间距」之后，和参照设计的细线一致。 */
@Composable
private fun IndexDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 68.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

private data class IndexSubtitles(
    val account: String,
    val server: String,
    val interval: String,
    val guard: String,
    val terminal: String,
    val profile: String,
    val appearance: String,
    val keepAlive: String,
    val backup: String,
)

/** 索引副标题：全部取当前 Prefs 值（方案数量 + 当前方案名要读 ProfileStore）。 */
private fun buildIndexSubtitles(context: Context, prefs: Prefs): IndexSubtitles {
    val account = if (prefs.account.isEmpty()) {
        context.getString(R.string.cfg_index_account_unset)
    } else {
        context.getString(
            R.string.cfg_index_account,
            SecretScrubber.maskAccount(prefs.account) + prefs.suffix,
        )
    }
    val server = prefs.gateway.ifBlank { context.getString(R.string.cfg_index_server_unset) }
    val interval = context.getString(R.string.cfg_index_interval, prefs.intervalMinutes)
    val guard = if (prefs.guardEnabled) {
        context.getString(
            R.string.cfg_index_guard_on,
            prefs.ssidList().size + prefs.subnetList().size,
        )
    } else {
        context.getString(R.string.cfg_index_guard_off)
    }
    val terminal = context.getString(
        if (prefs.terminalType == Prefs.TERMINAL_PC) R.string.terminal_pc else R.string.terminal_mobile,
    )
    val book = ProfileStore(context.applicationContext).load()
    val profile = when {
        book.entries.isEmpty() -> context.getString(R.string.cfg_index_profile_empty)
        prefs.activeProfile.isNotEmpty() -> context.getString(
            R.string.cfg_index_profile_active,
            prefs.activeProfile,
            book.entries.size,
        )
        else -> context.getString(R.string.cfg_index_profile_count, book.entries.size)
    }
    val appearance = context.getString(
        R.string.cfg_index_appearance,
        themeLabel(context, prefs.themeMode),
        navLabel(context, prefs.navStyle),
        animationLabel(context, prefs.cardAnimation),
    )
    val on = context.getString(R.string.cfg_on)
    val off = context.getString(R.string.cfg_off)
    val keepAlive = context.getString(
        R.string.cfg_index_keepalive,
        if (prefs.keepAliveEnabled) on else off,
        if (prefs.autoStartOnBoot) on else off,
    )
    val backup = context.getString(R.string.cfg_index_backup)
    return IndexSubtitles(
        account = account,
        server = server,
        interval = interval,
        guard = guard,
        terminal = terminal,
        profile = profile,
        appearance = appearance,
        keepAlive = keepAlive,
        backup = backup,
    )
}

/** 页面底部的小字说明（12sp 灰）。 */
@Composable
private fun PageNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

// ---------------------------------------------------------------------------
// 子页 A：账户与登录密码（保存语义，不即时）
// ---------------------------------------------------------------------------

@Composable
private fun AccountPage(prefs: Prefs, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf(prefs.account) }
    var suffix by remember { mutableStateOf(AccountSuffix.normalize(prefs.suffix)) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testMessage by rememberSaveable { mutableStateOf("") }
    var showTestResult by rememberSaveable { mutableStateOf(false) }

    val suffixOptions = AccountSuffix.ALLOWED
    val suffixLabels = remember(context) { suffixOptions.map { suffixLabel(context, it) } }
    val suffixIndex = suffixOptions.indexOf(suffix)
    val testFallbackMessage = remember(context) { context.getString(R.string.cfg_test_failed_generic) }

    SettingsGroup(showHeader = false) {
        OutlinedTextField(
            value = account,
            onValueChange = { account = it },
            label = { Text(stringResource(R.string.label_account)) },
            singleLine = true,
            supportingText = { Text(stringResource(R.string.cfg_hint_account_only)) },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
        ThinDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.cfg_label_suffix),
                style = MaterialTheme.typography.titleMedium,
            )
            // ALLOWED 的顺序来自 core；一行两个药丸，窄屏也不溢出。
            for (rowStart in 0 until suffixOptions.size step 2) {
                val rowEnd = minOf(rowStart + 2, suffixOptions.size)
                SegmentedRow(
                    options = suffixLabels.subList(rowStart, rowEnd),
                    selectedIndex = if (suffixIndex in rowStart until rowEnd) suffixIndex - rowStart else -1,
                    onSelect = { local -> suffix = AccountSuffix.normalize(suffixOptions[rowStart + local]) },
                )
            }
            Text(
                text = stringResource(R.string.cfg_hint_suffix),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.cfg_hint_suffix_profiles),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ThinDivider()
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.label_password)) },
            placeholder = { Text(stringResource(R.string.cfg_hint_password_blank)) },
            singleLine = true,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                    Text(stringResource(if (passwordVisible) R.string.action_hide else R.string.action_show))
                }
            },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
    }

    Button(
        onClick = {
            prefs.account = account.trim()
            // 留空 = 不修改：只有输入过才覆盖已存密码。
            if (password.isNotEmpty()) prefs.password = password
            prefs.suffix = AccountSuffix.normalize(suffix)
            // 凭据变化让在跑的服务放弃等待、立刻重试一轮；常驻开关在保活页。
            runCatching {
                if (prefs.keepAliveEnabled && prefs.isConfigured) {
                    KeepAliveService.ensureRunning(context)
                    KeepAliveService.retryNow(context)
                }
            }
            Toast.makeText(context, R.string.toast_saved, Toast.LENGTH_SHORT).show()
            onDone()
        },
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) { Text(stringResource(R.string.action_save)) }

    OutlinedButton(
        onClick = {
            if (!testing) {
                testing = true
                scope.launch {
                    // 测试用表单当前值，不落盘；按 PC 规则也不写业务日志。
                    val outcome = runCatching {
                        TestConnection.run(
                            context,
                            prefs.gateway.trim(),
                            account.trim(),
                            password.ifBlank { prefs.password },
                            AccountSuffix.normalize(suffix),
                            prefs.terminalType,
                        )
                    }
                    testing = false
                    testMessage = outcome.fold(
                        onSuccess = { result -> result.message.ifBlank { testFallbackMessage } },
                        onFailure = { error ->
                            error.message?.ifBlank { testFallbackMessage } ?: testFallbackMessage
                        },
                    )
                    showTestResult = true
                }
            }
        },
        enabled = !testing,
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Text(stringResource(if (testing) R.string.cfg_action_testing else R.string.cfg_action_test))
    }

    PageNote(stringResource(R.string.cfg_test_no_save_note))
    PageNote(stringResource(R.string.config_note_password))
    PageNote(stringResource(R.string.config_note_rest))

    if (showTestResult) {
        AlertDialog(
            onDismissRequest = { showTestResult = false },
            title = { Text(stringResource(R.string.cfg_test_dialog_title)) },
            text = { Text(testMessage) },
            confirmButton = {
                TextButton(onClick = { showTestResult = false }) {
                    Text(stringResource(R.string.cfg_action_ok))
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 子页 B：认证服务器（即时）
// ---------------------------------------------------------------------------

@Composable
private fun ServerPage(prefs: Prefs, onChanged: () -> Unit) {
    var gateway by remember { mutableStateOf(prefs.gateway.ifBlank { Prefs.DEFAULT_GATEWAY }) }
    val gatewayInvalid = gateway.isBlank()

    SettingsGroup(showHeader = false) {
        OutlinedTextField(
            value = gateway,
            onValueChange = { text ->
                gateway = text
                // 改动即生效；清空重输的中间态不写盘，避免把网关存成空串。
                val trimmed = text.trim()
                if (trimmed.isNotEmpty()) {
                    prefs.gateway = trimmed
                    onChanged()
                }
            },
            label = { Text(stringResource(R.string.label_gateway)) },
            singleLine = true,
            isError = gatewayInvalid,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
        if (gatewayInvalid) FieldError(stringResource(R.string.cfg_err_gateway))
    }
    PageNote(stringResource(R.string.cfg_note_instant))
}

// ---------------------------------------------------------------------------
// 子页 C：检查间隔与巡检（即时）
// ---------------------------------------------------------------------------

@Composable
private fun IntervalPage(prefs: Prefs, onChanged: () -> Unit) {
    var intervalText by remember { mutableStateOf(prefs.intervalMinutes.toString()) }
    val intervalValue = intervalText.trim().toIntOrNull()
    val invalid = intervalValue == null ||
        intervalValue < Prefs.MIN_INTERVAL_MINUTES || intervalValue > Prefs.MAX_INTERVAL_MINUTES

    SettingsGroup(showHeader = false) {
        SettingRow(
            title = stringResource(R.string.cfg_label_interval),
            subtitle = stringResource(R.string.cfg_hint_interval),
            trailing = {
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        intervalText = digits
                        val value = digits.toIntOrNull()
                        if (value != null && value in Prefs.MIN_INTERVAL_MINUTES..Prefs.MAX_INTERVAL_MINUTES) {
                            prefs.intervalMinutes = value
                            onChanged()
                        }
                    },
                    singleLine = true,
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.width(96.dp),
                )
            },
        )
        if (invalid) FieldError(stringResource(R.string.cfg_err_interval))
    }
    PageNote(stringResource(R.string.cfg_note_instant))
}

// ---------------------------------------------------------------------------
// 子页 D：网络位置守卫（即时）
// ---------------------------------------------------------------------------

@Composable
private fun GuardPage(prefs: Prefs, onChanged: () -> Unit) {
    var guardEnabled by remember { mutableStateOf(prefs.guardEnabled) }
    var guardSsids by remember { mutableStateOf(prefs.guardSsids) }
    var guardSubnets by remember { mutableStateOf(prefs.guardSubnets) }
    val subnetsInvalid = guardEnabled && !isSubnetListValid(guardSubnets)

    SettingsGroup(showHeader = false) {
        SettingRow(
            title = stringResource(R.string.cfg_label_guard),
            subtitle = stringResource(R.string.cfg_hint_guard_failopen),
            trailing = {
                Switch(
                    checked = guardEnabled,
                    onCheckedChange = { checked ->
                        guardEnabled = checked
                        prefs.guardEnabled = checked
                        onChanged()
                    },
                )
            },
        )
        // 白名单跟着守卫开关展开/收起；animateContentSize 让高度平滑过渡。
        Column(modifier = Modifier.animateContentSize()) {
            if (guardEnabled) {
                ThinDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = guardSsids,
                        onValueChange = { text ->
                            guardSsids = text
                            prefs.guardSsids = text.trim()
                            onChanged()
                        },
                        label = { Text(stringResource(R.string.cfg_label_guard_ssids)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = guardSubnets,
                        onValueChange = { text ->
                            guardSubnets = text
                            prefs.guardSubnets = text.trim()
                            onChanged()
                        },
                        label = { Text(stringResource(R.string.cfg_label_guard_subnets)) },
                        singleLine = true,
                        isError = subnetsInvalid,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (subnetsInvalid) FieldError(stringResource(R.string.cfg_err_subnet))
                }
            }
        }
    }
    PageNote(stringResource(R.string.cfg_note_instant))
}

// ---------------------------------------------------------------------------
// 子页 E：终端类型（即时）
// ---------------------------------------------------------------------------

@Composable
private fun TerminalPage(prefs: Prefs, onChanged: () -> Unit) {
    val context = LocalContext.current
    var mobileTerminal by remember { mutableStateOf(prefs.terminalType != Prefs.TERMINAL_PC) }
    val terminalLabels = remember(context) {
        listOf(
            context.getString(R.string.terminal_mobile),
            context.getString(R.string.terminal_pc),
        )
    }
    SettingsGroup(showHeader = false) {
        ChoiceBlock(
            title = stringResource(R.string.label_terminal_type),
            options = terminalLabels,
            selectedIndex = if (mobileTerminal) 0 else 1,
            onSelect = { index ->
                mobileTerminal = index == 0
                prefs.terminalType = if (index == 0) Prefs.TERMINAL_MOBILE else Prefs.TERMINAL_PC
                onChanged()
            },
        )
    }
    PageNote(stringResource(R.string.cfg_note_instant))
}

// ---------------------------------------------------------------------------
// 子页 F：配置方案（现有方案卡；应用后回索引）
// ---------------------------------------------------------------------------

@Composable
private fun ProfilePage(
    refreshTick: Int,
    onChanged: () -> Unit,
    onDone: () -> Unit,
) {
    SettingsGroup(
        showHeader = false,
        footnote = stringResource(R.string.profile_intro),
    ) {
        ProfilesCard(
            onApplied = onDone,
            refreshTick = refreshTick,
            onChanged = onChanged,
        )
    }
}

// ---------------------------------------------------------------------------
// 子页 G：主题与外观（即时）
// ---------------------------------------------------------------------------

@Composable
private fun AppearancePage(prefs: Prefs, onChanged: () -> Unit) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(prefs.themeMode) }
    var navStyle by remember { mutableStateOf(prefs.navStyle) }
    var cardAnimation by remember { mutableStateOf(prefs.cardAnimation) }

    // 标签顺序与 Prefs 里的列表常量一一对应（THEME_MODES / NAV_STYLES / ANIMATIONS）。
    val themeLabels = remember(context) { Prefs.THEME_MODES.map { themeLabel(context, it) } }
    val navLabels = remember(context) { Prefs.NAV_STYLES.map { navLabel(context, it) } }
    val animationLabels = remember(context) { Prefs.ANIMATIONS.map { animationLabel(context, it) } }

    SettingsGroup(showHeader = false) {
        ChoiceBlock(
            title = stringResource(R.string.cfg_label_theme),
            options = themeLabels,
            selectedIndex = Prefs.THEME_MODES.indexOf(themeMode),
            onSelect = { index ->
                val value = Prefs.THEME_MODES.getOrElse(index) { Prefs.THEME_SYSTEM }
                themeMode = value
                prefs.themeMode = value
                onChanged()
            },
        )
        ThinDivider()
        ChoiceBlock(
            title = stringResource(R.string.cfg_label_nav_style),
            options = navLabels,
            selectedIndex = Prefs.NAV_STYLES.indexOf(navStyle),
            onSelect = { index ->
                val value = Prefs.NAV_STYLES.getOrElse(index) { Prefs.NAV_FLOATING }
                navStyle = value
                prefs.navStyle = value
                onChanged()
            },
        )
        ThinDivider()
        ChoiceBlock(
            title = stringResource(R.string.cfg_label_card_animation),
            options = animationLabels,
            selectedIndex = Prefs.ANIMATIONS.indexOf(cardAnimation),
            onSelect = { index ->
                val value = Prefs.ANIMATIONS.getOrElse(index) { Prefs.ANIMATION_FADE }
                cardAnimation = value
                prefs.cardAnimation = value
                onChanged()
            },
        )
    }
    PageNote(stringResource(R.string.cfg_note_instant))
}

// ---------------------------------------------------------------------------
// 子页 H：常驻与自启（即时）
// ---------------------------------------------------------------------------

@Composable
private fun KeepAlivePage(prefs: Prefs, onChanged: () -> Unit) {
    val context = LocalContext.current
    var keepAlive by remember { mutableStateOf(prefs.keepAliveEnabled) }
    var autoStart by remember { mutableStateOf(prefs.autoStartOnBoot) }

    SettingsGroup(showHeader = false) {
        SettingRow(
            title = stringResource(R.string.label_keep_alive),
            subtitle = stringResource(R.string.cfg_hint_keepalive_service),
            trailing = {
                Switch(
                    checked = keepAlive,
                    onCheckedChange = { checked ->
                        keepAlive = checked
                        prefs.keepAliveEnabled = checked
                        // 常驻开关本身就是「服务该不该跑」的意图：开则确保在跑并重试，关则停。
                        runCatching {
                            if (checked && prefs.isConfigured) {
                                KeepAliveService.ensureRunning(context)
                                KeepAliveService.retryNow(context)
                            } else if (!checked) {
                                KeepAliveService.stop(context)
                            }
                        }
                        onChanged()
                    },
                )
            },
        )
        ThinDivider()
        SettingRow(
            title = stringResource(R.string.label_auto_start),
            subtitle = stringResource(R.string.cfg_hint_auto_start),
            trailing = {
                Switch(
                    checked = autoStart,
                    onCheckedChange = { checked ->
                        autoStart = checked
                        prefs.autoStartOnBoot = checked
                        onChanged()
                    },
                )
            },
        )
    }
    PageNote(stringResource(R.string.cfg_note_instant))
    // HyperOS 引导入口留在状态页；这里只解释，不新增回调。
    PageNote(stringResource(R.string.cfg_note_keepalive_guide))
}

// ---------------------------------------------------------------------------
// 子页 I：备份与恢复（导出留在本页，导入成功回索引）
// ---------------------------------------------------------------------------

@Composable
private fun BackupPage(onImported: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importErrors by remember { mutableStateOf(emptyList<String>()) }
    var showImportErrors by rememberSaveable { mutableStateOf(false) }

    // SAF 选路径/选文件；真正的读写都在 IO 线程，异常一律转成 Toast，不让页面闪退。
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            exporting = true
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val json = ConfigIO(context).exportJson()
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                            writer.write(json)
                        } ?: error("openOutputStream returned null")
                    }
                }
                exporting = false
                Toast.makeText(
                    context,
                    if (result.isSuccess) R.string.cfg_export_ok else R.string.cfg_export_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val text = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                            reader.readText()
                        }
                    }
                }
                importing = false
                text.onSuccess { raw ->
                    val rawText = raw ?: ""
                    if (rawText.isBlank()) {
                        Toast.makeText(context, R.string.cfg_import_failed, Toast.LENGTH_SHORT).show()
                    } else {
                        // 解析 + 落盘也放 IO：完整校验通过才写，不能占着主线程等。
                        val errors = runCatching {
                            withContext(Dispatchers.IO) { ConfigIO(context).importJson(rawText) }
                        }.getOrElse { error -> listOf(error.message ?: "") }
                        if (errors.isEmpty()) {
                            Toast.makeText(context, R.string.cfg_import_ok, Toast.LENGTH_SHORT).show()
                            onImported()
                        } else {
                            importErrors = errors
                            showImportErrors = true
                        }
                    }
                }.onFailure {
                    Toast.makeText(context, R.string.cfg_import_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    SettingsGroup(showHeader = false, footnote = stringResource(R.string.cfg_backup_note)) {
        SettingRow(
            title = stringResource(R.string.cfg_backup_export_title),
            subtitle = stringResource(R.string.cfg_backup_export_desc),
            trailing = {
                PillButton(
                    text = stringResource(R.string.cfg_action_export),
                    tone = PillTone.Info,
                    onClick = {
                        if (!exporting && !importing) {
                            exportLauncher.launch("stardustflashlink-config.json")
                        }
                    },
                )
            },
        )
        ThinDivider()
        SettingRow(
            title = stringResource(R.string.cfg_backup_import_title),
            subtitle = stringResource(R.string.cfg_backup_import_desc),
            trailing = {
                PillButton(
                    text = stringResource(R.string.cfg_action_import),
                    tone = PillTone.Info,
                    onClick = {
                        if (!exporting && !importing) {
                            importLauncher.launch(arrayOf("*/*"))
                        }
                    },
                )
            },
        )
    }

    if (showImportErrors) {
        AlertDialog(
            onDismissRequest = { showImportErrors = false },
            title = { Text(stringResource(R.string.cfg_import_errors_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (error in importErrors.take(5)) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (importErrors.size > 5) {
                        Text(
                            text = stringResource(R.string.cfg_import_more, importErrors.size - 5),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImportErrors = false }) {
                    Text(stringResource(R.string.cfg_action_ok))
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 共享视觉原子（配置页内自绘；与状态/关于页同一套观感）
// ---------------------------------------------------------------------------

/** 分组标题：20sp Semibold 灰白，标题在卡片外、与卡片留 8dp。 */
@Composable
internal fun GroupHeader(title: String, badge: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) Pill(badge, PillTone.Neutral)
    }
}

/** 一组设置 = 卡外标题（可关）+ 一张圆角卡 + 卡下说明（可选）。 */
@Composable
internal fun SettingsGroup(
    title: String = "",
    footnote: String? = null,
    showHeader: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) GroupHeader(title)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            // 参照设计是无阴影纯色卡片；默认 1dp 抬升会脏掉背景。
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                content()
            }
        }
        if (footnote != null) {
            Text(
                text = footnote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** 设置行：56dp 行高；左 17sp 标题 + 可选 12sp 副标题，右侧控件。 */
@Composable
internal fun SettingRow(
    title: String,
    subtitle: String? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing()
    }
}

/** 行间分隔线：左右缩进由卡内 padding 提供，视觉上就是参照设计的左缩进细线。 */
@Composable
internal fun ThinDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** 选择块：标题 + 药丸分段（运营商 / 终端类型 / 外观三项共用）。 */
@Composable
private fun ChoiceBlock(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        SegmentedRow(options = options, selectedIndex = selectedIndex, onSelect = onSelect)
    }
}

/** 药丸分段选择：浅灰轨道 + 选中蓝底白字，和参照设计的分段控件一致。 */
@Composable
private fun SegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (index in options.indices) {
            PillSegment(
                text = options[index],
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
            )
        }
    }
}

/** 单个药丸：选中态底色/文字色 200ms 过渡，避免硬切。 */
@Composable
private fun RowScope.PillSegment(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "segmentContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 200),
        label = "segmentContent",
    )
    Box(
        modifier = Modifier
            .weight(1f)
            .clip(CircleShape)
            .background(container)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
        )
    }
}

/** 字段下方 12sp 红色校验文案。 */
@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

/** 运营商后缀的展示名；未知值按「校园用户」兜底。非 composable，便于缓存/复用。 */
internal fun suffixLabel(context: Context, suffix: String): String = context.getString(
    when (suffix) {
        "@yd" -> R.string.cfg_suffix_mobile
        "@dx" -> R.string.cfg_suffix_telecom
        "@lt" -> R.string.cfg_suffix_unicom
        else -> R.string.cfg_suffix_school
    },
)

private fun themeLabel(context: Context, mode: String): String = context.getString(
    when (mode) {
        Prefs.THEME_LIGHT -> R.string.cfg_theme_light
        Prefs.THEME_DARK -> R.string.cfg_theme_dark
        else -> R.string.cfg_theme_system
    },
)

private fun navLabel(context: Context, style: String): String = context.getString(
    when (style) {
        Prefs.NAV_FIXED -> R.string.cfg_nav_fixed
        else -> R.string.cfg_nav_floating
    },
)

private fun animationLabel(context: Context, animation: String): String = context.getString(
    when (animation) {
        Prefs.ANIMATION_SLIDE -> R.string.cfg_anim_slide
        else -> R.string.cfg_anim_fade
    },
)

/**
 * 网段白名单校验：只认 a.b.c.d/0..32，逗号（含中文逗号）分隔。
 * 空串视为「不限制」，与守卫的 fail-open 语义一致。
 */
private fun isSubnetListValid(raw: String): Boolean {
    val tokens = raw.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    return tokens.all { isSubnetTokenValid(it) }
}

private fun isSubnetTokenValid(token: String): Boolean {
    val slash = token.indexOf("/")
    if (slash <= 0 || slash == token.length - 1) return false
    val prefix = token.substring(slash + 1).toIntOrNull() ?: return false
    if (prefix < 0 || prefix > 32) return false
    val octets = token.substring(0, slash).split(".")
    if (octets.size != 4) return false
    return octets.all { octet ->
        if (octet.isEmpty()) return@all false
        val value = octet.toIntOrNull() ?: return@all false
        value in 0..255
    }
}
