package com.zhijian.schedule.feature.grades

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhijian.schedule.core.jw.GradeParser
import com.zhijian.schedule.core.jw.GradeRecord
import com.zhijian.schedule.core.jw.GradeStats
import com.zhijian.schedule.core.jw.GradeTrend
import com.zhijian.schedule.core.theme.LocalCourseColors
import com.zhijian.schedule.core.ui.Motion
import com.zhijian.schedule.core.ui.RippleLoader
import com.zhijian.schedule.core.ui.SecondaryTopBar
import com.zhijian.schedule.core.ui.StaggerIn
import com.zhijian.schedule.core.ui.TapIconButton
import com.zhijian.schedule.core.ui.TapTextButton
import com.zhijian.schedule.core.ui.buttonFeedback
import com.zhijian.schedule.core.ui.cascadeIn
import com.zhijian.schedule.core.ui.selectedPop
import com.zhijian.schedule.core.ui.skin.skinCard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FAIL_COLOR = Color(0xFFD35339)
private val UPDATE_FMT = DateTimeFormatter.ofPattern("M月d日 HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GradesScreen(
    onBack: () -> Unit,
    onOpenJwImport: () -> Unit,
    /**
     * 是否播放入场：本次进程里打开「成绩查询」的**第一次**为 true（见 SecondLevelEntrancePolicy）。
     *
     * 这一页原来是自己用 rememberSaveable 记「已播」的，但那只在同一个 back stack entry
     * 存活期内有效——返回再进就是新 entry，标记重新初始化，整页又从 alpha=0 长一遍，
     * 读作「打开像刷新了一遍」。闸门改由宿主持有后，跨 entry、跨重建都算数。
     */
    playEntrance: Boolean = false,
    /** 首帧入场已经开始：宿主据此关闸，之后再打开这一页不再重播 */
    onEntranceShown: () -> Unit = {},
    viewModel: GradesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalCourseColors.current
    // 手势条高度：列表末尾补进 contentPadding，内容铺到手势条底下、末行不被遮
    val navBottomDp =
        with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }

    val term = state.selectedTerm?.takeIf { it in state.terms }
    val filtered =
        remember(state.records, term) {
            if (term == null) state.records else state.records.filter { it.term == term }
        }
    val stats = remember(filtered) { GradeParser.stats(filtered) }
    val trend = remember(state.records) { GradeTrend.perTerm(state.records) }
    val latestTerm = remember(state.records) { GradeTrend.latest(state.records) }
    val groups =
        remember(filtered) {
            filtered.groupBy { it.term }.toSortedMap(compareByDescending { it })
        }

    // 结构块级联只在「本次进程第一次打开这一页」播一次：宿主闸门（SecondLevelEntrancePolicy）
    // 已经保证这一点。这里再冻结一次，理由与三个根页相同——关闸后入参翻面，
    // 正在跑的那一轮会被中途按停，留下半透明的半张页面
    val entranceOnce = remember { playEntrance }
    LaunchedEffect(Unit) { if (entranceOnce) onEntranceShown() }
    // 数据晚到（仓库还在发第一次结果）时补播一次：入场意图已消费但还没内容可播，
    // 这时直接把「已播」当成过期标记，等数据落地的第一帧再播
    var pendingEntrance by remember { mutableStateOf(entranceOnce) }
    val playEntranceNow = state.records.isNotEmpty() && pendingEntrance
    LaunchedEffect(playEntranceNow) {
        if (playEntranceNow) pendingEntrance = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        SecondaryTopBar(
            title = "成绩查询",
            onBack = onBack,
            actions = {
                TapIconButton(onClick = viewModel::refresh) {
                    if (state.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = colors.text)
                    }
                }
            },
        )

        when {
            state.records.isEmpty() && state.loading -> {
                // 首屏要等十几秒，涟漪有节拍；顶栏那个 18dp 小转圈太小，涟漪会糊成一片，保留原样
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RippleLoader(Modifier.size(88.dp), colors.accent, rings = 4)
                }
            }

            state.records.isEmpty() ->
                EmptyState(
                    needsLogin = state.needsLogin,
                    error = state.error,
                    onRetry = viewModel::refresh,
                    onOpenJwImport = onOpenJwImport,
                )

            else ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding =
                        androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 4.dp,
                            bottom = 40.dp + navBottomDp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "summary") {
                        Spacer(Modifier.height(4.dp))
                        StaggerIn(index = 0, stepMs = 40, durationMs = 300, skip = !playEntranceNow) {
                            SummaryCard(
                                stats = stats,
                                term = term,
                                fetchedAt = state.fetchedAt,
                                failed = state.error != null || state.needsLogin,
                                latestTerm = latestTerm,
                            )
                        }
                    }
                    if (trend.size >= 2) {
                        item(key = "trend") {
                            StaggerIn(index = 1, stepMs = 40, durationMs = 300, skip = !playEntranceNow) {
                                TermTrendCard(trend)
                            }
                        }
                    }
                    item(key = "chips") {
                        StaggerIn(index = 2, stepMs = 40, durationMs = 300, skip = !playEntranceNow) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TermChip(label = "全部", selected = term == null) {
                                    viewModel.selectTerm(null)
                                }
                                state.terms.forEach { t ->
                                    TermChip(label = t, selected = term == t) {
                                        viewModel.selectTerm(t)
                                    }
                                }
                            }
                        }
                    }
                    // 行级联接在结构块之后：延迟在行首次出现时定格（remember），
                    // 之后 playEntranceNow 翻转也不会打断正在播的入场
                    var runningIndex = 0
                    groups.forEach { (groupTerm, list) ->
                        val groupStart = runningIndex
                        runningIndex += list.size
                        item(key = "h_$groupTerm") {
                            StaggerIn(index = 3, stepMs = 40, durationMs = 300, skip = !playEntranceNow) {
                                GroupHeader(groupTerm, GradeParser.stats(list))
                            }
                        }
                        itemsIndexed(
                            list,
                            key = { _, record ->
                                "${record.term}|${record.code}|${record.name}|${record.score}|${record.retakeTerm}"
                            },
                        ) { index, record ->
                            GradeRow(
                                record,
                                entranceDelayMs =
                                    remember {
                                        if (playEntranceNow) {
                                            180L + ((groupStart + index) * 18).coerceAtMost(140)
                                        } else {
                                            -1L
                                        }
                                    },
                            )
                        }
                    }
                }
        }
    }
}

