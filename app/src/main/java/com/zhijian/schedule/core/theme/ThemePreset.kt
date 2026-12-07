package com.zhijian.schedule.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.zhijian.schedule.core.ui.island.Contrast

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
 *
 * ## CLASSIC 会整页染色
 * 改造前这里只替换 `accent` / `onAccent`，`bg` / `surfaceVariant` / `border` 是固定值——
 * 换强调色时只有按钮和选中态变，页面底色纹丝不动。CLASSIC 现在按 [tintTowardAccent]
 * 把这三个 token 往强调色的色相上带，页面上「强调色的面积」从几个按钮扩到整页。
 *
 * MANGA 不染：它的身份是「平涂印刷色块 + 墨线」压在纸色上，纸染成彩色印刷感就没了。
 */
fun ThemePreset.colorsFor(
    accentIndex: Int,
    isDark: Boolean,
): CourseColors {
    val base = if (isDark) dark else light
    val accent = Accents.resolve(personality, accentIndex)
    val accentColor = if (isDark) accent.dark else accent.light
    val onAccentColor = if (isDark) accent.onDark else accent.onLight
    if (personality != Personality.CLASSIC) {
        return base.copy(accent = accentColor, onAccent = onAccentColor)
    }
    val bg = tintTowardAccent(base.bg, accentColor, TintRole.BG)
    val surfaceVariant = tintTowardAccent(base.surfaceVariant, accentColor, TintRole.SURFACE_VARIANT)
    return base.copy(
        bg = bg,
        surfaceVariant = surfaceVariant,
        border = tintTowardAccent(base.border, accentColor, TintRole.BORDER),
        // 染色会把底色推深，textMuted 是第一个掉出 AA 的（暗档基线只有 4.533，余量 0.033）。
        // 这里按需把它往 text 方向混到刚好达标——达标即停，多混一步次要文字就会抢主文字的权重。
        textMuted = mutedReadableOn(base.textMuted, base.text, surfaceVariant, bg),
        accent = accentColor,
        onAccent = onAccentColor,
    )
}

/** 次要文字压在染色后的底上必须达到的对比度（WCAG AA 正文门槛） */
private const val MUTED_MIN_RATIO = 4.5

/** 往 text 方向混的步数：50 步足以在 4.533 → 5.87 的余量区间里精确定位到达标点 */
private const val MUTED_MIX_STEPS = 50

/**
 * 把 [muted] 往 [text] 方向混，直到它压在 [under] 与 [underBg] 上都达到 [MUTED_MIN_RATIO]。
 *
 * ## 为什么需要它
 * CLASSIC 暗档的 `textMuted` / `surfaceVariant` 基线只有 4.533——余量 0.033，
 * 任何染色都会把它推下 AA。降低染色强度救不了（实测 cap 从 0.045 降到 0.025
 * 最差值始终在 4.43~4.48），因为贴着门槛的是基线本身。
 *
 * ## 达标即停
 * 多混一步就会让次要信息抢走主信息的视觉权重（`Contrast.mixUntil` 的同一纪律）。
 *
 * @param under 染色后的 surfaceVariant（卡片底 / 输入框底 / chip 底）
 * @param underBg 染色后的 bg（页面底）
 */
private fun mutedReadableOn(
    muted: Color,
    text: Color,
    under: Color,
    underBg: Color,
): Color {
    if (Contrast.ratio(muted, under) >= MUTED_MIN_RATIO && Contrast.ratio(muted, underBg) >= MUTED_MIN_RATIO) {
        return muted
    }
    repeat(MUTED_MIX_STEPS) { step ->
        val t = (step + 1) / MUTED_MIX_STEPS.toFloat()
        val mixed =
            Color(
                red = muted.red + (text.red - muted.red) * t,
                green = muted.green + (text.green - muted.green) * t,
                blue = muted.blue + (text.blue - muted.blue) * t,
                alpha = muted.alpha,
            )
        if (Contrast.ratio(mixed, under) >= MUTED_MIN_RATIO && Contrast.ratio(mixed, underBg) >= MUTED_MIN_RATIO) {
            return mixed
        }
    }
    return text
}

/**
 * 染色档位：每个 token 能吃多少彩度。
 *
 * 数值来自实测（`D:\dev-cache\classic-accent-probe`）：彩度不是越大越好，
 * 超过 sRGB 在该明度下的色域上限会被降彩度重试夹掉，反而变成不可控的随机值。
 * `bg` 的明度 0.98 几乎没有彩度空间（目标 0.022 实得 0.008），
 * 所以页面变色主要靠 [SURFACE_VARIANT] 与 [BORDER] 承载。
 */
enum class TintRole(
    /** 彩度上限 */
    val chromaCap: Float,
    /** 色相跟随强度：1 = 完全转到强调色色相 */
    val hueMix: Float,
) {
    /** 页面底：最淡，只能带一点色相 */
    BG(chromaCap = 0.022f, hueMix = 0.85f),

    /** 卡片底 / 输入框底 / chip 底：页面变色的主要承载者 */
    SURFACE_VARIANT(chromaCap = 0.045f, hueMix = 0.90f),

    /** 描边 / 分隔线：最浓，因为它要「看得见」但仍不能读成框 */
    BORDER(chromaCap = 0.075f, hueMix = 0.95f),
}

/**
 * 把一个页面 token 往强调色的**色相**上带，明度不动。
 *
 * ## 为什么在 OKLCH 里做
 * 在 sRGB 里线性混合浅底与深强调色，实测色相**根本不会转**（bg 停在原色相 321.9，
 * 而强调色是 272.3 / 34.8 / 95.7）——浅色底混深色只会被压暗。
 * 只有在 OKLCH 的色相通道上直接转向，才能让「陶土」真的把页面染暖。
 *
 * ## 三个保护
 * 1. **色相借不到就退回原色**：纯黑 / 纯白强调色的 chroma≈0，没有色相可借，
 *    此时保持原色相与原彩度（只按 cap 夹一下），不编一个无意义的色相出来。
 * 2. **彩度有上限**：见 [TintRole]。超限会被 sRGB 色域夹掉，结果不可控。
 * 3. **出界降彩度重试**：与 [courseTone] 的 `tonal()` 同一策略，保证不出现 0 通道。
 *
 * @param base 要染色的 token 原色
 * @param accent 强调色（当前明暗档）
 * @param role 这个 token 的染色档位
 */
fun tintTowardAccent(
    base: Color,
    accent: Color,
    role: TintRole,
): Color {
    val baseLch = OklchSpace.toLch(base)
    val accentLch = OklchSpace.toLch(accent)
    // chroma 过低时色相不可靠：纯黑 / 纯白借不到色相，保持原样
    if (accentLch.chroma < OklchSpace.MIN_RELIABLE_CHROMA) {
        return OklchSpace.fromLch(baseLch.l, minOf(baseLch.chroma, role.chromaCap), baseLch.hue)
    }
    val delta = OklchSpace.shortestHueDelta(baseLch.hue, accentLch.hue)
    val hue = OklchSpace.normalizeHue(baseLch.hue + delta * role.hueMix)
    val chroma = minOf(role.chromaCap, baseLch.chroma + (role.chromaCap - baseLch.chroma) * TINT_CHROMA_PULL)
    return OklchSpace.fromLch(baseLch.l, chroma, hue)
}

/** 彩度往 cap 靠拢的比例：0.85 = 保留一点原色自己的彩度，避免六个强调色的 token 全部同值 */
private const val TINT_CHROMA_PULL = 0.85f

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
