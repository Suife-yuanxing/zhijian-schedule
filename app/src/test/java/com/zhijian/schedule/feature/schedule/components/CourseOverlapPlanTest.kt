package com.zhijian.schedule.feature.schedule.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CourseOverlapPlanTest {
    @Test
    fun emptyDayReturnsNoLanes() {
        assertEquals(emptyList<CourseLane>(), CourseOverlapPlan.assign(emptyList()))
    }

    @Test
    fun nonOverlappingCoursesKeepFullWidth() {
        val lanes = CourseOverlapPlan.assign(listOf(1 to 2, 3 to 4, 5 to 8, 9 to 12))
        assertEquals(List(4) { CourseLane(0, 1) }, lanes)
    }

    @Test
    fun twoCoursesInSameSlotSplitIntoTwoColumns() {
        val lanes = CourseOverlapPlan.assign(listOf(3 to 4, 3 to 4))
        assertEquals(listOf(CourseLane(0, 2), CourseLane(1, 2)), lanes)
    }

    @Test
    fun chainedOverlapsReuseFreedLane() {
        // 1-4 与 3-6 重叠，5-8 与 3-6 重叠但不与 1-4 重叠（4 < 5）
        val lanes = CourseOverlapPlan.assign(listOf(1 to 4, 3 to 6, 5 to 8))
        assertEquals(listOf(CourseLane(0, 2), CourseLane(1, 2), CourseLane(0, 2)), lanes)
    }

    @Test
    fun separateClustersDoNotShrinkEachOther() {
        // 晚些时段的冲突只影响那一簇，上午/下午其余课仍占整列
        val lanes = CourseOverlapPlan.assign(listOf(1 to 2, 3 to 4, 5 to 8, 6 to 8))
        assertEquals(
            listOf(CourseLane(0, 1), CourseLane(0, 1), CourseLane(0, 2), CourseLane(1, 2)),
            lanes,
        )
    }

    @Test
    fun partialOverlapWidensOnlyTheConnectedCluster() {
        // 1-4 和 3-4 重叠；5-8 不与其相交，应该回到整列
        val lanes = CourseOverlapPlan.assign(listOf(1 to 4, 3 to 4, 5 to 8, 6 to 8, 9 to 12))
        assertEquals(
            listOf(CourseLane(0, 2), CourseLane(1, 2), CourseLane(0, 2), CourseLane(1, 2), CourseLane(0, 1)),
            lanes,
        )
    }
}
