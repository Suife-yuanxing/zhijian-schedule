package com.zhijian.schedule.feature.today
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.CourseTone
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalCoursePreset
import com.zhijian.schedule.core.theme.LocalIsDark
import com.zhijian.schedule.core.theme.courseTone
import com.zhijian.schedule.core.ui.InkDotSeed
import com.zhijian.schedule.core.ui.Motion
import com.zhijian.schedule.core.ui.rememberTapHaptic
import com.zhijian.schedule.core.ui.skin.skinCard
import com.zhijian.schedule.core.util.TimeUtils
import java.time.LocalDateTime
import java.time.LocalTime

internal enum class DayPart(
    val label: String,
) {
    MORNING("上午"),
    AFTERNOON("下午"),
    EVENING("晚上"),
}

internal fun dayPartOf(time: LocalTime?): DayPart =
    when {
        time != null && time.hour < 12 -> DayPart.MORNING
        time != null && time.hour >= 18 -> DayPart.EVENING
        else -> DayPart.AFTERNOON
    }

@Composable
internal fun CourseRow(
    item: TodayCourseItem,
    clock: State<LocalDateTime>,
    isCurrent: Boolean,
    selected: Boolean,
    /** 点击时上抛本卡左侧课程色点的实测圆（今日页专属圆形扩散的种子） */
    onClick: (InkDotSeed) -> Unit,
) {
    // 行状态徽章（已结束/进行中）是本页最"密"的时间读者，让它自己订阅，
    // 一分钟只重算这一行，不再牵动整页
    val now = clock.value.toLocalTime()
    val colors = LocalCourseColors.current
    val finished = item.endTime != null && now.isAfter(item.endTime)
    val alpha = if (finished) 0.45f else 1f
    // 行也用课表色块的派生色：整页「这门课是什么颜色」只有一套算法
    val isDark = LocalIsDark.current
    val preset = LocalCoursePreset.current
    val tone =
        remember(item.course.color, isDark, preset.toneBias) {
            courseTone(Color(item.course.color), isDark, preset.toneBias)
        }
    val pressSource = remember { MutableInteractionSource() }
    val pressed by pressSource.collectIsPressedAsState()
    val tapHaptic = rememberTapHaptic()
    // 圆角跟皮肤走：MANGA 近直角、CLASSIC 是 12dp；扩散种子必须用同一个值，否则
    // 「从这张卡长出来」的轮廓四角与卡片对不上
    val cornerDp = preset.radius.cardDp.dp
    val shape = RoundedCornerShape(cornerDp)
    // 扩散种子：本卡左侧那颗课程色点在根坐标系里的实测圆；首帧退化（Rect.Zero）由调用方兜底
    var dotBounds by remember { mutableStateOf(Rect.Zero) }
    // 色点与墨环共用同一门课的墨色（已结束的课按行透明度一起变淡）
    val dotTint = tone.ink.copy(alpha = alpha)

    // 详情打开期间「弹起 + 描边 + 填充加深」；关闭动作一开始即快速回落（与面板滑出并行）
    val lift by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (selected) Motion.SelectionEnter else Motion.SelectionExit,
        label = "rowLift",
    )
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = Motion.PressSpring,
        label = "rowPress",
    )
    val ring = lift.coerceIn(0f, 1f)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            // 皮肤层在 clip 之前画硬投影（投影要落在卡片外），所以这里先 skinCard 再 clip
            .skinCard(shape = shape, color = lerp(tone.container, tone.line, 0.45f * ring))
            .graphicsLayer {
                val scale = press * (1f + 0.02f * lift)
                scaleX = scale
                scaleY = scale
                this.shape = shape
                clip = true
            }.border(2.dp, tone.ink.copy(alpha = 0.9f * ring), shape)
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current,
                onClick = {
                    tapHaptic()
                    val radius = minOf(dotBounds.width, dotBounds.height) / 2f
                    onClick(InkDotSeed(center = dotBounds.center, radius = radius, ink = dotTint))
                },
            ).padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(dotTint)
                .onGloballyPositioned { dotBounds = it.boundsInRoot() },
        )
        Spacer(Modifier.width(10.dp))
        RowTime(item, alpha, colors)
        RowInfo(item, alpha, colors, isCurrent)
        RowStatus(finished, isCurrent, tone, colors)
    }
}

/** 起止时间一列：80dp 定宽，结束时间缺席则只占一行 */
@Composable
private fun RowTime(
    item: TodayCourseItem,
    alpha: Float,
    colors: CourseColors,
) {
    Column(Modifier.width(80.dp)) {
        Text(
            text = item.startTime?.let { TimeUtils.formatTime(it) } ?: "—",
            fontSize = 12.sp,
            color = colors.text.copy(alpha = alpha),
            fontWeight = FontWeight.Medium,
        )
        item.endTime?.let {
            Text(
                text = TimeUtils.formatTime(it),
                fontSize = 11.sp,
                color = colors.textMuted.copy(alpha = alpha),
            )
        }
    }
}

/** 课程名 + 教室·教师副行；正在上的课名字加粗（RowScope：weight 只在行里可用） */
@Composable
private fun RowScope.RowInfo(
    item: TodayCourseItem,
    alpha: Float,
    colors: CourseColors,
    isCurrent: Boolean,
) {
    Column(Modifier.weight(1f)) {
        Text(
            text = item.course.name,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text.copy(alpha = alpha),
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
        val sub =
            listOf(item.course.room, item.course.teacher)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                fontSize = 12.sp,
                color = colors.textMuted.copy(alpha = alpha),
                maxLines = 1,
            )
        }
    }
}

/** 行尾状态角标：已结束置灰，正在上的课挂主题色「进行中」 */
@Composable
private fun RowStatus(
    finished: Boolean,
    isCurrent: Boolean,
    tone: CourseTone,
    colors: CourseColors,
) {
    if (finished) {
        StatusPill(
            text = "已结束",
            color = colors.textMuted,
            background = colors.border.copy(alpha = 0.18f),
        )
    } else if (isCurrent) {
        StatusPill(
            text = "进行中",
            color = tone.ink,
            background = tone.ink.copy(alpha = 0.12f),
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    color: Color,
    background: Color,
) {
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        modifier =
            Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(background)
                .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}
