package top.tssplus.stardustflashlink.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R

private const val REPO_URL = "https://github.com/TSS-Small-sunshine/StardustFlashLink-Mobile"
private const val RELEASES_URL = "https://github.com/TSS-Small-sunshine/StardustFlashLink-Mobile/releases"

/**
 * 关于页：像设置页那样分组的横条列表（版本信息 / 链接 / 其他）。
 *
 * 它是第 4 个 tab，所以不再有返回箭头；系统返回键回到状态页（[onBack]）。
 * 免责声明/致谢/依赖说明用弹窗展示：正文长，塞进 56dp 的行里读不完。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val versionName = remember { aboutVersionName(context) }
    val none = stringResource(R.string.value_none)

    var dialogVisible by remember { mutableStateOf(false) }
    var dialogTitle by remember { mutableStateOf("") }
    var dialogBody by remember { mutableStateOf("") }

    // 正文/标题在组合期解析好：onClick 是普通 lambda，里面不能调 stringResource。
    val disclaimerTitle = stringResource(R.string.about_disclaimer_title)
    val disclaimerBody = stringResource(R.string.about_disclaimer)
    val thanksTitle = stringResource(R.string.about_thanks_title)
    val thanksBody = stringResource(R.string.about_thanks)
    val depsTitle = stringResource(R.string.about_deps_title)
    val depsBody = stringResource(R.string.about_deps)

    fun showDialog(title: String, body: String) {
        dialogTitle = title
        dialogBody = body
        dialogVisible = true
    }

    BackHandler { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.about_title))

        Card(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.about_version),
                    value = if (versionName.isEmpty()) none else versionName,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Default.Build,
                    title = stringResource(R.string.about_package),
                    value = context.packageName,
                )
            }
        }

        Card(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Default.Share,
                    title = stringResource(R.string.about_repo),
                    value = stringResource(R.string.about_repo_value),
                    onClick = { openUrl(context, REPO_URL) },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Default.Refresh,
                    title = stringResource(R.string.about_check_update),
                    value = stringResource(R.string.about_check_update_value),
                    onClick = { openUrl(context, RELEASES_URL) },
                )
            }
        }

        Card(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Default.Warning,
                    title = disclaimerTitle,
                    onClick = { showDialog(disclaimerTitle, disclaimerBody) },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Default.ThumbUp,
                    title = thanksTitle,
                    onClick = { showDialog(thanksTitle, thanksBody) },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Default.Build,
                    title = depsTitle,
                    onClick = { showDialog(depsTitle, depsBody) },
                )
            }
        }
    }

    if (dialogVisible) {
        AlertDialog(
            onDismissRequest = { dialogVisible = false },
            title = { Text(dialogTitle) },
            text = { Text(dialogBody) },
            confirmButton = {
                TextButton(onClick = { dialogVisible = false }) {
                    Text(stringResource(R.string.about_dialog_close))
                }
            },
        )
    }
}

/** 设置项横条：左图标 + 标题，右侧值或 chevron；行高 56dp。 */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
    val rowModifier = if (onClick != null) base.clickable(onClick = onClick) else base
    Row(
        modifier = rowModifier.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClick != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 分隔线只做左缩进细线，和参照设计的设置分组一致。 */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 52.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** 打不开浏览器（精简 ROM 可能没有）不该崩，只提示一句。 */
private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.about_open_failed, Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(context, R.string.about_open_failed, Toast.LENGTH_SHORT).show()
    }
}

private fun aboutVersionName(context: Context): String =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
