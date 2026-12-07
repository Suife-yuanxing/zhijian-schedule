package com.zhijian.schedule.core.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 皮肤级「课块面色」护栏。
 *
 * 钉住三件事：
 *
 * 1. **皮肤必须真的能改变课块**。`courseTone` 只吃 (source, isDark) 时，同一门课在任何皮肤下
 *    渲染出一模一样的卡面——切换皮肤只换得了页面底色，换不了课块性格。接上 [CourseToneBias]
 *    之后，MANGA 与 CLASSIC 的卡面必须不同。
 *
 * 2. **差异化不能破坏可读性保证**。[CourseToneTest] 钉住 ink/container ≥ 7、inkMuted/container
 *    ≥ 4.5、亮色卡面亮度 > 0.75、暗色 < 0.20、八色不撞车；这里用两套皮肤自己的色板再跑一遍
 *    同样的门槛，防止「为了个性把对比度调崩」。
 *
 * 3. **八门课必须八种可分辨的卡面**。这条在 MANGA 上真的红过：系数拉到 3.0 时
 *    `tonal()` 的降彩度重试把色相相近的源色全夹到同一个色域边界上（#7D5260 与 #984061
 *    的卡面 ΔE 只剩 0.0020），课表上两门课就是同一块粉。所以 `lightChroma` 有上限，
 *    而且必须对**已存库的颜色**成立——不能只拿内置色板自证。
 */
class CourseToneBiasTest {
    private val sumi =
        listOf(
            0xFF3A5A7A,
            0xFF3F6B57,
            0xFF8A5A3B,
            0xFF6B4E6E,
            0xFF2F5F6B,
            0xFF6E6A3A,
            0xFF56667A,
            0xFF5A5F66,
        ).map { Color(it) }

    private val lamp =
        listOf(
            0xFFE0A243,
            0xFFC97B52,
            0xFF94A85B,
            0xFF4FA98A,
            0xFF4E9DB3,
            0xFFA98BC4,
            0xFFC9718A,
            0xFF8C9199,
        ).map { Color(it) }

    private val kit =
        listOf(
            0xFFC98A00,
            0xFFF26A2E,
            0xFFE8465C,
            0xFFE85C90,
            0xFF7C5CFF,
            0xFF2F8FEF,
            0xFF22B37D,
            0xFF14A8A2,
        ).map { Color(it) }

    /** 已退役的 6 套预设留下的课程色：升级用户库里就是这些颜色，两套皮肤都必须能把它们分开 */
    private val retired =
        listOf(sumi, lamp, kit)

    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun rgbKey(c: Color): Triple<Int, Int, Int> =
        Triple((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())

    private fun spread(c: Color): Float = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)

