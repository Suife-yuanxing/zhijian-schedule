package com.zhijian.schedule.feature.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhijian.schedule.core.data.db.SectionTimeEntity
import com.zhijian.schedule.core.data.db.TimetableEntity
import com.zhijian.schedule.core.jw.credential.JwCredentialSummary
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.ui.JellySwitch
import com.zhijian.schedule.core.ui.TapButton
import com.zhijian.schedule.core.ui.TapTextButton
import com.zhijian.schedule.core.ui.buttonFeedback
import com.zhijian.schedule.core.ui.skin.CardTone
import com.zhijian.schedule.core.ui.skin.skinCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * 设置页的「本地数据」分组：课表信息、作息时间、备份与恢复。
 *
 * 这里的分组只渲染数据与回调，不碰 ViewModel、权限与系统设置页——
 * 需要和系统打交道的三个分组在 SettingsSystemSections.kt。
 */

/** 分组卡：设置页每一块的外壳 */
@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    val colors = LocalCourseColors.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(shape)
            // 金属主题：设置分组是一块哑光金属板（SURFACE 档），倒角圈把它从暗底上切出来
            .skinCard(shape = shape, color = colors.surface, tone = CardTone.SURFACE)
            .padding(16.dp),
    ) {
        content()
    }
}

/** 键值行：左侧定宽标签 + 右侧取值 */
@Composable
internal fun InfoRow(
    label: String,
    value: String,
) {
    val colors = LocalCourseColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = colors.textMuted, fontSize = 13.sp, modifier = Modifier.width(80.dp))
        Text(value, color = colors.text, fontSize = 13.sp)
    }
}

/** 课表信息：名称 / 学期 / 开学日期 / 总周数，右侧进入编辑弹窗 */
@Composable
internal fun TimetableInfoSection(
    timetable: TimetableEntity,
    onEdit: () -> Unit,
) {
    val colors = LocalCourseColors.current
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "课表信息",
                color = colors.text,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TapTextButton(onClick = onEdit) { Text("编辑") }
        }
        InfoRow("名称", timetable.name)
        InfoRow("学期", timetable.semester.ifBlank { "未设置" })
        InfoRow("开学日期", timetable.startDate)
        InfoRow("总周数", "${timetable.totalWeeks} 周")
    }
}

