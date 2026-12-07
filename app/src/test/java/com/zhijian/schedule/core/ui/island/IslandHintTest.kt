package com.zhijian.schedule.core.ui.island

import androidx.compose.ui.graphics.Color
import com.zhijian.schedule.core.theme.Accents
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.ThemePresets
import com.zhijian.schedule.core.theme.colorsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 失败态抖动的波形、两档语气的对比度下限，以及进度条轨道的可见度。
 *
 * 这三件事都只在真机上「看起来对不对」，本机单测守的是它们的**端点与下限**：
 * 波形起点／终点必须是 0，否则胶囊会在出现那一帧凭空一跳、或结束时硬切回原位；
 * 语气色与轨道色在每一套「皮肤 × 强调色 × 明暗」的浮岛面上都必须够亮，否则「没成」
 * 这件事根本看不见、或者进度条退化成一根自己变长的色块。这些毛病都不会抛异常，
 * 只会安静地做错事。
 */
class IslandHintTest {
    /**
     * 全部上屏组合：每套皮肤 × 每个可选强调色 × 亮暗。
     *
     * 语气色以 `colors.accent` 为起点求解（[IslandTokens.doneOn]），强调色是用户可选的，
     * 所以只测预设默认色会让「换个浅色点 → 对勾发灰」漏过去。
     */
    private val cases: List<Triple<String, CourseColors, Boolean>> =
        ThemePresets.all.flatMap { preset ->
            Accents.of(preset.personality).flatMapIndexed { index, option ->
                listOf(false, true).map { isDark ->
                    val label = preset.id + "/" + option.name + if (isDark) "/dark" else "/light"
                    Triple(label, preset.colorsFor(index, isDark), isDark)
                }
            }
        }

    @Test
    fun shakeStartsAndEndsAtZero() {
        assertEquals("p=0 必须没有位移，否则出现那一帧会凭空一跳", 0f, dampedShake(0f), 1e-6f)
        assertEquals("p=1 必须回到原位，否则抖动结尾是硬切", 0f, dampedShake(1f), 1e-6f)
    }

    @Test
    fun shakeIsBoundedByOne() {
        // 幅度是 6dp：比例一旦超过 1，胶囊会顶出既定的安全边距
        for (i in 0..1000) {
            val v = dampedShake(i / 1000f)
            assertTrue("比例 $v 越界，位移会超出既定的 6dp", abs(v) <= 1f + 1e-6f)
        }
    }

    @Test
    fun shakeActuallyMoves() {
        // 逐点采样取峰值：波形若被写成常量 0，失败态就只剩颜色变化，
        // 而那正是「用户没看屏幕时完全错过」的场景
        val peak = (0..1000).maxOf { abs(dampedShake(it / 1000f)) }
        assertTrue("峰值只有 $peak，抖动等于没做", peak > 0.5f)
    }

    @Test
    fun shakeDecaysTowardsTheEnd() {
        // 前半程峰值须明显大于后半程：失败的手感要「一下比一下弱」，
        // 恒定幅度会被读成「界面在持续抖」，像是卡住了
        fun peakOf(
            from: Int,
            to: Int,
        ) = (from..to).maxOf { abs(dampedShake(it / 1000f)) }
        val early = peakOf(0, 400)
        val late = peakOf(600, 1000)
        assertTrue("前半程 $early 应大于后半程 $late，否则读作持续抖动", early > late * 1.5f)
    }

    @Test
    fun shakeClampsOutOfRangeProgress() {
        // tween 收尾的浮点尾差偶尔会给出 1.0000001：夹住而不是外推
        assertEquals(0f, dampedShake(-1f), 1e-6f)
        assertEquals(0f, dampedShake(2f), 1e-6f)
    }

    /**
     * 失败色必须在浮岛面上达到图形门槛。
     *
     * 判据的底色取自 [IslandTokens.pillUnder]，与求解器用的是**同一个函数**——
     * 上一版这里写死 colors.surface，金属档上验的其实是错的底，
     * 于是「单测全绿、真机上对勾发灰」这种最坏的分歧得以存在。
     */
    @Test
    fun dangerColorMeetsGraphicContrastOnEverySkin() {
        for ((label, colors, _) in cases) {
            val solved = IslandTokens.dangerOn(colors)
            val under = IslandTokens.pillUnder(colors)
            val ratio = Contrast.ratio(solved, under)
            assertTrue("$label 的危险色只有 $ratio:1，低于图形门槛 3.0", ratio >= IslandTokens.MIN_ICON_CONTRAST)
        }
    }

