package top.tssplus.stardustflashlink.ui

import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import top.tssplus.stardustflashlink.data.ConfigIO
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.data.TestConnection
import top.tssplus.stardustflashlink.service.KeepAliveService

/**
 * 配置页：对标 FlClash「常规」设置页 —— 分组标题在卡片外（20sp Semibold 灰白）、
 * 卡片内是 56dp 设置行（左标题 + 可选 12sp 副标题 + 右控件），说明文字放卡片下方。
 *
 * 密码框初始为空表示「不修改」；外观三项（主题 / 底栏 / 卡片动画）改完立即生效。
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
    // 外观三项：改动立即写 Prefs 并 onSaved()，不走底部保存（见外观卡的说明小字）。
    var themeMode by remember { mutableStateOf(prefs.themeMode) }
    var navStyle by remember { mutableStateOf(prefs.navStyle) }
    var cardAnimation by remember { mutableStateOf(prefs.cardAnimation) }

    var testing by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importErrors by remember { mutableStateOf(emptyList<String>()) }
    var showImportErrors by rememberSaveable { mutableStateOf(false) }
    // 导入会替换方案册，方案卡靠这个计数重读。
    var profilesVersion by remember { mutableStateOf(0) }
    var testResultMessage by rememberSaveable { mutableStateOf("") }
    var showTestResult by rememberSaveable { mutableStateOf(false) }

    val intervalValue = intervalText.trim().toIntOrNull()
    val gatewayInvalid = gateway.isBlank()
    val intervalInvalid = intervalValue == null ||
        intervalValue < Prefs.MIN_INTERVAL_MINUTES || intervalValue > Prefs.MAX_INTERVAL_MINUTES
    // 白名单输入框只在守卫开启时才可见，所以也只在开启时校验；关掉时不该被看不见的旧值挡住保存。
    val subnetsInvalid = guardEnabled && !isSubnetListValid(guardSubnets)
    val hasErrors = gatewayInvalid || intervalInvalid || subnetsInvalid

    // 每次输入都会重组整页：资源查找与文本拼接统一放 remember，别在重组里反复取。
    val suffixOptions = AccountSuffix.ALLOWED
    val suffixLabels = remember(context) { suffixOptions.map { suffixLabel(context, it) } }
    val suffixIndex = suffixOptions.indexOf(suffix)
    val terminalLabels = remember(context) {
        listOf(
            context.getString(R.string.terminal_mobile),
            context.getString(R.string.terminal_pc),
        )
    }
    // 标签顺序与 Prefs 里的列表常量一一对应（THEME_MODES / NAV_STYLES / ANIMATIONS）。
    val themeLabels = remember(context) {
        listOf(
            context.getString(R.string.cfg_theme_system),
            context.getString(R.string.cfg_theme_light),
            context.getString(R.string.cfg_theme_dark),
        )
    }
    val navLabels = remember(context) {
        listOf(
            context.getString(R.string.cfg_nav_floating),
            context.getString(R.string.cfg_nav_fixed),
        )
    }
    val animationLabels = remember(context) {
        listOf(
            context.getString(R.string.cfg_anim_fade),
            context.getString(R.string.cfg_anim_slide),
        )
    }
    val noteLines = remember(context) {
        listOf(
            context.getString(R.string.cfg_test_no_save_note),
            context.getString(R.string.profile_snapshot_note),
            context.getString(R.string.config_note_password),
            context.getString(R.string.config_note_rest),
            context.getString(R.string.cfg_note_suffix),
        )
    }
    // 协程里不能调 stringResource，进来时先把兜底文案解析好。
    val testFallbackMessage = remember(context) { context.getString(R.string.cfg_test_failed_generic) }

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
        themeMode = prefs.themeMode
        navStyle = prefs.navStyle
        cardAnimation = prefs.cardAnimation
        syncFormFromPrefs()
    }

    // 回调引用也 remember：否则每次输入重组都会给方案卡传一个新 lambda，导致整张卡跟着重组。
    val onProfileApplied: () -> Unit = remember { { syncFormFromPrefs() } }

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
                        // 解析 + 落盘也放 IO：导入失败前也要先完整校验，不能占着主线程等。
                        val errors = runCatching {
                            withContext(Dispatchers.IO) { ConfigIO(context).importJson(rawText) }
                        }.getOrElse { error -> listOf(error.message ?: "") }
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
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PageTitle(stringResource(R.string.tab_config))

        // ① 配置方案：方案只存位置相关设置，说明放卡片下方。
        SettingsGroup(
            title = stringResource(R.string.profile_title),
            footnote = stringResource(R.string.profile_intro),
        ) {
            ProfilesCard(
                onApplied = onProfileApplied,
                refreshTick = profilesVersion,
            )
        }

        // ② 账户与登录密码。
        SettingsGroup(
            title = stringResource(R.string.cfg_section_account),
            footnote = stringResource(R.string.cfg_hint_suffix),
        ) {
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

        // ③ 认证服务器。
        SettingsGroup(title = stringResource(R.string.cfg_section_network)) {
            OutlinedTextField(
                value = gateway,
                onValueChange = { gateway = it },
                label = { Text(stringResource(R.string.label_gateway)) },
                singleLine = true,
                isError = gatewayInvalid,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
            if (gatewayInvalid) {
                FieldError(stringResource(R.string.cfg_err_gateway))
            }
        }

        // ④ 自动化：间隔、守卫、终端类型、常驻、自启。
        SettingsGroup(title = stringResource(R.string.cfg_section_runtime)) {
            SettingRow(
                title = stringResource(R.string.cfg_label_interval),
                subtitle = stringResource(R.string.cfg_hint_interval),
                trailing = {
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { raw -> intervalText = raw.filter { it.isDigit() } },
                        singleLine = true,
                        isError = intervalInvalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.width(96.dp),
                    )
                },
            )
            if (intervalInvalid) {
                FieldError(stringResource(R.string.cfg_err_interval))
            }
            ThinDivider()
            SettingRow(
                title = stringResource(R.string.cfg_label_guard),
                subtitle = stringResource(R.string.cfg_hint_guard_failopen),
                trailing = {
                    Switch(checked = guardEnabled, onCheckedChange = { guardEnabled = it })
                },
            )
            // 白名单跟着守卫开关展开/收起；animateContentSize 让高度平滑过渡，不硬跳一屏。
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
                    }
                }
            }
            ThinDivider()
            ChoiceBlock(
                title = stringResource(R.string.label_terminal_type),
                options = terminalLabels,
                selectedIndex = if (mobileTerminal) 0 else 1,
                onSelect = { mobileTerminal = it == 0 },
            )
            ThinDivider()
            SettingRow(
                title = stringResource(R.string.label_keep_alive),
                trailing = {
                    Switch(checked = keepAlive, onCheckedChange = { keepAlive = it })
                },
            )
            ThinDivider()
            SettingRow(
                title = stringResource(R.string.label_auto_start),
                trailing = {
                    Switch(checked = autoStart, onCheckedChange = { autoStart = it })
                },
            )
        }

        // ⑤ 外观：改动立即生效。
        SettingsGroup(
            title = stringResource(R.string.cfg_section_appearance),
            footnote = stringResource(R.string.cfg_hint_appearance_instant),
        ) {
            ChoiceBlock(
                title = stringResource(R.string.cfg_label_theme),
                options = themeLabels,
                selectedIndex = Prefs.THEME_MODES.indexOf(themeMode),
                onSelect = { index ->
                    val value = Prefs.THEME_MODES.getOrElse(index) { Prefs.THEME_SYSTEM }
                    themeMode = value
                    prefs.themeMode = value
                    onSaved()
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
                    onSaved()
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
                    onSaved()
                },
            )
        }

        // ⑥ 备份与恢复：两行设置行（本地备份 / 本地恢复），说明在卡片下方。
        SettingsGroup(
            title = stringResource(R.string.cfg_section_backup),
            footnote = stringResource(R.string.cfg_backup_note),
        ) {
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

        // ⑦ 说明：纯文字，不套卡片（说明性内容按参照放卡片下方）。
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GroupHeader(stringResource(R.string.cfg_section_notes))
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (line in noteLines) NoteLine(line)
            }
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

/** 分组标题：参照「常规」页 —— 20sp Semibold 灰白，标题在卡片外、与卡片留 8dp。 */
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

/** 一组设置 = 卡外标题 + 一张圆角卡 + 卡下说明（可选）。 */
@Composable
internal fun SettingsGroup(
    title: String,
    footnote: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupHeader(title)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            // 参照设计是无阴影纯色卡片；默认 1dp 抬升会脏掉浅灰底。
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

/** 设置行：56dp 行高；左侧 17sp 标题 + 可选 12sp 副标题，右侧控件。 */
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

/**
 * 单个药丸：选中态的底色/文字色用 animateColorAsState 过渡 200ms。
 * 硬切在低端机上会显得「一顿」，这也是参照设计里分段控件的观感来源。
 */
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

@Composable
private fun NoteLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 运营商后缀的展示名；未知值按「校园用户」兜底。非 composable，方便在 remember 里批量取。 */
private fun suffixLabel(context: Context, suffix: String): String = context.getString(
    when (suffix) {
        "@yd" -> R.string.cfg_suffix_mobile
        "@dx" -> R.string.cfg_suffix_telecom
        "@lt" -> R.string.cfg_suffix_unicom
        else -> R.string.cfg_suffix_school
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
