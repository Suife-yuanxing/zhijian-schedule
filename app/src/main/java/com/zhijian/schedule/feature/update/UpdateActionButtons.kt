package com.zhijian.schedule.feature.update

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhijian.schedule.core.ui.TapButton
import com.zhijian.schedule.core.ui.TapOutlinedButton

/**
 * 更新窗口的两种操作按钮：统一的按压缩放反馈。
 * 主操作（[FilledAction]）铺强调色，次操作（[OutlinedAction]）走描边；
 * 窗口主按钮区与「清理下载缓存」确认框共用，所以放在独立文件里。
 *
 * 两枚都走 TapButton 家族：MANGA 下才有墨线 + 硬投影，裸 M3 Button 在漫画皮肤里是圆角胶囊。
 */

@Composable
internal fun FilledAction(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    // 按压反馈与触觉都由 TapButton 家族自己管，这里只给尺寸
    TapButton(
        onClick = onClick,
        enabled = enabled,
        hapticType = HapticFeedbackType.Confirm,
        modifier = modifier.fillMaxWidth().height(48.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun OutlinedAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TapOutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(48.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
