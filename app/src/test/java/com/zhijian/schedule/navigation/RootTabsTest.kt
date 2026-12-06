package com.zhijian.schedule.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 根 tab 身份表：三个根 tab 的顺序、图路由、根页路由与底栏标签的唯一来源。
 *
 * 钉住的契约：任何一处「这是哪个 tab / 是不是根页」的判定都只能查这张表，
 * 不许再各自手写一份路由集合——改一处漏一处不会报错，只会静默改行为。
 */
class RootTabsTest {
    @Test
    fun barOrderIsTodayScheduleProfile() {
        assertEquals(listOf(RootTab.Today, RootTab.Schedule, RootTab.Profile), RootTabs.all)
        assertEquals(listOf(0, 1, 2), RootTabs.all.map { it.index })
    }

    @Test
    fun eachRootRouteMapsToItsTab() {
        assertEquals(RootTab.Today, RootTabs.ofRootRoute(Routes.TODAY))
        assertEquals(RootTab.Schedule, RootTabs.ofRootRoute(Routes.SCHEDULE))
        assertEquals(RootTab.Profile, RootTabs.ofRootRoute(Routes.PROFILE))
    }

    @Test
    fun eachGraphRouteMapsToItsTab() {
        assertEquals(RootTab.Today, RootTabs.ofGraphRoute(Routes.TODAY_TAB))
        assertEquals(RootTab.Schedule, RootTabs.ofGraphRoute(Routes.SCHEDULE_TAB))
        assertEquals(RootTab.Profile, RootTabs.ofGraphRoute(Routes.PROFILE_TAB))
    }

    @Test
    fun secondLevelRoutesBelongToNoTab() {
        val secondLevel =
            listOf(
                Routes.SCHEDULE_EDITOR,
                Routes.SCHEDULE_IMPORTER,
                Routes.SCHEDULE_JW_IMPORT,
                Routes.TODAY_EDITOR,
                Routes.PROFILE_IMPORTER,
                Routes.PROFILE_JW_IMPORT,
                Routes.PROFILE_JW_SCRIPTS,
                Routes.PROFILE_SETTINGS,
                Routes.PROFILE_GRADES,
                Routes.PROFILE_EXAMS,
            )
        secondLevel.forEach { route ->
            assertNull(route, RootTabs.ofRootRoute(route))
            assertNull(route, RootTabs.ofGraphRoute(route))
            assertFalse(route, RootTabs.isRootRoute(route))
        }
    }

    @Test
    fun nullRouteBelongsToNoTab() {
        assertNull(RootTabs.ofRootRoute(null))
        assertNull(RootTabs.ofGraphRoute(null))
        assertFalse(RootTabs.isRootRoute(null))
    }

    @Test
    fun isRootRouteAgreesWithOfRootRoute() {
        val probes =
            listOf<String?>(
                null,
                Routes.TODAY,
                Routes.SCHEDULE,
                Routes.PROFILE,
                Routes.SCHEDULE_EDITOR,
                Routes.PROFILE_GRADES,
            )
        probes.forEach { route ->
            if (RootTabs.ofRootRoute(route) == null) {
                assertFalse(route, RootTabs.isRootRoute(route))
            } else {
                assertTrue(route, RootTabs.isRootRoute(route))
            }
        }
    }

    @Test
    fun graphAndRootRoutesAreAllDistinct() {
        val everyRoute = RootTabs.all.flatMap { listOf(it.graphRoute, it.rootRoute) }
        assertEquals(everyRoute.size, everyRoute.toSet().size)
    }

    @Test
    fun labelsMatchTheBar() {
        assertEquals(listOf("今日", "课表", "我的"), RootTabs.all.map { it.label })
    }
}
