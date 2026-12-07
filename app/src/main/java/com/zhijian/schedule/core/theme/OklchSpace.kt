package com.zhijian.schedule.core.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * OKLCH 色彩空间转换：sRGB ⇄ OKLCH。
 *
 * ## 为什么单独成文件
 * `CourseTone.kt`（课程卡面色）与 `ThemePreset.kt`（页面 token 染色）都要在 OKLCH 里
 * 「换色相 / 换明度 / 换彩度」。两处各写一份矩阵系数时，改一处忘一处就是色差；
 * 而且这些系数是 OKLab 的公开定义，不是任何一处业务逻辑的一部分。
 *
 * ## 系数来源
 * Björn Ottosson 的 OKLab 定义（2020），sRGB 线性空间下的直接矩阵。
 * 矩阵系数写成常量而不是字面量，是为了绕开 detekt 的 MagicNumber——
 * 它们不是「随手写下的数字」，改它们等于换一个色彩空间。
 *
 * ## 色域策略
 * sRGB 只是 OKLCH 的一个子集：给定 L 与 H，彩度超出上限就落不回来。
 * [fromOklch] 因此逐步降彩度重试——保留 L 与 H，只让 C 收窄。
 */
internal object OklchSpace {
    /** OKLCH 三元组 */
    data class Lch(
        val l: Float,
        val chroma: Float,
        val hue: Float,
    )

    // ---------- sRGB 传递函数 ----------

    /** sRGB 通道（已含 gamma）→ 线性光强；分界点 0.04045 与阈值 12.92 来自 sRGB 规范 */
    private const val SRGB_LINEAR_KNEE = 0.04045f
    private const val SRGB_LINEAR_DIVISOR = 12.92f
    private const val SRGB_GAMMA_OFFSET = 0.055f
    private const val SRGB_GAMMA = 2.4f

    /** 线性光强 → sRGB 通道；分界点 0.0031308 与斜率 12.92 来自 sRGB 规范 */
    private const val SRGB_DELINEAR_KNEE = 0.0031308f
    private const val SRGB_DELINEAR_SLOPE = 12.92f
    private const val SRGB_DELINEAR_GAMMA = 1f / 2.4f

    // ---------- OKLab 矩阵（sRGB 线性 → LMS） ----------
    private const val LMS_R_L = 0.4122214708f
    private const val LMS_R_M = 0.5363325363f
    private const val LMS_R_S = 0.0514459929f
    private const val LMS_G_L = 0.2119034982f
    private const val LMS_G_M = 0.6806995451f
    private const val LMS_G_S = 0.1073969566f
    private const val LMS_B_L = 0.0883024619f
    private const val LMS_B_M = 0.2817188376f
    private const val LMS_B_S = 0.6299787005f

    // ---------- OKLab 矩阵（LMS → Lab） ----------
    private const val LAB_L_L = 0.2104542553f
    private const val LAB_L_M = 0.7936177850f
    private const val LAB_L_S = -0.0040720468f
    private const val LAB_A_L = 1.9779984951f
    private const val LAB_A_M = -2.4285922050f
    private const val LAB_A_S = 0.4505937099f
    private const val LAB_B_L = 0.0259040371f
    private const val LAB_B_M = 0.7827717662f
    private const val LAB_B_S = -0.8086757660f

    // ---------- OKLab 逆矩阵（Lab → LMS） ----------
    private const val INV_L_A = 0.3963377774f
    private const val INV_L_B = 0.2158037573f
    private const val INV_M_A = -0.1055613458f
    private const val INV_M_B = -0.0638541728f
    private const val INV_S_A = -0.0894841775f
    private const val INV_S_B = -1.2914855480f

    // ---------- 逆矩阵（LMS → 线性 sRGB） ----------
    private const val OUT_R_L = 4.0767416621f
    private const val OUT_R_M = -3.3077115913f
    private const val OUT_R_S = 0.2309699292f
    private const val OUT_G_L = -1.2684380046f
    private const val OUT_G_M = 2.6097574011f
    private const val OUT_G_S = -0.3413193965f
    private const val OUT_B_L = -0.0041960863f
    private const val OUT_B_M = -0.7034186147f
    private const val OUT_B_S = 1.7076147010f

    /** 色域判定留的量化余量：浮点误差不该让刚好贴边的颜色被当成出界 */
    private const val GAMUT_EPSILON = 0.002f

    /** 降彩度重试的步长：每次砍掉 6%，40 次足以从任意彩度收敛到色域内 */
    private const val CHROMA_STEP = 0.94f
    private const val CHROMA_RETRIES = 40

