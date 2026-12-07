package com.zhijian.schedule.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 皮肤性格：两套 UI 风格各自「怎么画」，而不是「画什么颜色」。
 *
 * 为什么颜色与画法要分成两层：颜色是用户可以随手换的（Accent 色点），画法是这套风格的
 * 身份——MANGA 的粗墨线、硬投影、网点换成别的颜色仍然读作漫画，CLASSIC 的 hairline 与
 * 大圆角换成别的颜色仍然读作 Material 3。两者混在一个数据结构里，换色就会顺带改掉性格。
 *
 * 这里只放**画法参数**，全部是纯数值：皮肤层（core/ui/skin）按它们分派绘制，
 * 页面不直接读这些字段。
 */
@Immutable
data class SkinSpec(
    /** 卡片 / 课块的描边粗细（dp） */
    val strokeDp: Float,
    /** 硬投影的偏移量（dp）；0 = 不画投影（CLASSIC 靠层级而不是影子） */
    val hardShadowDp: Float,
    /** 是否在卡面上叠网点（漫画的印刷质感） */
    val halftone: Boolean,
    /** 卡片圆角（dp） */
    val cardRadiusDp: Float,
    /** 课块圆角（dp） */
    val blockRadiusDp: Float,
    /** 面板 / 底部弹层圆角（dp） */
    val sheetRadiusDp: Float,
    /** 标题是否用衬线体 */
    val serifTitle: Boolean,
    /** 标题是否全大写 + 字距（漫画分镜的标签感） */
    val trackedTitle: Boolean,
)

