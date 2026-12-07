package com.zhijian.schedule.feature.profile

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhijian.schedule.core.theme.Accents
import com.zhijian.schedule.core.theme.GridStyles
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.theme.LocalIsDark
import com.zhijian.schedule.core.theme.Personality
import com.zhijian.schedule.core.theme.ThemePresets
import com.zhijian.schedule.core.ui.JellySwitch
import com.zhijian.schedule.core.ui.RevealState
import com.zhijian.schedule.core.ui.pressScale
import com.zhijian.schedule.core.ui.skin.CardTone
import com.zhijian.schedule.core.ui.skin.rememberInkColor
import com.zhijian.schedule.core.ui.skin.skinCard

/*
 * 「我的」页的偏好设置分组：主题风格 / 深色模式 / 网格风格 / 课表显示 / 上课提醒。
 *
 * 每个分组只接数据与回调，落库与换肤由 ProfileScreen 接线；分组内共用
 * [ProfileChip]（选项胶囊）、[SectionTitle]（分组标题）与 settingSwitchRow（开关行）。
 */

/**
 * Personality：两张并排的预览卡（MANGA / CLASSIC），点击时以自身为圆心发起扩散，扩散被受理才落库。
 *
 * 选中的判定走 [ThemePresets.byId]：升级用户设置里可能还留着退役的旧 id，
 * 它会被解析成 CLASSIC，卡片也就如实显示 CLASSIC 选中，而不是「两张都没选」。
 */
@Composable
internal fun ProfilePersonalitySection(
    selectedThemeId: String,
    reveal: RevealState,
    onSelectTheme: (String) -> Unit,
) {
    val colors = LocalCourseColors.current
    val activeId = ThemePresets.byId(selectedThemeId).id
    Column {
        SectionTitle("外观")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Personality.all.forEach { personality ->
                // 卡片自带按压缩放，圆心取外包 Box 的屏幕坐标才是稳定的定位点：
                // 点击时以它为圆心发起圆形扩散，新皮肤从这张卡铺开。
                val anchor = remember(personality.id) { ThemeChipAnchor() }
                Box(
                    Modifier
                        .weight(1f)
                        .onGloballyPositioned { anchor.bounds = it.boundsInRoot() },
                ) {
                    PersonalityCard(
                        personality = personality,
                        selected = activeId == personality.id,
                        onClick = {
                            val accepted =
                                reveal.requestTheme(
                                    toId = personality.id,
                                    fromId = activeId,
                                    chipBoundsInRoot = anchor.bounds,
                                    fromBg = colors.bg,
                                )
                            // 只有「点的就是正在渲染/正在去的那张」才不落库；
                            // 扩散进行中再点另一张会被受理：定格当前帧，从新卡片重新起播
                            if (accepted) onSelectTheme(personality.id)
                        },
                    )
                }
            }
        }
    }
}

/** 单张 Personality 预览卡：缩略示意图 + 英文名 + 一句话性格；选中时左上角挂勾 */
@Composable
private fun PersonalityCard(
    personality: Personality,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalCourseColors.current
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(personality.skin.cardRadiusDp.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .pressScale(source, pressedScale = 0.96f)
            // 皮肤层在 clip 之前画硬投影（投影要落在卡片外），选中卡是 RAISED 档
            .skinCard(
                shape = shape,
                color = colors.surface,
                tone = if (selected) CardTone.RAISED else CardTone.SURFACE,
            ).clip(shape)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = onClick,
            ).padding(10.dp),
    ) {
        Box {
            PersonalityPreview(personality)
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "已选中",
                        tint = colors.onAccent,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = personality.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
        )
        Text(
            text = personality.tagline,
            fontSize = 11.sp,
            color = colors.textMuted,
            maxLines = 1,
        )
    }
}

/**
 * 缩略示意图：用当前主题色画一个「色块 + 两行字」的小卡片。
 *
 * 刻意按皮肤参数画而不是放图片：MANGA 是近直角 + 粗墨线，CLASSIC 是大圆角 + hairline，
 * 用户在设置页看到的就是 App 里真实的形状语言。
 */
