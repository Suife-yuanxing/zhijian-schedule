package com.zhijian.schedule.core.theme

import com.zhijian.schedule.core.ui.island.Contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * CLASSIC 换强调色时「整页跟着变」的契约。
 *
 * ## 为什么要染色
 * 改造前 `colorsFor` 只替换 `accent` / `onAccent` 两个 token，`bg` / `surfaceVariant` / `border`
 * 是 M3 的中性紫调固定值——换强调色时只有按钮和选中态变，页面底色纹丝不动。
 * 主人要的是整页跟着变。
 *
 * ## 染多少：物理上限，不是审美选择
 * 探查（`D:\dev-cache\classic-accent-probe`）实测：亮档 `bg` 的 OKLCH 明度是 0.98，
 * sRGB 在那个亮度上几乎没有彩度空间——目标彩度 0.022 被色域夹到 0.008，
 * 六个强调色里**靛蓝与堇紫的 bg 只差 ΔE 0.0026，肉眼不可辨**。
 *
 * 所以染色强度按 token 分档，页面变色主要靠 [surfaceVariant] 与 [border] 承载
 * （实测最差 ΔE 0.0079 / 0.0234，可辨），`bg` 只做极轻的同色相偏移。
 *
 * ## 这些断言挡的是什么
 * 染色把底色推深之后，`textMuted` 这类次要文字会第一个掉出 AA；
 * `border` 被染色推深会从「发丝线」变成「框」，CLASSIC 的层级语言就崩了。
 * 参数越界不抛异常，只有截图才看得出来，所以把门槛写进测试。
 */
class ClassicAccentTintTest {
    private val classic = ThemePresets.classic
    private val manga = ThemePresets.manga

    private fun cases(): List<Triple<String, Int, Boolean>> =
        Accents.of(Personality.CLASSIC).flatMapIndexed { index, option ->
            listOf(
                Triple("${option.name}·亮", index, false),
                Triple("${option.name}·暗", index, true),
            )
        }

    // ---------- 染色必须真的发生 ----------

    @Test
    fun `CLASSIC 换强调色时 surfaceVariant 与 border 跟着变色相`() {
        // 用两个色相差得最远的强调色比：靛蓝（272°）与陶土（35°）
        val indigo = classic.colorsFor(0, isDark = false)
        val terracotta = classic.colorsFor(1, isDark = false)
        assertNotEquals("surfaceVariant 没跟着强调色变", indigo.surfaceVariant, terracotta.surfaceVariant)
        assertNotEquals("border 没跟着强调色变", indigo.border, terracotta.border)
        assertNotEquals("bg 没跟着强调色变", indigo.bg, terracotta.bg)
    }

    @Test
    fun `surfaceVariant 与 border 的染色强度足以分辨最接近的一对强调色`() {
        // 靛蓝与堇紫是六色里色相最接近的一对（272° vs 294°）。
        // 探查实测：bg 上它们只差 ΔE 0.0026（不可辨），surfaceVariant 0.0079、border 0.0234（可辨）。
        // 这条钉住「页面变色靠 surfaceVariant + border 承载」这个结论不被改回去。
        val indigo = classic.colorsFor(0, isDark = false)
        val violet = classic.colorsFor(2, isDark = false)
        val svDelta = oklabDistance(indigo.surfaceVariant, violet.surfaceVariant)
        val borderDelta = oklabDistance(indigo.border, violet.border)
        assertTrue("surfaceVariant 在最接近的一对强调色间只差 ΔE $svDelta，不可辨", svDelta >= 0.004)
        assertTrue("border 在最接近的一对强调色间只差 ΔE $borderDelta，不可辨", borderDelta >= 0.004)
    }

    @Test
    fun `MANGA 不染色`() {
        // MANGA 的身份是「平涂印刷色块 + 墨线」，页面底色是纸色。
        // 染色会让纸变成彩色，漫画的印刷感就没了。
        val a = manga.colorsFor(0, isDark = false)
        val b = manga.colorsFor(1, isDark = false)
        assertEquals("MANGA 的 bg 不该染色", a.bg, b.bg)
        assertEquals("MANGA 的 surfaceVariant 不该染色", a.surfaceVariant, b.surfaceVariant)
        assertEquals("MANGA 的 border 不该染色", a.border, b.border)
    }

    @Test
    fun `surface 与正文色不参与染色`() {
        // surface 是卡片面（CLASSIC 靠 surface 与 bg 的色阶差分层），染了层级就没了；
        // text 是正文色，染了会破对比度。
        for ((name, index, isDark) in cases()) {
            val tinted = classic.colorsFor(index, isDark)
            val base = if (isDark) classic.dark else classic.light
            assertEquals("$name surface 被染色", base.surface, tinted.surface)
            assertEquals("$name text 被染色", base.text, tinted.text)
        }
    }

