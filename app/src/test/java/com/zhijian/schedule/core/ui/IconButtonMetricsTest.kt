package com.zhijian.schedule.core.ui

import com.zhijian.schedule.core.theme.Personality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 图标按钮（顶栏返回箭头、删除 / 刷新 / 关闭图标）的尺寸契约。
 *
 * ## 这个测试挡的是什么
 * MANGA 的 [TapIconButton] 会画一圈墨线。改造前它是个裸 `Box`：尺寸完全由里面的图标决定
 * （M3 图标默认 24dp），既没有内衬也没有最小尺寸。于是 24dp 的箭头墨迹正好撑满 24dp 的框，
 * 箭头笔画直接压在墨线上——真机上就是「返回箭头贴着边框」。
 *
 * 这属于**静默故障**：编译通过、点击可用、截图里也不报错，只是看起来廉价。
 * 所以尺寸不能靠调用点自觉传 padding，必须由这组纯函数给出确定值并由测试钉住。
 */
class IconButtonMetricsTest {
    @Test
    fun `标准图标框是 40dp`() {
        // 40dp 跟随 M3 的 IconButton 视觉尺寸（热区再由外层撑到 48dp）
        assertEquals(40f, ICON_BUTTON_BOX_DP, 0.01f)
    }

    @Test
    fun `两套人格的图标框尺寸相同`() {
        // 人格只改「怎么画」，不改「多大」。尺寸随人格漂移会让切换主题时顶栏高度跳变
        assertEquals(
            iconButtonBoxDp(Personality.MANGA),
            iconButtonBoxDp(Personality.CLASSIC),
            0.01f,
        )
    }

    @Test
    fun `标准框的内衬是 8dp`() {
        // (40 - 24) / 2 = 8dp：这是字形与墨线之间那条纸色缝隙的宽度
        assertEquals(8f, iconGlyphInsetDp(ICON_BUTTON_BOX_DP), 0.01f)
    }

    @Test
    fun `内衬大过 MANGA 的墨线`() {
        // 只「大过墨线」不够：墨线 2.5dp，内衬若只有 2.6dp，在 3x 屏上缝隙不到 1px，
        // 仍读作贴边。要求至少「墨线 + 1dp」的可见缝隙
        val stroke = Personality.MANGA.skin.strokeDp
        val inset = iconGlyphInsetDp(ICON_BUTTON_BOX_DP)
        assertTrue(
            "标准框内衬 ${inset}dp 不足以在墨线 ${stroke}dp 之外留出可见缝隙",
            inset >= stroke + 1f,
        )
    }

    @Test
    fun `框边长等于图标加两侧内衬`() {
        // 三个数必须自洽：改其中任何一个而忘了同步其余两个，这条会红
        assertEquals(
            "框边长与「图标 + 两侧内衬」对不上",
            ICON_GLYPH_DP + iconGlyphInsetDp(ICON_BUTTON_BOX_DP) * 2f,
            ICON_BUTTON_BOX_DP,
            0.01f,
        )
    }

    @Test
    fun `小框的内衬跟着收缩`() {
        // 弹窗里的关闭符用 28dp 框 + 13dp 图标。若套标准 8dp，28dp 只剩 12dp 内容区，
        // 比它自己声明的 13dp 还小
        val small = iconGlyphInsetDp(28f)
        assertTrue("28dp 小框的内衬 ${small}dp 应小于标准 8dp", small < 8f)
        assertEquals("28dp 框应收敛到 2dp 内衬", 2f, small, 0.01f)
    }

    @Test
    fun `内衬永不为负也永不吃光内容区`() {
        // 极端取值下不能让 padding 把内容测量成 0（图标会直接消失）
        for (box in listOf(12f, 16f, 20f, 24f, 28f, 34f, 40f, 48f)) {
            val inset = iconGlyphInsetDp(box)
            assertTrue("框 ${box}dp 的内衬 $inset 必须为正", inset >= 1f)
            assertTrue("框 ${box}dp 的内衬 $inset 吃光了内容区", inset * 2f < box)
        }
    }
}