@Composable
private fun PersonalityPreview(personality: Personality) {
    val colors = LocalCourseColors.current
    val manga = personality == Personality.MANGA
    val shape = RoundedCornerShape(if (manga) 3.dp else 14.dp)
    val barShape = RoundedCornerShape(if (manga) 0.dp else 3.dp)
    val ink = rememberInkColor()
    Box(
        Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(shape)
            .background(colors.surfaceVariant)
            .border(
                width = if (manga) personality.skin.strokeDp.dp else 1.dp,
                color = if (manga) ink else colors.border,
                shape = shape,
            ).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(if (manga) 2.dp else 9.dp))
                    .background(colors.accent),
            )
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(
                    Modifier
                        .width(54.dp)
                        .height(6.dp)
                        .clip(barShape)
                        .background(colors.text),
                )
                Box(
                    Modifier
                        .width(74.dp)
                        .height(5.dp)
                        .clip(barShape)
                        .background(colors.textMuted.copy(alpha = 0.55f)),
                )
            }
        }
    }
}

/**
 * Accent：当前 Personality 的色点行，选中者挂勾。
 *
 * 下标越界（例如从 CLASSIC 的第 6 色切到只有 5 色的 MANGA）时不做迁移：
 * 求解器会落到该性格的默认色，这里按「解析后的那一颗」显示选中，与实际渲染一致。
 */
@Composable
internal fun ProfileAccentSection(
    personality: Personality,
    accentIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalCourseColors.current
    val isDark = LocalIsDark.current
    val options = Accents.of(personality)
    val activeIndex = options.indexOf(Accents.resolve(personality, accentIndex))
    Column {
        SectionTitle("强调色")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            options.forEachIndexed { index, option ->
                val selected = index == activeIndex
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) option.dark else option.light)
                        .then(
                            if (selected) {
                                Modifier.border(2.dp, colors.text, CircleShape)
                            } else {
                                Modifier
                            },
                        ).selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(index) },
                        ).semantics { contentDescription = option.name },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = if (isDark) option.onDark else option.onLight,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileDarkModeSection(
    darkMode: Int,
    onSelect: (Int) -> Unit,
) {
    Column {
        SectionTitle("深色模式")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("跟随系统" to 0, "始终浅色" to 1, "始终深色" to 2).forEach { (label, mode) ->
                ProfileChip(
                    label = label,
                    selected = darkMode == mode,
                    onClick = { onSelect(mode) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileGridStyleSection(
    gridStyle: String,
    onSelect: (String) -> Unit,
) {
    val colors = LocalCourseColors.current
    Column {
        SectionTitle("网格风格")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GridStyles.all.forEach { (id, label) ->
                ProfileChip(
                    label = label,
                    selected = gridStyle == id,
                    onClick = { onSelect(id) },
                )
            }
        }
        Text(
            text =
                when (gridStyle) {
                    GridStyles.BLOCK -> "去掉全部网格线：只留三段时段底纹与色块自身分层，适合信息密度高的课表"
                    else -> "上午 / 下午 / 晚上三段标题 + 间距分层，段内只留一条 hairline，课块用同色系容器"
                },
            fontSize = 11.sp,
            color = colors.textMuted,
            modifier = Modifier.padding(start = 2.dp, top = 6.dp),
        )
    }
}

@Composable
internal fun ProfileDisplaySection(
    showWeekend: Boolean,
    onShowWeekendChange: (Boolean) -> Unit,
) {
    Column {
        SectionTitle("课表显示")
        SettingSwitchRow(
            title = "显示周末",
            subtitle = "在周视图中显示周六、周日两列",
            checked = showWeekend,
            onCheckedChange = onShowWeekendChange,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileReminderSection(
    reminderEnabled: Boolean,
    reminderMinutes: Int,
    onToggle: (Boolean) -> Unit,
    onPickMinutes: (Int) -> Unit,
    onCustomClick: () -> Unit,
) {
    Column {
        SectionTitle("上课提醒")
        SettingSwitchRow(
            title = "课前提醒",
            subtitle = "提前 $reminderMinutes 分钟提醒（精确闹钟）· 胶囊同步倒计时",
            checked = reminderEnabled,
            onCheckedChange = onToggle,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(10, 30)
            presets.forEach { m ->
                ProfileChip(
                    label = "$m 分钟",
                    selected = reminderEnabled && reminderMinutes == m,
                    onClick = { onPickMinutes(m) },
                )
            }
            ProfileChip(
                label = "自定义",
                selected = reminderEnabled && reminderMinutes !in presets,
                onClick = onCustomClick,
            )
        }
    }
}

/** 主题胶囊在根坐标系中的位置（px）：点击时作为扩散圆心，宽高折半作为起始半径 */
private class ThemeChipAnchor {
    var bounds: Rect = Rect.Zero
}

/** 分组内的开关行：左侧标题 + 副标题，右侧果冻开关 */
@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalCourseColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = colors.textMuted, fontSize = 11.sp)
        }
        JellySwitch(
            checked = checked,
            onCheckedChange = {
                onCheckedChange(it)
            },
        )
    }
}