@Composable
private fun SummaryCard(
    stats: GradeStats,
    term: String?,
    fetchedAt: Long,
    failed: Boolean,
    latestTerm: GradeTrend.TermSummary?,
) {
    val colors = LocalCourseColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .skinCard(RoundedCornerShape(14.dp), colors.surface)
            .padding(16.dp),
    ) {
        Row {
            BigStat(format2(stats.weightedGpa), "加权绩点", colors.accent)
            Spacer(Modifier.width(28.dp))
            BigStat(format1(stats.totalCredits), "已修学分", colors.text)
            Spacer(Modifier.width(28.dp))
            BigStat("${stats.courseCount}", "门课程", colors.text)
            if (stats.failCount > 0) {
                Spacer(Modifier.width(28.dp))
                BigStat("${stats.failCount}", "挂科", FAIL_COLOR)
            }
        }
        // 「全部学期」口径不含补考重修与等级制课程，单列最新学期供快速对照
        if (term == null && latestTerm != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text =
                    "最新学期 ${latestTerm.term}：绩点 ${format2(latestTerm.gpa)} · " +
                        "${format1(latestTerm.credits)} 学分",
                color = colors.textMuted,
                fontSize = 12.sp,
            )
        }
        stats.weightedAvg?.let {
            Spacer(Modifier.height(6.dp))
            Text("加权平均分 ${format1(it)}", color = colors.textMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        val updateText =
            when {
                fetchedAt <= 0L -> "尚未同步，点右上角刷新"
                failed -> "刷新失败，显示上次缓存 · ${formatTime(fetchedAt)}"
                else -> "更新于 ${formatTime(fetchedAt)}"
            }
        Text(
            text = "${term ?: "全部学期"} · $updateText",
            color = if (failed) FAIL_COLOR else colors.textMuted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun TermTrendCard(summaries: List<GradeTrend.TermSummary>) {
    val colors = LocalCourseColors.current
    val maxGpa = summaries.mapNotNull { it.gpa }.maxOrNull() ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .skinCard(RoundedCornerShape(14.dp), colors.surface)
            .padding(16.dp),
    ) {
        Text("学期绩点趋势", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "只计有绩点课程 · 补考重修不参与",
            color = colors.textMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(10.dp))
        summaries.forEach { s ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    s.term,
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.width(88.dp),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.border.copy(alpha = 0.4f)),
                ) {
                    val fraction = ((s.gpa ?: 0.0) / maxGpa.coerceAtLeast(0.01)).toFloat()
                    TrendBar(fraction, colors.accent, Modifier.fillMaxHeight())
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    s.gpa?.let { format2(it) } ?: "—",
                    color = colors.text,
                    fontSize = 11.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(34.dp),
                )
            }
        }
    }
}

