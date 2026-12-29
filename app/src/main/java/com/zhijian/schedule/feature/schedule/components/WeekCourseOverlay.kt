package com.zhijian.schedule.feature.schedule.components
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zhijian.schedule.core.data.db.CourseEntity
import com.zhijian.schedule.core.theme.LocalCoursePreset
import com.zhijian.schedule.core.theme.LocalIsDark
import com.zhijian.schedule.core.ui.Motion
import com.zhijian.schedule.core.ui.SeedShape
import com.zhijian.schedule.core.util.TimeUtils
import com.zhijian.schedule.feature.schedule.ScheduleUiState
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 逐个入场的节拍：每个课块比上一个晚 70ms 起播，顺序是**阅读顺序**——
 * 先按起始节次从上到下，同一节里再按周一→周日（序列见 [CourseOverlay]）。
 *
 * 70ms ≈ 4 帧：紧接着上一个起播，又不至于糊成一片；配合收紧后的 [Motion.CascadeEnter]
 * （约 220ms 落位），任一时刻只有两三个块在动，读起来就是「一个一个落下来」。
 *
 * 整轮封顶 700ms：块多时按个数压缩节拍（7 天排满 20 个块 → 约 36ms/个）。
 * 不封顶的话满周入场要 1.4s，比切页滑动（约 230ms）长出一个数量级，就成了拖尾。
 */
private const val ENTER_STEP_MS = 70L
private const val ENTER_TOTAL_CAP_MS = 700L

/** 单个块的入场延迟 = 序号 × 节拍；节拍随块数自适应，保证整轮不超过上限 */
private fun entranceStepMs(count: Int): Long =
    if (count <= 1) 0L else minOf(ENTER_STEP_MS, ENTER_TOTAL_CAP_MS / (count - 1))

/**
 * 正在上课时返回块底的「剩 X 分」：分钟向下取整、至少 1；不在课时内或时段缺起止时间返回 null。
 *
 * 从 [CourseCell] 里拆出来的两个理由：原来四个条件挤在一个 if 里（detekt 的
 * ComplexCondition 红线），而这段判定值得 JVM 单测——每分钟它都要决定今天那一列
 * 哪几块显示倒计时。
 */
internal fun remainingMinutes(
    now: LocalDateTime,
    start: LocalTime?,
    end: LocalTime?,
): Int? =
    if (start == null || end == null) {
        null
    } else if (now.toLocalTime() < start || now.toLocalTime() >= end) {
        null
    } else {
        Duration
            .between(now.toLocalTime(), end)
            .toMinutes()
            .toInt()
            .coerceAtLeast(1)
    }

/**
 * 课块层一次铺排的一切「不变事实」：数据（哪一周、可见哪几天）、几何（网格与列宽）、
 * 时机（时钟与级联闸门）。
 *
 * 打包的理由同 [BandScene]——[CourseOverlay] 与 [CourseCell] 原本各自收一长串同值参数，
 * 每个非「逐块变化」的量都要在两层签名上各添一项；打成一束后，逐块变化的只剩 course
 * 本身和它的序号、选中态。
 *
 * [CourseCell] 拆成独立 composable 的理由（订阅边界）不变：scene 携带的 clock 仍是 State，
 * 只有今天那一列的块会在组合期读它的 .value，其余列根本不订阅分钟。
 */
internal class CourseScene(
    val ui: ScheduleUiState,
    val week: Int,
    val visibleDays: List<Int>,
    val layout: GridLayout,
    val dayWidth: Dp,
    val clock: State<LocalDateTime>,
    val playEntrance: Boolean,
)

/** 某天某门课在列内的横向位置；不重叠时就是原来的整列 */
private data class PlacedCourse(
    val colIndex: Int,
    val course: CourseEntity,
    val lane: CourseLane,
    val isTodayColumn: Boolean,
    val selected: Boolean,
)

