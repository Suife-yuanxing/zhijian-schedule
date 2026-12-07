package com.zhijian.schedule.core.theme

import androidx.compose.ui.graphics.Color

/**
 * 两套内置 Personality：MANGA（Inked comic panels）与 CLASSIC（Clean Material 3）。
 *
 * 旧的 6 套预设（纸本暖白 / 动态取色 / 清爽极简 / 墨夜纯黑 / 多彩活泼 / 水银镜面）已按用户要求退役：
 * 它们的 id 不再出现在 [all] 里，读到旧 id 的用户由 [byId] 自动落到 [classic]。
 */
object ThemePresets {
    /**
     * MANGA：漫画分镜。暖白印刷纸 + 纯黑墨线 + 印刷原色。
     *
     * 底色不用纯白：漫画纸是带一点暖的米白，纯白配粗黑线会读作「线框稿」而不是印刷品。
     * 课块是平涂色块（明度让下来、彩度拉上去），靠墨线而不是色阶区分边界。
     */
    val manga =
        ThemePreset(
            id = ThemeIds.MANGA,
            name = "MANGA",
            personality = Personality.MANGA,
            light =
                CourseColors(
                    bg = Color(0xFFFBF7EE),
                    surface = Color(0xFFFFFDF7),
                    surfaceVariant = Color(0xFFF1EADA),
                    text = Color(0xFF141414),
                    textMuted = Color(0xFF5E5A52),
                    // 描边在 MANGA 里由皮肤层的粗墨线承担（见 Skin.inkColorFor），这里的 border
                    // 只给**发丝线**用（分隔线、网格线、进度条轨道）。它必须比 text 淡得多：
                    // 实测填成近黑墨色时浮岛进度条轨道 14.76:1，比已走段 4.90:1 还醒目，
                    // 「还剩多少」读成「已经过了多少」——方向整个反了。
                    border = Color(0xFFCFC6B4),
                    accent = Color(0xFFD32F2F),
                    onAccent = Color(0xFFFFFFFF),
                ),
            dark =
                CourseColors(
                    bg = Color(0xFF121110),
                    surface = Color(0xFF1B1A18),
                    surfaceVariant = Color(0xFF272522),
                    text = Color(0xFFF4F1EA),
                    textMuted = Color(0xFFA8A297),
                    border = Color(0xFF4A4640),
                    accent = Color(0xFFFF5252),
                    onAccent = Color(0xFF2A0606),
                ),
            // 印刷原色：色相拉开、明度接近，像四色印刷套色而不是渐变。
            // 第 7 位原本是橙 #E65100，与朱红 #D32F2F 在亮档的卡面只差 RGB (1,-1,5)、
            // ΔE 0.0082 —— 两门课在课表上就是同一块粉。换成 CMYK 的 M（洋红），仍是印刷原色。
            coursePalette =
                listOf(
                    Color(0xFFD32F2F),
                    Color(0xFF1E40AF),
                    Color(0xFFF5B400),
                    Color(0xFF0E8FA8),
                    Color(0xFF2E7D32),
                    Color(0xFF7B1FA2),
                    Color(0xFFAD1457),
                    Color(0xFF455A64),
                ),
            blockStyle = BlockStyle(fillAlphaLight = 0.20f, fillAlphaDark = 0.30f, barWidthDp = 3f),
            typography = TypePreset(serifTitle = false),
            radius =
                RadiusPreset(
                    blockDp = Personality.MANGA.skin.blockRadiusDp,
                    cardDp = Personality.MANGA.skin.cardRadiusDp,
                    sheetDp = Personality.MANGA.skin.sheetRadiusDp,
                ),
            // 平涂：明度让到 0.930 才拿得到彩度。lightChroma 只能到 1.3 —— 再高会把
            // **已经存库的颜色**压成同一张卡面：L 0.930 处 sRGB 可用彩度极小，tonal() 的
            // 降彩度重试会把色相相近的源色都夹到同一个色域边界上。实测 3.0 时 #7D5260 与
            // #984061 的卡面 ΔE 只有 0.0020；1.3 时全部色板最差 ΔE ≥ 0.0096。
            toneBias = CourseToneBias(lightL = 0.930f, lightChroma = 1.3f, darkL = 0.33f, darkChroma = 2.0f),
            motion = MotionProfile.Still,
        )

    /**
     * CLASSIC：Clean Material 3。
     *
     * 层级靠色调阶梯（surface / surfaceVariant）而不是线；课块是 M3 的淡色容器，
     * 描边只留 hairline 防止同色系边界消失。
     */
    val classic =
        ThemePreset(
            id = ThemeIds.CLASSIC,
            name = "CLASSIC",
            personality = Personality.CLASSIC,
            light =
                CourseColors(
                    bg = Color(0xFFFEF7FF),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFF1ECF4),
                    text = Color(0xFF1C1B1F),
                    textMuted = Color(0xFF625B71),
                    border = Color(0xFFD9D2E0),
                    accent = Color(0xFF4A5BB5),
                    onAccent = Color(0xFFFFFFFF),
                ),
            dark =
                CourseColors(
                    bg = Color(0xFF141218),
                    surface = Color(0xFF1D1B20),
                    surfaceVariant = Color(0xFF2B2930),
                    text = Color(0xFFE6E1E9),
                    textMuted = Color(0xFF938F99),
                    border = Color(0xFF49454F),
                    accent = Color(0xFF9FA8E8),
                    onAccent = Color(0xFF121A4A),
                ),
            // M3 角色色系：中等彩度、彼此拉开色相。
            // 第 6 位原本是灰紫 #6B5778、与灰蓝 #5A5C7A 的亮档卡面只差 RGB (6,-2,-1)（ΔE 0.0089）；
            // 第 7 位原本是玫红 #984061、与 #7D5260 也只差 ΔE 0.0092。换成橄榄绿与青之后最差 ΔE 0.0137。
            coursePalette =
                listOf(
                    Color(0xFF6750A4),
                    Color(0xFF7D5260),
                    Color(0xFF146C5B),
                    Color(0xFF8B5000),
                    Color(0xFF00658E),
                    Color(0xFF558B2F),
                    Color(0xFF00838F),
                    Color(0xFF5A5C7A),
                ),
            blockStyle = BlockStyle(fillAlphaLight = 0.14f, fillAlphaDark = 0.26f, barWidthDp = 3f),
            typography = TypePreset(serifTitle = false),
            radius =
                RadiusPreset(
                    blockDp = Personality.CLASSIC.skin.blockRadiusDp,
                    cardDp = Personality.CLASSIC.skin.cardRadiusDp,
                    sheetDp = Personality.CLASSIC.skin.sheetRadiusDp,
                ),
            toneBias = CourseToneBias.Default,
            motion = MotionProfile.Lively,
        )

    val all: List<ThemePreset> = listOf(manga, classic)

    /**
     * 未知 id（含退役的 6 套旧预设：paper / dynamic / minimal / amoled / candy / chrome）
     * 一律落到 [classic]，所以升级用户的设置不会被清空、也不会崩。
     */
    fun byId(id: String?): ThemePreset = all.firstOrNull { it.id == id } ?: classic
}
