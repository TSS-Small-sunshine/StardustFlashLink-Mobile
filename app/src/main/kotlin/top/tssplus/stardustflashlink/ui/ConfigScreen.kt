package top.tssplus.stardustflashlink.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.AccountSuffix
import top.tssplus.stardustflashlink.data.ConfigIO
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.data.TestConnection
import top.tssplus.stardustflashlink.service.KeepAliveService

/**
 * 配置页：对齐 PC 配置页的信息架构，视觉走移动端设计语言（浅灰底 + 纯白大圆角卡片）。
 *
 * 卡片顺序照 PC：配置方案 → 账户与登录 → 认证服务器 → 自动化 → 说明。
 * 密码框初始为空表示「不修改」：读回明文再展示只多一次泄露面，保存时只有真正输入过才覆盖。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf(prefs.account) }
    var suffix by remember { mutableStateOf(AccountSuffix.normalize(prefs.suffix)) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var gateway by remember { mutableStateOf(prefs.gateway.ifBlank { Prefs.DEFAULT_GATEWAY }) }
    var intervalText by remember { mutableStateOf(prefs.intervalMinutes.toString()) }
    var guardEnabled by remember { mutableStateOf(prefs.guardEnabled) }
    var guardSsids by remember { mutableStateOf(prefs.guardSsids) }
    var guardSubnets by remember { mutableStateOf(prefs.guardSubnets) }
    var mobileTerminal by remember { mutableStateOf(prefs.terminalType != Prefs.TERMINAL_PC) }
    var keepAlive by remember { mutableStateOf(prefs.keepAliveEnabled) }
    var autoStart by remember { mutableStateOf(prefs.autoStartOnBoot) }

    var testing by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importErrors by remember { mutableStateOf(emptyList<String>()) }
    var showImportErrors by rememberSaveable { mutableStateOf(false) }
    // 导入会替换方案册，方案卡片靠这个计数重读。
    var profilesVersion by remember { mutableStateOf(0) }
    var testResultMessage by rememberSaveable { mutableStateOf("") }
    var showTestResult by rememberSaveable { mutableStateOf(false) }

    val intervalValue = intervalText.trim().toIntOrNull()
    val gatewayInvalid = gateway.isBlank()
    val intervalInvalid = intervalValue == null ||
        intervalValue < Prefs.MIN_INTERVAL_MINUTES || intervalValue > Prefs.MAX_INTERVAL_MINUTES
    val subnetsInvalid = !isSubnetListValid(guardSubnets)
    val hasErrors = gatewayInvalid || intervalInvalid || subnetsInvalid
    // 协程里不能调 stringResource，进来时先把兜底文案解析好。
    val testFallbackMessage = stringResource(R.string.cfg_test_failed_generic)

    // 方案只快照位置字段；应用方案后要把表单同步到新 Prefs，否则界面还显示旧值。
    fun syncFormFromPrefs() {
        gateway = prefs.gateway.ifBlank { Prefs.DEFAULT_GATEWAY }
        intervalText = prefs.intervalMinutes.toString()
        guardEnabled = prefs.guardEnabled
        guardSsids = prefs.guardSsids
        guardSubnets = prefs.guardSubnets
    }

    // 导入会改几乎所有字段（密码除外），表单必须整体重读，否则点保存会把刚导入的值又覆盖回去。
    fun syncAllFromPrefs() {
        account = prefs.account
        suffix = AccountSuffix.normalize(prefs.suffix)
        mobileTerminal = prefs.terminalType != Prefs.TERMINAL_PC
        keepAlive = prefs.keepAliveEnabled
        autoStart = prefs.autoStartOnBoot
        syncFormFromPrefs()
    }

    // SAF 选路径/选文件；真正的读写都在 IO 线程，异常一律转成 Toast，不让配置页闪退。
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
                        val errors = runCatching { ConfigIO(context).importJson(rawText) }
                            .getOrElse { error -> listOf(error.message ?: "") }
                        if (errors.isEmpty()) {
                            syncAllFromPrefs()
                            profilesVersion++
                            Toast.makeText(context, R.string.cfg_import_ok, Toast.LENGTH_SHORT).show()
                            onSaved()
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.tab_config))

        // ① 配置方案：对标 PC 配置页第一段，方案只存位置相关设置。
        ProfilesCard(
            onApplied = { syncFormFromPrefs() },
            onGoConfig = null,
            refreshTick = profilesVersion,
        )

        // ② 账户与登录密码。
        SectionCard(
            title = stringResource(R.string.cfg_section_account),
            icon = Icons.Default.Person,
            // badge 跟着药丸选择实时变，用户不用保存就能确认后缀选对了。
            badge = suffixLabel(suffix),
        ) {
            OutlinedTextField(
                value = account,
                onValueChange = { account = it },
                label = { Text(stringResource(R.string.label_account)) },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.cfg_hint_account_only)) },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.cfg_label_suffix),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // ALLOWED 的顺序来自 core；一行两个药丸，窄屏也不溢出。
            val suffixOptions = AccountSuffix.ALLOWED
            val suffixLabels = ArrayList<String>(suffixOptions.size)
            for (option in suffixOptions) suffixLabels.add(suffixLabel(option))
            val suffixIndex = suffixOptions.indexOf(suffix)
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
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // ③ 认证服务器。
        SectionCard(
            title = stringResource(R.string.cfg_section_network),
            icon = Icons.Default.Settings,
        ) {
            OutlinedTextField(
                value = gateway,
                onValueChange = { gateway = it },
                label = { Text(stringResource(R.string.label_gateway)) },
                singleLine = true,
                isError = gatewayInvalid,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            if (gatewayInvalid) FieldError(stringResource(R.string.cfg_err_gateway))
        }

        // ④ 自动化：间隔、守卫、终端类型、常驻、自启。
        SectionCard(
            title = stringResource(R.string.cfg_section_runtime),
            icon = Icons.Default.Refresh,
        ) {
            OutlinedTextField(
                value = intervalText,
                onValueChange = { raw -> intervalText = raw.filter { it.isDigit() } },
                label = { Text(stringResource(R.string.cfg_label_interval)) },
                singleLine = true,
                isError = intervalInvalid,
                supportingText = { Text(stringResource(R.string.cfg_hint_interval)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            if (intervalInvalid) FieldError(stringResource(R.string.cfg_err_interval))

            SettingsSwitchRow(
                title = stringResource(R.string.cfg_label_guard),
                checked = guardEnabled,
                onCheckedChange = { guardEnabled = it },
            )
            OutlinedTextField(
                value = guardSsids,
                onValueChange = { guardSsids = it },
                label = { Text(stringResource(R.string.cfg_label_guard_ssids)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = guardSubnets,
                onValueChange = { guardSubnets = it },
                label = { Text(stringResource(R.string.cfg_label_guard_subnets)) },
                singleLine = true,
                isError = subnetsInvalid,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            if (subnetsInvalid) FieldError(stringResource(R.string.cfg_err_subnet))
            Text(
                text = stringResource(R.string.cfg_hint_guard_failopen),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = stringResource(R.string.label_terminal_type),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SegmentedRow(
                options = listOf(
                    stringResource(R.string.terminal_mobile),
                    stringResource(R.string.terminal_pc),
                ),
                selectedIndex = if (mobileTerminal) 0 else 1,
                onSelect = { mobileTerminal = it == 0 },
            )

            SettingsSwitchRow(
                title = stringResource(R.string.label_keep_alive),
                checked = keepAlive,
                onCheckedChange = { keepAlive = it },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.label_auto_start),
                checked = autoStart,
                onCheckedChange = { autoStart = it },
            )
        }

        // ⑤ 备份与恢复：JSON 交换（不含密码），走 SAF 让用户选位置/文件。
        SectionCard(
            title = stringResource(R.string.cfg_section_backup),
            icon = Icons.Default.Share,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { exportLauncher.launch("stardustflashlink-config.json") },
                    enabled = !exporting && !importing,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) { Text(stringResource(R.string.cfg_action_export), maxLines = 1) }
                Button(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = !exporting && !importing,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) { Text(stringResource(R.string.cfg_action_import), maxLines = 1) }
            }
            Text(
                text = stringResource(R.string.cfg_backup_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ⑥ 底部说明。
        SectionCard(
            title = stringResource(R.string.cfg_section_notes),
            icon = Icons.Default.Info,
        ) {
            NoteLine(stringResource(R.string.cfg_test_no_save_note))
            NoteLine(stringResource(R.string.config_note_password))
            NoteLine(stringResource(R.string.config_note_rest))
            NoteLine(stringResource(R.string.cfg_note_suffix))
        }

        Button(
            onClick = {
                if (hasErrors) {
                    Toast.makeText(context, R.string.cfg_toast_fix_errors, Toast.LENGTH_SHORT).show()
                } else {
                    prefs.gateway = gateway.trim()
                    prefs.account = account.trim()
                    // 留空 = 不修改：只有输入过才覆盖已存密码。
                    if (password.isNotEmpty()) prefs.password = password
                    prefs.suffix = AccountSuffix.normalize(suffix)
                    prefs.intervalMinutes = intervalValue ?: Prefs.DEFAULT_INTERVAL_MINUTES
                    prefs.terminalType = if (mobileTerminal) Prefs.TERMINAL_MOBILE else Prefs.TERMINAL_PC
                    prefs.guardEnabled = guardEnabled
                    prefs.guardSsids = guardSsids.trim()
                    prefs.guardSubnets = guardSubnets.trim()
                    prefs.keepAliveEnabled = keepAlive
                    prefs.autoStartOnBoot = autoStart
                    // 保存即生效：常驻开关驱动服务；网关/凭据等变化让在跑的服务放弃当前等待、立刻重试一轮。
                    // 个别 OEM 会拒绝后台启动前台服务，失败也不影响配置已落盘。
                    runCatching {
                        if (keepAlive && prefs.isConfigured) {
                            KeepAliveService.ensureRunning(context)
                            KeepAliveService.retryNow(context)
                        } else if (!keepAlive) {
                            KeepAliveService.stop(context)
                        }
                    }
                    Toast.makeText(context, R.string.toast_saved, Toast.LENGTH_SHORT).show()
                    onSaved()
                }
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
                                gateway.trim(),
                                account.trim(),
                                password.ifBlank { prefs.password },
                                AccountSuffix.normalize(suffix),
                                if (mobileTerminal) Prefs.TERMINAL_MOBILE else Prefs.TERMINAL_PC,
                            )
                        }
                        testing = false
                        testResultMessage = outcome.fold(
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

        Text(
            text = stringResource(R.string.profile_snapshot_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    if (showTestResult) {
        AlertDialog(
            onDismissRequest = { showTestResult = false },
            title = { Text(stringResource(R.string.cfg_test_dialog_title)) },
            text = { Text(testResultMessage) },
            confirmButton = {
                TextButton(onClick = { showTestResult = false }) {
                    Text(stringResource(R.string.cfg_action_ok))
                }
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

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    badge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        // 参照设计是无阴影纯色卡片；默认 1dp 抬升会脏掉浅灰底。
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (badge != null) Pill(badge, PillTone.Info)
            }
            content()
        }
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
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = options[index],
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

/** 设置行：56dp 行高，标题左、开关右。 */
@Composable
private fun SettingsSwitchRow(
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

/** 字段下方 12sp 红色校验文案。 */
@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun NoteLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 运营商后缀的展示名；未知值按「校园用户」兜底。 */
@Composable
private fun suffixLabel(suffix: String): String = when (suffix) {
    "@yd" -> stringResource(R.string.cfg_suffix_mobile)
    "@dx" -> stringResource(R.string.cfg_suffix_telecom)
    "@lt" -> stringResource(R.string.cfg_suffix_unicom)
    else -> stringResource(R.string.cfg_suffix_school)
}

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
