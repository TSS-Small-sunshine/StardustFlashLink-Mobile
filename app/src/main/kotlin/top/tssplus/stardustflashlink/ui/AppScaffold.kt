package top.tssplus.stardustflashlink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R

/** 底部导航的四个平级页面。没有 navigation 依赖，一个序号就够了。 */
private enum class AppTab(val labelRes: Int, val icon: ImageVector) {
    Status(R.string.tab_home, Icons.Default.Home),
    Config(R.string.tab_config, Icons.Default.Settings),
    Log(R.string.tab_log, Icons.AutoMirrored.Filled.List),
    About(R.string.tab_about, Icons.Default.Info),
}

/**
 * 应用骨架：Scaffold + 悬浮胶囊导航；引导页仍是可覆盖整屏的一层。
 *
 * 为什么不用 Navigation-Compose：不引新依赖，四个平级页面用序号切换已经够；
 * 引导页是一次性任务，不该占一个 tab，所以盖住整屏而不是进导航。
 * 关于页从「覆盖层」改成第 4 个 tab（对标 PC 的 状态/配置/日志/关于 四段），
 * 这样信息架构和 Web UI 一致，也不用在状态页再塞一个入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold() {
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    // 引导页改的是系统设置，返回后状态页要重算「未处理项」；Compose 侧没有 ON_RESUME 回调，用计数触发重组。
    var guideReturnTick by remember { mutableStateOf(0) }
    // 配置页保存后 Prefs 才变，状态页靠这个版本号重读「是否已配置」和配置摘要。
    var configVersion by remember { mutableStateOf(0) }

    Scaffold(
        bottomBar = {
            // 引导页是「先处理完再回来」，把导航也藏掉，避免中途切走漏掉设置。
            if (!showGuide) {
                FloatingNavBar(selected = tabIndex, onSelect = { tabIndex = it })
            }
        },
    ) { innerPadding ->
        if (showGuide) {
            HyperOsGuideScreen(
                onBack = {
                    showGuide = false
                    guideReturnTick++
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            when (AppTab.entries.getOrElse(tabIndex) { AppTab.Status }) {
                AppTab.Status -> StatusScreen(
                    onGoConfig = { tabIndex = AppTab.Config.ordinal },
                    onOpenProfiles = { tabIndex = AppTab.Config.ordinal },
                    onOpenGuide = { showGuide = true },
                    onOpenAbout = { tabIndex = AppTab.About.ordinal },
                    configVersion = configVersion,
                    guideReturnTick = guideReturnTick,
                    modifier = Modifier.padding(innerPadding),
                )

                AppTab.Config -> ConfigScreen(
                    onSaved = { configVersion++ },
                    modifier = Modifier.padding(innerPadding),
                )

                AppTab.Log -> LogScreen(modifier = Modifier.padding(innerPadding))

                AppTab.About -> AboutScreen(
                    onBack = { tabIndex = AppTab.Status.ordinal },
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }
}

/**
 * 悬浮胶囊底栏：白底大圆角，选中项是浅蓝药丸 + 蓝色图标文字。
 * 做成自绘而不是 NavigationBar：M3 的 NavigationBar 是贴底通栏，做不出参照设计里的「浮起来」观感。
 */
@Composable
private fun FloatingNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(surface)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppTab.entries.forEachIndexed { index, tab ->
            val isSelected = index == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    )
                    .clickable { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(tab.labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/** 药丸/状态 chip 的语义色：成功与错误没有对应的 M3 槽位，按参照设计的浅底深字给一对。 */
internal enum class PillTone { Info, Success, Danger, Neutral }

@Composable
internal fun pillColors(tone: PillTone): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    return when (tone) {
        PillTone.Success -> if (dark) {
            scheme.tertiary to Color(0xFF132A1A)
        } else {
            Color(0xFF1E7F3C) to Color(0xFFE3F6E5)
        }

        PillTone.Danger -> scheme.error to scheme.errorContainer
        PillTone.Info -> scheme.primary to scheme.primaryContainer
        PillTone.Neutral -> scheme.onSurfaceVariant to scheme.surfaceVariant
    }
}

/** 只读药丸：状态、chip 都用它，保证圆角与内距一致。 */
@Composable
internal fun Pill(text: String, tone: PillTone) {
    val (fg, bg) = pillColors(tone)
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
        )
    }
}

/** 可点药丸按钮：日志工具行、提示卡里的动作都用它。 */
@Composable
internal fun PillButton(text: String, tone: PillTone, onClick: () -> Unit) {
    val (fg, bg) = pillColors(tone)
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/** 页面大标题：28sp Bold 左对齐，四个 tab 统一。 */
@Composable
internal fun PageTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
}