    private fun oklab(c: Color): DoubleArray {
        fun lin(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        val r = lin(c.red)
        val g = lin(c.green)
        val b = lin(c.blue)
        val l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b).pow(1.0 / 3.0)
        val m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b).pow(1.0 / 3.0)
        val s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b).pow(1.0 / 3.0)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    /** 八色里最近的一对差多少（OKLab 欧氏距离） */
    private fun minPairDistance(sources: List<Color>): Double {
        val labs = sources.map { oklab(it) }
        var best = Double.MAX_VALUE
        for (i in labs.indices) {
            for (j in i + 1 until labs.size) {
                val a = labs[i]
                val b = labs[j]
                val d = ((a[0] - b[0]).pow(2) + (a[1] - b[1]).pow(2) + (a[2] - b[2]).pow(2)).pow(0.5)
                if (d < best) best = d
            }
        }
        return best
    }

    /**
     * 八色可分辨的下限。
     *
     * 取 0.009：旧「文具盒」色板两两最小 ΔE 0.0075 被实测判为「几乎糊成一片」，
     * 修复后要求至少比那个高。实测两套内置色板最差 0.0096（MANGA 亮档）与 0.0137（CLASSIC 亮档）。
     */
    private val minSeparation = 0.009

    private val skins =
        listOf(
            ThemePresets.manga,
            ThemePresets.classic,
        )

    /** 每套皮肤拿自己的内置色板自检：这是「皮肤自己的八门课」 */
    private val ownPalettes =
        skins.map { it to it.coursePalette }

    // ---------- 1. 皮肤必须能改变课块 ----------

    @Test
    fun `默认偏置与改版前的硬编码行为完全一致`() {
        // 不传 bias 的旧调用点不能因为这次改动换色
        val legacy = listOf(0xFFC4704F, 0xFF4E9B8B, 0xFF5B8DB8, 0xFF8A8F98).map { Color(it) }
        for (src in legacy) {
            for (isDark in listOf(false, true)) {
                val implicit = courseTone(src, isDark)
                val explicit = courseTone(src, isDark, CourseToneBias.Default)
                assertEquals("默认偏置不该改变派生结果 (isDark=$isDark)", implicit, explicit)
            }
        }
    }

    @Test
    fun `同一门课在两套皮肤下渲染出两种卡面`() {
        // 这条是皮肤存在的核心断言：皮肤必须能改变课块，而不是只换页面底色。
        // 蓝 0xFF3A7DFF 两套皮肤都取得到，实测两档卡面不同。
        val shared = Color(0xFF3A7DFF)
        for (isDark in listOf(false, true)) {
            val keys = skins.map { rgbKey(courseTone(shared, isDark, it.toneBias).container) }
            assertEquals("两套皮肤的卡面重复了 (isDark=$isDark)：$keys", 2, keys.toSet().size)
        }
    }

    @Test
    fun `彩度偏置确实按比例生效`() {
        // MANGA 的平涂主张靠 lightChroma 兑现：同一源色在 MANGA 必须比 CLASSIC 更艳
        val src = Color(0xFFC98A00)
        for (isDark in listOf(false, true)) {
            val mangaSpread = spread(courseTone(src, isDark, ThemePresets.manga.toneBias).container)
            val classicSpread = spread(courseTone(src, isDark, ThemePresets.classic.toneBias).container)
            assertTrue(
                "MANGA 的彩度应高于 CLASSIC (isDark=$isDark): $mangaSpread vs $classicSpread",
                mangaSpread > classicSpread,
            )
        }
    }

    // ---------- 2. 可读性不能被个性调崩 ----------

    @Test
    fun `内置色板在各自皮肤下保持 AAA 正文与 AA 次要文字`() {
        for ((preset, sources) in ownPalettes) {
            for (isDark in listOf(false, true)) {
                assertReadable(preset, sources, isDark)
            }
        }
    }

    /** 一组色板在一档明暗下的两条正文门槛；拆出来是为了不让三层循环触发 NestedBlockDepth */
    private fun assertReadable(
        preset: ThemePreset,
        sources: List<Color>,
        isDark: Boolean,
    ) {
        for (src in sources) {
            val tone = courseTone(src, isDark, preset.toneBias)
            assertTrue(
                "${preset.name} ink/container 不足 (isDark=$isDark) $src",
                contrast(tone.ink, tone.container) >= 7.0,
            )
            assertTrue(
                "${preset.name} inkMuted/container 不足 (isDark=$isDark) $src",
                contrast(tone.inkMuted, tone.container) >= 4.5,
            )
        }
    }

    @Test
    fun `内置色板仍落在纸面与深底的安全亮度区间`() {
        for ((preset, sources) in ownPalettes) {
            for (isDark in listOf(false, true)) {
                assertBrightness(preset, sources, isDark)
            }
        }
    }

    /** 亮色卡面必须够浅（> 0.75）、暗色必须够深（< 0.20），避免课块与页面底色糊成一片 */
    private fun assertBrightness(
        preset: ThemePreset,
        sources: List<Color>,
        isDark: Boolean,
    ) {
        for (src in sources) {
            val lum = luminance(courseTone(src, isDark, preset.toneBias).container)
            if (isDark) {
                assertTrue("${preset.name} 暗色卡面不够深: $lum", lum < 0.20)
            } else {
                assertTrue("${preset.name} 亮色卡面不够浅: $lum", lum > 0.75)
            }
        }
    }

    // ---------- 3. 八门课必须八种可分辨的卡面 ----------

    @Test
    fun `内置色板在各自皮肤下仍是八种可区分的卡面`() {
        for ((preset, sources) in ownPalettes) {
            for (isDark in listOf(false, true)) {
                val keys = sources.map { rgbKey(courseTone(it, isDark, preset.toneBias).container) }
                assertEquals("${preset.name} 撞色 (isDark=$isDark): $keys", 8, keys.toSet().size)
            }
        }
    }

    @Test
    fun `内置色板在各自皮肤下两两可分辨`() {
        for ((preset, sources) in ownPalettes) {
            for (isDark in listOf(false, true)) {
                val containers = sources.map { courseTone(it, isDark, preset.toneBias).container }
                val d = minPairDistance(containers)
                assertTrue(
                    "${preset.name} (isDark=$isDark) 八色最近的一对只差 $d，肉眼分不开",
                    d >= minSeparation,
                )
            }
        }
    }

    /**
     * MANGA 的 `lightChroma` 不能为了「平涂」把**任意**相近色相压成同色。
     *
     * 这条是本次返工的核心：内置色板换成洋红后自检是绿的（0.0096），
     * 但用户库里躺着的是别处来的颜色——升级前由旧预设写入的课程色、导入源给的颜色。
     * 系数 3.0 时它们在 MANGA 亮档的卡面 ΔE 只剩 0.0020~0.0039，课表上就是同一块粉。
     * 只拿内置色板自证会把这个缺陷放过。
     */
    @Test
    fun `MANGA 的高彩度不会把已退役预设留下的课程色压成同色`() {
        for (sources in retired) {
            for (isDark in listOf(false, true)) {
                val containers =
                    sources.map {
                        courseTone(it, isDark, ThemePresets.manga.toneBias).container
                    }
                val d = minPairDistance(containers)
                assertTrue(
                    "MANGA (isDark=$isDark) 把已存库的一对课程色压到只差 $d，肉眼分不开",
                    d >= minSeparation,
                )
            }
        }
    }

    // ---------- 4. 中性色不被染色 ----------

    @Test
    fun `真中性源色走中性分支保持完全中性`() {
        // 这里必须用 OKLCH chroma < 0.012 的**真中性色**：它们走 courseTone 的 null 分支，
        // 容器彩度恒为 0，与 lightChroma 无关——这才是「中性不被染色」的真实语义。
        // 用 #8A8F98 测这条是错的：它在 OKLCH 里 hue 262.4°、chroma 0.0146，走的是彩色分支。
        val neutrals = listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080, 0xFFC0C0C0, 0xFF7A7A7A)
        for (preset in skins) {
            for (isDark in listOf(false, true)) {
                for (src in neutrals) {
                    val c = courseTone(Color(src), isDark, preset.toneBias).container
                    assertEquals(
                        "${preset.name} 中性源色被上了色 $src (isDark=$isDark)",
                        0f,
                        spread(c),
                        0.001f,
                    )
                }
            }
        }
    }

    @Test
    fun `近中性冷灰只被轻微染色而不是变成一块蓝`() {
        // #8A8F98 走彩色分支（chroma 0.0146），系数放大后必然泛蓝。允许染色，但必须守住
        // 上界：它出现在色板第 8 位，用户看到的应该仍是「偏冷的灰」，不是一种蓝。
        val coolGray = Color(0xFF8A8F98)
        for (preset in skins) {
            for (isDark in listOf(false, true)) {
                val s = spread(courseTone(coolGray, isDark, preset.toneBias).container)
                assertTrue("${preset.name} 冷灰被染过头 (isDark=$isDark): $s", s <= 0.075f)
            }
        }
    }
}
