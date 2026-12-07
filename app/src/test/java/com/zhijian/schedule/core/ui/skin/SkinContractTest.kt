package com.zhijian.schedule.core.ui.skin

import com.zhijian.schedule.core.theme.Accents
import com.zhijian.schedule.core.theme.CourseColors
import com.zhijian.schedule.core.theme.Personality
import com.zhijian.schedule.core.theme.ThemeIds
import com.zhijian.schedule.core.theme.ThemePresets
import com.zhijian.schedule.core.theme.colorsFor
import com.zhijian.schedule.core.ui.island.Contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 皮肤层的契约测试：注册、画法参数合法性、两套 Personality 的身份互斥。
 *
 * ## 这个文件取代了原来的 MetalThemeTest
 * 水银镜面主题（chrome）与整套 `core/ui/metal` 材质包已随 6 套旧预设一起退役，
 * 同一位置现在由皮肤层（`core/ui/skin`）承担。所以这里钉的对象换成了
 * **两套 Personality 的画法参数与身份边界**。
 *
 * 这些断言挡的是「改参数改到皮肤读不出来」这类静默故障：
 * 画法参数越界不会抛异常，只会让 MANGA 读成 CLASSIC、或者让 CLASSIC 出现墨线。
 */
class SkinContractTest {
    private val manga = Personality.MANGA.skin
    private val classic = Personality.CLASSIC.skin

    // ---------- 注册 ----------

    @Test
    fun `只有两套 Personality 注册且 id 与主题一致`() {
        val ids = ThemePresets.all.map { it.id }
        assertEquals("预设数量：MANGA / CLASSIC = 2", 2, ids.size)
        assertTrue("manga 必须在预设列表里", ids.contains(ThemeIds.MANGA))
        assertTrue("classic 必须在预设列表里", ids.contains(ThemeIds.CLASSIC))
        for (preset in ThemePresets.all) {
            assertEquals(
                "${preset.id} 的 personality 与 id 不对应",
                preset.id,
                preset.personality.id,
            )
        }
        assertEquals("Personality 枚举必须与预设一一对应", ids.size, Personality.all.size)
    }

    @Test
    fun `旧预设 id 一律落到 CLASSIC`() {
        // 升级用户的设置里还写着退役的 6 个 id；读不到就崩是最坏的结果
        for (retired in listOf("paper", "dynamic", "minimal", "amoled", "candy", "chrome", "glass", null)) {
            assertEquals("退役 id $retired 应当落到 CLASSIC", ThemeIds.CLASSIC, ThemePresets.byId(retired).id)
            assertEquals("退役 id $retired 应当落到 CLASSIC", Personality.CLASSIC, Personality.fromId(retired))
        }
    }

    // ---------- 画法参数：身份互斥 ----------

    @Test
    fun `MANGA 的墨线粗到读得出分镜格`() {
        // 低于 2dp 在 3x 屏上与 CLASSIC 的 hairline 难以区分，MANGA 的身份就没了
        assertTrue("strokeDp 至少 2dp，实际 ${manga.strokeDp}", manga.strokeDp >= 2f)
    }

    @Test
    fun `CLASSIC 的描边保持发丝线`() {
        // 超过 1.5dp 就开始读作「框」，那是 MANGA 的语言
        assertTrue("strokeDp 至多 1.5dp，实际 ${classic.strokeDp}", classic.strokeDp <= 1.5f)
        assertTrue("strokeDp 至少 0.5dp，否则同色系边界消失", classic.strokeDp >= 0.5f)
    }

    @Test
    fun `硬投影与网点只在 MANGA 上`() {
        // 模糊阴影与网点是漫画的印刷语言；CLASSIC 靠色阶分层，出现这两样就背叛了自己
        assertTrue("MANGA 必须有硬投影", manga.hardShadowDp > 0f)
        assertTrue("MANGA 必须有网点", manga.halftone)
        assertEquals("CLASSIC 不该有硬投影", 0f, classic.hardShadowDp, 0f)
        assertTrue("CLASSIC 不该有网点", !classic.halftone)
    }

    @Test
    fun `硬投影的偏移不能超过圆角量级`() {
        // 投影偏移一旦远大于圆角，卡片会读成「两块错开的板」而不是「一张带错版的卡」
        assertTrue(
            "hardShadowDp ${manga.hardShadowDp} 远大于 cardRadiusDp ${manga.cardRadiusDp}",
            manga.hardShadowDp <= manga.cardRadiusDp + 2f,
        )
    }

