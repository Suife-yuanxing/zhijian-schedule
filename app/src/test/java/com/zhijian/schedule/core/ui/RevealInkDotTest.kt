package com.zhijian.schedule.core.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.max

/**
 * 今日页专属的「课程色点圆形扩散」契约。
 *
 * 它和课表页的圆角矩形种子是两套几何：起点是课程行左侧那颗色点本身，
 * 边界一直是正圆（只随半径变大），铺满的那一刻也不能留一条墨环硬边。
 * 这些性质在真机上只表现为「像不像从色点里晕开」，所以用纯几何断言钉死。
 */
class RevealInkDotTest {
    private val dotCenter = Offset(90f, 740f)
    private val dotRadius = 15f
    private val ink = Color(0xFF1F5A3A)
    private val dot = InkDotSeed(center = dotCenter, radius = dotRadius, ink = ink)
    private val bg = Color(0xFFFFFFFF)

    private fun state() = RevealState().apply { hostSize = IntSize(1080, 2376) }

    private fun farOf(
        center: Offset,
        w: Float = 1080f,
        h: Float = 2376f,
    ): Float {
        val dx = max(center.x, w - center.x)
        val dy = max(center.y, h - center.y)
        return hypot(dx, dy) + 2f
    }

    @Test
    fun `色点扩散先取帧再导航 取到后从色点起手`() {
        val s = state()
        var navigated = 0
        assertTrue(s.requestNavigation(dot, bg) { navigated++ })
        // 取帧前不导航，否则旧帧拍到的会是编辑页
        assertEquals(0, navigated)
        assertNull(s.active)

        s.beginReveal(null)

        assertEquals(1, navigated)
        assertTrue(s.navigating)
        // 色点扩散不是方块种子：没有徽章副本要重画
        assertNull(s.seed)
        val active = s.active!!
        assertEquals(RevealShape.InkDot(dotCenter, dotRadius, ink), active.shape)
        assertEquals(dotRadius, s.radiusOf(active), 0.01f)
    }

    @Test
    fun `正向从色点半径长到覆盖屏幕最远角`() {
        val s = state()
        s.requestNavigation(dot, bg) { }
        s.beginReveal(null)
        val active = s.active!!

        val far = farOf(dotCenter)
        s.progress.floatValue = 0f
        assertEquals(dotRadius, s.radiusOf(active), 0.01f)

        var prev = -1f
        for (i in 0..20) {
            s.progress.floatValue = i / 20f
            val r = s.radiusOf(active)
            assertTrue("半径必须单调不减", r >= prev - 1e-4f)
            prev = r
        }

        s.progress.floatValue = 1f
        assertEquals(far, s.radiusOf(active), 0.01f)
        // 四个角都必须落在圆内（+2 的抗锯齿留边保留）
        for (cx in listOf(0f, 1080f)) {
            for (cy in listOf(0f, 2376f)) {
                assertTrue(hypot(cx - dotCenter.x, cy - dotCenter.y) <= s.radiusOf(active))
            }
        }
    }

    @Test
    fun `反向与正向镜像 收回到色点半径`() {
        val fwd = state()
        fwd.requestNavigation(dot, bg) { }
        fwd.beginReveal(null)
        val a1 = fwd.active!!

        val rev = state()
        rev.requestNavigationBack(dot, bg) { }
        rev.beginReveal(null)
        val a2 = rev.active!!
        assertTrue(a2.reverse)

        val far = farOf(dotCenter)
        rev.progress.floatValue = 0f
        assertEquals(far, rev.radiusOf(a2), 0.01f)
        rev.progress.floatValue = 1f
        assertEquals(dotRadius, rev.radiusOf(a2), 0.01f)

        for (i in 0..10) {
            val t = i / 10f
            fwd.progress.floatValue = t
            rev.progress.floatValue = t
            assertEquals(
                "同一进度下正反两程应该拼成完整半径",
                dotRadius + far,
                fwd.radiusOf(a1) + rev.radiusOf(a2),
                0.01f,
            )
        }
    }

    @Test
    fun `墨环第 0 帧就在 末段淡完 不拖到铺满之后`() {
        // 第 0 帧墨环接替色点，不出现「先空一拍」的断点
        assertEquals(1f, inkDotEdgeAlpha(0f), 1e-6f)
        // 铺满前必须已经化干净，否则最后一帧会多出一条边
        assertEquals(0f, inkDotEdgeAlpha(0.95f), 1e-6f)
        assertEquals(0f, inkDotEdgeAlpha(1f), 1e-6f)
        var prev = 1f
        var i = 0
        while (i <= 20) {
            val a = inkDotEdgeAlpha(i / 20f)
            assertTrue("墨环不透明度必须单调不增", a <= prev + 1e-6f)
            prev = a
            i++
        }
    }

    @Test
    fun `今日页色点有独立的时长 但仍走同族缓动`() {
        val forward = revealTiming(reverse = false, themeSwitch = false, inkDot = true)
        assertEquals(Motion.DUR_REVEAL_DOT, forward.durationMillis)
        assertSame(Motion.EaseRevealAccelerate, forward.easing)

        val back = revealTiming(reverse = true, themeSwitch = false, inkDot = true)
        assertEquals(Motion.DUR_REVEAL_DOT_BACK, back.durationMillis)
        assertSame(Motion.EaseRevealDecelerate, back.easing)

        // 不影响普通页面扩散与换主题的既有时间线
        assertEquals(Motion.DUR_REVEAL, revealTiming(reverse = false, themeSwitch = false).durationMillis)
        assertEquals(Motion.DUR_REVEAL_THEME, revealTiming(reverse = false, themeSwitch = true).durationMillis)
    }

    @Test
    fun `转场进行中不受理新的色点扩散 收尾恢复空闲`() {
        val s = state()
        assertTrue(s.requestNavigation(dot, bg) { })
        assertFalse(s.requestNavigationBack(dot, bg) { })
        s.beginReveal(null)
        assertFalse(s.requestNavigation(dot, bg) { })
        s.finish()
        assertNull(s.active)
        assertTrue(s.requestNavigation(dot, bg) { })
    }
}
