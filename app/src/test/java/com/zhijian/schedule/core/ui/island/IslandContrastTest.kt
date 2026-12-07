package com.zhijian.schedule.core.ui.island

import androidx.compose.ui.graphics.Color
import com.zhijian.schedule.core.theme.Accents
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.Personality
import com.zhijian.schedule.core.theme.ThemePresets
import com.zhijian.schedule.core.theme.colorsFor
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 浮岛对比度护栏。
 *
 * 这些用例钉住的是一次真机复现的问题：浮岛直接借用页面 textMuted，
 * 换成 surface 当底之后「纸本暖白」掉到 3.80、「清爽极简」掉到 2.99，
 * 选中液滴上的白字最差只有 2.75 —— 户外基本读不出来。
 *
 * 现在只剩两套 Personality，但强调色是用户可选的（每套 5~6 个），
 * 所以护栏遍历**全部组合**：任何一个色点换上去，浮岛都必须还读得出来。
 */
class IslandContrastTest {
    /**
     * 每一套「皮肤 × 强调色 × 明暗」的浮岛面配色。
     *
     * 走 [colorsFor] 而不是直接读 `preset.light/dark`：那才是 [com.zhijian.schedule.core.theme.CourseTheme]
     * 真正上屏的配色，测试与绘制必须是同一条路径。
     */
    private val cases: List<Triple<String, CourseColors, Boolean>> =
        ThemePresets.all.flatMap { preset ->
            Accents.of(preset.personality).flatMapIndexed { index, option ->
                listOf(false, true).map { isDark ->
                    val label = "${preset.name}/${option.name}/" + if (isDark) "dark" else "light"
                    Triple(label, preset.colorsFor(index, isDark), isDark)
                }
            }
        }

    @Test
    fun `未选中标签在每一套皮肤与强调色下都达到 AA`() {
        for ((label, colors, _) in cases) {
            val palette = IslandTokens.solve(colors)
            val ratio = Contrast.ratio(palette.muted, palette.under)
            assertTrue("$label 未选中标签对比度 $ratio 低于 4.5", ratio >= IslandTokens.MIN_TEXT_CONTRAST)
        }
    }

    @Test
    fun `选中态文字压在胶囊上达到 AA`() {
        for ((label, colors, _) in cases) {
            val palette = IslandTokens.solve(colors)
            val composed = Contrast.composite(palette.chip, palette.under, palette.chipAlpha)
            val ratio = Contrast.ratio(palette.selected, composed)
            assertTrue("$label 选中态对比度 $ratio 低于 4.5", ratio >= IslandTokens.MIN_TEXT_CONTRAST)
        }
    }

    @Test
    fun `收敛态图标仍达到图形门槛`() {
        // 收起后标签消失，只剩图标；图形门槛 3.0 是兜住「收起来也别看不见」的下限
        for ((label, colors, _) in cases) {
            val palette = IslandTokens.solve(colors)
            val ratio = Contrast.ratio(palette.muted, palette.under)
            assertTrue("$label 收敛态图标对比度 $ratio 低于 3.0", ratio >= IslandTokens.MIN_ICON_CONTRAST)
        }
    }

    @Test
    fun `求解器不会把已经达标的主色越调越远`() {
        val under = Color.White
        val base = Color(0xFF6750A4)
        val adjusted = Contrast.adjustUntil(base, under, Color.White, 0.90f, 4.5)
        // 动态取色原本就 5.10 达标，求解器应当原样返回
        assertTrue(adjusted == base)
    }

    @Test
    fun `每一套皮肤都必须描边兜住胶囊边界`() {
        // 淡胶囊与浮岛底同色系时边界会消失；描边是位移可读的唯一保证。
        // 旧版金属档靠珠子自己的球冠明暗与暗边、不描边；金属材质已退役，现在两套都靠描边。
        for ((label, colors, _) in cases) {
            val palette = IslandTokens.solve(colors)
            assertTrue("$label 缺胶囊描边", palette.chipEdgeAlpha > 0f)
        }
    }

    @Test
    fun `胶囊填充浓度保持克制不喧宾夺主`() {
        // M3 官方指示器与容器也只有 1.13:1；这是背景不是主体。
        // 若有人把 CHIP_ALPHA 调到 0.3 以上，这里会红——那是把导航件变成色块了。
        assertTrue(IslandTokens.CHIP_ALPHA <= 0.2f)
    }

    @Test
    fun `对比度公式与 WCAG 参考值一致`() {
        // 黑白 21:1、同色 1:1，是 WCAG 定义的两端
        assertTrue(Contrast.ratio(Color.Black, Color.White) > 20.9)
        assertTrue(Contrast.ratio(Color.White, Color.White) == 1.0)
    }

    /**
     * 全部 Personality 都必须注册强调色，且默认下标落在色板范围内。
     *
     * 这条挡的是「加了第三套皮肤却忘了给色板 / 默认下标越界」：
     * [Accents.resolve] 会静默兜底，兜底成功意味着用户选不到、也查不出为什么。
     */
    @Test
    fun `每套 Personality 的强调色表都非空且默认下标可用`() {
        for (personality in Personality.all) {
            val options = Accents.of(personality)
            assertTrue("${personality.title} 没有强调色", options.isNotEmpty())
            assertTrue(
                "${personality.title} 默认下标 ${personality.defaultAccentIndex} 越界",
                personality.defaultAccentIndex in options.indices,
            )
            // 下标越界时 resolve 必须落到默认色而不是抛异常
            assertTrue(
                "${personality.title} 越界下标没有落到默认色",
                Accents.resolve(personality, options.size + 5).id == options[personality.defaultAccentIndex].id,
            )
        }
    }
}
