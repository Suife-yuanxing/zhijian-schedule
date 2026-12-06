package com.zhijian.schedule.navigation

/**
 * 一个根 tab 的身份：底栏顺序、嵌套图路由、图内根页路由、底栏标签。
 *
 * 图路由（`today_tab`）与根页路由（`today`）**本来就不同名**，不能互换：
 * 前者是 `navigateToTab()` 的目标、底栏条目选中态比的是它；
 * 后者是「是否已在根页」与浮岛显隐比的那一个。
 *
 * 图标是 Compose 的 `ImageVector`，不进这张表——进了就破坏「零依赖可单测」。
 */
internal enum class RootTab(
    /** 底栏顺序：同时是方向性滑动的依据（往右切 = 下标变大） */
    val index: Int,
    /** 嵌套图路由 */
    val graphRoute: String,
    /** 图内根页（叶子）路由 */
    val rootRoute: String,
    /** 底栏标签 */
    val label: String,
) {
    Today(0, Routes.TODAY_TAB, Routes.TODAY, "今日"),
    Schedule(1, Routes.SCHEDULE_TAB, Routes.SCHEDULE, "课表"),
    Profile(2, Routes.PROFILE_TAB, Routes.PROFILE, "我的"),
}

/**
 * 根 tab 身份表：「有哪些根 tab、顺序如何、图路由与根页路由各是什么」的唯一来源。
 *
 * 纯逻辑：不碰 Compose、不碰导航库、不碰 `android.*`，JVM 单测直接钉住（RootTabsTest）。
 * 依赖 `NavDestination` 的 hierarchy 查表放在 `AppTransitions.kt` 的 `rootTab()` 里，
 * 因为它一旦依赖导航库就无法在 JUnit4（无 Robolectric）里构造目的地。
 */
internal object RootTabs {
    /** 按底栏顺序排列的全部根 tab */
    val all: List<RootTab> = RootTab.entries.sortedBy { it.index }

    /** 叶子路由 → 根 tab；不是任何一个根页时为 null */
    fun ofRootRoute(route: String?): RootTab? = all.firstOrNull { it.rootRoute == route }

    /** 图路由 → 根 tab；不是任何一颗 tab 图时为 null */
    fun ofGraphRoute(route: String?): RootTab? = all.firstOrNull { it.graphRoute == route }

    /** 叶子路由是否是某个根页 */
    fun isRootRoute(route: String?): Boolean = ofRootRoute(route) != null
}
