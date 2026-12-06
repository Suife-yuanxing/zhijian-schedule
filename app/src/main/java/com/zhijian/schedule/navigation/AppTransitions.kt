package com.zhijian.schedule.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import com.zhijian.schedule.core.ui.Motion
import com.zhijian.schedule.feature.profile.PROFILE_ENTRY_HOLD_MS

// ---------- 全局转场动效（灵动有弹性：弹簧横滑 + 淡入微缩放） ----------

/** 二级页 push：新页从右整屏滑入；旧页向左退 1/3 视差并淡出，制造纵深 */
internal val pushEnter: EnterTransition =
    slideInHorizontally(animationSpec = Motion.SlideSpring, initialOffsetX = { it }) +
        fadeIn(tween(durationMillis = 220, easing = Motion.EaseOut))
internal val pushExit: ExitTransition =
    slideOutHorizontally(animationSpec = Motion.SlideSpring, targetOffsetX = { -it / 3 }) +
        fadeOut(tween(durationMillis = Motion.DUR_FAST))

/** 二级页 pop：当前页向右滑出，上一页从左侧 1/3 处滑回原位 */
internal val popEnter: EnterTransition =
    slideInHorizontally(animationSpec = Motion.SlideSpring, initialOffsetX = { -it / 3 }) +
        fadeIn(tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut))
internal val popExit: ExitTransition =
    slideOutHorizontally(animationSpec = Motion.SlideSpring, targetOffsetX = { it }) +
        fadeOut(tween(durationMillis = Motion.DUR_FAST))

/** tab 之间：淡入淡出 + 1~2% 微缩放，保持安静不抢戏 */
internal val tabEnter: EnterTransition =
    fadeIn(tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut)) +
        scaleIn(tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut), initialScale = 0.98f)
internal val tabExit: ExitTransition =
    fadeOut(tween(durationMillis = Motion.DUR_FAST)) +
        scaleOut(tween(durationMillis = Motion.DUR_FAST), targetScale = 0.99f)
internal val tabPopEnter: EnterTransition =
    fadeIn(tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut)) +
        scaleIn(tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut), initialScale = 0.99f)
internal val tabPopExit: ExitTransition =
    fadeOut(tween(durationMillis = Motion.DUR_FAST)) +
        scaleOut(tween(durationMillis = Motion.DUR_FAST), targetScale = 0.98f)

/**
 * 当前目的地所属的根 tab：沿 hierarchy 找图路由；不在任何 tab 图里时为 null。
 *
 * 放在这里而不是 `RootTabs`：它依赖 `NavDestination`，而 JUnit4（无 Robolectric）里
 * 构造不出导航目的地，所以这一层只能靠编译 + 逐条等价核对 + 真机验收。
 *
 * 下标来自 [RootTab.index]，[tabSwitchForward] 用它决定方向性滑动的方向：
 * 往右切（下标变大），新页从右侧滑入、旧页向左退场；往左切反向。
 * 页根都铺了不透明底色（与主题背景同色），旧页淡出时露出的底色与页面一致，不会出现色带。
 *
 * 转场本身的约束（两页位移之和为一整屏、落位预算必须盖住时长）见 [tabSlideEnter] 的说明。
 */
internal fun NavDestination?.rootTab(): RootTab? {
    val hierarchy = this?.hierarchy ?: return null
    return RootTabs.all.firstOrNull { tab -> hierarchy.any { it.route == tab.graphRoute } }
}

internal fun NavBackStackEntry.tabIndex(): Int? = destination.rootTab()?.index

internal fun NavBackStackEntry.isRootTab(): Boolean = RootTabs.isRootRoute(destination.route)

/** 两端 tab 下标的先后决定方向：true = 往右切（新页从右侧进来） */
internal fun tabSwitchForward(
    initialState: NavBackStackEntry,
    targetState: NavBackStackEntry,
): Boolean {
    val from = initialState.tabIndex()
    val to = targetState.tabIndex()
    return from != null && to != null && to > from
}

