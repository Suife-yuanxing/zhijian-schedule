package com.zhijian.schedule.core.ui.skin

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.zhijian.schedule.core.theme.LocalCourseColors

/**
 * 表单控件（输入框 / 下拉 / 日期按钮）的皮肤外观。
 *
 * 输入框本体的形状与底色由 M3 的 TextFieldColors 控制，无法直接换成皮肤层的绘制，
 * 所以这里做的是**视觉对齐**：MANGA 用粗墨线边框 + 平涂底，CLASSIC 用 M3 默认的细边。
 */
object SkinFields {
    /** 输入框圆角：跟着皮肤的卡片圆角走，不再用 M3 默认的 4dp 小圆角 */
    val shape: Shape = RoundedCornerShape(14.dp)

    /** 输入框配色：两套皮肤都必须显式给色，否则 M3 默认色会盖住主题色 */
    @Composable
    fun textFieldColors(): TextFieldColors {
        val colors = LocalCourseColors.current
        val ink = rememberInkColor()
        return OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            disabledContainerColor = colors.surfaceVariant,
            focusedBorderColor = colors.accent,
            // MANGA 的未聚焦边框就是墨线本身：输入框是「格」，不是发丝线
            unfocusedBorderColor = ink,
            focusedTextColor = colors.text,
            unfocusedTextColor = colors.text,
            focusedLabelColor = colors.accent,
            unfocusedLabelColor = colors.textMuted,
            cursorColor = colors.accent,
        )
    }
}