    @Test
    fun `textMuted 只在掉出 AA 时才动`() {
        // 暗档基线 textMuted/surfaceVariant = 4.533（余量 0.033），染色会把它推下 AA，
        // 所以它会按需往 text 方向混。但达标即停：亮档余量充足时必须原封不动。
        for ((name, index, isDark) in cases()) {
            val tinted = classic.colorsFor(index, isDark)
            val base = if (isDark) classic.dark else classic.light
            val moved = tinted.textMuted != base.textMuted
            if (moved) {
                // 动了就必须是「更接近 text」而不是更远
                val before = Contrast.ratio(base.textMuted, tinted.surfaceVariant)
                val after = Contrast.ratio(tinted.textMuted, tinted.surfaceVariant)
                assertTrue("$name textMuted 动了却没提高对比度（$before → $after）", after > before)
            }
        }
        // 亮档余量充足（基线 5.545），六色都不该动 textMuted
        for (option in Accents.of(Personality.CLASSIC)) {
            val index = Accents.of(Personality.CLASSIC).indexOf(option)
            val tinted = classic.colorsFor(index, isDark = false)
            assertEquals(
                "亮档 ${option.name} 的 textMuted 不该动（基线余量充足）",
                classic.light.textMuted,
                tinted.textMuted,
            )
        }
    }

    // ---------- 对比度：染色不能把文字推下门槛 ----------

    @Test
    fun `染色后正文对页面底仍达 AAA`() {
        for ((name, index, isDark) in cases()) {
            val c = classic.colorsFor(index, isDark)
            val ratio = Contrast.ratio(c.text, c.bg)
            assertTrue("$name 正文对 bg 只有 $ratio:1，低于 AAA 7.0", ratio >= 7.0)
        }
    }

    @Test
    fun `染色后次要文字对页面底仍达 AA`() {
        // textMuted 是最容易掉档的一个：它本来就只有 6:1 的余量
        for ((name, index, isDark) in cases()) {
            val c = classic.colorsFor(index, isDark)
            val ratio = Contrast.ratio(c.textMuted, c.bg)
            assertTrue("$name 次要文字对 bg 只有 $ratio:1，低于 AA 4.5", ratio >= 4.5)
        }
    }

    @Test
    fun `染色后次要文字对 surfaceVariant 仍达 AA`() {
        // surfaceVariant 染得比 bg 更浓（要承载页面变色），文字压在上面最容易掉档
        for ((name, index, isDark) in cases()) {
            val c = classic.colorsFor(index, isDark)
            val ratio = Contrast.ratio(c.textMuted, c.surfaceVariant)
            assertTrue("$name 次要文字对 surfaceVariant 只有 $ratio:1，低于 AA 4.5", ratio >= 4.5)
        }
    }

    @Test
    fun `染色后 border 仍是发丝线而不是框`() {
        // border 被染色推深就会从「发丝线」变成「框」，CLASSIC 的层级语言就崩了。
        // 判据与 SkinContractTest.border 在两套皮肤下都是发丝线 同源：
        // border 对 surface 的对比度必须不到 text 对 surface 的一半。
        for ((name, index, isDark) in cases()) {
            val c = classic.colorsFor(index, isDark)
            val borderRatio = Contrast.ratio(c.border, c.surface)
            val textRatio = Contrast.ratio(c.text, c.surface)
            assertTrue(
                "$name border 对 surface $borderRatio:1 过高（text 是 $textRatio:1），读成框而不是发丝线",
                borderRatio < textRatio / 2.0,
            )
        }
    }

    @Test
    fun `染色后 surface 与 bg 的层级差仍在`() {
        // CLASSIC 靠色阶分层：surface 必须比 bg 亮一档，否则卡片与页面底糊成一片
        for ((name, index, isDark) in cases()) {
            val c = classic.colorsFor(index, isDark)
            val ratio = Contrast.ratio(c.surface, c.bg)
            assertTrue("$name surface 与 bg 只差 $ratio:1，层级消失", ratio >= 1.02)
        }
    }

    @Test
    fun `染色后 surfaceVariant 与 bg 的层级差仍在`() {
        for ((name, index, isDark) in cases()) {
            val c = classic.colorsFor(index, isDark)
            val ratio = Contrast.ratio(c.surfaceVariant, c.bg)
            assertTrue("$name surfaceVariant 与 bg 只差 $ratio:1，层级消失", ratio >= 1.02)
        }
    }

    @Test
    fun `纯黑与纯白强调色不产生无意义的色相`() {
        // 纯黑 / 纯白的 chroma≈0，借不到色相；此时染色必须退回原色而不是编一个色相出来
        val blackIdx = Accents.of(Personality.CLASSIC).indexOfFirst { it.id == "classic-black" }
        assertTrue("找不到 classic-black", blackIdx >= 0)
        val tinted = classic.colorsFor(blackIdx, isDark = false)
        val base = classic.light
        assertEquals("纯黑强调色的 bg 不该被染色", base.bg, tinted.bg)
        assertEquals("纯黑强调色的 surfaceVariant 不该被染色", base.surfaceVariant, tinted.surfaceVariant)
    }
}

/** OKLab 欧氏距离：0.004 以下肉眼基本分辨不出 */
private fun oklabDistance(
    a: androidx.compose.ui.graphics.Color,
    b: androidx.compose.ui.graphics.Color,
): Double {
    fun lin(v: Float): Double {
        val d = v.toDouble()
        return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
    }

    fun lab(c: androidx.compose.ui.graphics.Color): DoubleArray {
        val r = lin(c.red)
        val g = lin(c.green)
        val bl = lin(c.blue)
        val l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * bl).pow(1.0 / 3.0)
        val m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * bl).pow(1.0 / 3.0)
        val s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * bl).pow(1.0 / 3.0)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }
    val la = lab(a)
    val lb = lab(b)
    return sqrt((la[0] - lb[0]).pow(2) + (la[1] - lb[1]).pow(2) + (la[2] - lb[2]).pow(2))
}
