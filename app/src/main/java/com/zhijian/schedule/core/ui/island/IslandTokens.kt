package com.zhijian.schedule.core.ui.island

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalIsDark

/**
 * 浮岛专用配色 Token。
 *
 * 与 [CourseColors] 的关系：浮岛是**悬浮层**，压的底比正文更亮（surface），
 * 直接借用页面 token 会掉档（实测 11 组里 7 组低于 WCAG AA）。所以这里独立求解，
 * 只作用于浮岛，不污染正文。
 */
data class IslandPalette(
    /** 未选中图标与标签：由 textMuted 向 text 混到刚好 ≥4.5 为止 */
    val muted: Color,
    /** 选中图标与标签 */
    val selected: Color,
    /** 选中胶囊 / 液滴的底色（已按对比度压深或提亮） */
    val chip: Color,
    /** 选中胶囊 / 液滴的填充浓度 */
    val chipAlpha: Float,
    /** 求解时假定的底层（用于单测复算） */
    val under: Color,
    /**
     * 胶囊描边浓度：淡胶囊与浮岛底同色系时边界会消失，靠这条 hairline 定义轮廓。
     */
    val chipEdgeAlpha: Float,
)

object IslandTokens {
    /** 选中胶囊填充浓度。 */
    const val CHIP_ALPHA = 0.13f

    /** 胶囊描边浓度：够定义边界、又不会读成「框住了一块色」 */
    const val CHIP_EDGE_ALPHA = 0.42f

    /**
     * 填充的纵向渐变系数：上缘更透、下缘更实（光从上面来）。
     *
     * 取 0.77 / 1.23，中点正好回到 1.0 —— 文字与图标压在胶囊中段，实测浓度仍是
     * [CHIP_ALPHA]，所以 `IslandContrastTest` 里按单一浓度复算的对比度结论继续成立。
     */
    const val CHIP_FILL_TOP = 0.77f
    const val CHIP_FILL_BOTTOM = 1.23f

    /**
     * 描边的纵向渐变系数：上缘受光更强、下缘收柔。
     *
     * 均值 ≈ 1.0，守住 [chipEdgeAlpha]「刚好定义边界」的浓度前提。
     */
    const val CHIP_EDGE_TOP = 1.24f
    const val CHIP_EDGE_BOTTOM = 0.71f

    /**
     * 果冻拉伸：宽度的最大增幅（相对胶囊自身，不是绝对 dp）。
     *
     * 为什么是比例：胶囊宽度随 tab 数与屏宽变，固定 dp 会让三 tab 手机上拉过头、
     * 平板上几乎看不出。+16% 时 88dp 胶囊长到 102dp，还压得住一格。
     */
    const val PILL_GROW = 0.16f

    /** 果冻拉伸：高度的最大压缩。宽了就矮，太多会读成扁条，太少看不出被拉长 */
    const val PILL_SQUASH = 0.11f

    /** 拉伸量分给「前缘」的比例：鼻尖先出去、尾巴拖在后面，才读作被拽着走 */
    const val PILL_LEAD = 0.62f

    /** 正文与图形共用的门槛：11sp 标签按 WCAG AA 正文算 */
    const val MIN_TEXT_CONTRAST = 4.5

    /** 图标在收敛态的最小门槛（图形 3.0），单测用来兜住「收起来也别看不见」 */
    const val MIN_ICON_CONTRAST = 3.0

    /**
     * 进度条**轨道**（没走到的部分）与浮岛面的最小对比度。
     *
     * 轨道是**参照物**，不是要读的图形。推到 3.0 它会和已走段争，读成两条并排的进度条；
     * 1.5 是「看得见但退在后面」的最低限度。
     */
    const val MIN_TRACK_CONTRAST = 1.5

    /**
     * 危险色：失败态那个红的**起点**。
     *
     * 与页面正文用的 #E5484D 同源（本工程删课、删除等破坏性操作都用它），
     * 但它压在浮岛面上未必够醒目——所以真正上屏的是 [dangerOn] 求解后的结果。
     */
    val DANGER_BASE = Color(0xFFE5484D)

    /**
     * 浮岛面在求解时假定的**底层色**。
     *
     * 集中在这里的理由：语气色、轨道色、文字三件事都要先回答「压在哪」，
     * 求解与断言取同一个数，漂移不可能发生。
     */
    internal fun pillUnder(colors: CourseColors): Color = colors.surface