    /**
     * 成功色同样必须在浮岛面上达到图形门槛。
     *
     * 成功档以 `colors.accent` 为起点——那是**页面**的语义色，保证的是
     * 「压在页面底色上」够醒目。浮岛换了底（surface）之后未必还够，
     * 所以必须用同一个求解器推到图形门槛。
     *
     * 这条与 [dangerColorMeetsGraphicContrastOnEverySkin] 成对存在，钉的正是
     * 「视觉统一」里最关键的一句：两档语气的**醒目程度**必须来自同一套求解，
     * 否则用户会以为更艳的那一档是更严重的错误。
     */
    @Test
    fun doneColorMeetsGraphicContrastOnEverySkin() {
        for ((label, colors, _) in cases) {
            val solved = IslandTokens.doneOn(colors)
            val under = IslandTokens.pillUnder(colors)
            val ratio = Contrast.ratio(solved, under)
            assertTrue("$label 的成功色只有 $ratio:1，低于图形门槛 3.0", ratio >= IslandTokens.MIN_ICON_CONTRAST)
        }
    }

    /**
     * 进度条轨道必须看得见。
     *
     * 轨道说的是「这条进度条总共有多少」。它看不见时，正在走的色条就变成
     * 一根无缘无故变长的东西——「还剩多少」这个唯一的语义整个丢掉。
     */
    @Test
    fun trackIsVisibleAgainstPillSurface() {
        for ((label, colors, _) in cases) {
            val track = IslandTokens.trackOn(colors)
            val under = IslandTokens.pillUnder(colors)
            val ratio = Contrast.ratio(track, under)
            assertTrue(
                "$label 的轨道只有 $ratio:1，低于 ${IslandTokens.MIN_TRACK_CONTRAST}",
                ratio >= IslandTokens.MIN_TRACK_CONTRAST,
            )
        }
    }

    /**
     * 已走段必须比轨道更醒目。
     *
     * 两段若反过来，进度条会读成「一开始就是满的、正在变空」——方向读反了，
     * 「还有多久」就变成了「已经过了多久」，而这条提示的全部意义是前者。
     *
     * 这条在 MANGA 上真的红过：MANGA 的 `border` 曾经填成近黑墨色，
     * 轨道 14.76:1 比已走段 4.90:1 还醒目。现在 `border` 只承担发丝线职责
     * （见 `ThemePresets.manga` 的字段注释），实测全部组合方向正确。
     */
    @Test
    fun progressFillOutweighsTrackOnEverySkin() {
        for ((label, colors, _) in cases) {
            val under = IslandTokens.pillUnder(colors)
            val track = Contrast.ratio(IslandTokens.trackOn(colors), under)
            val done = Contrast.ratio(IslandTokens.doneOn(colors), under)
            val failed = Contrast.ratio(IslandTokens.dangerOn(colors), under)
            assertTrue("$label 的成功段 $done 不比轨道 $track 醒目", done > track)
            assertTrue("$label 的失败段 $failed 不比轨道 $track 醒目", failed > track)
        }
    }

    /**
     * 两档语气**必须**拿到不同的图标。
     *
     * 这条钉的是一件已经量过的事：某些暖色强调色与失败用的正红 #E5484D 之间
     * 只有 1.25:1——颜色这一层在暖色主题上几乎不传递差别。
     * 所以真正把成功与失败分开的是图标（对勾 / 叉号）与文案，不是颜色
     * （WCAG 2.1 1.4.1 Use of Color）。
     *
     * 这条断言看着像废话，但它防的是一次很自然的"优化"：有人觉得「都是图标，
     * 统一用对勾更简洁」，于是两档就只剩明暗之差——色觉不同的用户从此分不出成败。
     */
    @Test
    fun tonesUseDistinctIcons() {
        assertNotEquals(
            "成功与失败必须是两个不同的图标，否则颜色一撞就分不出来",
            defaultIcon(IslandHintTone.Done),
            defaultIcon(IslandHintTone.Failed),
        )
    }

    /**
     * 三档语气的图标必须两两不同。
     *
     * 第二档（待办）与成功档共用同一支强调色，颜色这一层**不传递任何差别**——
     * 分开它们的只有图标与文案。若这里退化成「待办也用对勾」，一条「还差什么」
     * 的说明会被读成「已经办好了」，用户合上设置页就走了。
     */
    @Test
    fun allThreeTonesHaveDistinctIcons() {
        val icons = IslandHintTone.entries.map { defaultIcon(it) }
        assertEquals("三档语气必须各有各的图标", icons.size, icons.toSet().size)
    }