/** 作息时间：逐小节列出起止时间，点按进入该小节的编辑弹窗 */
@Composable
internal fun SectionTimesSection(
    sections: List<SectionTimeEntity>,
    onEdit: (SectionTimeEntity) -> Unit,
) {
    val colors = LocalCourseColors.current
    SettingsCard {
        Text("作息时间", color = colors.text, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        sections.forEach { section ->
            val pressSource = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .buttonFeedback(pressSource, pressedScale = 0.98f)
                    .clickable(
                        interactionSource = pressSource,
                        indication = LocalIndication.current,
                    ) { onEdit(section) }
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "小节 ${section.sectionNo}",
                    color = colors.text,
                    fontSize = 14.sp,
                    modifier = Modifier.width(72.dp),
                )
                Text(
                    "${section.startTime} - ${section.endTime}",
                    color = colors.textMuted,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

/**
 * 没有已保存凭据时，这一块该显示哪一句。
 *
 * 抽成纯函数是因为**判定顺序本身就是那次 bug**：先判地址、后判凭据的写法
 * 会让已保存的数据被一句无关提示整个盖住，而这种错误在界面上看不出来
 * （两句话都是灰字，都"合理"），只能靠测试钉住。
 */
internal enum class JwCredentialPlaceholder {
    /** 没配过教务地址，也没存过凭据：先让用户去配地址 */
    NoAddress,

    /** 地址有了，但还没在教务页登录成功过 */
    NoCredential,

    /** 磁盘上有保存过的密文，但当前设备密钥读不出来：不是没存过，不能假装没存过 */
    Unreadable,
}

/**
 * 返回 null 表示「有已保存的凭据，应当显示摘要」。
 *
 * 凭据优先：存过就是存过，与教务地址当前是否为空无关——
 * 地址为空是导入页该提示的事，不该让设置页假装没存过密码。
 */
internal fun jwCredentialPlaceholder(
    hasCredential: Boolean,
    addressConfigured: Boolean,
    unreadable: Boolean = false,
): JwCredentialPlaceholder? =
    when {
        hasCredential -> null
        unreadable -> JwCredentialPlaceholder.Unreadable
        addressConfigured -> JwCredentialPlaceholder.NoCredential
        else -> JwCredentialPlaceholder.NoAddress
    }

/** 教务账号密码：自动填充开关 + 已保存账号摘要 + 清除 */
@Composable
internal fun JwCredentialSection(
    enabled: Boolean,
    autoFillEnabled: Boolean,
    credential: JwCredentialSummary?,
    unreadable: Boolean = false,
    onToggleAutoFill: (Boolean) -> Unit,
    onClear: () -> Unit,
) {
    val colors = LocalCourseColors.current
    val placeholder = jwCredentialPlaceholder(credential != null, enabled, unreadable)
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("教务账号密码", color = colors.text, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "首次在教务页登录成功后自动记住，下次打开登录页自动填入",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                )
            }
            JellySwitch(
                checked = autoFillEnabled,
                // 已存过凭据时开关始终可点：地址缺失是导入页的问题，
                // 不该顺手把「要不要自动填」这个决定也锁死
                enabled = enabled || credential != null,
                onCheckedChange = onToggleAutoFill,
            )
        }
        Spacer(Modifier.height(10.dp))
        // 判定顺序由 [jwCredentialPlaceholder] 定：凭据优先，地址其次。
        // 反过来写过一次，结果很难看：凭据明明存好了，只要 jw_url 是空的
        // （用户从没点过「抓取」，或点过一次空地址），这一块就只说「先填写教务地址」，
        // 已保存的账号、站点、时间一条都不显示——用户以为保存失败，实际是显示条件挡住了。
        when (placeholder) {
            // placeholder 为 null 恰好等价于 credential 非空（见 [jwCredentialPlaceholder] 的契约），
            // 这里用 ?.let 而不是加一个 if：那个 if 的 else 分支永远不会被执行
            null -> credential?.let { JwCredentialSummaryRows(it, onClear) }

            JwCredentialPlaceholder.NoCredential ->
                Text(
                    text = "尚未保存：在「导入课表」里登录一次教务后自动记住",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                )

            JwCredentialPlaceholder.NoAddress ->
                Text(
                    text = "先填写教务地址并登录一次，这里才会出现可记住的账号",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                )

            JwCredentialPlaceholder.Unreadable -> {
                Text(
                    text =
                        "已保存的记录无法读取（本机密钥已变化，或数据来自其他设备）。" +
                            "重新登录成功后点「记住」会覆盖重存",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "旧密文仍在本机，未上传",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TapTextButton(onClick = onClear) { Text("清除") }
                }
            }
        }
    }
}

/** 已保存凭据的三行摘要 + 清除入口；**只读摘要**，拿不到密码 */
@Composable
private fun JwCredentialSummaryRows(
    credential: JwCredentialSummary,
    onClear: () -> Unit,
) {
    val colors = LocalCourseColors.current
    InfoRow("账号", credential.maskedUsername)
    InfoRow("站点", credential.origin.substringAfter("://"))
    InfoRow("记住于", formatSavedAt(credential.savedAt))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "密码以 Keystore 加密保存在本机，不进备份、不随导出带走",
            color = colors.textMuted,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        TapTextButton(onClick = onClear) { Text("清除") }
    }
}

/** 保存时间：只到「日期 时:分」，凭据的用途不需要更细的粒度 */
private fun formatSavedAt(millis: Long): String {
    if (millis <= 0L) return "未知"
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(millis))
}

/** 备份与恢复：导出为 JSON 文件 / 从 JSON 文件恢复 */
@Composable
internal fun BackupSection(
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val colors = LocalCourseColors.current
    SettingsCard {
        Text("备份与恢复", color = colors.text, fontWeight = FontWeight.SemiBold)
        Text(
            "导出为 JSON 文件，可换机恢复（本地优先，方案 3.1）",
            color = colors.textMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // 走 TapButton 家族：MANGA 下才有墨线 + 硬投影
            TapButton(onClick = onExport) { Text("导出备份") }
            TapTextButton(onClick = onImport) { Text("导入恢复") }
        }
    }
}