    /**
     * 危险色在浮岛面上的取值：以 [DANGER_BASE] 为起点，推到与底色达到图形门槛（3.0）为止。
     *
     * 用图形门槛 3.0 而不是正文门槛 4.5：红只用于**图标与进度条**，
     * 文字一律用 [CourseColors.text]；把一个颜色通道推到 4.5 会让它亮得像荧光棒。
     */
    fun dangerOn(colors: CourseColors): Color = Contrast.visibleOn(DANGER_BASE, pillUnder(colors), MIN_ICON_CONTRAST)

    /**
     * 成功档的**上屏色**：以页面强调色为起点，推到与浮岛面达到图形门槛（3.0）为止。
     *
     * 与 [dangerOn] 走同一条公式：两档语气若各用各的取色规则，它们在同一块
     * 胶囊面上的**醒目程度**就会不一样——成功偏淡、失败偏艳，用户会以为后者更严重。
     */
    fun doneOn(colors: CourseColors): Color = Contrast.visibleOn(colors.accent, pillUnder(colors), MIN_ICON_CONTRAST)

    /**
     * 进度条**轨道**在浮岛面上的取值：以 [CourseColors.border] 为起点往正文色混，
     * 混到与浮岛面达到 [MIN_TRACK_CONTRAST] 为止。
     *
     * 往 text 混会同时移动明度与色相，压在任何一套皮肤的浮岛面上都保持同一套纸感；
     * 混向白或黑会让暖色皮肤的轨道泛灰、冷色皮肤的发紫。
     */
    fun trackOn(colors: CourseColors): Color =
        Contrast.mixUntil(colors.border, colors.text, pillUnder(colors), MIN_TRACK_CONTRAST)

    /** 求解一套浮岛配色。 */
    fun solve(colors: CourseColors): IslandPalette {
        val under = pillUnder(colors)
        return IslandPalette(
            muted = Contrast.mixUntil(colors.textMuted, colors.text, under, MIN_TEXT_CONTRAST),
            selected = colors.text,
            chip =
                Contrast.adjustUntil(
                    colors.accent,
                    under,
                    colors.onAccent,
                    CHIP_ALPHA,
                    MIN_TEXT_CONTRAST,
                ),
            chipAlpha = CHIP_ALPHA,
            under = under,
            chipEdgeAlpha = CHIP_EDGE_ALPHA,
        )
    }
}

/** 当前皮肤下的浮岛配色（皮肤 / 亮暗 / 强调色变化时重新求解） */
@Composable
fun rememberIslandPalette(): IslandPalette {
    val colors = LocalCourseColors.current
    val isDark = LocalIsDark.current
    return remember(colors, isDark) { IslandTokens.solve(colors) }
}

/**
 * 当前皮肤下、某档语气的上屏色。
 *
 * 与 [rememberIslandPalette] 同一套依赖：皮肤 / 亮暗 / 强调色任一变化都要重新求解，
 * 否则换皮肤之后那个色还停在上一套底色的解上。
 */
@Composable
fun rememberIslandTone(tone: IslandHintTone): Color {
    val colors = LocalCourseColors.current
    val isDark = LocalIsDark.current
    return remember(tone, colors, isDark) {
        when (tone) {
            // 待办与成功共用同一支强调色：它说的是「顺路去做一下」，不是「出事了」。
            IslandHintTone.Done, IslandHintTone.Pending -> IslandTokens.doneOn(colors)
            IslandHintTone.Failed -> IslandTokens.dangerOn(colors)
        }
    }
}

/** 当前皮肤下的进度条轨道色。 */
@Composable
fun rememberIslandTrack(): Color {
    val colors = LocalCourseColors.current
    val isDark = LocalIsDark.current
    return remember(colors, isDark) { IslandTokens.trackOn(colors) }
}

/**
 * 当前皮肤下浮岛面的实际底色（求解与绘制共用的那一个答案）。
 *
 * 存在的理由只有一个：挖空图标要用"胶囊自己的面"去画字形。
 */
@Composable
fun rememberIslandFace(): Color {
    val colors = LocalCourseColors.current
    return remember(colors) { IslandTokens.pillUnder(colors) }
}
