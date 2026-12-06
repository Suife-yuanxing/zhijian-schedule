package com.zhijian.schedule.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zhijian.schedule.core.theme.CourseTheme
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalCoursePreset
import com.zhijian.schedule.core.theme.LocalIsDark
import com.zhijian.schedule.core.ui.LocalClock
import com.zhijian.schedule.core.ui.Motion
import com.zhijian.schedule.core.ui.RevealHost
import com.zhijian.schedule.core.ui.RevealState
import com.zhijian.schedule.core.ui.island.rememberIslandCollapseState
import com.zhijian.schedule.core.ui.metal.LocalMetalClock
import com.zhijian.schedule.core.ui.metal.LocalMetalGyro
import com.zhijian.schedule.core.ui.metal.MetalAmbientBackdrop
import com.zhijian.schedule.core.ui.metal.metalBackdropSource
import com.zhijian.schedule.core.ui.metal.rememberMetalBackdrop
import com.zhijian.schedule.core.ui.metal.rememberMetalClock
import com.zhijian.schedule.core.ui.metal.rememberMetalGyro
import com.zhijian.schedule.core.ui.rememberAppClock
import com.zhijian.schedule.core.ui.rememberRevealState
import com.zhijian.schedule.feature.profile.ProfileEntryExitOverlay
import com.zhijian.schedule.feature.profile.ProfileEntryTransitions
import com.zhijian.schedule.feature.update.UpdateDialog
import com.zhijian.schedule.feature.update.UpdatePromptViewModel

/**
 * 应用根：主题壳 + 全局浮层 + 底部浮岛 + 导航图的挂载点。
 *
 * 这一层只负责「谁在外面、谁在里面、谁盖在谁上面」：主题、整分时钟、扩散浮层、
 * 更新弹窗依次包裹；导航图本体见 [AppNavHost]，转场见 [AppTransitions]，
 * 路由契约见 [Routes]。
 */
@Composable
fun AppRoot(
    openTodayCount: Int = 0,
    openJwImportCount: Int = 0,
) {
    val appViewModel: AppViewModel = hiltViewModel()
    val updatePrompt: UpdatePromptViewModel = hiltViewModel()
    val settings by appViewModel.settings.collectAsStateWithLifecycle()
    val reveal = rememberRevealState()
    // 扩散期间先按旧主题渲染，旧帧录好之后才切新主题（renderedId 由扩散状态机给出）；
    // 播完由 settlingId 兜住 DataStore 回传延迟，避免闪回旧主题一帧。
    val renderedThemeId = reveal.renderedId ?: settings.themeId
    LaunchedEffect(renderedThemeId) {
        com.zhijian.schedule.core.ui.RevealTrace.log {
            "render theme=$renderedThemeId settings=${settings.themeId}"
        }
    }
    LaunchedEffect(settings.themeId) { reveal.onSettingsTheme(settings.themeId) }
    // 全 App 一根整分时钟：谁需要「现在」谁读，组合期不读就不会因为分钟刻度整页重组
    val appClock = rememberAppClock()
    CourseTheme(
        presetId = renderedThemeId,
        darkMode = settings.darkMode,
        gridStyle = settings.gridStyle,
    ) {
        // 扩散浮层要盖住导航、底栏与所有页面，所以挂在主题壳的根部
        CompositionLocalProvider(LocalClock provides appClock) {
            RevealHost(state = reveal) {
                AppScaffold(
                    openTodayCount = openTodayCount,
                    openJwImportCount = openJwImportCount,
                    reveal = reveal,
                )

                // 进入应用自动检查更新：静默检查，发现新版本才弹更新窗口（失败/已最新不打扰）
                LaunchedEffect(Unit) { updatePrompt.checkOnLaunch() }
                if (updatePrompt.promptVersion != null) {
                    UpdateDialog(onDismiss = { updatePrompt.dismiss() })
                }
            }
        }
    }
}

/**
 * 页面宿主：一个 Scaffold 里同时坐着导航图与悬浮于其上的浮岛。
 *
 * 浮岛不参与内容布局（页面按各自的 IslandContentPadding 让位），只按当前目的地
 * 决定显隐；扩散浮层与入口卡回收浮层则永远盖在最上层。
 */
