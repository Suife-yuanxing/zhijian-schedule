package com.zhijian.schedule.core.ui.skin

import com.zhijian.schedule.core.theme.Personality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MANGA 课表页「分镜感」的参数契约。
 *
 * ## 为什么单独一个文件
 * 课块硬投影、网格格线、时段标签这三样是**同一件事的三面**：把课表页从「表格 + 色块」
 * 推到「一页漫画分镜」。它们的参数必须一起被钉住——只改其中一个，页面会读成半成品
 * （比如课块有投影但格线还是发丝线，投影就失去了「错版」的参照物）。
 *
 * ## 这些断言挡的是什么
 * 参数本身不会抛异常：投影偏移写错、格线 alpha 调太高，编译照样通过，
 * 只有截图才看得出来。所以把「取值范围」写成断言，让越界在单测里就红。
 *
 * 设计文档：docs/specs/2026-12-07-manga-schedule-panel-design.md
 */
class MangaPanelSpecTest {
    private val manga = Personality.MANGA.skin

    // ---------- 课块硬投影 ----------

    @Test
    fun `课块投影只在 MANGA 上且是卡片投影的一半量级`() {
        // 网格每列只有 63dp：课块投影必须比卡片（4dp）小一档，否则相邻课块的影子
        // 会把下一块整个吃掉。0 表示这一档不画投影。
        assertEquals("MANGA 课块投影应为 2dp", 2f, blockShadowDpFor(Personality.MANGA), 0f)
        assertEquals("CLASSIC 课块不投影", 0f, blockShadowDpFor(Personality.CLASSIC), 0f)
        assertTrue(
            "课块投影 ${blockShadowDpFor(Personality.MANGA)} 不应超过卡片投影 ${manga.hardShadowDp}",
            blockShadowDpFor(Personality.MANGA) < manga.hardShadowDp,
        )
    }

    @Test
    fun `课块投影不能小到读不出来`() {
        // 低于 1.5dp 在 3x 屏上与「没有投影」难以区分，这一档就白加了
        assertTrue(
            "课块投影 ${blockShadowDpFor(Personality.MANGA)}dp 太小，读不出错版",
            blockShadowDpFor(Personality.MANGA) >= 1.5f,
        )
    }

    // ---------- 网格分镜格线 ----------

    @Test
    fun `网格格线只在 MANGA 上走墨线`() {
        val mangaLine = gridRuleFor(Personality.MANGA)
        val classicLine = gridRuleFor(Personality.CLASSIC)
        assertTrue("MANGA 格线应当是墨线", mangaLine.usesInk)
        assertFalse("CLASSIC 格线不该是墨线（它靠色阶分层）", classicLine.usesInk)
    }

    @Test
    fun `MANGA 格线比 CLASSIC 粗`() {
        val mangaWidth = gridRuleFor(Personality.MANGA).widthDp
        val classicWidth = gridRuleFor(Personality.CLASSIC).widthDp
        assertTrue(
            "MANGA 格线 ${mangaWidth}dp 应粗于 CLASSIC ${classicWidth}dp",
            mangaWidth > classicWidth,
        )
    }

    @Test
    fun `墨线格线的 alpha 压得住 63dp 的列`() {
        // 纯墨线（alpha 1.0）会把 63dp 的列压成一片黑，课块反而看不见。
        // 上限 0.30：再高就抢课块；下限 0.12：再低就读不出「格」。
        //
        // 只对**墨线**断言：CLASSIC 的格线是 border 系的浅色（guide），0.35 的浅色线
        // 与 0.35 的墨线视觉重量差一个量级——对它要求同一个上限是拿错尺子量。
        val rule = gridRuleFor(Personality.MANGA)
        assertTrue("MANGA 格线必须是墨线才受这条约束", rule.usesInk)
        assertTrue("MANGA 格线 alpha ${rule.alpha} 过高，会把列压成一片黑", rule.alpha <= 0.30f)
        assertTrue("MANGA 格线 alpha ${rule.alpha} 过低，读不出分镜格", rule.alpha >= 0.12f)
    }

    @Test
    fun `CLASSIC 格线保持发丝线量级`() {
        // CLASSIC 的格线不该变粗：一旦变粗就进入 MANGA 的语言
        val rule = gridRuleFor(Personality.CLASSIC)
        assertFalse("CLASSIC 格线不该用墨线", rule.usesInk)
        assertTrue("CLASSIC 格线应保持 1dp 发丝线，实际 ${rule.widthDp}", rule.widthDp <= 1f)
    }

    // ---------- 时段标题标签 ----------

    @Test
    fun `时段标题只在 MANGA 上做成反白标签`() {
        assertTrue("MANGA 时段标题应是反白标签", bandLabelIsTag(Personality.MANGA))
        assertFalse("CLASSIC 时段标题保持文字 + 细线", bandLabelIsTag(Personality.CLASSIC))
    }

    @Test
    fun `MANGA 的反白标签底色就是墨线色`() {
        // 标签底 = 墨色、字 = 纸色：与课块「墨线勾边」同一套语言；
        // 若底色另取一个值，标签会读成外来的一块
        assertEquals(
            "标签底色应与墨线同源",
            inkColorFor(Personality.MANGA, com.zhijian.schedule.core.theme.ThemePresets.manga.light),
            com.zhijian.schedule.core.theme.ThemePresets.manga.light.text,
        )
    }

    // ---------- 表头今日圈 ----------

    @Test
    fun `今日圈在 MANGA 上是近直角墨线圈`() {
        assertTrue("MANGA 今日圈应取课块圆角（近直角）", todayRingIsSquare(Personality.MANGA))
        assertFalse("CLASSIC 今日圈保持正圆", todayRingIsSquare(Personality.CLASSIC))
        // 近直角不能退化成方块：课块圆角 3dp 是「有角但不圆」
        assertTrue("MANGA 课块圆角应大于 0", manga.blockRadiusDp > 0f)
        assertTrue("MANGA 课块圆角应保持近直角", manga.blockRadiusDp <= 6f)
    }
}
