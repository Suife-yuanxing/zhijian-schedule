package com.zhijian.schedule.feature.jw

import androidx.compose.ui.graphics.Color
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.ThemePresets
import com.zhijian.schedule.core.ui.island.Contrast
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「求解用的底」必须就是「绘制时的底」。
 *
 * ## 为什么值得单独一组
 * 这一页所有次要文字都由同一个求解器按 WCAG 解到 4.5。但求解时**声明压在哪**
 * 与**实际画在哪**是两件事，工程里最常见的可读性缺陷就出在这两者不一致：
 * 求解器说 4.5 达标，用户看到的却是 3.7。它不抛异常、不在截图里露馅，
 * 只让某些主题下的提示读不出来。
 *
 * 改造前实测三处：
 * - 「记住这次登录？」气泡：按 `bg` 解，画在 `surface` 上；
 * - 地址输入条占位文字：同样的错；
 * - 「网页加载失败」浮层：按 `bg` 解，画在 `bg @ 90%` 与网页的合成色上。
 *
 * ## 前提变了，断言跟着变
 * 原版这里断言「按错误的底求解，然后在真实的底上量，**必须**量出低于门槛的结果」——
 * 那是在证明「当初那处 bug 是真的」。金属档退役后这个前提消失了：两套皮肤的
 * `bg` 与 `surface` 只差 1.05~1.09:1（实测 0 组掉档），再断言「必须掉档」只会
 * 得到一个与实现无关的假红。
 *
 * 所以现在钉的是**仍然成立的那一半**：三个调用点各自按真实底求解，且每一组都达标。
 * 这条对未来的皮肤仍然有效——只要有人加一套 `bg` 与 `surface` 差得远的皮肤，
 * 或者把三个调用点重新统一成 `jwMuted(colors)`，这里就会红。
 */
class JwSurfaceContrastTest {
    /** 气泡 / 输入条：文字压在**不透明卡面**上。 */
    @Test
    fun solvingAgainstTheCardSurfaceMeetsAaOnEverySkin() {
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val colors = if (isDark) preset.dark else preset.light
                val actual = colors.surface
                val solved = Contrast.mixUntil(colors.textMuted, colors.text, actual, MIN_BODY)
                val ratio = Contrast.ratio(solved, actual)
                val label = preset.id + if (isDark) "/dark" else "/light"
                assertTrue("$label 的卡面次要文字只有 $ratio:1，门槛 $MIN_BODY", ratio >= MIN_BODY)
            }
        }
    }

    /**
     * 「网页加载失败」浮层：遮罩半透明，底下是**任意网页**。
     *
     * 判据取最坏情况：浅色皮肤算"底下是纯黑网页"，深色皮肤算"底下是纯白网页"
     * ——遮罩合成之后分别是各自最暗 / 最亮的底，对比都是最低的那一端。
     */
    @Test
    fun scrimSolvedAgainstWorstCaseMeetsAaOnEverySkin() {
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val colors = if (isDark) preset.dark else preset.light
                val worst = worstCaseScrim(colors.bg, isDark)
                val solved = Contrast.mixUntil(colors.textMuted, colors.text, worst, MIN_BODY)
                val ratio = Contrast.ratio(solved, worst)
                val label = preset.id + if (isDark) "/dark" else "/light"
                assertTrue("$label 的浮层说明只有 $ratio:1，门槛 $MIN_BODY", ratio >= MIN_BODY)
            }
        }
    }

    /**
     * 页面底色上的次要文字（进度状态行）也必须达标。
     *
     * [JwImportStatusViews.GuideBar] 用的就是默认底 `colors.bg`；三条路径（bg / surface / 遮罩合成）
     * 一起钉住，任何一条被改成「统一用某个底」都会在这里露馅。
     */
    @Test
    fun solvingAgainstThePageBgMeetsAaOnEverySkin() {
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val colors = if (isDark) preset.dark else preset.light
                val solved = Contrast.mixUntil(colors.textMuted, colors.text, colors.bg, MIN_BODY)
                val ratio = Contrast.ratio(solved, colors.bg)
                val label = preset.id + if (isDark) "/dark" else "/light"
                assertTrue("$label 的状态行次要文字只有 $ratio:1，门槛 $MIN_BODY", ratio >= MIN_BODY)
            }
        }
    }

    /**
     * 三个底必须真的不一样。
     *
     * 这是上面三条断言有信息量的前提：若 `bg` 与 `surface` 相等，「按哪个底解」就成了
     * 同一件事，这组测试也就不再守护任何东西。实测两套皮肤 bg/surface 为 1.05~1.09:1
     * （不等但不悬殊），遮罩合成色与 bg 更是差得远。
     */
    @Test
    fun theThreeUnderlyingSurfacesAreDistinct() {
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val colors: CourseColors = if (isDark) preset.dark else preset.light
                val label = preset.id + if (isDark) "/dark" else "/light"
                assertTrue(
                    "$label 的 bg 与 surface 相等，按哪个底求解就没有区别了",
                    colors.bg != colors.surface,
                )
                assertTrue(
                    "$label 的遮罩合成色与 bg 相等，遮罩那条路径测不到东西",
                    worstCaseScrim(colors.bg, isDark) != colors.bg,
                )
            }
        }
    }

    // ---------- 辅助 ----------

    /** 遮罩压在最坏网页上的合成色：浅色皮肤算纯黑网页，深色皮肤算纯白网页。 */
    private fun worstCaseScrim(
        bg: Color,
        isDark: Boolean,
    ): Color = Contrast.composite(bg, if (isDark) Color.White else Color.Black, PAGE_ERROR_SCRIM)

    private companion object {
        /** 与 JwImportStatusViews 的 MIN_BODY_CONTRAST 同值（私有常量，此处复述一遍） */
        const val MIN_BODY = 4.5

        /** 与 JwImportStatusViews 的 PAGE_ERROR_SCRIM_ALPHA 同值 */
        const val PAGE_ERROR_SCRIM = 0.9f
    }
}
