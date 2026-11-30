package top.tssplus.stardustflashlink.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.data.CrashLog
import top.tssplus.stardustflashlink.data.LogEntry
import top.tssplus.stardustflashlink.data.LogStore
import top.tssplus.stardustflashlink.data.SelfCheck
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_LOG_LINES = 500
private const val MAX_TAG_CHIPS = 6
private const val AUTO_FOLLOW_MILLIS = 2000L
private const val SEARCH_DEBOUNCE_MILLIS = 200L

/** 来源 chip 的展示优先级：崩溃/网络/服务最常用来排障，排前面；未知 tag 排在最后。 */
private val TAG_PRIORITY = listOf("CRASH", "NET", "SERVICE", "DATA", "CONFIG", "APP", "UI")

private val LOG_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/** 一次刷新的全部结果：列表、来源 tag、文件统计、崩溃记录，一次 IO 里取齐。 */
private data class LogLoadResult(
    val entries: List<LogEntry> = emptyList(),
    val tags: List<String> = emptyList(),
    val lineCount: Int = 0,
    val sizeBytes: Long = 0L,
    val crashFileFound: Boolean = false,
    val crashSummary: String? = null,
)

/**
 * 日志页：工具行（刷新/自动跟随/导出/诊断包/清空）+ 级别与来源过滤 + 搜索 + 等宽日志列表。
 *
 * 排障逻辑：过滤在数据层做（[LogStore.query]），这样「只看 ERROR」时能翻到历史里的错误，
 * 而不是只在最近 500 行里筛；tag 选项来自最近日志里真实出现过的来源，不写死枚举。
 */
