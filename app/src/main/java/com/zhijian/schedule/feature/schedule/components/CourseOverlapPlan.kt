package com.zhijian.schedule.feature.schedule.components

/** 一块课在同一列里占第几个泳道、这一簇重叠课程共分几栏 */
internal data class CourseLane(
    val index: Int,
    val count: Int,
)

/**
 * 同一星期几里时间重叠的课程分栏排布。
 *
 * 每门课本来占满整列；两门课同一周、同一天且节次相交时，旧实现会把两块画在同一位置，
 * 后画的把前一块完全盖住。这里按「相交的区间连通成一簇」分组：
 * - 互不重叠的课仍是整列（count = 1），排版完全不变；
 * - 同一簇里用贪心泳道把相交的课分到不同列，并统一按簇内最大泳道数等分宽度，
 *   这样同簇的块宽度一致，不会出现半宽块旁边贴着整列块。
 *
 * 纯函数，供 [CourseOverlay] 铺坐标与 JVM 单测共用。
 */
internal object CourseOverlapPlan {
    fun assign(spans: List<Pair<Int, Int>>): List<CourseLane> {
        if (spans.isEmpty()) return emptyList()
        val order = spans.indices.sortedWith(compareBy({ spans[it].first }, { spans[it].second }, { it }))
        val result = arrayOfNulls<CourseLane>(spans.size)
        var cluster = mutableListOf<Int>()
        var clusterEnd = 0

        fun flush() {
            if (cluster.isEmpty()) return
            val laneEnds = mutableListOf<Int>()
            val assigned = HashMap<Int, Int>()
            cluster.forEach { index ->
                val (start, end) = spans[index]
                val free = laneEnds.indexOfFirst { it < start }
                val lane =
                    if (free >= 0) {
                        laneEnds[free] = end
                        free
                    } else {
                        laneEnds += end
                        laneEnds.size - 1
                    }
                assigned[index] = lane
            }
            val count = laneEnds.size
            cluster.forEach { index -> result[index] = CourseLane(assigned.getValue(index), count) }
            cluster = mutableListOf()
            clusterEnd = 0
        }

        order.forEach { index ->
            val (start, end) = spans[index]
            if (cluster.isNotEmpty() && start > clusterEnd) flush()
            cluster += index
            clusterEnd = maxOf(clusterEnd, end)
        }
        flush()
        return result.map { it ?: CourseLane(0, 1) }
    }
}
