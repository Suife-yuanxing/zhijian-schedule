package com.zhijian.schedule.core.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalIsDark
import com.zhijian.schedule.core.theme.LocalPersonality
import com.zhijian.schedule.core.theme.Personality
import kotlin.math.ceil

/*
 * 皮肤层：页面与共享组件只说「这里有一张卡 / 一条线」，怎么画由 Personality 决定。
 *
 * ## 为什么需要这一层
 * 改造前卡片的画法散落在二十来个文件里（`background(colors.surface, RoundedCornerShape(...))`），
 * 金属主题靠 `metalCard` 这个 Modifier 逐处替换。皮肤层把同一个位置让给两套 Personality：
 * MANGA 画粗墨线 + 硬投影 + 网点，CLASSIC 画 hairline + 圆角。
 *
 * ## 三条硬规矩
 * 1. 皮肤层只读 LocalPersonality，不读任何页面状态——同一套皮肤在全部页面上一致。
 * 2. 硬投影必须画在内容之下：它用 drawBehind 落在卡片自己的 bounds 里向外偏移，
 *    因此调用点要把它放在 `clip` 之前（见 skinCard 的实现与 kdoc）。
 * 3. 不改交互：点击区域、涟漪、语义都不归皮肤层管，它只画。
 *
 * 材质档位 CardTone 在同包的 `CardTone.kt`。
 */

/** 当前皮肤的墨线色：MANGA 用正文色（近黑 / 暖白），CLASSIC 用 border */
@Composable
fun rememberInkColor(): Color = inkColorFor(LocalPersonality.current, LocalCourseColors.current)

/**
 * 墨线色的纯函数版本（单测要断言对比度，不能依赖 CompositionLocal）。
 *
 * MANGA 的墨线不走 `colors.border`：border 在 MANGA 里承担「发丝线」职责（分隔线、网格线、
 * 进度条轨道），两者必须不同，否则漫画的粗墨线会把网格画成一片黑。
 * 这里取 `colors.text`：MANGA 的正文色本就是近黑（亮档）/ 暖白（暗档），与墨线同色同义；
 * 读 token 而不是抄一份字面量，两处就不会各自漂移。
 *
 * 不需要 `isDark` 参数：明暗已经编码在传进来的 [CourseColors] 里。
 */
fun inkColorFor(
    personality: Personality,
    colors: CourseColors,
): Color =
    when (personality) {
        Personality.MANGA -> colors.text
        Personality.CLASSIC -> colors.border
    }

/** 硬投影色：MANGA 的投影是实心偏移色块（印刷错版），不是模糊阴影 */
@Composable
fun rememberShadowColor(): Color {
    val colors = LocalCourseColors.current
    return when (LocalPersonality.current) {
        // 暗色下 text 是暖白，画成投影会读成「卡片在发光」；改用纯黑实心块压住卡面
        Personality.MANGA -> if (LocalIsDark.current) Color.Black else colors.text
        Personality.CLASSIC -> Color.Transparent
    }
}

/**
 * 卡面背景的统一入口。
 *
 * @param shape 卡片圆角（必须与调用点的 clip 一致，否则墨线会露在形状外）
 * @param color 卡面底色
 * @param tone 材质档位
 *
 * ## 顺序为什么是「投影 → 底色 → 网点 → 墨线」
 * [drawBehind] 画的是**这层 Modifier 之下**的内容，但投影要落在卡片外面，
 * 所以它必须排在 clip 之前；调用点若先 clip 再 skinCard，投影会被裁掉。
 * 皮肤层自己不做 clip（形状由调用点决定），只负责按形状画底、画线。
 */
@Composable
fun Modifier.skinCard(
    shape: RoundedCornerShape,
    color: Color,
    tone: CardTone = CardTone.SURFACE,
): Modifier {
    val skin = LocalPersonality.current.skin
    val ink = rememberInkColor()
    val shadow = rememberShadowColor()
    val halftone = skin.halftone && tone != CardTone.INSET
    val stroke = strokeWidthFor(skin.strokeDp, tone).dp
    val offset = shadowOffsetFor(skin.hardShadowDp, tone).dp
    return this
        .drawBehind {
            if (offset > 0.dp) {
                // 硬投影：一块与卡片同形的实心色块，向右下偏移
                drawHardShadow(shape, shadow, offset.toPx())
            }
        }.background(color, shape)
        .then(if (halftone) Modifier.drawBehind { drawHalftone(ink) } else Modifier)
        .border(stroke, ink, shape)
}

/** 带 dp 圆角的便捷重载（多数调用点是临时构造 RoundedCornerShape） */
@Composable
fun Modifier.skinCard(
    radiusDp: Dp,
    color: Color,
    tone: CardTone = CardTone.SURFACE,
): Modifier = skinCard(RoundedCornerShape(radiusDp), color, tone)