/**
 * 旧页退场时缩到的尺寸：88%。
 *
 * 纵深全靠这一条：旧页原地缩小 12%，读作「整页往屏幕深处退了一步」；
 * 新页满尺寸从侧面滑入盖上来，读作「从近处过来」。一近一远，层次由此而来。
 */
private const val TAB_DEPTH_EXIT_SCALE = 0.88f

/** 新页淡入的起点透明度：不完全透明起步，否则前几帧看不到「它从远处来」 */
private const val TAB_DEPTH_ENTER_ALPHA = 0.35f

/**
 * 根 tab 切换的**景深推入**（2026-12-06 起）：新页整屏从一侧滑入并淡入，
 * 旧页**原地**缩到 88% 并淡出（不做任何横向位移）。
 *
 * ## 为什么旧页不位移
 * 第一版让旧页「退 40% + 缩小」，真机 10x 慢放抓到病灶帧：旧页左边缘被裁掉一条、
 * 顶部徽标与文字重叠——`scaleOut` 与 `slideOutHorizontally` 在同一条转场里组合时，
 * 缩放锚点不在页面中心，缩放读成了「被裁」而不是「缩小」。这不是参数问题，
 * 靠调数值解决不了，所以改成**旧页零位移**：没有位移与缩放合成，锚点问题不成立。
 *
 * 代价是新页走满整屏行程（1.0），所以不再有「两页位移之和等于一整屏」那条约束——
 * 旧页留在原地被新页盖住，任何一帧都不会露出页边缝隙。
 *
 * ## 落位窗口必须盖住本转场时长
 * 本转场带 alpha，打断时「被重新指回目标的那一页 alpha 停在半途」会留下半透明幽灵帧——
 * 旧版靠「不碰 alpha」回避，现在只能靠 [TabSwitchQueue] 的落位预算从源头消掉打断。
 * 预算见 [TAB_SWITCH_SETTLE_BUDGET_MS]。
 */
internal fun tabSlideEnter(
    initialState: NavBackStackEntry,
    targetState: NavBackStackEntry,
): EnterTransition {
    val fromRight = tabSwitchForward(initialState, targetState)
    return slideInHorizontally(
        animationSpec = Motion.SlideSpring,
        initialOffsetX = { if (fromRight) it else -it },
    ) +
        fadeIn(
            animationSpec = tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut),
            initialAlpha = TAB_DEPTH_ENTER_ALPHA,
        )
}

/**
 * 旧页退场：**原地**缩到 [TAB_DEPTH_EXIT_SCALE] 并淡出，与两端身份无关，所以不接收参数。
 *
 * 不接收参数是刻意的：上一版它按方向做横向位移，才需要 [tabSwitchForward] 的结果；
 * 现在位移全部交给新页，若还留着 `initialState` / `targetState` 两个不用的参数，
 * 读代码的人会误以为方向仍参与其中。
 */
internal fun tabSlideExit(): ExitTransition =
    scaleOut(
        animationSpec = tween(durationMillis = Motion.DUR_MEDIUM, easing = Motion.EaseOut),
        targetScale = TAB_DEPTH_EXIT_SCALE,
    ) +
        fadeOut(
            animationSpec = tween(durationMillis = Motion.DUR_FAST, easing = Motion.EaseOut),
        )

// ---------- 「我的」入口卡 ↔ 二级页：共享容器变换 ----------

/** 目的地是否属于「我的」入口卡对应的二级页（这些页不参与整页横滑） */
internal fun isProfileEntryRoute(route: String?): Boolean = route in profileEntryRoutes

internal val profileEntryRoutes =
    setOf(
        Routes.PROFILE_IMPORTER,
        Routes.PROFILE_GRADES,
        Routes.PROFILE_EXAMS,
        Routes.PROFILE_SETTINGS,
    )

/**
 * 进入二级页时「我的」页保持原位，并延后销毁，给实时展开/中途收回当背景。
 * 位移只留 1px（约 0.5dp，肉眼不可见）：位移为 0 会被 Compose 判定为零距离动画
 * 直接完成，「我的」页会立刻销毁，展开与收回就只剩空底色。
 */
