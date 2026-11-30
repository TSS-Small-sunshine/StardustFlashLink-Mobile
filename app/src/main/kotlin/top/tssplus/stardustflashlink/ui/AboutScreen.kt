package top.tssplus.stardustflashlink.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.tssplus.stardustflashlink.R

private const val REPO_URL = "https://github.com/TSS-Small-sunshine/StardustFlashLink-Mobile"
private const val RELEASES_URL = "https://github.com/TSS-Small-sunshine/StardustFlashLink-Mobile/releases"

/**
 * 关于页：品牌区 + 分组设置列表；免责声明是同一文件内的整屏子页。
 *
 * 为什么免责声明不弹窗：正文有四个分节，弹窗里读不完也读不清；
 * 做成整屏子页后返回键行为统一（先回关于，再回状态 tab）。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val versionName = remember { aboutVersionName(context) }
    var showDisclaimer by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        if (showDisclaimer) {
            showDisclaimer = false
        } else {
            onBack()
        }
    }

    if (showDisclaimer) {
        DisclaimerPage(
            onBack = { showDisclaimer = false },
            modifier = modifier,
        )
    } else {
        AboutPage(
            versionName = versionName,
            onBack = onBack,
            onOpenDisclaimer = { showDisclaimer = true },
            modifier = modifier,
        )
    }
}

@Composable
private fun AboutPage(
    versionName: String,
    onBack: () -> Unit,
    onOpenDisclaimer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showDepsDialog by remember { mutableStateOf(false) }
    // 弹窗正文在组合期解析：onClick 是普通 lambda，里面不能调 stringResource。
    val depsTitle = stringResource(R.string.about_deps_title)
    val depsBody = stringResource(R.string.about_deps)
    val none = stringResource(R.string.value_none)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircleBackButton(onClick = onBack)
            Text(
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // 品牌区：参照 FlClash 关于页的大 logo + 名称 + 两枚药丸 + 居中说明。
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BrandLogo(size = 96.dp, corner = 24.dp)
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    text = if (versionName.isEmpty()) {
                        none
                    } else {
                        stringResource(R.string.about_version_value, versionName)
                    },
                    tone = PillTone.Info,
                )
                Pill(
                    text = stringResource(R.string.about_platform_chip),
                    tone = PillTone.Neutral,
                )
            }
            Text(
                text = stringResource(R.string.about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PillButton(
                text = stringResource(R.string.about_check_update),
                tone = PillTone.Info,
                icon = Icons.Default.Refresh,
                onClick = { openUrl(context, RELEASES_URL) },
            )
        }

        SectionTitle(stringResource(R.string.about_section_update))
        Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AboutRow(
                    icon = Icons.Default.Refresh,
                    title = stringResource(R.string.about_row_releases),
                    trailingIcon = Icons.Default.KeyboardArrowRight,
                    onClick = { openUrl(context, RELEASES_URL) },
                )
                RowDivider()
                AboutRow(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.about_row_version),
                    value = if (versionName.isEmpty()) none else versionName,
                )
            }
        }

        SectionTitle(stringResource(R.string.about_section_more))
        Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AboutRow(
                    icon = Icons.Default.Share,
                    title = stringResource(R.string.about_row_project),
                    subtitle = stringResource(R.string.about_row_project_sub),
                    trailingIcon = Icons.AutoMirrored.Filled.ExitToApp,
                    onClick = { openUrl(context, REPO_URL) },
                )
                RowDivider()
                AboutRow(
                    icon = Icons.Default.Build,
                    title = stringResource(R.string.about_row_deps),
                    subtitle = stringResource(R.string.about_row_deps_sub),
                    onClick = { showDepsDialog = true },
                )
                RowDivider()
                AboutRow(
                    icon = Icons.Default.Warning,
                    title = stringResource(R.string.about_row_disclaimer),
                    trailingIcon = Icons.Default.KeyboardArrowRight,
                    onClick = onOpenDisclaimer,
                )
            }
        }
    }

    if (showDepsDialog) {
        AlertDialog(
            onDismissRequest = { showDepsDialog = false },
            title = { Text(depsTitle) },
            text = { Text(depsBody) },
            confirmButton = {
                TextButton(onClick = { showDepsDialog = false }) {
                    Text(stringResource(R.string.about_dialog_close))
                }
            },
        )
    }
}

/** 免责声明整屏子页：引言卡 + 四个带序号的分节。 */
@Composable
private fun DisclaimerPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircleBackButton(onClick = onBack)
            Text(
                text = stringResource(R.string.about_disclaimer_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = MaterialTheme.shapes.large) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.about_disclaimer_intro),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        DisclaimerSection(
            index = 1,
            title = stringResource(R.string.about_disclaimer_sec1_title),
            body = stringResource(R.string.about_disclaimer_sec1_body),
        )
        DisclaimerSection(
            index = 2,
            title = stringResource(R.string.about_disclaimer_sec2_title),
            body = stringResource(R.string.about_disclaimer_sec2_body),
        )
        DisclaimerSection(
            index = 3,
            title = stringResource(R.string.about_disclaimer_sec3_title),
            body = stringResource(R.string.about_disclaimer_sec3_body),
        )
        DisclaimerSection(
            index = 4,
            title = stringResource(R.string.about_disclaimer_sec4_title),
            body = stringResource(R.string.about_disclaimer_sec4_body),
        )
    }
}

@Composable
private fun DisclaimerSection(index: Int, title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 分组标题：20sp Semibold、灰色、无卡片包裹（FlClash 设置页风格）。 */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )
}

/** 设置行：左 40dp 圆角图标底 + 标题/副标题，右侧值或小图标，行高 ≥64dp。 */
@Composable
private fun AboutRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    trailingIcon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 64.dp)
    val rowModifier = if (onClick != null) base.clickable(onClick = onClick) else base
    Row(
        modifier = rowModifier.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (trailingIcon != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 分隔线只做左缩进的细线（对齐 40dp 图标 + 间距后的起点）。 */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 74.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** 44dp 圆形返回键：参照 FlClash 子页顶部样式。 */
@Composable
private fun CircleBackButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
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