/**
 * 绩点趋势条：首次出现从 0 弹簧生长到位，数据刷新时从当前宽度滑到新值——
 * 数字是「长出来的」，不是「画上去的」。
 */
@Composable
private fun TrendBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(fraction) {
        if (progress.value != fraction) {
            progress.animateTo(fraction.coerceIn(0.02f, 1f), Motion.CascadeEnter)
        }
    }
    Box(
        modifier
            .fillMaxWidth(progress.value.coerceIn(0.02f, 1f))
            .clip(RoundedCornerShape(3.dp))
            .background(color),
    )
}

@Composable
private fun BigStat(
    value: String,
    label: String,
    color: Color,
) {
    val colors = LocalCourseColors.current
    Column {
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = colors.textMuted, fontSize = 11.sp)
    }
}

@Composable
private fun GroupHeader(
    term: String,
    stats: GradeStats,
) {
    val colors = LocalCourseColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(term, color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        val gpa = stats.weightedGpa
        Text(
            text = "绩点 ${format2(gpa)} · ${format1(stats.totalCredits)} 学分",
            color = colors.textMuted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun GradeRow(
    record: GradeRecord,
    entranceDelayMs: Long = -1L,
) {
    val colors = LocalCourseColors.current
    val failed = GradeParser.isFail(record)
    val pillColor = if (failed) FAIL_COLOR else colors.accent
    Row(
        Modifier
            .cascadeIn(entranceDelayMs, startScale = 0.92f, riseDp = 8f)
            .fillMaxWidth()
            .skinCard(RoundedCornerShape(12.dp), colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(record.name, color = colors.text, fontSize = 15.sp)
            val tags =
                buildList {
                    if (record.retakeTerm.isNotBlank() || record.scoreFlag.isNotBlank()) add("补重修")
                    if (record.category.isNotBlank()) add(record.category)
                    if (record.attr.isNotBlank()) add(record.attr)
                }
            if (tags.isNotEmpty()) {
                Text(tags.joinToString(" · "), color = colors.textMuted, fontSize = 11.sp)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Box(
                Modifier
                    .widthIn(min = 46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(pillColor.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(record.score, color = pillColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            val gpaText = record.gpa?.let { " · 绩点 ${format1(it)}" } ?: ""
            Text("${format1(record.credit)} 学分$gpaText", color = colors.textMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun TermChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    FilterChip(
        selected = selected,
        onClick = {
            onClick()
        },
        label = { Text(label, fontSize = 12.sp) },
        interactionSource = source,
        modifier =
            Modifier
                .buttonFeedback(source, pressedScale = 0.94f)
                .selectedPop(selected),
    )
}

@Composable
private fun EmptyState(
    needsLogin: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpenJwImport: () -> Unit,
) {
    val colors = LocalCourseColors.current
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text =
                    when {
                        needsLogin -> "尚未登录教务，或登录会话已过期"
                        error != null -> error
                        else -> "还没有成绩数据"
                    },
                color = colors.textMuted,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (needsLogin) "先在「教务导入」里登录一次，再回来刷新" else "成绩来自教务系统的「学生个人考试成绩」",
                color = colors.textMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(14.dp))
            Row {
                if (needsLogin) {
                    TapTextButton(onClick = onOpenJwImport) { Text("去教务导入", color = colors.accent) }
                }
                TapTextButton(onClick = onRetry) { Text("刷新", color = colors.accent) }
            }
        }
    }
}

private fun format2(v: Double?): String = v?.let { trimmed(round2(it)) } ?: "—"

private fun format1(v: Double): String = trimmed(round2(v))

private fun round2(v: Double): Double = Math.round(v * 100) / 100.0

private fun trimmed(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

private fun formatTime(epoch: Long): String =
    Instant
        .ofEpochMilli(epoch)
        .atZone(ZoneId.systemDefault())
        .toLocalDateTime()
        .format(UPDATE_FMT)