internal val profileEntryHoldEnter: EnterTransition =
    slideInHorizontally(
        animationSpec = tween(PROFILE_ENTRY_HOLD_MS, easing = Motion.EaseOut),
        initialOffsetX = { -1 },
    )
internal val profileEntryHoldExit: ExitTransition =
    slideOutHorizontally(
        animationSpec = tween(PROFILE_ENTRY_HOLD_MS, easing = Motion.EaseOut),
        targetOffsetX = { -1 },
    )

/** 目标/起始页是否属于某个 tab 根图：用于区分「tab 切换」与「进入/退出二级页」 */
internal fun NavBackStackEntry.isInTabGraph(): Boolean = destination.rootTab() != null

// ---------- 根 tab 与根页的转场选择（只做「选哪一条」，不改任何转场参数） ----------

/** 今日 / 课表 tab 图的进入 */
internal fun rootTabGraphEnter(
    initialState: NavBackStackEntry,
    targetState: NavBackStackEntry,
): EnterTransition =
    if (targetState.isRootTab() && initialState.isInTabGraph()) {
        tabSlideEnter(initialState, targetState)
    } else {
        tabEnter
    }

/**
 * 今日 / 课表 tab 图的退出。
 *
 * 只看「目标是谁」：退出转场与起点无关（旧页退场是原地缩放 + 淡出），所以不接收 `initialState`。
 */
internal fun rootTabGraphExit(targetState: NavBackStackEntry): ExitTransition =
    when {
        targetState.isRootTab() -> tabSlideExit()
        targetState.isInTabGraph() -> tabExit
        else -> pushExit
    }

/** 今日 / 课表 tab 图的 pop 进入；[revealNavigating] 必须由调用点在转场 lambda 内求值 */
internal fun rootTabGraphPopEnter(
    revealNavigating: Boolean,
    initialState: NavBackStackEntry,
): EnterTransition =
    when {
        revealNavigating -> EnterTransition.None
        initialState.isInTabGraph() -> tabPopEnter
        else -> popEnter
    }

/**
 * 三个根页的进入。
 *
 * [revealHold] 只对课表为 true：反向扩散回到课表时课表是被露出的一页，
 * 自己再滑入会留下被收走的编辑页重影；今日页不在编辑页的返回路径上，所以不判。
 */
internal fun rootPageEnter(
    initialState: NavBackStackEntry,
    targetState: NavBackStackEntry,
    revealHold: Boolean = false,
): EnterTransition =
    when {
        revealHold -> EnterTransition.None
        initialState.isInTabGraph() -> tabSlideEnter(initialState, targetState)
        else -> tabEnter
    }

/**
 * 今日 / 课表根页的退出。
 *
 * [revealHold] 两者都为 true：圆形扩散接管这一程时旧页静止不动，由浮层的旧帧顶住圆外。
 *
 * 与 [rootTabGraphExit] 同理：只看「目标是谁」，不接收 `initialState`。
 */
internal fun rootPageExit(
    targetState: NavBackStackEntry,
    revealHold: Boolean = false,
): ExitTransition =
    when {
        revealHold -> ExitTransition.None
        targetState.isRootTab() -> tabSlideExit()
        targetState.isInTabGraph() -> tabExit
        else -> pushExit
    }

/**
 * 「我的」tab 图的进入。
 *
 * 「我的」家族**完全不读扩散状态**：入口卡展开 / 回收走 `ProfileEntryTransitions` + 图层重绘，
 * 与圆形扩散是两条独立链路。所以这一组函数都不接收 `reveal` 参数。
 */
internal fun profileTabGraphEnter(
    initialState: NavBackStackEntry,
    targetState: NavBackStackEntry,
): EnterTransition =
    when {
        isProfileEntryRoute(targetState.destination.route) -> profileEntryHoldEnter
        targetState.isRootTab() && initialState.isInTabGraph() -> tabSlideEnter(initialState, targetState)
        else -> tabEnter
    }

/**
 * 「我的」tab 图与「我的」根页的退出（两处原本逐字相同）。
 *
 * 与 [rootTabGraphExit] 同理：只看「目标是谁」，不接收 `initialState`。
 */