@Composable
fun LogScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { LogStore(context) }
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var entries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var entryTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var lineCount by remember { mutableStateOf(0) }
    var sizeBytes by remember { mutableStateOf(0L) }
    var crashFileFound by remember { mutableStateOf(false) }
    var crashSummary by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }

    var levelFilter by rememberSaveable { mutableStateOf("") }
    var tagFilter by rememberSaveable { mutableStateOf("") }
    var keyword by remember { mutableStateOf("") }
    var debouncedKeyword by remember { mutableStateOf("") }
    var autoFollow by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<List<String>?>(null) }

    // 搜索防抖：输入停下 200ms 才真正查询；清空时立即生效，不让人等。
    LaunchedEffect(keyword) {
        if (keyword.isBlank()) {
            debouncedKeyword = ""
        } else {
            delay(SEARCH_DEBOUNCE_MILLIS)
            debouncedKeyword = keyword
        }
    }

    LaunchedEffect(levelFilter, tagFilter, debouncedKeyword, reloadTick) {
        val result = withContext(Dispatchers.IO) {
            loadLogs(
                context = context,
                store = store,
                level = levelFilter,
                tag = tagFilter,
                keyword = debouncedKeyword,
            )
        }
        entries = result.entries
        entryTags = result.tags
        lineCount = result.lineCount
        sizeBytes = result.sizeBytes
        crashFileFound = result.crashFileFound
        crashSummary = result.crashSummary
        loaded = true
    }

    // 自动跟随：打开时每 2 秒推进一次刷新；离开页面协程随组合取消。
    LaunchedEffect(autoFollow) {
        while (autoFollow) {
            delay(AUTO_FOLLOW_MILLIS)
            reloadTick++
        }
    }

    fun exportAndShare(mimeType: String, produce: () -> File) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(produce) }
            result.fold(
                onSuccess = { file ->
                    runCatching { shareFile(context, file, mimeType) }
                        .onFailure { toastExportFailed(context, it) }
                },
                onFailure = { toastExportFailed(context, it) },
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PageTitle(stringResource(R.string.tab_log))

        Text(
            text = stringResource(R.string.log_stats, lineCount, formatSizeKb(sizeBytes)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (crashFileFound) {
            CrashBanner(
                summary = crashSummary,
                onClick = {
                    levelFilter = ""
                    tagFilter = "CRASH"
                },
            )
        }

        // 工具行：小药丸，横向可滚（窄屏放得下就不滚）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                text = stringResource(R.string.log_action_refresh),
                tone = PillTone.Info,
                onClick = { reloadTick++ },
            )
            // 一键诊断：把「连不上」拆成 Wi-Fi / 权限 / 网关 / 门户参数几步并给结论（结果同时写进日志）。
            PillButton(
                text = stringResource(if (checking) R.string.log_selfcheck_running else R.string.log_action_selfcheck),
                tone = PillTone.Info,
                onClick = {
                    if (checking) return@PillButton
                    checking = true
                    scope.launch {
                        val lines = withContext(Dispatchers.IO) {
                            runCatching { SelfCheck.run(context) }
                                .getOrElse { listOf("诊断失败：" + (it.message ?: it.javaClass.simpleName)) }
                        }
                        checkResult = lines
                        checking = false
                        reloadTick++
                    }
                },
            )
            LogChip(
                text = stringResource(R.string.log_auto_follow),
                selected = autoFollow,
                onClick = { autoFollow = !autoFollow },
            )
            PillButton(
                text = stringResource(R.string.log_action_export),
                tone = PillTone.Neutral,
                onClick = { exportAndShare("text/plain") { store.exportFile() } },
            )
            PillButton(
                text = stringResource(R.string.log_action_diagnostics),
                tone = PillTone.Neutral,
                onClick = { exportAndShare("application/zip") { store.diagnosticsZip() } },
            )
            PillButton(
                text = stringResource(R.string.action_clear),
                tone = PillTone.Danger,
                onClick = { showClearConfirm = true },
            )
        }

        // 级别过滤：全部 / 信息 / 警告 / 错误。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LogChip(
                text = stringResource(R.string.log_filter_all),
                selected = levelFilter.isEmpty(),
                onClick = { levelFilter = "" },
            )
            LogChip(
                text = stringResource(R.string.log_level_info),
                selected = levelFilter == "INFO",
                onClick = { levelFilter = if (levelFilter == "INFO") "" else "INFO" },
            )
            LogChip(
                text = stringResource(R.string.log_level_warn),
                selected = levelFilter == "WARN",
                onClick = { levelFilter = if (levelFilter == "WARN") "" else "WARN" },
            )
            LogChip(
                text = stringResource(R.string.log_level_error),
                selected = levelFilter == "ERROR",
                onClick = { levelFilter = if (levelFilter == "ERROR") "" else "ERROR" },
            )
        }

        // 来源过滤：按最近日志里真实出现过的 tag 动态生成（最多 6 个）。
        // 若当前筛选的 tag 不在最近列表里（比如从崩溃横幅一键筛 CRASH），也补一枚 chip，
        // 否则这一行会消失、筛选就再也清不掉了。
        val tagOptions = entryTags.toMutableList()
        if (tagFilter.isNotEmpty() && tagOptions.none { it.equals(tagFilter, ignoreCase = true) }) {
            tagOptions.add(0, tagFilter)
        }
        if (tagOptions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogChip(
                    text = stringResource(R.string.log_filter_all),
                    selected = tagFilter.isEmpty(),
                    onClick = { tagFilter = "" },
                )
                tagOptions.forEach { tag ->
                    LogChip(
                        text = tagLabel(tag),
                        selected = tagFilter == tag,
                        onClick = { tagFilter = if (tagFilter == tag) "" else tag },
                    )
                }
            }
        }

        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            placeholder = {
                Text(
                    text = stringResource(R.string.log_search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (keyword.isNotEmpty()) {
                    IconButton(onClick = { keyword = "" }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = MaterialTheme.shapes.large,
        ) {
            val hasFilter = levelFilter.isNotEmpty() ||
                tagFilter.isNotEmpty() ||
                debouncedKeyword.isNotBlank()
            if (entries.isEmpty()) {
                if (loaded) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (hasFilter) {
                                stringResource(R.string.log_empty_filtered)
                            } else {
                                stringResource(R.string.log_empty)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                // 按时间倒序（最新在上）；排序而不是假设数据层顺序，换实现也不会反。
                val newestFirst = remember(entries) { entries.sortedByDescending { it.atMillis } }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(newestFirst) { entry ->
                        LogLineRow(
                            entry = entry,
                            darkTheme = darkTheme,
                            onLongPress = { copyEntry(context, entry) },
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.log_clear_title)) },
            text = { Text(stringResource(R.string.log_clear_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { store.clear() } }
                            reloadTick++
                            Toast.makeText(context, R.string.log_cleared, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(stringResource(R.string.log_clear_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.log_cancel))
                }
            },
        )
    }

    val result = checkResult
    if (result != null) {
        AlertDialog(
            onDismissRequest = { checkResult = null },
            title = { Text(stringResource(R.string.log_selfcheck_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    result.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { checkResult = null }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

/** 一次刷新的重活：查询、来源 tag、文件统计、崩溃摘要，全部在 IO 线程里做。 */
private fun loadLogs(
    context: Context,
    store: LogStore,
    level: String,
    tag: String,
    keyword: String,
): LogLoadResult = try {
    val entries = store.query(
        level = level.ifBlank { null },
        tag = tag.ifBlank { null },
        keyword = keyword.trim().ifBlank { null },
        limit = MAX_LOG_LINES,
    )
    val tags = store.recent(MAX_LOG_LINES)
        .mapNotNull { entry -> entry.tag.trim().takeIf { it.isNotEmpty() } }
        .distinct()
        .sortedBy { tag ->
            val index = TAG_PRIORITY.indexOf(tag.uppercase(Locale.ROOT))
            if (index >= 0) index else TAG_PRIORITY.size
        }
        .take(MAX_TAG_CHIPS)
    val crashFile = store.lastCrashFile()
    LogLoadResult(
        entries = entries,
        tags = tags,
        lineCount = store.lineCount(),
        sizeBytes = store.sizeBytes(),
        crashFileFound = crashFile != null,
        // 摘要交给 data 层解析（它知道崩溃文件头部的字段格式），失败就退回文件名。
        crashSummary = if (crashFile == null) null else CrashLog.lastCrashSummary(context) ?: crashFile.name,
    )
} catch (t: Throwable) {
    LogLoadResult()
}


/** 黄色崩溃横幅：点一下就把来源过滤切到 CRASH。 */
@Composable
private fun CrashBanner(summary: String?, onClick: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg = if (dark) Color(0xFF3A2E00) else Color(0xFFFFF4CC)
    val fg = if (dark) Color(0xFFFFD966) else Color(0xFF7A5B00)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = fg,
            )
            Text(
                text = if (summary != null) {
                    stringResource(R.string.log_crash_banner, summary)
                } else {
                    stringResource(R.string.log_crash_banner_generic)
                },
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 过滤 chip：选中蓝底白字，未选中浅灰底灰字，颜色 180ms 过渡。 */
@Composable
private fun LogChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = tween(180),
        label = "logChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "logChipFg",
    )
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/**
 * 单行日志：`HH:mm:ss` 灰 + 级别短标着色 + `[TAG]` 灰 + 正文，等宽 12sp，最多 3 行。
 * 用 AnnotatedString 一次绘制，行内不再拆多个 Text，长列表滚动更稳。
 */
@Composable
private fun LogLineRow(entry: LogEntry, darkTheme: Boolean, onLongPress: () -> Unit) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val level = entry.level.uppercase(Locale.ROOT)
    val levelColor = when (level) {
        "ERROR" -> MaterialTheme.colorScheme.error
        "WARN" -> if (darkTheme) Color(0xFFFFB86B) else Color(0xFFC2410C)
        else -> if (darkTheme) Color(0xFF7CB8FF) else MaterialTheme.colorScheme.primary
    }
    val tag = entry.tag.trim().uppercase(Locale.ROOT)
    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = onSurfaceVariant)) {
            append(entryTime(entry.atMillis))
            append(" ")
        }
        withStyle(SpanStyle(color = levelColor, fontWeight = FontWeight.SemiBold)) {
            append(level)
            append(" ")
        }
        if (tag.isNotEmpty()) {
            withStyle(SpanStyle(color = onSurfaceVariant)) {
                append("[")
                append(tag)
                append("] ")
            }
        }
        withStyle(SpanStyle(color = onSurface)) {
            append(entry.text)
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(entry) { detectTapGestures(onLongPress = { onLongPress() }) }
            .padding(vertical = 4.dp),
    )
}

/** 来源 tag → 界面文案；未知 tag 原样显示，避免以后新增 tag 要改 UI。 */
@Composable
private fun tagLabel(tag: String): String = when (tag.uppercase(Locale.ROOT)) {
    "NET" -> stringResource(R.string.log_tag_net)
    "SERVICE" -> stringResource(R.string.log_tag_service)
    "DATA" -> stringResource(R.string.log_tag_data)
    "UI" -> stringResource(R.string.log_tag_ui)
    "APP" -> stringResource(R.string.log_tag_app)
    "CONFIG" -> stringResource(R.string.log_tag_config)
    "CRASH" -> stringResource(R.string.log_tag_crash)
    else -> tag
}

private fun entryTime(atMillis: Long): String =
    Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault()).format(LOG_TIME_FORMAT)

private fun formatSizeKb(bytes: Long): String {
    val kb = bytes.coerceAtLeast(0L) / 1024.0
    return String.format(Locale.ROOT, "%.1f", kb)
}

/** 长按复制：等宽文本原样带上时间/级别/tag，粘到聊天里就能对着排查。 */
private fun copyEntry(context: Context, entry: LogEntry) {
    val level = entry.level.uppercase(Locale.ROOT)
    val tag = entry.tag.trim().uppercase(Locale.ROOT)
    val plain = buildString {
        append(entryTime(entry.atMillis))
        append(" ")
        append(level)
        if (tag.isNotEmpty()) {
            append(" [")
            append(tag)
            append("]")
        }
        append(" ")
        append(entry.text)
    }
    try {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(context.getString(R.string.log_copy_label), plain),
        )
        Toast.makeText(context, R.string.log_copied, Toast.LENGTH_SHORT).show()
    } catch (t: Throwable) {
        // 个别 ROM 的剪贴板服务会抛异常；复制失败不该影响页面。
    }
}

/** 用 FileProvider 把 cacheDir 里的文件以 content:// 交给分享面板（manifest 里已声明 provider）。 */
private fun shareFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.log_share_chooser)))
}

/** 失败提示：异常信息过一遍脱敏，避免把带密码的 URL 甩到界面上。 */
private fun toastExportFailed(context: Context, t: Throwable) {
    val raw = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
    val detail = SecretScrubber.scrub(raw)
    Toast.makeText(context, context.getString(R.string.log_export_failed, detail), Toast.LENGTH_LONG).show()
}