/** 所有课块：按绝对坐标铺在网格之上，跨时段也不会被裁 */
@Composable
internal fun CourseOverlay(
    scene: CourseScene,
    selectedCourseId: Long?,
    /** 点击时上抛 (course, 该块的扩散种子) */
    onCourseClick: (CourseEntity, SeedShape) -> Unit,
) {
    // 「今天」一天只换一次：派生值只服务「哪一列是今天」，整层不跟分钟走
    val today = remember(scene.clock) { derivedStateOf { scene.clock.value.toLocalDate() } }
    val todayDate = today.value

    // 入场序列：阅读顺序（先上后下，同一节内周一→周日），逐块延迟 = 序号 × 节拍。
    // 旧实现是「每列 +26ms、每行 +30ms」——延迟由坐标算出来，同一行/同一列的块几乎同时
    // 起播，一屏十来个块全挤在 340ms 里起完，读起来是一整片涌上来，不是逐个。
    val cells = mutableListOf<PlacedCourse>()
    scene.visibleDays.forEachIndexed { colIndex, day ->
        val dayCourses = scene.ui.coursesAt(scene.week, day)
        val lanes = CourseOverlapPlan.assign(dayCourses.map { it.startSection to it.endSection })
        dayCourses.forEachIndexed { index, course ->
            cells +=
                PlacedCourse(
                    colIndex = colIndex,
                    course = course,
                    lane = lanes[index],
                    isTodayColumn = scene.ui.dateOf(scene.week, day) == todayDate,
                    selected = course.id == selectedCourseId,
                )
        }
    }
    cells.sortWith(compareBy({ it.course.startSection }, { it.colIndex }, { it.lane.index }))
    val step = entranceStepMs(cells.size)

    cells.forEachIndexed { index, placed ->
        CourseCell(
            scene = scene,
            placed = placed,
            entranceDelayMs = index * step,
            onClick = { seed -> onCourseClick(placed.course, seed) },
        )
    }
}

/**
 * 单个课块：绝对坐标 + 内容。
 *
 * 单独拆成一个 composable 是为了**订阅边界**。块底的「剩 X 分」每分钟要变，但只有
 * 「今天那一列」需要它；如果这段逻辑留在 [CourseOverlay] 的 forEach 里，读一次时钟
 * 就会让整层（含另外四列）跟着重组。拆出来之后，今天这一列的几个块各自订阅分钟，
 * 其余列根本不读那个 State，一分钟一次的重组就只落在会变的那几个字上。
 */
@Composable
private fun CourseCell(
    scene: CourseScene,
    placed: PlacedCourse,
    /** 这一块在入场序列里的起播延迟（序号 × 节拍，见 entranceStepMs；< 0 关闭级联） */
    entranceDelayMs: Long,
    /** 点击时上抛本块的扩散种子（见 docs/specs/2026-11-07-edit-reveal-design.md） */
    onClick: (SeedShape) -> Unit,
) {
    val course = placed.course
    val sections = scene.ui.sections
    val layout = scene.layout
    val metrics = layout.metrics
    val startIndex = course.startSection.coerceIn(1, sections.size)
    val endIndex = course.endSection.coerceIn(startIndex, sections.size)
    val span = endIndex - startIndex + 1
    val preset = LocalCoursePreset.current
    val isDark = LocalIsDark.current

    // 只有今天这一列读时钟：正在上的课，块底显示「剩 X 分」
    val remainingMin =
        if (placed.isTodayColumn) {
            remainingMinutes(
                now = scene.clock.value,
                start = TimeUtils.parseTime(sections[startIndex - 1].startTime),
                end = TimeUtils.parseTime(sections[endIndex - 1].endTime),
            )
        } else {
            null
        }

    // 扩散种子：本块在根坐标系里的轮廓 + 课块圆角。位置只在布局变化时更新，
    // 点击那一下读到的就是此刻的实测矩形；首帧退化（Rect.Zero）由调用方兜底——
    // 跳过扩散直接导航（与空课块路径同一条规则）。
    val blockDp = preset.radius.blockDp
    val blockCornerPx = with(LocalDensity.current) { blockDp.dp.toPx() }
    val laneCount = placed.lane.count.coerceAtLeast(1)
    val laneWidth = (scene.dayWidth - 2.dp) / laneCount.toFloat()
    val laneGap = if (laneCount > 1) 1.dp else 0.dp
    var cellBounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .offset(
                x =
                    metrics.timeAxisWidth + scene.dayWidth * placed.colIndex + 1.dp +
                        laneWidth * placed.lane.index.toFloat(),
                y = layout.sectionTop(startIndex - 1) + 1.5.dp,
            ).width(laneWidth - laneGap)
            .height(metrics.sectionHeight * span - 3.dp)
            .onGloballyPositioned { cellBounds = it.boundsInRoot() },
    ) {
        CourseBlock(
            course = course,
            preset = preset,
            isDark = isDark,
            modifier = Modifier.fillMaxSize(),
            selected = placed.selected,
            // 逐个入场：延迟由序列序号给出（见 CourseOverlay）。
            // 只有本次进程第一次进入课表才播（playEntrance）；之后切回直接落位——
            // 否则每切一次 tab 整屏课块都要从 alpha=0 按阅读顺序重长一遍，读起来像刷新。
            entranceDelayMs = if (scene.playEntrance) entranceDelayMs else -1L,
            remainingMin = remainingMin,
            metrics = metrics,
            onClick = { onClick(SeedShape(bounds = cellBounds, cornerRadius = blockCornerPx)) },
        )
    }
}