/** 两套 Personality：MANGA（Inked comic panels）与 CLASSIC（Clean Material 3）。 */
enum class Personality(
    val id: String,
    /** 英文名（与设置页卡片一致） */
    val title: String,
    /** 一句话性格描述（设置页副标题） */
    val tagline: String,
    /** 中文短名（日志与无障碍用） */
    val label: String,
    val skin: SkinSpec,
    /** 默认强调色下标（对应 [AccentOption]） */
    val defaultAccentIndex: Int,
) {
    /**
     * MANGA：粗墨线 + 硬投影 + 网点 + 近直角。
     *
     * 主张「页面是一页分镜」：每个容器都是被墨线框住的一格，投影不是模糊的深度而是
     * 一块实心偏移色块（印刷错版的效果），卡面叠一层网点把纯色面读成印刷纸。
     * 禁区：不用模糊阴影（那会读作立体而不是印刷）、不用大圆角（那是 Material 的语言）。
     */
    MANGA(
        id = ThemeIds.MANGA,
        title = "MANGA",
        tagline = "Inked comic panels",
        label = "漫画分镜",
        skin =
            SkinSpec(
                strokeDp = 2.5f,
                hardShadowDp = 4f,
                halftone = true,
                cardRadiusDp = 6f,
                blockRadiusDp = 3f,
                sheetRadiusDp = 10f,
                serifTitle = false,
                trackedTitle = true,
            ),
        defaultAccentIndex = 0,
    ),

    /**
     * CLASSIC：Clean Material 3。
     *
     * 主张「层级靠色阶，不靠线」：容器之间靠 surface / surfaceVariant 的色调阶梯分层，
     * 描边只留 hairline 防止同色系边界消失，圆角按 M3 的档位走。
     * 禁区：不用硬投影与网点（那是 MANGA 的语言）、不用粗描边。
     */
    CLASSIC(
        id = ThemeIds.CLASSIC,
        title = "CLASSIC",
        tagline = "Clean Material 3",
        label = "经典材质",
        skin =
            SkinSpec(
                strokeDp = 1f,
                hardShadowDp = 0f,
                halftone = false,
                cardRadiusDp = 18f,
                blockRadiusDp = 12f,
                sheetRadiusDp = 28f,
                serifTitle = false,
                trackedTitle = false,
            ),
        defaultAccentIndex = 0,
    ),
    ;

    companion object {
        val all: List<Personality> = listOf(MANGA, CLASSIC)

        /** 未知 id（含退役的 6 套旧预设）一律落到 [CLASSIC]——它是 Material 3 底子，最接近旧版观感 */
        fun fromId(id: String?): Personality = all.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/**
 * 强调色选项：用户在同一套 Personality 里换的「色」。
 *
 * 颜色分亮 / 暗两档：[light] 压在浅色底上、[dark] 压在深色底上，两档都必须让
 * [onLight] / [onDark] 达到 WCAG AA（正文 4.5:1）——设置页里色点是纯色圆点，
 * 但它同时也是「选中态 / 强调文字」的颜色，撑不住对比就会被当成装饰。
 */
@Immutable
data class AccentOption(
    val id: String,
    val name: String,
    val light: Color,
    val onLight: Color,
    val dark: Color,
    val onDark: Color,
)

/** 两套 Personality 各自可选的强调色（与参考图一致：MANGA 偏印刷原色，CLASSIC 偏 M3 角色色）。 */
object Accents {
    /** MANGA：印刷四色 + 中性墨色 */
    val manga: List<AccentOption> =
        listOf(
            AccentOption(
                id = "manga-red",
                name = "朱红",
                light = Color(0xFFD32F2F),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFFFF5252),
                onDark = Color(0xFF2A0606),
            ),
            AccentOption(
                id = "manga-blue",
                name = "群青",
                light = Color(0xFF1E40AF),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFF60A5FA),
                onDark = Color(0xFF06172E),
            ),
            AccentOption(
                id = "manga-yellow",
                name = "明黄",
                light = Color(0xFFF5B400),
                onLight = Color(0xFF241A00),
                dark = Color(0xFFFFD23F),
                onDark = Color(0xFF241A00),
            ),
            AccentOption(
                id = "manga-cyan",
                name = "青蓝",
                // 亮档压深到 #0C7F96：#0E8FA8 配白字只有 3.81:1，低于正文门槛 4.5。
                // onLight 会被用作按钮文字、开关圆点、选中日期数字，不是纯装饰。
                light = Color(0xFF0C7F96),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFF5FD4E8),
                onDark = Color(0xFF03222A),
            ),
            AccentOption(
                id = "manga-ink",
                name = "墨黑",
                light = Color(0xFF1C1B1F),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFFE6E1E9),
                onDark = Color(0xFF1C1B1F),
            ),
        )

    /** CLASSIC：M3 角色色系 */
    val classic: List<AccentOption> =
        listOf(
            AccentOption(
                id = "classic-indigo",
                name = "靛蓝",
                light = Color(0xFF4A5BB5),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFF9FA8E8),
                onDark = Color(0xFF121A4A),
            ),
            AccentOption(
                id = "classic-terracotta",
                name = "陶土",
                light = Color(0xFF8B4A3A),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFFE8A390),
                onDark = Color(0xFF33130B),
            ),
            AccentOption(
                id = "classic-violet",
                name = "堇紫",
                light = Color(0xFF6750A4),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFFD0BCFF),
                onDark = Color(0xFF381E72),
            ),
            AccentOption(
                id = "classic-olive",
                name = "橄榄",
                light = Color(0xFF6B5B14),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFFD8C66A),
                onDark = Color(0xFF221D00),
            ),
            AccentOption(
                id = "classic-teal",
                name = "墨绿",
                light = Color(0xFF146C5B),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFF6FD9BF),
                onDark = Color(0xFF00201A),
            ),
            AccentOption(
                id = "classic-black",
                name = "纯黑",
                light = Color(0xFF000000),
                onLight = Color(0xFFFFFFFF),
                dark = Color(0xFFFFFFFF),
                onDark = Color(0xFF000000),
            ),
        )

    /** 按 Personality 取色板 */
    fun of(personality: Personality): List<AccentOption> =
        when (personality) {
            Personality.MANGA -> manga
            Personality.CLASSIC -> classic
        }

    /** 解析下标：越界 / 非法一律落到该 Personality 的默认色 */
    fun resolve(
        personality: Personality,
        index: Int,
    ): AccentOption =
        of(personality).getOrNull(index)
            ?: of(personality)[personality.defaultAccentIndex]
}