/** 描边粗细：焦点卡比普通卡更粗一档，内嵌块比普通卡更细一档，动作面恒定取基础值 */
private fun strokeWidthFor(
    base: Float,
    tone: CardTone,
): Float =
    when (tone) {
        CardTone.RAISED -> base + STROKE_STEP_DP
        CardTone.INSET -> (base - STROKE_STEP_DP).coerceAtLeast(MIN_STROKE_DP)
        CardTone.SURFACE, CardTone.ACTION -> base
    }

/**
 * 投影偏移：焦点卡更远，内嵌块不投影，动作面恒定取基础值。
 *
 * [CardTone.ACTION] 必须在 MANGA 下恒定带投影：按钮与入口是「可以按的东西」，
 * 漫画里它们靠硬投影与卡面区分层级；一旦按底色深浅决定投不投影，强调色浅底的动作面
 * 就会退化成一块平涂色块（这正是「按钮风格不够强烈」的成因）。
 */
private fun shadowOffsetFor(
    base: Float,
    tone: CardTone,
): Float =
    when (tone) {
        CardTone.RAISED -> base + SHADOW_RAISED_EXTRA_DP
        CardTone.INSET -> 0f
        CardTone.SURFACE, CardTone.ACTION -> base
    }

/**
 * 画硬投影：与卡片同形的实心圆角矩形，向右下偏移。
 *
 * 不用 `Modifier.shadow`：那是模糊阴影，读作「深度」；漫画的投影是**印出来的色块**，
 * 边缘必须是硬的——模糊一下就不再是漫画，而是普通的卡片阴影。
 */
private fun DrawScope.drawHardShadow(
    shape: RoundedCornerShape,
    color: Color,
    offsetPx: Float,
) {
    if (offsetPx <= 0f || color.alpha <= 0f) return
    // 圆角直接取形状自己的四档（调用点传的都是 RoundedCornerShape，不走 Outline）：
    // Outline.Rounded.roundRect 在不同 Compose 版本里暴露的属性不一致，而
    // RoundedCornerShape 的 cornerSize 是稳定的公开 API。
    val radiusPx = shape.topStart.toPx(size, this)
    translate(offsetPx, offsetPx) {
        drawRoundRect(
            color = color,
            cornerRadius = CornerRadius(radiusPx, radiusPx),
        )
    }
}

/**
 * 画网点：等间距的实心小圆点，模拟漫画印刷的网屏。
 *
 * 网点是**极淡**的一层（alpha 约 0.07）：它的作用是让纯色卡面读作「印刷纸」而不是
 * 「纯色块」，浓度一高就变成噪音，文字会被网点吃掉。
 * 圆点半径随卡片尺寸取小值，保证小卡片上也只有几行网点、不会糊成一片。
 */
private fun DrawScope.drawHalftone(ink: Color) {
    val step = HALFTONE_STEP.toPx()
    val radius = HALFTONE_RADIUS.toPx()
    if (step <= 0f || size.minDimension <= 0f) return
    val dot = ink.copy(alpha = HALFTONE_ALPHA)
    val rows = ceil(size.height / step).toInt()
    val cols = ceil(size.width / step).toInt()
    for (row in 0..rows) {
        // 奇数行错开半格：正交网格会读作「格子」，错位之后才是网屏
        val shift = if (row % 2 == 0) 0f else step / 2f
        for (col in 0..cols) {
            val x = col * step + shift
            val y = row * step
            if (x > size.width + radius || y > size.height + radius) continue
            drawCircle(color = dot, radius = radius, center = Offset(x, y))
        }
    }
}

/** 材质档位之间描边粗细的一档差：0.5dp —— 肉眼能分辨，但不会让焦点卡读成另一种形状 */
private const val STROKE_STEP_DP = 0.5f

/** 描边下限：1dp —— 再细就压不住同色系边界（MANGA 的 INSET 档也保留 hairline） */
private const val MIN_STROKE_DP = 1f

/** 焦点卡投影比普通卡多出的偏移：2dp —— 「浮起」要有距离差，否则与普通卡读作同一层 */
private const val SHADOW_RAISED_EXTRA_DP = 2f

/** 网点间距：8dp —— 再密就成了灰底，再疏就读不出网屏 */
private val HALFTONE_STEP = 8.dp

/** 网点半径：0.7dp —— 在 2x~3x 屏上是一颗可见但不抢眼的小点 */
private val HALFTONE_RADIUS = 0.7.dp

/** 网点浓度：0.07 —— 只改「纸感」，不改文字对比度 */
private const val HALFTONE_ALPHA = 0.07f