    @Test
    fun `圆角档位按皮肤身份拉开`() {
        // MANGA 近直角、CLASSIC 大圆角；三档圆角在各自皮肤内必须单调递增
        for ((name, skin) in listOf("MANGA" to manga, "CLASSIC" to classic)) {
            assertTrue("$name 课块圆角应 ≤ 卡片圆角", skin.blockRadiusDp <= skin.cardRadiusDp)
            assertTrue("$name 卡片圆角应 ≤ 面板圆角", skin.cardRadiusDp <= skin.sheetRadiusDp)
            assertTrue("$name 圆角不能为负", skin.blockRadiusDp >= 0f)
        }
        assertTrue(
            "MANGA 的卡片圆角应明显小于 CLASSIC",
            manga.cardRadiusDp < classic.cardRadiusDp,
        )
        assertTrue("MANGA 的卡片圆角应保持近直角（≤ 10dp）", manga.cardRadiusDp <= 10f)
        assertTrue("CLASSIC 的卡片圆角应达到 M3 档位（≥ 14dp）", classic.cardRadiusDp >= 14f)
    }

    @Test
    fun `主题预设的圆角与皮肤参数同源`() {
        // 预设里的 radius 是皮肤参数的镜像；两者漂移会让 M3 组件（Shapes）与自绘卡片不一致
        for (preset in ThemePresets.all) {
            val skin = preset.personality.skin
            assertEquals("${preset.id} blockDp 漂移", skin.blockRadiusDp, preset.radius.blockDp, 0f)
            assertEquals("${preset.id} cardDp 漂移", skin.cardRadiusDp, preset.radius.cardDp, 0f)
            assertEquals("${preset.id} sheetDp 漂移", skin.sheetRadiusDp, preset.radius.sheetDp, 0f)
        }
    }

    @Test
    fun `动效强度按皮肤身份分开`() {
        // 墨不会跳：MANGA 的分镜是整格切换，不是弹簧
        assertEquals(ThemePresets.manga.motion, com.zhijian.schedule.core.theme.MotionProfile.Still)
        assertEquals(ThemePresets.classic.motion, com.zhijian.schedule.core.theme.MotionProfile.Lively)
    }

    // ---------- 墨线色 ----------

    @Test
    fun `MANGA 的墨线不走 border`() {
        // border 在 MANGA 里承担发丝线职责；墨线若等于 border，网格会画成一片黑。
        // 亮暗两档都要成立：墨线必须是正文色（近黑 / 暖白），而不是 border 的值。
        for (isDark in listOf(false, true)) {
            val colors = if (isDark) ThemePresets.manga.dark else ThemePresets.manga.light
            val ink = inkColorFor(Personality.MANGA, colors)
            assertNotEquals("MANGA 墨线与 border 同色 (isDark=$isDark)", colors.border, ink)
            assertEquals("MANGA 墨线应当就是正文色 (isDark=$isDark)", colors.text, ink)
        }
    }

    @Test
    fun `MANGA 的墨线与卡面拉开图形门槛`() {
        // 墨线是分镜格的边界：与卡面分不开，漫画的「格」就消失了。
        // 只对 MANGA 断言：CLASSIC 的「墨线」就是 hairline，它的职责是「防止同色系边界消失」，
        // 本就该淡（实测 1.47:1）——对它要求图形门槛会与 borderIsAHairline 那条自相矛盾。
        for (isDark in listOf(false, true)) {
            val colors = if (isDark) ThemePresets.manga.dark else ThemePresets.manga.light
            val ink = inkColorFor(Personality.MANGA, colors)
            val ratio = Contrast.ratio(ink, colors.surface)
            assertTrue(
                "MANGA(isDark=$isDark) 墨线对卡面只有 $ratio:1，低于图形门槛 3.0",
                ratio >= 3.0,
            )
        }
    }

    @Test
    fun `CLASSIC 的墨线就是 border`() {
        // CLASSIC 没有粗墨线，描边只用 hairline；皮肤层与配色表必须说同一件事
        for (isDark in listOf(false, true)) {
            val colors = if (isDark) ThemePresets.classic.dark else ThemePresets.classic.light
            assertEquals(colors.border, inkColorFor(Personality.CLASSIC, colors))
        }
    }

    // ---------- 强调色 ----------

    @Test
    fun `每个强调色的前景色都达到 AA`() {
        // 设置页里色点是纯色圆点，但它同时是「选中态 / 强调文字」的颜色，
        // 撑不住对比就会被当成装饰
        for (personality in Personality.all) {
            for (option in Accents.of(personality)) {
                val lightRatio = Contrast.ratio(option.onLight, option.light)
                val darkRatio = Contrast.ratio(option.onDark, option.dark)
                assertTrue(
                    "${personality.title}/${option.name} 亮档前景只有 $lightRatio:1",
                    lightRatio >= 4.5,
                )
                assertTrue(
                    "${personality.title}/${option.name} 暗档前景只有 $darkRatio:1",
                    darkRatio >= 4.5,
                )
            }
        }
    }

