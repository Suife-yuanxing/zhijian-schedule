package com.zhijian.schedule.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalPersonality
import com.zhijian.schedule.core.theme.Personality
import com.zhijian.schedule.core.ui.skin.CardTone
import com.zhijian.schedule.core.ui.skin.skinCard

/**
 * 按钮交互的统一入口：按压回弹；触觉默认关闭。
 * 只有完成态 / 破坏性操作 / 长按才显式传 hapticType，普通按钮不要再震。
 */
@Composable
fun TapButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType? = null,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalPersonality.current == Personality.MANGA) {
        InkButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            hapticType = hapticType,
            prominent = true,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier =
            modifier.buttonFeedback(
                interactionSource = source,
                pressedScale = 0.97f,
                enabled = enabled,
                hapticType = hapticType,
            ),
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = source,
        content = content,
    )
}

@Composable
fun TapTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType? = null,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalPersonality.current == Personality.MANGA) {
        InkButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            hapticType = hapticType,
            prominent = false,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }
    val source = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        modifier =
            modifier.buttonFeedback(
                interactionSource = source,
                pressedScale = 0.93f,
                enabled = enabled,
                hapticType = hapticType,
            ),
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = source,
        content = content,
    )
}

@Composable
fun TapOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType? = null,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalPersonality.current == Personality.MANGA) {
        InkButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            hapticType = hapticType,
            prominent = false,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier =
            modifier.buttonFeedback(
                interactionSource = source,
                pressedScale = 0.97f,
                enabled = enabled,
                hapticType = hapticType,
            ),
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = source,
        content = content,
    )
}

/** 图标字形边长：M3 图标的标准尺寸，换图标不用重新调内衬 */
internal const val ICON_GLYPH_DP = 24f

/**
 * 图标按钮的标准边长（dp）。
 *
 * MANGA 与 CLASSIC 取同一个值：人格只改「怎么画」，不改「多大」。
 * 尺寸随人格漂移会让切换主题时顶栏高度跳变，那是很明显的廉价感。
 *
 * 40dp 的来源：M3 的 `IconButton` 视觉尺寸就是 40dp（触控热区再由
 * `minimumInteractiveComponentSize` 撑到 48dp）。这里跟随它，顶栏高度在两种人格下一致。
 *
 * 它同时等于「图标 24dp + 两侧各 8dp 内衬」，所以标准尺寸下内衬天然是 8dp。
 */
const val ICON_BUTTON_BOX_DP = 40f

/**
 * 图标按钮的边长（dp）。
 *
 * 目前两套人格同值。参数保留是为了让「尺寸归人格所有」这件事写在签名里——
 * 将来真要分档时不必改十几个调用点。
 */
@Suppress("UNUSED_PARAMETER")
fun iconButtonBoxDp(personality: Personality): Float = ICON_BUTTON_BOX_DP

/**
 * 内衬的上下界。
 *
 * 下界 1dp：padding 撑满整个框会让内容测量成 0，图标直接消失。
 * 上界取框的 1/4：框比字形还小时（极端调用点），也不允许内衬把内容挤没。
 */
private const val MIN_GLYPH_INSET_DP = 1f
private const val MAX_GLYPH_INSET_FRACTION = 0.25f

/**
 * 给定框边长后，图标四周该留的内衬（dp）。
 *
 * ## 为什么必须有
 * [TapIconButton] 在 MANGA 下会画一圈墨线。改造前它是裸 `Box`：尺寸由 24dp 的图标决定、
 * 内衬为零——箭头墨迹直接压在墨线上，真机上就是「返回箭头贴着边框」。
 * 这不是画错了线，而是根本没留出纸色缝隙。
 *
 * ## 取值随框收缩
 * 标准框 40dp ⇒ 内衬 (40-24)/2 = 8dp，两侧各 8dp；8dp 远大于 MANGA 最粗的墨线（2.5dp），
 * 中间那条纸色缝隙在 3x 屏上约 16px，清晰可见。
 *
 * 小框（如弹窗里的 28dp 关闭符）必须按同样公式收缩：28dp ⇒ 内衬 2dp，
 * 否则标准 8dp 会把 28dp 的框吃掉 16dp，图标反被压得比它自己声明的还小。
 *
 * @param boxDp 框的实际边长
 */
fun iconGlyphInsetDp(boxDp: Float): Float {
    val inset = (boxDp - ICON_GLYPH_DP) / 2f
    val cap = (boxDp * MAX_GLYPH_INSET_FRACTION).coerceAtLeast(MIN_GLYPH_INSET_DP)
    return inset.coerceIn(MIN_GLYPH_INSET_DP, cap)
}

