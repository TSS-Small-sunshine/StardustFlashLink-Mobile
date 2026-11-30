package top.tssplus.stardustflashlink.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 日志页：状态机的流水账，倒序（最新在上），只读。 */
@Composable
fun LogScreen(modifier: Modifier = Modifier) {
    val logs by LinkRuntime.logs.collectAsState()
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm:ss") }
    // 倒序要复制一份，别让每次重组都新建列表
    val newestFirst = remember(logs) { logs.asReversed() }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.tab_log), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = { LinkRuntime.clearLogs() }) {
                Text(stringResource(R.string.action_clear))
            }
        }

        if (newestFirst.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.log_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(newestFirst) { line ->
                    Text(
                        text = Instant.ofEpochMilli(line.atMillis)
                            .atZone(ZoneId.systemDefault())
                            .format(timeFormat) + "  " + line.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