    @Test
    fun `同一个下标在两套皮肤下解析到各自的色板`() {
        // 下标是「该皮肤色板里的第几个」，不是全局 id；越界一律落到默认色
        for (personality in Personality.all) {
            val options = Accents.of(personality)
            assertEquals(options[0], Accents.resolve(personality, 0))
            assertEquals(options[0], Accents.resolve(personality, options.size))
            assertEquals(options[0], Accents.resolve(personality, -1))
        }
        assertNotEquals(
            "两套皮肤的默认强调色不应该是同一个",
            Accents.resolve(Personality.MANGA, 0).id,
            Accents.resolve(Personality.CLASSIC, 0).id,
        )
    }

    @Test
    fun `强调色 id 在全部皮肤内不重复`() {
        // id 重复会让「记住用户选了哪个」这件事失去意义
        val ids = Personality.all.flatMap { Accents.of(it) }.map { it.id }
        assertEquals("强调色 id 有重复：$ids", ids.size, ids.toSet().size)
    }

    // ---------- colorsFor：主题壳与桌面小组件共用的路径 ----------

    @Test
    fun `colorsFor 不动 surface 与正文色`() {
        // surface 是卡片面：CLASSIC 靠它与 bg 的色阶差分层，染了层级就没了。
        // text 是正文色：染了会破对比度。
        //
        // bg / surfaceVariant / border 不在这条里：CLASSIC 换强调色时它们要跟着变色相
        // （整页跟着变，见 ClassicAccentTintTest），MANGA 则保持原样。
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val base = if (isDark) preset.dark else preset.light
                val resolved = preset.colorsFor(0, isDark)
                assertEquals("${preset.id} surface 被改", base.surface, resolved.surface)
                assertEquals("${preset.id} text 被改", base.text, resolved.text)
            }
        }
    }

    @Test
    fun `MANGA 的 colorsFor 只改强调色`() {
        // MANGA 的身份是「平涂印刷色块 + 墨线」压在纸色上：纸染成彩色，印刷感就没了。
        for (isDark in listOf(false, true)) {
            val base = if (isDark) ThemePresets.manga.dark else ThemePresets.manga.light
            val resolved = ThemePresets.manga.colorsFor(0, isDark)
            assertEquals("MANGA bg 被染色 (isDark=$isDark)", base.bg, resolved.bg)
            assertEquals("MANGA surfaceVariant 被染色 (isDark=$isDark)", base.surfaceVariant, resolved.surfaceVariant)
            assertEquals("MANGA border 被染色 (isDark=$isDark)", base.border, resolved.border)
            assertEquals("MANGA textMuted 被改 (isDark=$isDark)", base.textMuted, resolved.textMuted)
        }
    }

    @Test
    fun `colorsFor 在越界下标下落到默认色`() {
        for (preset in ThemePresets.all) {
            val options = Accents.of(preset.personality)
            val fallback = preset.colorsFor(options.size + 3, isDark = false)
            val expected = preset.colorsFor(preset.personality.defaultAccentIndex, isDark = false)
            assertEquals("${preset.id} 越界下标没有落到默认色", expected.accent, fallback.accent)
        }
    }

    // ---------- 配色表职责分工 ----------

    @Test
    fun `border 在两套皮肤下都是发丝线`() {
        // MANGA 的 border 只给分隔线 / 网格线 / 进度条轨道用；填成墨色会让轨道比已走段更醒目。
        // 这条与 IslandHintTest.borderIsAHairlineRatherThanInkOnEverySkin 同源，
        // 这里再钉一次是因为它属于配色表自身的契约。
        for (preset in ThemePresets.all) {
            for (isDark in listOf(false, true)) {
                val colors: CourseColors = if (isDark) preset.dark else preset.light
                val borderVsSurface = Contrast.ratio(colors.border, colors.surface)
                val textVsSurface = Contrast.ratio(colors.text, colors.surface)
                assertTrue(
                    "${preset.id}(isDark=$isDark) border 对 surface $borderVsSurface:1 过高",
                    borderVsSurface < textVsSurface / 2.0,
                )
            }
        }
    }

    @Test
    fun `课程色板在两套皮肤下都是八色`() {
        for (preset in ThemePresets.all) {
            assertEquals("${preset.id} 课程色板不是八色", 8, preset.coursePalette.size)
        }
    }
}
