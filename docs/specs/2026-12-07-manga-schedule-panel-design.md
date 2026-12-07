# MANGA 课表页「分镜感」强化设计

日期：2026-12-07
范围：仅 MANGA 皮肤下的课表页（`feature/schedule`）；CLASSIC 不动。

## 目标

把 MANGA 的课表页从「带墨线的色块」推到「一页漫画分镜」。

现状（主人截图）的问题：课块已有 2.5dp 墨线，但整页读作「表格 + 色块」而不是「印刷页」。
缺口在三处：课块没有硬投影（平贴在纸上）、网格线是与 CLASSIC 共用的发丝线（不是分镜格线）、
时段标题是普通文字（不是漫画的标签）。

## 已确认的三个取舍

| 决策 | 结论 |
| --- | --- |
| 强化哪一类 | 漫画分镜感（不是课程色浓度 / 信息密度 / 时间感） |
| 范围 | 只强化 MANGA，CLASSIC 完全不动 |
| 投影取舍 | 课块加硬投影，偏移 2dp（比卡片的 4dp 小一档） |

## 现状实测

- 网格每列宽 **63dp**、每节高 **46dp**（`GridDims`，1.0 倍字号下）。
- 课块在 MANGA 下：`background(lerp(container, line, 0.45f * ring))` + `border(2.5dp + 1dp * ring, ink)`，
  **无投影、无网点**（`CourseBlock.kt`）。
- 网格线：`lerp(colors.border, colors.text, 0.18f)`，列分隔 alpha 0.35、段内大节分界 alpha 0.55，
  **strokeWidth 1f**，MANGA 与 CLASSIC 共用同一套（`WeekGridBands.kt`）。
- 时段标题（上午 / 下午 / 晚上）：11sp SemiBold 文字 + 一条 1dp 细线 + 9sp 时间（编辑式），
  MANGA 与 CLASSIC 共用（`BandHeader`）。
- 表头「今天」：一圈 1.2dp accent 圆环，无墨线（`WeekHeader.kt`）。

## 设计

### 1. 课块：硬投影 + 网点

在 `CourseBlock` 的 MANGA 分支里，投影画在 `graphicsLayer` 的 clip **之前**
（皮肤层的硬规矩：投影要落在块外，先 clip 会被裁掉）。

- 投影：与课块同形的实心圆角矩形，向右下偏移 **2dp**，色取 `rememberShadowColor()`
  （亮档是 `colors.text`，暗档是纯黑——暗色下用暖白画投影会读成「发光」）。
- 网点：复用皮肤层的 `drawHalftone`，alpha 0.07、间距 8dp、半径 0.7dp。
  课块宽 63dp 高 46dp 以上，网点能读出「印刷纸」而不吃字。
- 选中态（`ring`）不变：墨线加粗 + 容器加深，投影偏移不随选中变化
  （选中已经有「弹起 + 加粗」两个信号，再动投影会过载）。

**代价与处理**：投影占掉右下各 2dp。课块本身已经 `padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 3.dp)`，
文字区仍有余量，不需要改内边距；相邻课块的投影会压到下一块的左上角 2dp——
这正是漫画错版的效果，不是缺陷。

### 2. 网格线：MANGA 走分镜格线

`BandBody` 的 `drawBehind` 按皮肤分派：

- **MANGA**：列分隔与大节分界都改成 `strokeWidth = 2f`、色取 `rememberInkColor()`、
  alpha 0.22（墨线太黑会把 63dp 的列压成一片；0.22 是「看得见格线但不抢课块」的起点）。
- **CLASSIC**：保持现状（`guide` + alpha 0.35 / 0.55 + 1f）。

段内大节分界在 MANGA 下保留（色块制 `GridStyles.BLOCK` 仍然不画线——那是网格风格维度，
与皮肤正交，不动）。

### 3. 时段标题：漫画标签

`BandHeader` 在 MANGA 下把「上午」做成一枚**反白标签**：墨线框 + `colors.text` 底 +
`colors.bg` 字，小圆角取 `blockRadiusDp`（3dp）；时间范围留在右侧，用 `microText`。
CLASSIC 保持现状。

理由：漫画里分镜的段落名是一个色块标签，不是「文字 + 一条线」。

### 4. 表头「今天」：墨线圈

`WeekHeader` 的今日圆环在 MANGA 下改成 `strokeWidth = 2.dp`、色取墨线色、圆角取 `blockRadiusDp`
（近直角而非正圆）。CLASSIC 保持 1.2dp accent 正圆。

## 不做的事

- 不改 CLASSIC 的任何画法。
- 不改课程色浓度（`toneBias`）、不改 `courseTone`。
- 不改网格风格维度（`GridStyles.EDITORIAL` / `BLOCK`）——那是与皮肤正交的另一根轴。
- 不动信息密度（不加教室标签 / 进度条）与时间感（不加当前时间线）。
- 不改 `GridDims` 的任何尺寸：投影与格线都在既有 63dp / 46dp 的预算内消化。

## 风险

| 风险 | 处理 |
| --- | --- |
| 2dp 投影在 63dp 列里显得挤 | 投影色与卡面同色系、alpha 不叠加；真机截图确认后再定是否降到 1.5dp |
| 0.22 alpha 的墨线格线在暗色下过重 | 暗档单独看截图；必要时暗档降到 0.16 |
| 网点在小课块上糊成灰底 | 网点半径 0.7dp / 间距 8dp 是皮肤层既有参数，卡片上已验证；课块更小，需截图确认 |

## 验证

1. `build(mode=compile)` → `test` → `lint` → `arch_check` 全绿（项目强制）。
2. 模拟器截图：MANGA × 浅色 / 深色，覆盖课表页与空课表态。
3. 真机截图：同条件复拍，确认 63dp 列宽下投影不挤字。
4. CLASSIC 回归截图：确认两套皮肤共用部分（网格线、时段标题、表头）未被改坏。