@Composable
private fun AppScaffold(
    openTodayCount: Int,
    openJwImportCount: Int,
    reveal: RevealState,
) {
    val navController = rememberNavController()
    // 切页单飞队列：转场落位窗口内的快速连点合并成「最后一次意图、一次干净转场」。
    // 没有它，AnimatedContent 的打断路径会产出「三页同框 + 页间缝隙 + 目的地迟到落位」的
    // 病灶帧（backward 方向读作「画面从左上角打开」，真机 10x 慢放钉死，见
    // docs/reviews/2026-10-31-切页打断三页同框根因.md）。
    val tabSwitchScope = rememberCoroutineScope()
    val tabSwitchContext = LocalContext.current
    val tabSwitchQueue =
        remember(tabSwitchScope, tabSwitchContext) {
            TabSwitchQueue(
                scope = tabSwitchScope,
                // 预算随系统「动画时长」缩放折算（10x 慢放下转场真的要 2.2s，固定 260ms 会漏）
                budgetMs = { animatorScaledBudgetMs(tabSwitchContext) },
                nowMs = systemMonotonicMs,
                navigate = { route -> navController.navigateToTab(route) },
            )
        }
    val entryTransitions = remember { ProfileEntryTransitions() }
    // 二级页持续录进这个图层，返回时浮层直接重绘它（无位图读回）
    val entryLayer = rememberGraphicsLayer()
    // 浮岛收敛状态：由三个根页的纵向滚动源驱动（见 IslandScroll.kt）。
    // 挂在 AppScaffold 而不是浮岛内部——浮岛自己监听手势会与页面滚动抢事件。
    val islandCollapse = rememberIslandCollapseState()
    // 三个根页共用的入场闸门：宿主创建一次，页面只读、由页面自己关闸（见 RootEntrancePolicy）
    val entrance = rememberRootEntranceGate()
    // 二级页的入场闸门：同上一条规矩，按路由各记一次（见 SecondLevelEntrancePolicy）。
    // 放在宿主这一层而不是页面内部，才能跨 back stack entry、跨 Activity 重建都算数
    val secondLevelEntrance = rememberSecondLevelEntranceGate()
    val navState =
        remember(entrance, secondLevelEntrance) {
            AppNavHostState(
                reveal = reveal,
                islandCollapse = islandCollapse,
                entryTransitions = entryTransitions,
                entryLayer = entryLayer,
                entrance = entrance,
                secondLevelEntrance = secondLevelEntrance,
            )
        }
    // 入口卡单飞：窗口内的第二次点击丢弃（两张不同的卡会各压一层二级页，真机钉死。
    // 预算随系统动画缩放折算，与 TabSwitchQueue 同一套折算方式）
    val entryNavContext = LocalContext.current
    val entryNavigator =
        remember(entryNavContext) {
            ProfileEntryNavigator(
                budgetMs = { entryNavBudgetMs(entryNavContext) },
                nowMs = systemMonotonicMs,
                navigate = { route -> navController.navigateToProfileEntry(route) },
            )
        }
    // 入口卡的导航回调：五个入口共用同一个闸门。放在宿主而不是 ProfileScreen 里，
    // 是因为闸门要跨「我的」页的重组与重建活着（ProfileScreen 返回后会被销毁）
    val openEntry: (String) -> Unit =
        remember(entryNavigator) {
            { route -> entryNavigator.request(route) }
        }
    val colors = LocalCourseColors.current
    val tabs = RootTabs.all.map { it.tabItem() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // 状态栏/手势条图标明暗跟随 App 内深色模式：enableEdgeToEdge 只在 onCreate 定过一次，
    // 应用内切换深色不会重建 Activity，得在这里跟着 LocalIsDark 同步
    val view = LocalView.current
    val isDark = LocalIsDark.current
    LaunchedEffect(view, isDark) {
        val window = view.context.findWindow() ?: return@LaunchedEffect
        val controller = WindowInsetsControllerCompat(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }
    // 浮岛只在三个 tab 根页显示；二级页隐藏（内容也不再为其预留空间）。
    // 比的是**叶子路由**（isRootRoute），不是 tab 归属：按归属判会在成绩页等二级页也显示浮岛
    val showBottomBar = RootTabs.isRootRoute(currentDestination?.route)
    // 玻璃主题：把根内容录制成可折射背景图层（绘制指令级复用，零截屏；其余主题返回 null 零开销）。
    // 时钟由这里统一持有：录制层与浮岛共用同一拍，折射背景才不会落后于页面
    val preset = LocalCoursePreset.current
    val metalActive = preset.metal != null
    // ---- 水银镜面：金属时钟（逐帧，不量化）+ 陀螺仪 + 屏幕空间反射背景 ----
    // 金属与玻璃共用「录制内容图层 + RenderEffect 采样」这条技术路线，但光学相反：
    // 玻璃沿法线向心采样（折射），金属沿反射方向采样（镜面反射）。
    val metalClock = if (metalActive) rememberMetalClock() else null
    val metalGyro = if (metalActive) rememberMetalGyro() else null
    val metalBackdrop = rememberMetalBackdrop(enabled = metalActive)

    // 金属时钟与倾角下发给全 App 的所有金属元件：一处持有、处处共用同一拍，
    // 避免每个按钮各自起一条 60fps 循环（那会是上百条协程）。非金属主题此处为 null，零成本。
    CompositionLocalProvider(
        LocalMetalClock provides metalClock,
        LocalMetalGyro provides metalGyro,
    ) {
        Scaffold { _ ->
            // 真全面屏：不再用系统栏 padding 裁切内容——NavHost 铺满整屏，
            // 顶部交给轻纱檐（StatusBarVeil）、底部交给浮岛与各页的底部预留。
            // 二级页自己的 TopAppBar/Scaffold 会接管 insets，视觉与原来一致。
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { entryTransitions.updateContentBounds(it.boundsInWindow()) },
            ) {
                // 全屏环境：金属主题的「房间」——极暗底 + 两团随重力漂移的柔光。
                // 铺在所有内容之下，给金属的反射方向一个可映的空间；其余主题不渲染。
                if (metalActive) {
                    MetalAmbientBackdrop(
                        clock = metalClock,
                        gyro = metalGyro,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                AppNavHost(
                    navController = navController,
                    state = navState,
                    currentDestination = currentDestination,
                    onOpenProfileEntry = openEntry,
                    modifier =
                        Modifier
                            .metalBackdropSource(
                                backdrop = metalBackdrop,
                                clock = metalClock,
                                enabled = showBottomBar,
                                baseColor = colors.bg,
                            ).onGloballyPositioned {
                                metalBackdrop?.onContentPositioned(it.boundsInWindow().topLeft)
                            },
                )

                // 状态栏轻纱：内容直接铺到状态栏底下（被裁剪的部分完整可见），
                // 这里只留一层轻底色保时钟/图标对比度
                StatusBarVeil()

                // 点实时胶囊进「今日」：计数变化时切一次 tab（等首帧后再导航，确保 NavHost 已就绪）
                LaunchedEffect(openTodayCount) {
                    if (openTodayCount > 0) {
                        withFrameNanos { }
                        navController.navigateToTab(Routes.TODAY_TAB)
                    }
                }

                // 点同步失败通知直达「教务导入」：切到我的 tab 再推入导入页（WebView 自动走 SSO 恢复/登录）
                LaunchedEffect(openJwImportCount) {
                    if (openJwImportCount > 0) {
                        withFrameNanos { }
                        navController.navigateToTab(Routes.PROFILE_TAB)
                        navController.navigate(Routes.PROFILE_JW_IMPORT) { launchSingleTop = true }
                    }
                }

                // 浮岛悬浮于内容之上：仅根页显示，进入二级页时滑出/返回时滑入（与页面 push/pop 同一弹簧）。
                // navigationBarsPadding 让岛浮在手势条正上方，内容从岛的底缘一直延伸到屏幕底。
                // 不参与内容布局（页面按各自的 IslandContentPadding 让位），避免转场期间内容随其变形。
                AnimatedVisibility(
                    visible = showBottomBar,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding(),
                    enter =
                        slideInVertically(animationSpec = Motion.SlideSpring, initialOffsetY = { it }) +
                            fadeIn(tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut)),
                    exit =
                        slideOutVertically(animationSpec = Motion.SlideSpring, targetOffsetY = { it }) +
                            fadeOut(tween(durationMillis = Motion.DUR_FAST)),
                ) {
                    FloatingIslandBar(
                        // 选中下标按 **tab 归属**（停在成绩页时「我的」仍选中）；匹配不到必须是 -1
                        selectedIndex = currentDestination.rootTab()?.index ?: -1,
                        itemCount = tabs.size,
                        metalClock = metalClock,
                        metalBackdrop = metalBackdrop,
                        collapse = islandCollapse,
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination.rootTab() == RootTabs.ofGraphRoute(tab.route)
                            var bounceTrigger by remember { mutableIntStateOf(0) }
                            IslandTabItem(
                                tab = tab,
                                selected = selected,
                                bounceTrigger = bounceTrigger,
                                collapse = islandCollapse,
                                onClick = {
                                    // 当前 tab：复点弹跳一次，并把页面滚回顶部（iOS 26 的同款习惯）。
                                    // 其他 tab：切换（切页本身也触发弹跳），回顶交给新页自己首帧归位。
                                    bounceTrigger++
                                    if (tab.rootRoute != currentDestination?.route) {
                                        // 切 tab 只做位移：入场闸门在宿主里，且只对冷启动首帧放行
                                        // 一次（见 RootEntrancePolicy）。这里**不要**再给任何一页
                                        // 开入场，否则就是「切页刷新、从右上方打开」的来源。
                                        // 也不直接 navigate：落位窗口内的连点必须经 TabSwitchQueue
                                        // 合并成一次干净转场，否则触发 AnimatedContent 打断路径。

                                        // 换 tab 一定把浮岛恢复正常态：收起只跟随「当前这一页」的滚动，
                                        // 换了页就不该继续矮着。翻周不算换页（那是 pager 内部），
                                        // 所以那条路径由 WeekGrid 的 islandActive 单独把关。
                                        islandCollapse.expand()
                                        tabSwitchQueue.request(tab.route)
                                    } else {
                                        navState.requestScrollToTop()
                                        islandCollapse.expand()
                                    }
                                },
                            )
                        }
                    }
                }

                // 返回回收浮层：盖在页面与底栏之上，把快照直接收进点按的入口卡
                if (entryTransitions.exitKey != null) {
                    // 回收期间吞掉返回键，避免落到「我的」页的上一级
                    BackHandler { }
                }
                ProfileEntryExitOverlay(
                    transitions = entryTransitions,
                    captureLayer = entryLayer,
                )
            }
        }
    }
}

/** 从 Compose 的 context 一路拆包到能拿到 Window 的 Activity */
private tailrec fun Context.findWindow(): Window? =
    when (this) {
        is Activity -> window
        is ContextWrapper -> baseContext.findWindow()
        else -> null
    }

/**
 * 根 tab → 浮岛条目：图标是 Compose 类型，留在这一层，不进纯逻辑的身份表。
 *
 * `route` 填**图路由**（条目选中态与 `navigateToTab` 用它），`rootRoute` 填**根页路由**
 * （「是否已在根页」与浮岛显隐用它）——两者不同名，不能互换。
 */
private fun RootTab.tabItem(): TabItem =
    TabItem(
        route = graphRoute,
        rootRoute = rootRoute,
        label = label,
        iconFilled =
            when (this) {
                RootTab.Today -> Icons.Filled.Star
                RootTab.Schedule -> Icons.Filled.DateRange
                RootTab.Profile -> Icons.Filled.Person
            },
        iconOutlined =
            when (this) {
                RootTab.Today -> Icons.Outlined.Star
                RootTab.Schedule -> Icons.Outlined.DateRange
                RootTab.Profile -> Icons.Outlined.Person
            },
    )
