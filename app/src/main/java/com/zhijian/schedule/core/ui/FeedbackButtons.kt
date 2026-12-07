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

/**
 * 图标按钮：MANGA 下是一个被墨线框住的小方格，CLASSIC 下是 M3 的无框图标。
 *
 * MANGA 为什么不继续用无框图标：漫画里「可以按的东西」都有一圈墨线，
 * 顶栏的返回箭头、列表行尾的删除图标在无框时读作装饰文字，按下去才发现能点。
 *
 * 画法用 [CardTone.INSET]（只描边、不投影）而不是 [CardTone.ACTION]：图标按钮比文字按钮
 * 小一个量级，套上硬投影后顶栏会出现「返回箭头 + 删除」两个同等重量的方块，
 * 主次就平了——投影是留给文字按钮与入口大卡的。
 */
@Composable
fun TapIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticType: HapticFeedbackType? = null,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    if (LocalPersonality.current == Personality.MANGA) {
        val theme = LocalCourseColors.current
        val shape = RoundedCornerShape(Personality.MANGA.skin.blockRadiusDp.dp)
        Box(
            modifier =
                modifier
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
                    ),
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