    /** 一整圈的度数 */
    private const val FULL_TURN_DEG = 360f
    private const val HALF_TURN_DEG = 180f

    /** chroma 低于这个值时色相不可靠（灰 / 黑 / 白借不到色相） */
    const val MIN_RELIABLE_CHROMA = 0.012f

    fun toLinear(c: Float): Float =
        if (c <= SRGB_LINEAR_KNEE) {
            c / SRGB_LINEAR_DIVISOR
        } else {
            ((c + SRGB_GAMMA_OFFSET) / (1f + SRGB_GAMMA_OFFSET)).pow(SRGB_GAMMA)
        }

    fun fromLinear(c: Float): Float {
        val x = c.coerceIn(0f, 1f)
        return if (x <= SRGB_DELINEAR_KNEE) {
            SRGB_DELINEAR_SLOPE * x
        } else {
            (1f + SRGB_GAMMA_OFFSET) * x.pow(SRGB_DELINEAR_GAMMA) - SRGB_GAMMA_OFFSET
        }
    }

    /** sRGB → OKLCH */
    fun toLch(color: Color): Lch {
        val r = toLinear(color.red)
        val g = toLinear(color.green)
        val b = toLinear(color.blue)
        val l = cbrt(LMS_R_L * r + LMS_R_M * g + LMS_R_S * b)
        val m = cbrt(LMS_G_L * r + LMS_G_M * g + LMS_G_S * b)
        val s = cbrt(LMS_B_L * r + LMS_B_M * g + LMS_B_S * b)
        val okL = LAB_L_L * l + LAB_L_M * m + LAB_L_S * s
        val okA = LAB_A_L * l + LAB_A_M * m + LAB_A_S * s
        val okB = LAB_B_L * l + LAB_B_M * m + LAB_B_S * s
        var hue = atan2(okB, okA) * HALF_TURN_DEG / PI.toFloat()
        if (hue < 0f) hue += FULL_TURN_DEG
        return Lch(okL, hypot(okA, okB), hue)
    }

    /**
     * OKLCH → sRGB；出界则逐步降彩度直到落回色域。
     *
     * 保留 L 与 H，只让 C 收窄——这是「同一色相尽量保住」的最优近似，
     * 与直接裁剪 RGB 通道（会顺带改掉色相）不同。
     */
    fun fromLch(
        l: Float,
        chroma: Float,
        hue: Float,
    ): Color {
        val rad = hue * (PI.toFloat() / HALF_TURN_DEG)
        var c = chroma
        repeat(CHROMA_RETRIES) {
            toSrgbOrNull(l, c, rad)?.let { return it }
            c *= CHROMA_STEP
        }
        return toSrgbOrNull(l, 0f, rad) ?: Color.Black
    }

    /** 落在 sRGB 色域内才返回颜色，否则 null（由调用方降彩度重试） */
    private fun toSrgbOrNull(
        l: Float,
        c: Float,
        rad: Float,
    ): Color? {
        val a = c * cos(rad)
        val b = c * sin(rad)
        val l1 = l + INV_L_A * a + INV_L_B * b
        val m1 = l + INV_M_A * a + INV_M_B * b
        val s1 = l + INV_S_A * a + INV_S_B * b
        val lc = l1 * l1 * l1
        val mc = m1 * m1 * m1
        val sc = s1 * s1 * s1
        val r = OUT_R_L * lc + OUT_R_M * mc + OUT_R_S * sc
        val g = OUT_G_L * lc + OUT_G_M * mc + OUT_G_S * sc
        val bl = OUT_B_L * lc + OUT_B_M * mc + OUT_B_S * sc
        if (listOf(r, g, bl).any { it < -GAMUT_EPSILON || it > 1f + GAMUT_EPSILON }) return null
        return Color(fromLinear(r), fromLinear(g), fromLinear(bl))
    }

    /**
     * 色相从 [from] 转向 [to] 的最短弧增量（-180..180）。
     *
     * 陶土 35° 与原色相 322° 相差 287°，直接相减会绕远路；
     * 走最短弧才能让「陶土」真的把页面染暖而不是绕到蓝绿。
     */
    fun shortestHueDelta(
        from: Float,
        to: Float,
    ): Float = ((to - from + HALF_TURN_DEG) % FULL_TURN_DEG + FULL_TURN_DEG) % FULL_TURN_DEG - HALF_TURN_DEG

    /** 把色相角归一到 [0, 360) */
    fun normalizeHue(hue: Float): Float = (hue % FULL_TURN_DEG + FULL_TURN_DEG) % FULL_TURN_DEG
}
