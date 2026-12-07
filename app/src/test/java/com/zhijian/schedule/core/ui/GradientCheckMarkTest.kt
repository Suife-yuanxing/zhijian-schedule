package com.zhijian.schedule.core.ui

import androidx.compose.ui.graphics.Color
import com.zhijian.schedule.core.theme.Accents
import com.zhijian.schedule.core.theme.Personality
import com.zhijian.schedule.core.theme.ThemePresets
import com.zhijian.schedule.core.ui.island.Contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 渐变勾选标记与主题派生渐变的护栏。
 *
 * 钉住的是两次真机事故：
 * 1. 未选中态原本只有一层「白色 24%」的半透明底，压在纸色页面上与底色几乎同色，
 *    真机截图里整枚标记等于不存在 —— 所以 [GradientCheckMark] 必须支持 idleRingColor，
 *    且调用处必须传一个看得见的颜色。
 * 2. 勾原本一律用白色。浅色主题的强调色提亮之后接近白，白勾压上去实测约 2.2:1，
 *    远看是一枚空圆 —— 所以 [gradientStrokeColor] 要按亮度反解，而不是写死白色。
 *
 * 旧版这里遍历 6 套预设的固定强调色；现在强调色是**用户可选**的（每套 Personality 5~6 个），
 * 所以改成遍历全部可选项：任何一个色点被换成浅色，勾都必须还读得出来。
 */
class GradientCheckMarkTest {
    /**
     * 每个强调色在亮 / 暗两档下各算一次：用户换色点时 [com.zhijian.schedule.core.theme.CourseTheme]
     * 走 [com.zhijian.schedule.core.theme.ThemePreset.colorsFor]，App 里真正上屏的就是这两档。
     */
    private val accentCases: List<Pair<String, Color>> =
        Personality.all.flatMap { personality ->
            Accents.of(personality).flatMap { option ->
                listOf(
                    "${personality.title}/${option.name}/light" to option.light,
                    "${personality.title}/${option.name}/dark" to option.dark,
                )
            }
        }

    private val presetCases: List<Pair<String, Color>> =
        ThemePresets.all.flatMap { preset ->
            listOf("${preset.name}/light" to preset.light.accent, "${preset.name}/dark" to preset.dark.accent)
        }

    @Test
    fun `勾的颜色在每一个可选强调色下都与渐变底色达到图形门槛`() {
        for ((label, accent) in accentCases) {
            val gradient = accentGradient(accent)
            val stroke = gradientStrokeColor(gradient)
            // 勾横跨整条渐变，最坏的落点在亮度最接近勾色的那一端
            val worst = gradient.minOf { stop -> Contrast.ratio(stroke, stop) }
            assertTrue(
                "$label 勾色 $stroke 与渐变 $gradient 最差对比 $worst 低于 3.0",
                worst >= 3.0,
            )
        }
    }

    @Test
    fun `两套预设自带的强调色同样达标`() {
        for ((label, accent) in presetCases) {
            val gradient = accentGradient(accent)
            val stroke = gradientStrokeColor(gradient)
            val worst = gradient.minOf { stop -> Contrast.ratio(stroke, stop) }
            assertTrue("$label 勾色 $stroke 与渐变 $gradient 最差对比 $worst 低于 3.0", worst >= 3.0)
        }
    }

    @Test
    fun `派生渐变保留强调色的色相方向`() {
        // 起点压深、终点提亮——中间那一停必须是强调色本身，否则勾选态与主题脱钩
        for ((label, accent) in accentCases) {
            val gradient = accentGradient(accent)
            assertEquals("$label 渐变不是三停", 3, gradient.size)
            assertEquals("$label 中间一停不是强调色本身", accent, gradient[1])
        }
    }

    @Test
    fun `深色强调色仍然用白勾`() {
        // MANGA 的墨黑与 CLASSIC 的纯黑：提亮后依然压得住白勾 ——
        // 不能因为浅色档的毛病改成一律深勾
        val mangaInk = Accents.of(Personality.MANGA).first { it.name == "墨黑" }
        val classicBlack = Accents.of(Personality.CLASSIC).first { it.name == "纯黑" }
        for (accent in listOf(mangaInk.light, classicBlack.light)) {
            assertEquals("深色强调色 $accent 应配白勾", Color.White, gradientStrokeColor(accentGradient(accent)))
        }
    }

    @Test
    fun `浅色强调色改用深勾`() {
        // 成功绿提亮后接近白，白勾不可读
        val lightAccent = Color(0xFF2BB673)
        val stroke = gradientStrokeColor(accentGradient(lightAccent))
        assertTrue("浅色渐变应当换深勾，实际 $stroke", stroke != Color.White)
    }

    @Test
    fun `空渐变不会崩`() {
        assertEquals(Color.White, gradientStrokeColor(emptyList()))
    }
}
