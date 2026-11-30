package top.tssplus.stardustflashlink.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import top.tssplus.stardustflashlink.R

/** 底部导航的三个平级页面。没有 navigation 依赖，一个序号就够了。 */
private enum class AppTab(val labelRes: Int, val icon: ImageVector) {
    Status(R.string.tab_home, Icons.Default.Home),
    Config(R.string.tab_config, Icons.Default.Settings),
    Log(R.string.tab_log, Icons.AutoMirrored.Filled.List),
}

/**
 * 应用骨架：Scaffold + 底部导航；引导页是可覆盖整屏的一层，靠 [showGuide] 开关。
 *
 * 为什么不用 Navigation-Compose：不引新依赖，三个平级页面用序号切换已经够；
 * 引导页是一次性任务，不该和主页面平级，所以盖住底部导航而不是占一个 tab。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold() {
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    // 引导页改的是系统设置，返回后状态页要重算「未处理项」；Compose 侧没有 ON_RESUME 回调，用计数触发重组。
    var guideReturnTick by remember { mutableStateOf(0) }
    // 配置页保存后 Prefs 才变，状态页靠这个版本号重读「是否已配置」。
    var configVersion by remember { mutableStateOf(0) }

    Scaffold(
        bottomBar = {
            if (!showGuide) {
                NavigationBar {
                    AppTab.entries.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = tabIndex == index,
                            onClick = { tabIndex = index },
                            icon = { Icon(imageVector = tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.labelRes)) },
                        )
                    }
                }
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
                    onOpenGuide = { showGuide = true },
                    configVersion = configVersion,
                    guideReturnTick = guideReturnTick,
                    modifier = Modifier.padding(innerPadding),
                )

                AppTab.Config -> ConfigScreen(
                    onSaved = { configVersion++ },
                    modifier = Modifier.padding(innerPadding),
                )

                AppTab.Log -> LogScreen(modifier = Modifier.padding(innerPadding))
            }
        }
    }
}