/**
 * 图标按钮：MANGA 下是一个被墨线框住的小方格，CLASSIC 下是 M3 的无框图标。
 *
 * MANGA 为什么不继续用无框图标：漫画里「可以按的东西」都有一圈墨线，
 * 顶栏的返回箭头、列表行尾的删除图标在无框时读作装饰文字，按下去才发现能点。
 *
 * 画法用 [CardTone.INSET]（只描边、不投影）而不是 [CardTone.ACTION]：图标按钮比文字按钮
 * 小一个量级，套上硬投影后顶栏会出现「返回箭头 + 删除」两个同等重量的方块，
 * 主次就平了——投影是留给文字按钮与入口大卡的。
 *
 * ## 尺寸为什么是参数而不是让调用点 padding
 * `Modifier` 是一条不可读的链：组件里**无法知道**调用点是否已经传了 `size(28.dp)`。
 * 改造时若在组件内写死 `size(40.dp)`，后接的调用点尺寸会被外层固定约束吃掉；
 * 若只加 `padding(8.dp)`，28dp 的框又会被压成 12dp 内容区。
 * 两种猜测都会错，所以把框边长提到签名上，由调用点显式表达意图。
 *
 * @param boxDp 框边长；标准图标按钮保持默认 [ICON_BUTTON_BOX_DP]，
 *   弹窗里的小关闭符传小值（如 28f），内衬会自动按 [iconGlyphInsetDp] 收缩
 */
@Composable
fun TapIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType? = null,
    boxDp: Float = ICON_BUTTON_BOX_DP,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val personality = LocalPersonality.current
    if (personality == Personality.MANGA) {
        val theme = LocalCourseColors.current
        val shape = RoundedCornerShape(Personality.MANGA.skin.blockRadiusDp.dp)
        Box(
            modifier =
                modifier
                    // 墨框视觉 40dp，但触控热区要撑到 48dp（无障碍下限）：
                    // minimumInteractiveComponentSize 只扩热区、不改视觉，所以框看起来仍是 40dp。
                    // 不写 size() 也不会跑偏：它按内容测量，内容已被 40dp 的 size 与内衬定住。
                    .minimumInteractiveComponentSize()
                    .size(boxDp.dp)
                    .skinCard(shape = shape, color = theme.surface, tone = CardTone.INSET)
                    .clip(shape)
                    .buttonFeedback(
                        interactionSource = source,
                        pressedScale = 0.88f,
                        enabled = enabled,
                        hapticType = hapticType,
                    ).clickable(
                        interactionSource = source,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    ).padding(iconGlyphInsetDp(boxDp).dp),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (enabled) theme.text else theme.textMuted,
            ) {
                content()
            }
        }
        return
    }
    IconButton(
        onClick = onClick,
        // CLASSIC 不覆盖尺寸：M3 的 IconButton 自带 40dp 视觉 + 48dp 触控热区，
        // 这里再套 size() 反而会把它压小，等于为了对齐两种人格而牺牲无障碍。
        // 人格只改「怎么画」，不该改写 M3 已经定好的尺寸契约。
        modifier =
            modifier.buttonFeedback(
                interactionSource = source,
                pressedScale = 0.88f,
                enabled = enabled,
                hapticType = hapticType,
            ),
        enabled = enabled,
        colors = colors,
        interactionSource = source,
        content = content,
    )
}

/**
 * MANGA 的按钮：一块被墨线框住的色块 + 向右下偏移的硬投影。
 *
 * 与 [TapButton] 的关系：**同一套交互语义**（按下回弹、可选触觉、禁用态），
 * 只是把 M3 的圆角填充换成了漫画的印刷色块——圆角取皮肤的小圆角而不是胶囊，
 * 投影是实心偏移色块而不是模糊阴影。
 *
 * 画法走皮肤层的 [skinCard] + [CardTone.ACTION]，不在这里另画一遍投影：
 * 两处各画一次，改皮肤参数时按钮就会和卡片对不上（描边粗细、投影偏移都得同步）。
 *
 * @param prominent true = 实心强调色底（主按钮）；false = 纸面底 + 墨线（次按钮）
 */
@Composable
fun InkButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType? = null,
    prominent: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalCourseColors.current
    val shape = RoundedCornerShape(Personality.MANGA.skin.cardRadiusDp.dp)
    val face = if (prominent) colors.accent else colors.surface
    val onFace = if (prominent) colors.onAccent else colors.text
    val source = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                // 皮肤层在 clip 之前画硬投影（投影要落在按钮外），所以先 skinCard 再 clip
                .skinCard(shape = shape, color = if (enabled) face else colors.surfaceVariant, tone = CardTone.ACTION)
                .clip(shape)
                .buttonFeedback(
                    interactionSource = source,
                    pressedScale = 0.965f,
                    enabled = enabled,
                    hapticType = hapticType,
                ).clickable(
                    interactionSource = source,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                ).padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) onFace else colors.textMuted,
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
