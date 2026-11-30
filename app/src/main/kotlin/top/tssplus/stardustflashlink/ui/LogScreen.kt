package top.tssplus.stardustflashlink.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.data.LogStore
import java.io.File

/**
 * 日志页：展示落盘的轮转日志（不是内存里的那 500 行，进程死了也还在）。
 *
 * 工具行是四颗小药丸；日志本体放在白色大圆角卡片里，等宽 12sp。
 * 导出走 FileProvider 分享——不申请存储权限，也不引第三方分享库。
 */
@Composable
fun LogScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { LogStore(context) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch { lines = readLogLines(store) }
    }

    // 首次进页面就把文件日志读出来；之后靠「刷新」按钮，避免每次重组都碰磁盘。
    LaunchedEffect(Unit) {
        lines = readLogLines(store)
        loaded = true
    }

    // 倒序要复制一份，别让每次重组都新建列表
    val newestFirst = remember(lines) { lines.asReversed() }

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.tab_log))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                text = stringResource(R.string.log_action_refresh),
                tone = PillTone.Info,
                onClick = { reload() },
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

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = MaterialTheme.shapes.large,
        ) {
            if (newestFirst.isEmpty()) {
                // 还没读完就先空着，避免闪一下「还没有日志」。
                if (loaded) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.log_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(newestFirst) { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            lines = readLogLines(store)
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
}

/** 读文件日志；任何 IO 异常都降级成空列表，页面不该因为日志坏了而崩。 */
private suspend fun readLogLines(store: LogStore): List<String> =
    withContext(Dispatchers.IO) {
        try {
            store.recent(500)
        } catch (t: Throwable) {
            emptyList()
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