    /**
     * 待办档的**醒目程度**必须与成功档完全一致。
     *
     * 两档共用同一支颜色不是"顺手复用"，而是一条视觉契约：待办说的是
     * 「顺路去做一下」，它既不该比成功更吵（那会让一条待办读成告警），
     * 也不该更淡（那会让它读成可忽略的装饰）。任何一边单独换色都会破坏这条，
     * 而这类偏差在单看一张截图时是看不出来的。
     */
    @Test
    fun pendingToneSharesAccentWithDoneOnEverySkin() {
        for ((label, colors, _) in cases) {
            val pending = IslandTokens.doneOn(colors)
            val under = IslandTokens.pillUnder(colors)
            val ratio = Contrast.ratio(pending, under)
            assertTrue("$label 的待办档色只有 $ratio:1，低于图形门槛 3.0", ratio >= IslandTokens.MIN_ICON_CONTRAST)
        }
    }

    /**
     * 危险色必须与浮岛**底色**拉开图形门槛（而不是与强调色拉开）。
     *
     * 这是失败提示真正的可读性下限：叉号与进度条压在胶囊面上，
     * 与胶囊底色分不开就等于没画。与强调色的关系不设门槛——那件事交给图标解决。
     */
    @Test
    fun dangerIsReadableAgainstPillSurface() {
        for ((label, colors, _) in cases) {
            val danger = IslandTokens.dangerOn(colors)
            val under = IslandTokens.pillUnder(colors)
            val ratio = Contrast.ratio(danger, under)
            assertTrue("$label 的危险色压在胶囊面上只有 $ratio:1，图形门槛是 3.0", ratio >= IslandTokens.MIN_ICON_CONTRAST)
        }
    }

    /**
     * 轨道起点必须是**发丝线**而不是墨线。
     *
     * `border` 在两套皮肤里的职责不同：CLASSIC 的 border 就是描边色；
     * MANGA 的描边由皮肤层的粗墨线承担（`Skin.inkColorFor`），`border` 只给分隔线、
     * 网格线、进度条轨道用。它若被填成墨色，轨道会比已走段更醒目——
     * 实测近黑墨色 14.76:1，把「还剩多少」读成「已经过了多久」。
     *
     * 这条从**配色表**上钉住职责分工，而不是等 `progressFillOutweighsTrack` 在某个
     * 强调色下偶然变红：后者只会在数值越界时报错，说不清是哪里错了。
     */
    @Test
    fun borderIsAHairlineRatherThanInkOnEverySkin() {
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val colors = if (isDark) preset.dark else preset.light
                val label = preset.id + if (isDark) "/dark" else "/light"
                // 发丝线的定义：比正文淡得多——与 surface 的对比度必须低于正文的 1/2
                val borderVsSurface = Contrast.ratio(colors.border, colors.surface)
                val textVsSurface = Contrast.ratio(colors.text, colors.surface)
                assertTrue(
                    "$label 的 border 对 surface 有 $borderVsSurface:1，比正文 $textVsSurface:1 的一半还高——" +
                        "它读作墨线而不是发丝线，网格与进度条轨道会变成一片黑",
                    borderVsSurface < textVsSurface / 2.0,
                )
            }
        }
    }

    /**
     * 失败色与成功色在每一个组合下都必须是**不同的颜色**。
     *
     * 两者都走 `visibleOn` 求解：若某一档在某套皮肤下恰好与底色差得够远而原样返回，
     * 而另一档被推到同一个终点，两档就会撞成同一个色。
     */
    @Test
    fun dangerAndDoneStayDistinctOnEverySkin() {
        for ((label, colors, _) in cases) {
            val danger = IslandTokens.dangerOn(colors)
            val done = IslandTokens.doneOn(colors)
            assertNotEquals("$label 的成功色与失败色撞成了同一个颜色", danger, done)
        }
    }

    /** 轨道色与浮岛面必须真的不同，否则进度条没有参照物 */
    @Test
    fun trackIsNeverTheSameColorAsThePillSurface() {
        for ((label, colors, _) in cases) {
            assertNotEquals(
                "$label 的轨道色与浮岛面同色，进度条没有参照物",
                IslandTokens.trackOn(colors),
                IslandTokens.pillUnder(colors),
            )
        }
    }

    /** 危险色的起点不能被改成一个已经够亮的颜色，否则求解器会原样返回、失去「按底色校准」的意义 */
    @Test
    fun dangerBaseIsTheSharedDestructiveRed() {
        assertEquals(Color(0xFFE5484D), IslandTokens.DANGER_BASE)
    }
}
