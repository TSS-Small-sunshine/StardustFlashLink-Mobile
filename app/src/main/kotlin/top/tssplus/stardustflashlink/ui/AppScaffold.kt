package top.tssplus.stardustflashlink.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.data.Prefs

/** 底部导航的四个平级页面。没有 navigation 依赖，一个序号就够了。 */
private enum class AppTab(val labelRes: Int, val icon: ImageVector) {
    Status(R.string.tab_home, Icons.Default.Home),
    Config(R.string.tab_config, Icons.Default.Settings),
    Log(R.string.tab_log, Icons.AutoMirrored.Filled.List),
    About(R.string.tab_about, Icons.Default.Info),
}

/**
 * 应用骨架：主题 + Scaffold + 底栏；引导页仍是可覆盖整屏的一层。
 *
 * 为什么主题在这里：MainActivity 只负责 setContent，配置保存后要让「深色/浅色」立刻生效，
 * 就必须由能重组的那一层（这里）读 Prefs 并包 StardustTheme，而不是在 Activity 里一次性套死。
 * 底栏样式与切换动画同样每保存一次配置重读一次（localVersion）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold() {
    val context = LocalContext.current
    val prefs = remember(context) { Prefs(context) }

    var localVersion by remember { mutableStateOf(0) }
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    // 引导页改的是系统设置，返回后状态页要重算「未处理项」；Compose 侧没有 ON_RESUME 回调，用计数触发重组。
    var guideReturnTick by remember { mutableStateOf(0) }
    // 配置页保存后 Prefs 才变，状态页靠这个版本号重读「是否已配置」和配置摘要。
    var configVersion by remember { mutableStateOf(0) }

    // 外观三档：主题（system/light/dark）、底栏（悬浮/固定）、切 tab 动画（淡入/滑动）。
    val themeMode = remember(localVersion) { prefs.themeMode }
    val navStyle = remember(localVersion) { prefs.navStyle }
    val cardAnimation = remember(localVersion) { prefs.cardAnimation }

    StardustTheme(themeMode = themeMode) {
        Scaffold(
            bottomBar = {
                // 引导页是「先处理完再回来」，把导航也藏掉，避免中途切走漏掉设置。
                if (!showGuide) {
                    if (navStyle == Prefs.NAV_FIXED) {
                        FixedNavBar(selected = tabIndex, onSelect = { tabIndex = it })
                    } else {
                        FloatingNavBar(selected = tabIndex, onSelect = { tabIndex = it })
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
                val currentTab = AppTab.entries.getOrElse(tabIndex) { AppTab.Status }
                if (cardAnimation == Prefs.ANIMATION_SLIDE) {
                    SlideContent(
                        currentTab = currentTab,
                        innerPadding = innerPadding,
                        configVersion = configVersion,
                        guideReturnTick = guideReturnTick,
                        onSelectTab = { tabIndex = it.ordinal },
                        onSaved = {
                            configVersion++
                            localVersion++
                        },
                        onOpenGuide = { showGuide = true },
                    )
                } else {
                    Crossfade(
                        targetState = currentTab,
                        animationSpec = tween(180),
                        label = "appTabFade",
                    ) { tab ->
                        AppTabContent(
                            tab = tab,
                            innerPadding = innerPadding,
                            configVersion = configVersion,
                            guideReturnTick = guideReturnTick,
                            onSelectTab = { tabIndex = it.ordinal },
                            onSaved = {
                                configVersion++
                                localVersion++
                            },
                            onOpenGuide = { showGuide = true },
                        )
                    }
                }
            }
        }
    }
}

/** 滑动动画档：从下方 12dp 滑入 + 淡入，退出淡出；与 FlClash「滑动」一致。 */
@Composable
private fun SlideContent(
    currentTab: AppTab,
    innerPadding: PaddingValues,
    configVersion: Int,
    guideReturnTick: Int,
    onSelectTab: (AppTab) -> Unit,
    onSaved: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 12.dp.roundToPx() }
    AnimatedContent(
        targetState = currentTab,
        transitionSpec = {
            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(220, easing = FastOutSlowInEasing)) { slideOffsetPx })
                .togetherWith(fadeOut(tween(160)))
        },
        label = "appTabSlide",
    ) { tab ->
        AppTabContent(
            tab = tab,
            innerPadding = innerPadding,
            configVersion = configVersion,
            guideReturnTick = guideReturnTick,
            onSelectTab = onSelectTab,
            onSaved = onSaved,
            onOpenGuide = onOpenGuide,
        )
    }
}

