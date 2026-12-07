package com.zhijian.schedule.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalPersonality
import com.zhijian.schedule.core.theme.Personality
import com.zhijian.schedule.core.ui.pressScale
import com.zhijian.schedule.core.ui.selectedPop
import com.zhijian.schedule.core.ui.skin.rememberInkColor

/**
 * 偏好选项胶囊：同一套外观被深色模式 / 网格风格 / 提醒分钟数三处复用。
 *
 * 形状与描边跟着 Personality 走：MANGA 是近直角 + 粗墨线，CLASSIC 是 M3 圆角 + hairline。
 * 选中态在两套皮肤里都是「强调色描边 + 浅色底 + 加粗」，差别只在形状语言。
 */
@Composable
internal fun ProfileChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val manga = LocalPersonality.current == Personality.MANGA
    FilterChip(
        selected = selected,
        onClick = {
            onClick()
        },
        label = {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        interactionSource = source,
        colors = profileChipColors(),
        border = profileChipBorder(selected),
        shape = RoundedCornerShape(if (manga) Personality.MANGA.skin.cardRadiusDp.dp else 12.dp),
        modifier =
            Modifier
                .pressScale(source, pressedScale = 0.94f)
                .selectedPop(selected),
    )
}

/** 偏好选项：选中=强调色描边 + 浅色底 + 加粗；只保留按压回弹，选中不额外震动 */
@Composable
private fun profileChipColors() =
    FilterChipDefaults.filterChipColors(
        containerColor = Color.Transparent,
        labelColor = LocalCourseColors.current.textMuted,
        selectedContainerColor = LocalCourseColors.current.accent.copy(alpha = ACCENT_SELECTED_ALPHA),
        selectedLabelColor = LocalCourseColors.current.text,
    )

/**
 * 胶囊描边：选中一律用强调色；未选中时 MANGA 用墨线（胶囊也是「格」），
 * CLASSIC 用 border 的 hairline。
 */
@Composable
private fun profileChipBorder(selected: Boolean): BorderStroke {
    val colors = LocalCourseColors.current
    val manga = LocalPersonality.current == Personality.MANGA
    val ink = rememberInkColor()
    return when {
        selected -> BorderStroke(if (manga) 2.5.dp else 2.dp, colors.accent)
        manga -> BorderStroke(Personality.MANGA.skin.strokeDp.dp, ink)
        else -> BorderStroke(1.dp, colors.border)
    }
}