internal fun profileTabExit(targetState: NavBackStackEntry): ExitTransition =
    when {
        isProfileEntryRoute(targetState.destination.route) -> profileEntryHoldExit
        targetState.isRootTab() -> tabSlideExit()
        targetState.isInTabGraph() -> tabExit
        else -> pushExit
    }

/** 「我的」tab 图与「我的」根页的 pop 进入（两处原本逐字相同） */
internal fun profileTabPopEnter(initialState: NavBackStackEntry): EnterTransition =
    when {
        isProfileEntryRoute(initialState.destination.route) -> EnterTransition.None
        initialState.isInTabGraph() -> tabPopEnter
        else -> popEnter
    }

/** 「我的」tab 图的 pop 退出 */
internal fun profileTabPopExit(initialState: NavBackStackEntry): ExitTransition =
    if (isProfileEntryRoute(initialState.destination.route)) ExitTransition.None else tabPopExit

/**
 * 底部 tab 切换：保存当前 tab 栈、恢复目标 tab 栈。
 *
 * popUpTo 的目标必须是**根图 id**，不能用 graph.findStartDestination()：
 * 那个扩展会一路递归到叶子（= today，today_tab 里的第一页），而第一次切换时
 * saveState 已经把 today 从返回栈上摘走；之后再切 tab，popUpTo 找不到目标就
 * 静默失败（NavController 只打一行 "Ignoring popBackStack"），于是每切一次就往
 * 返回栈里**追加**一份 tab 图。真机实测（PKG110 / v1.0.12）：今日→课表→我的，
 * 按一次返回落回课表、再按落回今日、第三下才退出——返回键变成了「逐个 tab 倒带」。
 * 连点 tab 时栈会无限增长，NavHost 每次导航要维护的 entry 越来越多，转场首帧的
 * 重组预算被历史页面吃掉；tabIndex() / isRootTab() 也会在同一路由的多份 entry 上
 * 得到重复判定，偶发挑错转场。
 */
internal fun NavHostController.navigateToTab(route: String) {
    // 切走之前先把**当前**这颗 tab 收回到根页，再存。
    //
    // 为什么要收（2026-11-01 真机复现 2/2）：saveState 保存的是「这一颗 tab 子树」，
    // 不只是根页。停在成绩 / 考试 / 设置这类二级页上被切走时（胶囊跳今日、同步失败通知
    // 跳教务导入、或用户自己点了别的 tab），二级页会跟着子树一起被存下来；下次点回这个
    // tab，restoreState 原样恢复，于是**点底栏「我的」直接落在成绩页**。
    // 更糟的是 showBottomBar 只在根页为真（AppRoot），此时底栏是隐藏的——用户看到
    // 「一个没有底栏、只能靠左上角箭头退出的二级页」，读作「回不到根页」。
    //
    // 收成根页之后再存，restoreState 恢复出来的就一定是根页。这也让「底栏点哪个 tab
    // 就落在哪个 tab 的根页」成为一条确定性规则，而不是「有时会」。
    popCurrentTabToRoot()
    navigate(route) {
        popUpTo(graph.id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** 当前目的地所属 tab 的根页路由；不在任何 tab 图里时返回 null */
private fun NavDestination.tabRootRoute(): String? = rootTab()?.rootRoute

/**
 * 把当前这颗 tab 的二级页全部弹掉，只留根页。
 *
 * 不经过入口页的回收浮层（ProfileEntryPage.onPop）：这条路径是「用户要去别的 tab」，
 * 页面本来就该立刻让位，播完 400ms 收拢再切反而拖慢。浮层状态 exitKey 全程为 null，
 * 不会有残留。
 */
internal fun NavHostController.popCurrentTabToRoot() {
    val current = currentDestination ?: return
    val rootRoute = current.tabRootRoute() ?: return
    // 已经在根页：一个字节都不动（多一次 popBackStack 会把根页自己弹掉）
    if (current.route == rootRoute) return
    popBackStack(rootRoute, inclusive = false)
}
