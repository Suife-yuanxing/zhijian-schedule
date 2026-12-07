package com.zhijian.schedule.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 一套风格内的完整色彩 Token。
 */
@Immutable
data class CourseColors(
    val bg: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val text: Color,
    val textMuted: Color,
    val border: Color,
    val accent: Color,
    val onAccent: Color,
)

/**
 * 课块渲染样式：**已废弃**，仅保留字段以免旧预设字面量编译不过。
 *
 * 历史：课块早期是「透明填充 + 左色条」，后来改成 [CourseTone] 的同色系容器 + 1dp 同色描边
 * （见 `feature/schedule/components/CourseBlock.kt` 的类注释「去掉左色条」）。
 * 从此这三个参数不再有任何渲染消费点，主题之间的视觉差异改由 [CourseToneBias] 承担。
 * 新主题不要在这里调参数——调了不会有任何效果。
 */
data class BlockStyle(
    val fillAlphaLight: Float,
    val fillAlphaDark: Float,
    val barWidthDp: Float,
)

/**
 * 课程色的**主题级偏置**：同一门课在不同皮肤下应该有不同的「面色」。
 *
 * 为什么需要它：`courseTone(source, isDark)` 只按源色相派生明度/彩度，与皮肤无关——
 * 于是不同皮肤的课块长得一模一样，切换皮肤只换得了页面底色，换不了课块性格。
 * 把明度与彩度做成皮肤参数之后，同一门课在 MANGA 是平涂的印刷色块，
 * 在 CLASSIC 是 M3 的淡色容器。
 *
 * 全部是**系数**而不是绝对值：色相与彩度关系仍由 [courseTone] 从课程源色推导，
 * 这里只整体平移明度、缩放彩度，不会把八门课压成同一个颜色。
 */
data class CourseToneBias(
    /**
     * 亮色卡面明度（OKLCH L）。基准 0.945，越高越接近纸。
     *
     * **这是彩度的总闸门，不是装饰参数。** sRGB 在 L 0.95 处的可用彩度只剩 ~0.03，
     * 无论 [lightChroma] 乘多大都会被 [tonal] 的降彩度重试截断；想让课块"有颜色"，
     * 唯一的手段是把明度让下来。实测上限：L 0.930 → 最暗 0.793（[CourseToneTest]
     * 的 0.75 门槛余量 0.043）；再降到 0.920 余量只剩 0.016，一个色相跑偏就破线。
     */
    val lightL: Float = 0.945f,
    /**
     * 亮色卡面彩度系数。基准 1.0，越低越像淡墨。
     *
     * 与 [lightL] 联动：明度不降，这个值调大基本没有视觉效果（会被色域裁掉）。
     * 另外它也会放大**近中性色**的染色量——#8A8F98 这类冷灰在 OKLCH 里 chroma 0.0146，
     * 走的是彩色分支，系数越大越泛蓝，这是正常行为而不是 bug。
     */
    val lightChroma: Float = 1f,
    /** 暗色卡面明度。基准 0.285，越低越沉 */
    val darkL: Float = 0.285f,
    /** 暗色卡面彩度系数。基准 1.0，越高越像被灯光照亮 */
    val darkChroma: Float = 1f,
) {
    companion object {
        /** 改版前的硬编码值，行为等价 */
        val Default = CourseToneBias()
    }
}

data class TypePreset(
    val serifTitle: Boolean,
)

data class RadiusPreset(
    val blockDp: Float,
    val cardDp: Float,
    val sheetDp: Float,
)

/**
 * 设计 Token 体系：一套代码 + 两套 Personality（方案：MANGA / CLASSIC）。
 *
 * 皮肤身份由 [Personality] 持有（画法），这里只持有「底色与课程色板」；
 * 强调色不在预设里写死——它由用户选的 [AccentOption] 在 [CourseTheme] 里覆盖，
 * 这样换色不需要新增预设，也不会牵动任何页面的配色。
 */
data class ThemePreset(
    val id: String,
    val name: String,
    val personality: Personality,
    val light: CourseColors,
    val dark: CourseColors,
    val coursePalette: List<Color>,
    val blockStyle: BlockStyle,
    val typography: TypePreset,
    val radius: RadiusPreset,
    /** 课块「面色」的皮肤级偏置；默认等价于改版前行为 */
    val toneBias: CourseToneBias = CourseToneBias.Default,
    /**
     * 这套皮肤允许的动效强度。
     *
     * 为什么动效要进主题预设：两套性格差异**本身就是动效差异**。MANGA 的分镜是「啪」地
     * 翻页而不是弹跳，CLASSIC 允许 M3 的回弹与形变。把它们统一成一个全局常量，
     * 等于让其中一套必须背叛自己。
     */
    val motion: MotionProfile = MotionProfile.Lively,
)

/**
 * 主题级动效强度。
 *
 * 只影响**装饰性**运动（旋转、回弹、倾动这类「性格」动作），不影响功能性转场：
 * 页面该从哪长出来、圆该不该铺满，那是空间语义，任何一套皮肤都必须一致——
 * 否则同一个点击在不同皮肤下会跳到不同的地方。
 */
enum class MotionProfile {
    /** 常规：允许旋转、过冲、弹性（CLASSIC） */
    Lively,

    /**
     * 克制：只保留位移与淡入淡出，不做旋转 / 缩放 / 回弹（MANGA）。
     *
     * 「墨不会跳」：分镜的翻页是整格切换，不是弹簧。少一次形变只是少一次性格展示，
     * 跳页本身不受影响。
     */
    Still,
}

/** 主题 id：只剩两套 Personality 的 id；旧的 6 个常量已退役，读取时由 [ThemePresets.byId] 落到 CLASSIC。 */
object ThemeIds {
    const val MANGA = "manga"
    const val CLASSIC = "classic"
}

/**
 * 这套预设在给定明暗与强调色下的最终配色。
 *
 * 主题壳（[CourseTheme]）与桌面小组件共用这一条路径：小组件拿不到 CompositionLocal，
 * 以前是直接读 `preset.light/dark`，于是 App 里换了强调色、桌面小组件还停在预设的默认色。
 */
fun ThemePreset.colorsFor(
    accentIndex: Int,
    isDark: Boolean,
): CourseColors {
    val base = if (isDark) dark else light
    val accent = Accents.resolve(personality, accentIndex)
    return base.copy(
        accent = if (isDark) accent.dark else accent.light,
        onAccent = if (isDark) accent.onDark else accent.onLight,
    )
}

/**
 * 网格语言（与主题皮肤正交：任何一套风格都能选任意一种网格画法）。
 *
 * - [EDITORIAL] 编辑式：上午/下午/晚上三段标题 + 间距分层，段内只留一条 hairline；
 * - [BLOCK] 色块制：去掉全部网格线，用时段底纹条与色块自身分层。
 */
object GridStyles {
    const val EDITORIAL = "editorial"
    const val BLOCK = "block"

    val all: List<Pair<String, String>> = listOf(EDITORIAL to "编辑式", BLOCK to "色块制")
}