/** 四个 tab 的真实内容；两种切换动画共用它，避免两处 when 走样。 */
@Composable
private fun AppTabContent(
    tab: AppTab,
    innerPadding: PaddingValues,
    configVersion: Int,
    guideReturnTick: Int,
    onSelectTab: (AppTab) -> Unit,
    onSaved: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    when (tab) {
        AppTab.Status -> StatusScreen(
            onGoConfig = { onSelectTab(AppTab.Config) },
            onOpenProfiles = { onSelectTab(AppTab.Config) },
            onOpenGuide = onOpenGuide,
            onOpenAbout = { onSelectTab(AppTab.About) },
            configVersion = configVersion,
            guideReturnTick = guideReturnTick,
            modifier = Modifier.padding(innerPadding),
        )

        AppTab.Config -> ConfigScreen(
            onSaved = onSaved,
            modifier = Modifier.padding(innerPadding),
        )

        AppTab.Log -> LogScreen(modifier = Modifier.padding(innerPadding))

        AppTab.About -> AboutScreen(
            onBack = { onSelectTab(AppTab.Status) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

/**
 * 悬浮胶囊底栏（默认）：白底大圆角，选中项浅蓝药丸 + 蓝色图标文字，浮在背景上。
 * 做成自绘而不是 NavigationBar：M3 的 NavigationBar 是贴底通栏，做不出参照设计里的「浮起来」观感。
 */
@Composable
private fun FloatingNavBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItems(selected = selected, onSelect = onSelect)
    }
}

/** 固定底栏：贴底通栏（无圆角、带导航栏 padding），像普通 BottomNavigation。 */
@Composable
private fun FixedNavBar(selected: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        // 通栏底栏加一条极细的上分隔线；深色下靠 surface 与 background 的明度差也能分辨。
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavItems(selected = selected, onSelect = onSelect)
        }
    }
}

@Composable
private fun RowScope.NavItems(selected: Int, onSelect: (Int) -> Unit) {
    AppTab.entries.forEachIndexed { index, tab ->
        NavItem(
            modifier = Modifier.weight(1f),
            icon = tab.icon,
            label = stringResource(tab.labelRes),
            selected = index == selected,
            onClick = { onSelect(index) },
        )
    }
}

/** 底栏单项：选中态药丸底色与图标文字色用 220ms 过渡，点击时是「淡入」而不是瞬间出现。 */
@Composable
private fun NavItem(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val pillBg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(220),
        label = "navPillBg",
    )
    val itemFg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "navItemFg",
    )
    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(pillBg)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = itemFg,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = itemFg,
        )
    }
}

/**
 * 品牌标：PC 版同一个六边形星座标。
 * 固定白底圆角：logo 是彩色渐变图，直接放在浅灰/深色底上会显脏，PC 端也是白卡片承托。
 */
@Composable
internal fun BrandLogo(size: Dp, corner: Dp) {
    Image(
        painter = painterResource(id = R.drawable.brand_logo),
        contentDescription = null,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Color.White),
    )
}

/** 药丸/状态 chip 的语义色：成功与错误没有对应的 M3 槽位，按参照设计的浅底深字给一对。 */
internal enum class PillTone { Info, Success, Danger, Neutral }

@Composable
internal fun pillColors(tone: PillTone): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    // 用实际生效的背景亮度判断深浅色：主题被强制成深色时 isSystemInDarkTheme() 会说谎。
    val dark = scheme.background.luminance() < 0.5f
    return when (tone) {
        PillTone.Success -> if (dark) {
            scheme.tertiary to Color(0xFF132A1A)
        } else {
            Color(0xFF1E7F3C) to Color(0xFFE3F6E5)
        }

        // 深色下 #0A84FF 压在 #0B2A4A 上偏暗，提亮前景保证 12sp 文字可读。
        PillTone.Info -> if (dark) {
            Color(0xFF7CB8FF) to scheme.primaryContainer
        } else {
            scheme.primary to scheme.primaryContainer
        }

        PillTone.Danger -> scheme.error to scheme.errorContainer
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

/** 颜色会过渡的药丸：给 hero 卡的状态 pill 用（状态切换时颜色渐变而不是跳变）。 */
@Composable
internal fun AnimatedPill(text: String, tone: PillTone) {
    val (targetFg, targetBg) = pillColors(tone)
    val fg by animateColorAsState(targetValue = targetFg, animationSpec = tween(300), label = "pillFg")
    val bg by animateColorAsState(targetValue = targetBg, animationSpec = tween(300), label = "pillBg")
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

/** 可点药丸按钮：日志工具行、提示卡动作、关于页「检查更新」都用它；icon 可选。 */
@Composable
internal fun PillButton(
    text: String,
    tone: PillTone,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    val (fg, bg) = pillColors(tone)
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = fg,
            )
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/** 页面大标题：28sp Bold 左对齐；配置/日志页共用（状态页用品牌头）。 */
@Composable
internal fun PageTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
}
