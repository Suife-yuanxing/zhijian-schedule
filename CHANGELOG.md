# 变更日志

「纸间课表」所有值得记录的变更都写在这里。

格式遵循 [Keep a Changelog 1.1.0](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本 SemVer](https://semver.org/lang/zh-CN/)。Android 的 `versionCode` 与 SemVer 的补丁位一一对应（见 `app/build.gradle.kts`）。

> **数据来源**：本文件在项目开发中途补齐，条目**按提交历史回溯整理**：版本切分以仓库里的 `v*` git tag 为准，发布日期取该 tag 的创建日期，条目文本取自对应的提交信息，不包含提交以外的推测内容。
>
> **归类规则**：带 Conventional 类型前缀的提交按前缀映射（`feat:` → Added、`fix:` → Fixed、`docs:` / `test:` / `chore:` / `style:` → Changed）；v1.0.9 之前的历史提交没有统一前缀，按正文动词就近归类；纯发版动作（"版本号提升至 …"）归 Changed。
>
> 每个版本段下的 *提交区间* 给出该版的起止 tag 与提交数，可用 `git log --oneline <起>..<止>` 复核。

## [Unreleased]

## [1.0.23] - 2026-12-29

### Added

- feat(ui): **今日页编辑入口改为课程色点圆形扩散**。点「编辑」后不再拿整张横向课卡做圆角矩形外扩，而是由课程行左侧的**课程色点**化作一圈课程墨色细环，以它为中心长成正圆，铺满前墨环淡出；返回时编辑页沿同一个圆收回色点，圆外同步露出今日页。这是今日页专属的扩散时间线（正向 340ms / 反向 300ms），课表页点编辑、加号添加与换主题仍走原有扩散；同时修复取旧帧时选中课卡高亮闪空，以及底部浮岛在编辑页底部残留约 0.3 秒。

### Fixed

- fix(importer): **二维码分享的课表学期与作息丢失**。新增 `ZJKB2` 载荷：除课程外携带学期名称、第 1 周日期、总周数、完整作息与课程颜色 / 类型 / 备注；接收方导入时同步改写当前课表的学期元数据与作息，不再沿用自己建表当天的默认值，也不再用本地总周数截断对方周次。仍兼容旧版 `ZJKB1` 分享码，并在预览里说明旧码不含学期与作息信息。
- fix(schedule): **同一时段重叠的课程互相盖住**。新增 `CourseOverlapPlan` 按相交区间分簇、簇内分栏：互不重叠的课仍占整列，重叠的课在同一星期列里并排显示，避免后画的课块把前一块完全遮住。

## [1.0.22] - 2026-12-29

### Fixed

- fix(jw): **统一认证多因子页白屏**。真机 CDP 实测 WebView 把 `100vh` 锁成 `0px`，多因子页 `height: calc(100vh - 44px)` 的内容容器被算成 0 高并裁掉整页。新增 `VH_UNIT_REPAIR_JS`：仅当 `100vh` 探针接近 0 时，用 `--zj-vh-unit` 把同源样式与内联样式里的 `vh` 改写为真实像素 `calc(var(...) * N)`；`vh` 正常时不做任何修改。已在 Release 包验证短信验证码表单完整显示。
- fix(jw): **账密已保存却显示「尚未保存」**。密文存在但当前设备密钥解不开（`AEADBadTagException`）时，设置页不再假装从未保存，改为显示「无法读取」并提供清除/重存说明；`CredentialCrypto` 解密侧不再顺手生成新密钥。旧密文无法用新密钥恢复，重新登录后点「记住」会覆盖重存。
- fix(jw): **Cookie 会话持久化补全**。登录成功即补存 WebView 会话（含统一认证域 `CASTGC` 与设备指纹），不再等「抓取」；响应 Cookie 先在作用域队列缓冲，仅在抓取成功返回课表后提交，失败链路不再覆盖快照；WebView 按路径从浅到深探测并按 (主机, 路径) 合并，清理旧版本偏深猜测路径；恢复改为按 (主机, 路径) 判重，同名不同路径的 `JSESSIONID` 不再互相跳过；抓取作用域自动纳入适配器统一认证域。

### Changed

- docs(jw): 补充多因子白屏、账密密文读取失败与 Cookie 持久化的真机取证复盘，并更新文档索引。

## [1.0.21] - 2026-12-07

*提交区间：v1.0.20..v1.0.21（22 个提交）— 教务会话的持久化与主动保活；另有 UI 人格从六套配色预设改为「两套性格 + 强调色」、卡片与按钮画法收进皮肤层*

### Added

- feat(theme): **UI 人格从「六套配色预设」换成「两套性格 + 强调色」**（入口：我的 → 外观）。下线 `paper` / `dynamic` / `minimal` / `amoled` / `candy` / `chrome` 六套预设，只留 **MANGA**（Inked comic panels）与 **CLASSIC**（Clean Material 3）；旧 id 由 `ThemePresets.byId` 一律落到 CLASSIC，升级用户不会因为设置里还留着退役 id 而崩溃或掉回默认纸色。颜色与画法拆成两层：颜色（`core/theme`）是用户随手能换的，画法（`core/ui/skin`）是这套风格的身份——混在一个数据结构里，换色就会顺带改掉性格。
- feat(theme): `Personality` 携带一份纯数值 `SkinSpec`（描边粗细 / 硬投影偏移 / 是否叠网点 / 三种圆角 / 标题字族），皮肤层按它分派绘制。MANGA 是粗墨线 + 实心偏移色块（印刷错版，**不是**模糊阴影）+ 网点 + 近直角；CLASSIC 是 hairline + 大圆角 + 零投影，层级靠 `surface` / `surfaceVariant` 的色阶。
- feat(theme): 强调色独立成 `AccentOption`（亮 / 暗两档，两档都要求 `onLight` / `onDark` 达 WCAG AA），MANGA 5 色、CLASSIC 6 色，色板跟着当前人格走；下标越界落到该人格的默认色，不做跨人格迁移。切换强调色刻意绕过圆形扩散（换色只是同一套皮肤里的色板切换，直接换色比「定格取帧再铺开」干净）。
- feat(ui): 皮肤层 `core/ui/skin/`：`Modifier.skinCard(shape, color, tone)` 分三档材质 —— `SURFACE` 普通卡、`RAISED` 焦点卡（墨线更粗、投影更远）、`INSET` 内嵌块（只描边、不投影）、`ACTION` 可点击动作面。硬投影用 `drawBehind` 画在卡片 bounds 之外，所以**必须排在 `clip` 之前**（调用点若先 clip 再 skinCard，投影会被裁掉）。网点浓度 0.07、间距 8dp、半径 0.7dp：只改「纸感」，不吃文字对比度。

- feat(jw): **教务会话 Cookie 加密持久化**。课表抓取成功后，把教务域与实际访问到的统一认证域（同注册域）的会话写进一份加密快照：Keystore AES-GCM、`noBackupFilesDir` 下原子写入（`.tmp` + rename），不进备份、不参与导出、不落日志。下次抓取前只把系统 `CookieManager` 里**缺失**的 Cookie 补回去——系统里已有的名字一律不覆盖，避免旧快照顶掉用户刚登录得到的新会话。已过期与已删除的记录不会被复活；`edu.cn` 这类二级公共后缀按「同校」判断，杜绝跨校串号。
- feat(jw): **教务会话主动保活**。每小时一次本地巡检，不联网；持久 Cookie 进入到期前 6 小时窗口、无过期时间的会话 Cookie 距最近活动满 6 小时，才复用适配器的只读课表抓取发一次请求，争取让学校刷新会话有效期。保活与正常同步共用会话互斥锁、拿到锁后重新判断条件；结果直接丢弃——不跑课表 Diff、不写 Room、不刷新成绩、不更新「上次成功同步时间」、不发通知。跟随「每日自动同步」开关，冷启动自动恢复排程。
### Changed

- refactor(ui): **全部卡片的画法收进皮肤层**。原先二十来个文件各写一遍 `background(colors.surface, RoundedCornerShape(...))`，金属主题靠 `metalCard` 逐处替换；现在页面只说「这里有一张卡」，怎么画由人格决定。`core/ui/metal/` 十一个文件与 `core/theme/MetalSpec.kt` 全部下线。
- refactor(ui): **按钮也走皮肤层**。`TapButton` / `TapTextButton` / `TapOutlinedButton` 在 MANGA 下改用 `InkButton`（墨线 + 硬投影的印刷色块），`TapIconButton` 在 MANGA 下是墨线小方格但**不投影**——图标按钮比文字按钮小一个量级，套上投影会让顶栏的返回箭头和删除按钮变成两个同等重量的方块，主次就平了。同时把十一处绕过封装、直接调 M3 `Button` / `TextButton` / `OutlinedButton` 的调用点收回封装（课程详情的编辑 / 删除、编辑页的保存、更新弹窗的主次按钮、设置页导出备份、导入预览确认、导入完成返回、扫码分享、今日页考试卡、我的页入口卡等），否则 MANGA 下它们仍是 M3 圆角胶囊，和满页墨线格对不上。
- refactor(profile): 分组列表行的图标底座从「固定灰 `textMuted` + `surfaceVariant`」改为跟随强调色（`accent` @ 0.13），与同页的入口大卡 / 绩点块统一——换强调色时整页入口一起变，不再出现「上面两张卡跟着变、下面五行停在灰色」。
- fix(ui): 课程详情里教室 / 教师那两枚小圆**刻意不走皮肤层**：它们是信息不是动作，套上皮肤层后在 MANGA 下会变成白底粗墨线圈、比正文还抢眼。「按钮风格要强」说的是按钮，信息行不在其中。

### Fixed

- fix(theme): MANGA 的 `border` 从近黑墨色改成真正的发丝线色。`border` 在皮肤层里承担「发丝线」职责（分隔线、网格线、进度条轨道），与墨线是两件事；两者混同后浮岛进度条的**轨道**（14.76:1）比已走段（4.90:1）还醒目，读起来方向是反的。
- fix(theme): MANGA 的课块彩度系数 3.0 → 1.3。明度 0.930 处 sRGB 的彩度余量极小，降彩度重试会把色相相近的**已存库颜色**全夹到同一个色域边界上（实测 `#7D5260` 与 `#984061` 的卡面 ΔE 只剩 0.0020），课表上两门课渲染成同一块粉。修复后全部色板最差 ΔE ≥ 0.0096，且护栏测试改用**退役预设遗留的课程色**验这条——只拿内置色板自证会放过它。
- fix(theme): 两套内置色板各换掉一对撞色的色（MANGA 橙 → 洋红、CLASSIC 灰紫 → 橄榄绿 / 玫红 → 青）：原值卡面 ΔE 分别只有 0.0082 与 0.0089，低于 0.009 的可分辨门槛。
- fix(theme): MANGA 青蓝强调色 `#0E8FA8` → `#0C7F96`。`AccentOption` 的 kdoc 要求两档都达 AA 4.5:1，原值配白字只有 3.81:1；色相不变压深后 4.68:1，浮岛与勾选标记护栏复核仍全过。

## [1.0.20] - 2026-12-06

*提交区间：v1.0.19..v1.0.20（5 个提交）— 根 tab 切换改为景深推入，切换逻辑收拢为单一来源*

### Added

- feat(ui): **根 tab 切换改为景深推入**：新页整屏从一侧滑入并淡入，旧页**原地**缩到 88% 并淡出（零位移）。等距横滑的位移已经是一整屏，「不明显」的根源不是位移不够，而是两页贴在同一平面上没有前后层次——旧页缩小读作「往屏幕深处退了一步」，新页满尺寸滑入读作「从近处过来」，一近一远层次由此而来。旧页退场不做横向位移是抓帧钉死的：`scaleOut` 与 `slideOutHorizontally` 在同一条转场里组合时缩放锚点不在页面中心，缩放读成「被裁」而非「缩小」（真机 10x 慢放抓到旧页左边缘被裁一条、顶部徽标与文字重叠）。落位窗口 `TAB_SWITCH_SETTLE_BUDGET_MS` 260 → 320ms：转场带 alpha 后旧版「不碰 alpha」那条保护失效，只能靠预算从源头消掉打断。

### Changed

- refactor(navigation): **根页切换逻辑收拢为单一来源**。「一个目的地属于哪个根 tab、是不是根页」原先在六处各写一遍（`tabIndex()` / `isRootTab()` / `isInTabGraph()` / `tabRootRoute()` / 闸门路由集合 / 底栏 `tabs` 列表），改一处漏一处不会报错、只会静默改行为；现在收成一张纯逻辑身份表 `RootTabs`（无 Compose / 无导航库 / 无 `android.*` 依赖），六处定义全部改为查表，并补上原本一条单测都没有的 tab 身份判定（`RootTabsTest` 8 项）。tab 图与根页这层的 20 个转场 lambda 收成 9 个具名函数，导航图只留调用。行为一个像素不变。
- docs(spec): **根页切换规范更正**：「切 tab 只做位移」改为「切 tab 只做整屏位移 + 景深，不播入场级联」，落位窗口 260 → 320ms，并新增两条反模式——加 alpha 不抬预算会留下半透明幽灵帧、旧页退场不得同时做横向位移与缩放。

## [1.0.19] - 2026-11-07

*提交区间：v1.0.18..v1.0.19（6 个提交）— 交互动效大版本：三个添加入口与编辑入口统一「从被点控件长出来」，周次选择重做为全览格阵*

### Added

- feat(ui): **课程详情面板按节拍表分批入场，退出先收再换屏**。入场是「头卡 → 色点 → 课程名 → 两枚 pill → 信息卡 → 逐行 → 按钮」挂在同一条时间轴上（SheetArrival 在绘制阶段算位移/缩放/透明度/过冲，一次入场零重组）；点编辑/删除时内容先收 130ms（缩 3% + 淡 42%）再换屏——宿主把面板从组合里摘掉时 M3 不播 hide 动画，直接让位就是「点一下屏幕被切走」。
- feat(ui): **底部面板下拉关闭时内容同步退开，拖柄随进度拉长变深**。RecedingBottomSheet 把 M3 的静态把手换成会响应的：下拉 / 点遮罩 / 按返回时内容跟着手势一起退，读作「正在收起」而不是「面板在动、内容是画的」。
- feat(ui): **加号 45° 形变 × 与扩散曲线「由慢到快」，空格子成为第三个添加入口**。加速曲线收紧为 (0.5,0,1,1)（前段几乎原地、末段一口气铺满，末端/起步速比 14×），`DUR_REVEAL` 450→400ms、反向 370→340ms（换算与感知数据见 Motion.kt 注释）；形变与页面扩散同时起跑，砍掉旧的串行等待；`SeedMotion` 编排开关让素墨「墨不会跳」（只淡出不旋转）；空课块作为第三个添加入口，扩散从被点的那一格长出来（EmptyCellGeometry 纯函数算格子矩形，可单测）；SecondaryTopBar 修正尾随 lambda 绑定错位（标题从未被画出来的老 bug）并新增 caption 副标题。
- feat(ui): **周次选择重做为 5 列全览格阵，横向拖选带轴向判定**。三方案可交互 mockup 对比后拍板方案 A：20 周一屏全见，点选切换、拖过连选，纵向滑动交还页面滚动（旧格阵「页面滚不动」的根因是无条件 consume，不是格阵本身）；未选中格发丝描边、本周下划线只随 `isCurrent`（选中格不再拖白线）、格距 8dp；`WeekSelection` 纯逻辑层（形态推导/区间/奇偶）配单测；滑块版与横条版两代旧实现移除。
- feat(ui): **编辑课程入口接入圆形扩散，面板整体退场融合进同一条时间线**。课块/课卡在点开详情面板时定格实测轮廓（seed），编辑导航从被点控件长出来，返回反向收回——课表与今日两 tab 同一条语言，与三个添加入口对齐；面板窗口移除与 reveal 盖屏落在同一帧快照（旧版那帧「面板瞬消 + 课表裸露」不复存在）；点编辑后面板整体走 M3 hide（整壳滑下 + 遮罩淡出）与圆形生长并行，播完才摘组合；删除路径保留「内容先收」的闸门。

### Changed

- perf(update): **检查更新的首字节等待 3650ms → 9ms**。砍掉点击到首字节之间的串行等待，更新检查不再让用户干等。

## [1.0.18] - 2026-11-02

*提交区间：v1.0.17..v1.0.18（29 个提交）— 周次与学期口径全线修正、教务账号密码记忆、开发后端工具链落地*

### Added

- feat(jw): **教务账号密码记忆与自动填充**（入口：我的 → 高级设置 → 教务账号密码）。首次在教务页登录成功后**弹气泡问一句「记住这次登录？」**，点「记住」才落库；下次打开登录页直接填进输入框。四层设计：①**捕获**在登录表单 submit / 登录按钮 click / 回车三处挂监听，取可见密码框与同表单的账号框；②**落库时机**放在「页面自己判定已经进入教务系统」之后，不打错密码就落库——教务登录失败率不低（验证码错、账号锁、WAF 拦校外），提交即保存等于把打错的密码存下来，下次填充就是拿错密码撞锁；③**回填**只填值不自动提交（教务登录页普遍带验证码，自动提交会把验证码框变成已经输错过的死状态），并按 origin 严格比对；④**确认**由用户按下「记住」才写盘，拒绝一次不留任何隐藏状态（下次登录照问）。
- feat(jw): 确认气泡 `CredentialSaveBubble` 浮在网页底部，不是 `AlertDialog`——用户此刻在做「登录 → 进课表页 → 抓取」，对话框会打断这条路径，而这个决定**不阻塞**任何后续操作。气泡只显示打码账号 + 站点（`JwCredentialPrompt` 结构上不含密码字段），带关闭叉，叉与「不用」等价，都不写盘。
- feat(core): `JwCredentialStore` + `CredentialCrypto` + `CredentialBlob`：密码以 **Android Keystore 里的 AES-256-GCM 密钥**加密后写入 noBackupFilesDir（不进全量备份、不进 adb backup、不进 `BackupManager.exportJson()` 的导出）。密文自带版本头与随机 IV，同一密码两次加密结果不同；改一个字节（GCM tag）即解不开，按「没存过」处理而不是解出垃圾。设置页只拿得到 `JwCredentialSummary`（**结构上不含密码字段**），账号在界面上打码显示。
- feat(core): `JwCredentialPromptPolicy` + `JwCredentialMasking` 两个纯函数模块：前者决定「这次要不要问」，三条不问的情况（与已保存完全一致 / 候选不合法 / 提交页与教务不同源）；后者是设置页摘要与确认气泡共用的打码规则，短账号全遮（留首尾等于全露）。抽出来是为了能进本机单测——判错的两个方向都是事故：该问不问是悄悄存密码，不该问问是每次登录弹一次。
- feat(settings): 高级设置新增「教务账号密码」分组：自动填充开关（默认关闭，首次保存成功后自动打开）、已保存账号摘要（打码）、站点、记住时间、一键清除。
- feat(nav): 新增**二级页入场闸门** `SecondLevelEntrancePolicy` / `SecondLevelEntranceGate`：成绩 / 考试 / 设置三页的入场按**路由各播一次**，而不是每次推入都从 alpha=0 长一遍。根页 2026-10-30 就收成「冷启动首帧放行一次」，二级页一直没跟上——从卡片拉开的那 480ms 里容器一边张开、内容一边一块块浮现，两条时间轴不同步，读起来就是「打开这一页它刷新了一遍」。闸门挂在宿主才跨 back stack entry 与 Activity 重建生效：页面内自己用 rememberSaveable 记「已播」，返回再进就是新 entry、标记重新初始化，等于没记。
- feat(jw): **开学日期填一次、按学期记住**。十二家教务里只有强智能从校历页读到开学日期，其余（正方 / 青果 / URP / 树维 / 金智 / eams5 / 超星 / 乘方 / 联奕）的课表接口只有「第 N 周上什么课」，官方接口即便带 `termStartDate` 也锁在网关鉴权后面——学生 WebView 会话拿不到。于是本地 `startDate` 一直是建表当天，学期第 10 周被算成第 1 周。现在让用户填一次，按**学期名**记住（`SemesterStartDateMemory`，上限 12 条、按最久未用淘汰、键把所有空白删干净）；下一学期学期名变了才重新问。判断口径是「这个学期**有没有来源**」而不是「课表实体上的 startDate 空不空」——后者永远有值（建表当天写的那一周周一），从它身上分不出「教务给的」与「猜的」。
- feat(settings): 高级设置里开学日期缺来源时弹**浮岛提醒**（与本 App 别处同一条通道）。为此把浮岛从「教务回填专用」提成通用通道 `IslandNotice` + `IslandNoticeHost`，并新增第三档语气 `IslandHintTone.Pending`：待办既不是成功（没做成任何事）也不是失败（不是用户的错），硬塞进失败档会让一条只需读一次的说明每次都被红叉加震动训一遍。待办档与成功档**共用同一支强调色**、不震不抖，只靠图标（信息 / 对勾 / 叉号）分开。
- feat(jw): 教务**抓取页**同样提示。抓完发现这次没取到学期名、或开学日期没有权威来源时，把这句话并进预览弹层里那条课表信息提示行（`ImportPreview.infoHint`）。不放在浮岛上：那一刻预览弹层正盖住页面下半屏，浮岛在它下面，用户看不到（真机验证时就是这么发现的）。

### Fixed

- fix(nav): 入口卡恢复**单飞**——`ProfileEntryNavigator` 把展开首帧前的第二次点击直接丢弃，并在每次导航前 `popUpTo(PROFILE)` 收栈。原先是五个回调各自 `navigate`，`launchSingleTop` 只合并同一路由的连续压栈，两张**不同**的卡在 30ms 内相继被点中会各压一层（真机 PKG110 复现：1 次返回停在「成绩查询」，2 次才回根页）。落位窗口按系统「动画时长」缩放折算（480ms × animatorScale），与切 tab 的落位窗口同一套折算。语义刻意与 `TabSwitchQueue` 相反：切 tab 合并成最后一次意图，入口卡只认第一次——两张卡是两件不同的事，把误触当意图会把人送到他没想打开的页面。
- fix(nav): 停在二级页时切 tab 会把二级页一起存进 tab 子树（`popUpTo(graph.id) { saveState = true }` 存的是整颗子树），`restoreState` 后点底栏「我的」**直接落在成绩页**，而底栏只在根页显示——用户读到「一个没有底栏、只能靠左上角退出的页面」。`navigateToTab` 现在先 `popCurrentTabToRoot()` 收回到根页再存，让「点哪个 tab 就落在哪个 tab 的根页」成为确定性规则。
- fix(ui): `StaggerIn` 默认撑满可用宽度（新增 `fillWidth`，嵌在 Row 里的标题 / 按钮显式关掉），上浮位移 20dp → 8dp。不撑宽时 Box 只有内容那么宽、又贴在左对齐的父容器里，叠上 20dp 位移与逐段淡入，整块内容读作「从左上角长出来」。
- fix(update): **debug 包不再做启动自动检查更新**（`UpdatePromptViewModel.checkOnLaunch` 直接 return）。开发版版本名恒为「当前分支名 + -debug」，而线上 Release 已是同号或更高，于是每次冷启动都弹「发现新版本」——弹窗还盖住「我的」页入口卡，真机验收每次都要多点一下「关闭」。手动入口（我的 → 检查更新）不受影响。
- fix(jw): 气泡挂着期间用户又登录了一次时，严禁拿旧问句保存新密码——`JwCredentialPrompt.candidateAt` 记录候选时刻，确认时若候选已变则这次不存并提示「这次登录的账号已变化」。另一处同类修正：`credentialNotice`（事后结果）与 `credentialPrompt`（待决定问句）拆成两个字段，此前共用一个，弹窗一关会把刚写好的结果提示一起抹掉。
- fix(jw): **学期第 10 周显示成第 1 周**。周次公式 `floorDiv(DAYS.between(开学日, 今天), 7) + 1` 本身没错，错在喂给它的起点：`startDate` 来自首启建表时的 `LocalDate.now().with(DayOfWeek.MONDAY)`（今天建表就是今天那周一），而课表页 `xskb_list.do` **只给「第 N 周上什么课」，不给第 1 周是哪一天**——`QiangZhiAdapter.fetchCourses()` 返回的 `JwFetchResult` 第三个参数 `meta` 一直没传，`TimetableMetaPlan.apply(null)` 什么都不改，于是整学期恒等于第 1 周。修法：新增 `JwWeekCalendar` 解析同源「教学周历」页（`jxzl/jxzl_query`，首列周次、日期藏在单元格 `title='2026年08月31'` 里，正文只有「31」缺年月不能用），抓课表成功后顺带取回第 1 周周一与总周数，随 `JwMeta` 落库。真机实测（东莞职院）：修前 `startDate=2026-11-02`，修后 `2026-08-31`，顶栏从「本周 · 第 1 周」变「本周 · 第 10 周」，课表网格同步正确（`6-10周`、`2-19周`、`9-14周`、`10-17周` 四门课全部出现）。
- fix(jw): **脚本导入只同步总周数、不同步开学日期**。`JwScriptOutput` 的信封只有 `totalWeeks`，同样的病在脚本那条路上重演一遍。现在 `startDate` 与 `totalWeeks` 一起校验（非 ISO 写法 `2026/8/31` 归一化，非法值丢弃并计 warning，绝不把错日期写进库），由 `Ok.metaOrNull()` 统一收口——调用方不再各拼一遍区间与格式判断。
- fix(jw): **正方新版抓到了学年学期却不落库**。`ZhengFangNewAdapter` 一直把课表页 `select#xnm` / `select#xqm` 读出来当查询参数用，却从不回传给 `JwMeta`——学期名这一项对 783 所学校（目录占比 40.5%）等于白读。现在按「真正返回了课程的那一次」的 `xnm/xqm` 拼学期名，兜底候选（按月份推断的那两条）不参与：拿它拼会把错的学期写进库。
- fix(jw): **超星的学期码被原样落库**。`ChaoXingAdapter` 把课表接口的 `xnxq`（`2026-2027-1`）直接塞进 `JwMeta.semester`，设置页与「我的」页会显示成 `2026-2027-1` 而不是「2026-2027学年第一学期」。现在翻成人话再落库，认不出则不带该字段（保留本地值）。
- fix(jw): **同步了学期名反而更容易漏掉开学日期**。上面两处修好后，正方 / 青果那 900 多所学校会看到「学期」正确、而「开学日期」仍是建表当天——顶栏照样错，且比修之前更难察觉（学期对了会让人以为整块信息都对）。`TimetableMetaHint` 现在把「会变什么」与「还缺什么」分成两个判断：缺开学日期时预览里明确点名「开学日期未同步，学期周次可能不准」。开学日期错了会让整个学期的周次整体平移，而界面上没有任何一处会显得不对劲，这是它必须被单独说出来的理由。
- fix(jw): **青果 / URP 的开学日期改为按页面「当前第 N 周」反推**。这两家的课表接口同样只有周次、没有日期（逐字段核对过），但课表页顶部那个周次下拉写着本周是第几周——今天是已知的，N 是已知的，第 1 周周一就是唯一解。新增 `JwCurrentWeekParser`（只认 `option[selected]` 与「当前/本周…第 N 周」文案，**刻意不做**「取最大周次数字」这类启发式，那会把课程周次 `1-16周` 误当当前周，整学期偏 6 周）+ `JwCurrentWeekInference`（四道闸门：周次在 1..30、不超过总周数、起点必须是周一、推出来的区间必须真的包住今天）。任何一条不满足就返回 null 让预览去点名，绝不写一个猜出来的日期。
- fix(jw): **强智脚本补周历不可用时的退路**。`readCalendar()` 在周历页没开放（菜单权限 / 空数据）时返回 null，此前这条路就断了，只能留着建表日。现在读课表页的周次下拉（`readCurrentWeek()`）并把 N 交给 Kotlin 侧反推，同时计一条 warning 告诉用户「已按页面第 N 周推算」。脚本直接返回 `startDate` 时仍以它为权威——反推是退路，不是主路径。
- fix(jw): **树维的课表整格丢失**。树维 classic（`#manualArrangeCourseTable`）与部分 eams5 部署把课程名 / 教师 / 教室 / 周次写成**相邻的同级 `div`**，中间没有 `<br>`；而 `HtmlTableScheduleParser.splitBlocks` 只按 `<hr>` 与 `<br>` 切行，整格被读成一行「高等数学张三A1011-16周」，随后 `isWeekLine` 判成周次行、`isCourseName` 判否，**整格课程全部丢弃**（真机夹具实测 `count=0`）。修法：切块前把块级 `div` 开标签统一换成 `<br>`，两种形态归一；行内 `span` / `a` 不受影响。修后同一夹具 `count=1`，课程名 / 教师 / 教室 / 16 周全部正确。这条同时救回 eams5 的 div 形态（其 print-data 在不同部署里两种写法都有）。
- fix(jw): **金智 53 位周次位图的判据补证**。金智 `TaskActivity` 的 `vaildWeeks` 是 **53 位**二进制串（NUAA 反解源码原文：「53 个 01 组成的字符串，代表了一年的 53 周」），并非示例里的 20 位；本项目用「长度 > 20 且含 8/9」区分「二进制串」与「十进制位掩码」两种历史形态。这个判据经实测是**安全**的：二进制串只可能由 0/1 组成，永远不含 8/9，所以纯位图绝不会被误当成整数（20/24/40/53/60 位全部 `has89=false`）。逻辑无需改动，但原来只靠隐式约定，现已把推理写进注释并补 53 位夹具钉住。

### Changed

- refactor(nav): `animatorScaledBudgetMs` 拆出 `animatorScale(context)`，切 tab 与入口卡两道闸共用同一个缩放系数读取（读 `Settings.Global` 失败按 1 回落，个别 ROM 会拒绝这个读）。
- test(jw): 新增 `CredentialBlobTest`（6）、`JwCredentialOriginTest`（6）、`JwCredentialMaskingTest`（5）、`JwCredentialPromptPolicyTest`（7）、`JwCredentialFillTest`（12）——覆盖换机恢复、文件被改坏、跨校回填、跳统一认证、密码里带引号与换行、气泡与候选错配等**不会抛异常、只会安静做错事**的分支。
- test(nav): 新增 `SecondLevelEntrancePolicyTest`（8）与 `ProfileEntryNavigatorTest`（7）——钉住「按路由各播一次」「窗口内第二次请求必须丢弃而不是排队」「预算每次重新求值」三条。
- test(jw): 新增 `JwWeekCalendarTest`（9）——含一份**真机实抓的整页夹具**（`src/test/resources/jw/jsxsd-jxzl-2026-11-02.html`，16 KB，20 周 × 9 列，内联进 Kotlin 既读不下去也改不动）。钉住四件事：第 1 周周一取该行最左日期、总周数取**最大周次而不是行数**（缺项周历不会把后面的周吃掉）、学期码 `-1/-3` 都映射到第一学期、以及「2026-11-02 落在第 10 周」这条正是用户报障当天的断言。`JwScriptOutputTest` 加 5 条覆盖脚本侧 `startDate`。
- test(jw): 新增 `JwSemesterLabelTest`（9）——学年 + 学期码 → 学期名的唯一出口。钉住「正方 3/12 与强智 1/2 两套编码都要认」「只给起始年时补成完整学年」「`2026-2025` 这种脏跨度按起始年重算」「认不出返回空串（不覆盖本地值）」四条。`JwSemesterLabel` 同时收编了 `JwWeekCalendar.semesterName` 里重复的那份映射，改一处全生效。
- test(jw): `ZhengFangNewFetchTest` 加 2 条抓取级断言——学期名确实写进 `meta.semester`，且出自**命中课表的那次**候选而非循环里第一个兜底候选（期望值从 `termCandidates()` 现算，不写死「第一学期」，否则测试只在一半的月份成立）。`JwScriptOutputTest` 再加 3 条覆盖脚本侧 `semester`（含空白不覆盖、各校写法原样保留）。
- test(jw): 新增 `TimetableMetaHintTest`（6）——把原来长在 `TimetableImportService.metaHint` 里、与数据库读取缠在一起的两个判断抽成纯函数后逐格枚举：只列会变的字段、开学日期与总周数分开报、缺开学日期必须点名、有 `startDate` 时不打扰、无 meta 不打扰。
- test(jw): 新增 `JwCurrentWeekInferenceTest`（7）与 `JwCurrentWeekParserTest`（5）——前者钉住反推公式（含用户报障当天 11-02 处在第 10 周 → 第 1 周周一 08-31、同周内任意星期几推出同一结果、跨年），后者钉住「宁可不取也不能取错」：课程周次 `1-16周` 不得被当成当前周、越界值忽略、无周次信息返回 null。
- test(jw): 新增 `AdapterWeekInferenceTest`（4）与 `JwScriptOutputTest` 加 3 条——覆盖青果 / URP / 脚本三条接入路径：有线索时反推成功、无线索时不猜、页面周次超出总周数时拒绝、脚本显式 `startDate` 优先于反推。
- test(jw): `ShuWeiClassicParseTest` 加 2 条、`Eams5ParseTest` 加 1 条——钉住「相邻 div 也得分行」：div 分层的一格必须解出干净的课程名 / 教师 / 教室 / 周次（修前是 0 门），以及 `<hr>` 分隔的一格多课不能被并成一条。
- test(jw): `JinZhiParseTest` 加 1 条——用真实的 **53 位** 位图夹具钉住超长位图读取（此前示例只有 20 位，等于没覆盖金智主流形态），并断言超出 `totalWeeks` 的部分由 `WeekMask` 截断而非报错。

## [1.0.17] - 2026-11-01

*提交区间：v1.0.16..v1.0.17 — 更新下发链路全面改造：瘦身包、自适应并发、条目级增量更新*

### Changed

- chore(release): 安装包**只打 ARM 架构**（`ndk { abiFilters }` 固定 `arm64-v8a` + `armeabi-v7a`）。MLKit 的两个 so 按 4 条 ABI 各打一份，其中 `lib/x86` + `lib/x86_64` 合计 33.71 MiB 只服务模拟器，真机永远是 ARM。实测 65.90 MiB → **32.10 MiB（-51.3%）**，安装内容一字未变；需要模拟器调试时用 `-PincludeX86=true` 单独出包。
- feat(update): **并发放开曲线实测后改为自适应**。同一台机器复测 1/4/8/16 条并发是 503/629/586/582 KB/s —— 甜点在 4，8 条已回退。`MAX_CONNECTIONS` 从写死的 8 改为「起手 4、速率增长 >=12% 才 +1、上限 6、只增不降」；收缩要掐断在飞连接、那些分片的下半截白下，而多开两条的成本远低于重下。
- feat(update): **分片大小随包体联动**（`chunkSizeFor`）。固定 4 MiB/片时，砍包后 31.84 MiB 只切成 8 片，8 个 worker 一次发完、并发名存实亡。改为让总分片数不少于并发数的 3 倍并夹在 1–8 MiB，两个改动必须同时生效。
- feat(update): **源探测从「连通即可用」换成吞吐判据**。实测 `ghproxy.net` 的 1 KB Range 探测能通过（206 / 0.23 s），真拉 3 MB 只有 2 KB/s，用户会掉进「看起来成功、实际卡住」的支路等 25 秒 watchdog。改为读 256 KiB 样本、低于 20 KB/s 判不可用；`ghproxy.net` 同时从候选表移除（14 个候选里只有 `gh-proxy.com` 还活着）。
- feat(update): **条目级增量更新链路**。v1.0.15 → v1.0.16 逐条目比对显示 94.3% 的字节没变，一次常规更新只需传 3.7 MiB 而不是 69 MB。实现分三层：服务端发版时用 `scripts/make-apk-patch.py` 把「新包每一段字节从哪来」算成区间表；客户端按表搬运（`ApkAssembler`），**绝不重新压缩** —— v2/v3 签名覆盖整个归档字节流，重压必然失效；最后仍过整包 sha256，对不上就回退全量。
- feat(update): 增量基线包单独存在 `files/update-baseline/`，与应用启动时的下载缓存清理隔离。否则用户点「清理下载缓存」会把基线一起删掉，下次更新退化成全量。
- chore(ci): 新增 `release.yml`：打 `v*` tag 时构建 APK、取上一个 Release 的 APK 当基线、生成并上传 `patch.json` + `patch.bin`。基线取不到就跳过增量，只发全量；增量资产最后传且允许失败，全量更新照常可用。

### Fixed

- fix(update): **`ghproxy.net` 从镜像候选表移除**。它 2 KB/s 的吞吐能通过原来的连通探测，却会在真正下载时把用户卡死；一条「看起来成功、实际卡住」的支路比直接失败更糟。
- fix(update): **增量数据文件纳入启动清理判据**。`.patch.bin` 原来不在 `FILE_SUFFIXES` 里，一次增量下载失败就会永久留下几十 MB 残留。

### Added

- test(update): 新增 44 个单测，覆盖分片联动与自适应并发的边界、源探测吞吐判据、增量决策（无基线 / 摘要不符 / 增量过大 / 缺新包摘要四种回退）、区间表自检、真实字节拼装与清单解析。
- docs: 新增 [渠道实测报告](docs/research/2026-11-01-update-distribution-channels.md)（15 条下发路线的实测数据）与 [ADR-0005](docs/adr/0005-slim-apk-and-entry-level-delta.md)（为什么做瘦包与条目级增量、为什么不做 bsdiff）。

## [1.0.16] - 2026-11-01

*提交区间：v1.0.15..v1.0.16 — 浮岛胶囊视觉统一、排版标尺，以及设置页凭据显示修复*

### Added

- feat(ui): **浮岛胶囊视觉统一**。教务凭据回填提示此前只有成功态走胶囊，失败态是另一套位置的文字行；颜色、字号、停留时长三处都不统一，用户要分别学着认。现在两种结局收进同一个组件，只差图标与颜色：成功带对勾，失败带叉号 + 45ms 短震。两者共用一套几何，不额外抢位置。
- feat(ui): 浮岛补**进度条轨道**。原来只有填充色，空态下整条不可见，用户不知道还剩多久。补一条 1.54:1 的轨道（原为 1.00:1，等于没有）。填充与轨道的关系按 3.0:1 图形对比度求解，两种色调解到同一阈值，免得失败态读起来比成功态「更严重」。
- feat(ui): 新增 `Typography.kt` —— `TypeScale` 十一档字号 + CJK 分段行策略。此前字号散落在各文件（10.5 / 11 / 11.5 / 12 / 13 / 13.5 / 14 / 16sp），同一视觉层级在不同页面大小不一。行高改为按 1.4 倍整数派生，中文不再被压扁；换行策略统一用 HighQuality + Strict + Phrase 分段。
- feat(ui): 新增 `OverlayMotion.kt` —— 浮层的进场/退场位移与投影收敛到一处，避免 WAF 提示条、保存气泡、浮岛各写一套。
- test(ui): 新增 `JwSurfaceContrastTest`（4 例）与 `IslandHintTest` 扩充到 11 例。前者刻意保留「按错误底色求解会不达标」的断言——它证明对比度修正是换了正确的底色，而不是把阈值调松。

### Fixed

- fix(settings): **设置页不显示已保存的教务账号，地址被空值抹掉**。真机取证（PKG110 / Android 16）：密码其实存住了（`no_backup/jw-credential.bin` 216 字节、信封头 `ZJC1` v1、明文估长 129 字节），卡住的是显示条件与落盘时机。三处根因：①显示顺序反了——旧代码先判「教务地址填没填」、再判「有没有凭据」，地址为空就直接走第一支，摘要一条都不渲染；②`fetchNow()` 无条件 `setJw(trimmed)`，地址栏被清空后点抓取就会把 `jw_url` 写成空串；③地址只在抓取时才落盘，而用户真实动作是「填地址 → 打开 → 登录」，抓取可以不按。修法：抽出 `jwCredentialPlaceholder()`（凭据优先、地址其次；判定顺序本身就是那个 bug，所以做成纯函数并逐格枚举四个布尔组合）、空地址绝不写盘、「打开」即记下地址、有凭据时开关不再锁死。
- fix(ui): 浮岛**退场方向改为向上**。胶囊从网页顶部出现，就该从来的方向回去；原来的向下滑出会越过网页正文，读作「掉下去了」。真机用 10 倍动画缩放逐帧比对，确认顶边 675→696px 同时高度 135→92px，是升起并收拢。
- fix(ui): 三处**对比度缺陷**，判定规则统一为「求解用的底色必须是绘制所在的底色」：保存气泡按页面底色求解却画在卡片上（金属亮档 5.19→3.73:1）、地址栏占位文字同病、页面错误遮罩按底色求解却压在 90% 蒙层上（最坏 4.55→3.63:1）。
- fix(ui): 浮岛文案改为「·」分隔的短句——一句话说完发生了什么 + 用户下一步做什么。此前的长句在胶囊里换行两次，读作一段说明而不是一条提示。

## [1.0.15] - 2026-11-01

*提交区间：v1.0.14..v1.0.15（40 个提交）— 水银镜面主题、根页切换重构、教务成绩抓取与五家新教务适配器*

### Added

- feat(theme): 液态玻璃换成**水银镜面**（`chrome`）——玻璃的辨识特征是「透 + 边缘折射」，金属是「不透 + 反射方向 + 各向异性拉丝高光」，两者物理模型互斥，所以这不是换色而是整套材质模型重写：`core/ui/glass/` 六个文件下线、`core/ui/metal/` 十一个文件接上。光路从球冠法线改成「平板 + 倒角」（平面区恒定朝前保住本色，边沿 0–7px 外翻成镜面斜面，最外 2.2px 一道刃光，贴边压暗 42% 做接触阴影），环境加一盏条形柔光箱给金属方向感，浮岛走屏幕空间反射真实映出下方滚动的页面，页面底是极暗房间 + 两团随重力漂移的柔光
- test(theme): 新增 `MetalThemeTest`（5 例）；`IslandContrastTest` 跟着金属浮岛重算对比度（选中珠压到 `chromeOverride = 0.55` + 深墨字，未选中字提亮）——两处都是真机上抓到「字被珠盖住 / 暗金属上看不清」之后定下的硬指标
- docs(spec): 新增 `docs/specs/2026-10-29-metal-glass-theme.md`——水银镜面的光路模型、合成链路公式，以及三个真机确认过的坑：AGSL 里写中文注释会让 `RuntimeShader` **静默**构造失败（元件直接走降档分支，看起来像没生效）、拉丝频率必须按像素算（`sin(q.y * 420.0)` 在高分屏混叠成布纹）、选中珠太亮会吃掉文字
- feat(ui): 新增 `RippleLoader`（四层同心圆共用 2s 周期、相位差 0.1 的重叠涟漪）与 `GradientCheckMark`（勾是逐段画上去的，描边按底亮度反解），替换六处 `CircularProgressIndicator`——都是「用户会盯着等好几秒」的位置（教务解析、全屏阻塞遮罩、成绩首屏、二维码生成、备份导出、快速导入完成）；系统转圈匀速无节拍，几秒后读作卡住
- test(ui): 新增 `GradientCheckMarkTest`（5 例）钉住两次真机事故：未选中态的「白色 24%」半透明底压在纸色页面上与底色几乎同色（截图里整枚标记等于不存在），以及白勾压在提亮后的强调色上只有约 2.2:1（远看是一枚空圆）
- chore(build): debug 构建加 `applicationIdSuffix = ".debug"`——debug 与正式版签名不同、同 applicationId 装不上也覆盖不了，加后缀后两包并排（`com.zhijian.schedule.debug` / `com.zhijian.schedule`），调试不再要在「装 debug」和「保住正式版数据」之间二选一
- refactor(schedule): 撤掉课表顶栏的齿轮入口，设置只从「我的」进——两个入口意味着两处都要维护「切到我的 tab 再 push」的跳转，而这条跳转正是根页入场重播的触发点（先切 tab 再导航，目的地会被当成一次重新进入）
- feat(jw): 抓取后提示核对课表信息（学期为空 / 换了学校或校区）——`TimetableInfoAudit` 纯逻辑 + `ImportPreview.infoHint` 透到预览弹层；课表信息仍不跟随抓取改写，只提醒不动手
- test(jw): 新增 `TimetableInfoAuditTest`（6 例）与 `ImportPreviewInfoHintTest`（3 例）
- feat(jw): 单列广西工程职业学院（`gxgc`）——智慧校园门户 `zhxy.gxgcedu.com` 的主机识别 + 校外端口拦截提示，解析复用 URP；校方 2022 年通知里的 `http://edu.gxgcedu.com/` 已 NXDOMAIN，条目写进 `SchoolCatalog` 内置表以免被 `tools/gen_school_catalog.py` 重新生成时覆盖
- test(jw): 新增 `GxgcSchoolProfileTest`（6 例）与 `GuangXiGcAdapterTest`（14 例）
- fix(jw): 广西工程职业学院门户证书过期导致无法登录——校方 Let's Encrypt 证书有效期只到 2026-10-28，过期后 WebView 报 `SSL_DATE_INVALID`、OkHttp 抛 `CertificateExpiredException`，学生连登录页都打不开。新增 `ExpiredCertTolerance`（纯逻辑）+ `ExpiredCertTrustManager` + `ToleratedTls`：只对 `zhxy.gxgcedu.com` 这一台主机、只对"证书过期"这一种失败、只在过期后 30 天内放行；主机名不匹配 / 自签名 / 签发者未知 / 过期太久一律照旧拦下。WebView 与 OkHttp 共用同一套判定，登录和抓取一起恢复；放行时在导入页给一句实话（"证书已过期 N 天（学校未续期），本次已放行"），学校续期后提示自动消失
- fix(jw): 教务导入页白屏——WebView 在量到尺寸之前就提交了第一次导航，Chromium 把视口高度锁成 0，此后任何重排都不再更新；依赖 100vh / 百分比高度的页面（广西工程门户、百度首页同样复现）整页塌成 0 高。新增 `loadWhenSized`（等布局量到尺寸再 loadUrl，同一 WebView 只保留最后一个待加载请求）+ `VIEWPORT_HEIGHT_REPAIR_JS` 兜底（仅在 100vh 量出来接近 0 时给 html 一个像素高度，量得正常则一个字节都不改）；`shouldLoadWhenSized` 抽成纯函数进单测
- test(jw): 新增 `JwWebViewViewportTest`（6 例）——尺寸未量到必须等、兜底脚本只在视口真的坏掉时动手、写回高度带 `!important`、只碰 html/body 不碰内容节点
- test(net): 新增 `ExpiredCertToleranceTest`（16 例）——三闸门逐个钉住：主机名单精确匹配、只认过期不认其它错误、30 天窗口边界、SAN 通配符只跨一层、WebView 与 OkHttp 两条入口判据一致
- fix(ui): 切根页不再「从右上方打开、刷新一遍」——三个根页原先各自一套入场闸门，今日与「我的」的语义是「本进程第一次进入时放行一次」，而「第一次进入」恰好就是第一次切过去，于是**每次冷启动后的第一次切 tab 必然播一次整套分段入场**（叠在右滑入的位移上，读作整页展开刷新），之后正常，表现成「偶发」。现在收成一个闸门（`RootEntrancePolicy` 纯逻辑 + `RootEntranceGate` 状态，一处持有三页共读），语义只有「冷启动首帧放行一次」，并用 `rememberSaveable` 持有以免 Activity 重建后重播
- fix(schedule): 切页不再覆盖用户手选的周次——旧实现把「定位到当前周」的副作用挂在课表元数据上，页面每次重新进入组合（切 tab、从编辑页返回、重建）都重跑一次，翻到第 10 周再切回来就变回第 9 周。新增 `WeekAnchorPolicy`：只有锚点（课表 id / 开学日期 / 总周数）变化才重新定位，锚点状态存在 ViewModel
- perf(schedule): 「现在」呼吸灯从逐帧无限动画改为定频采样（`PulseMath` + `rememberBreathingAlpha`，20Hz）——课表页静置 10 秒的实测产帧从 606 帧降到 192 帧；旧写法让这一页只要含「现在线」就恒定 ~61fps 重绘，切页时与整屏滑动抢同一条渲染管线
- test(ui): 新增 `RootEntrancePolicyTest`（7 例）、`WeekAnchorPolicyTest`（9 例）、`PulseMathTest`（8 例）——钉住「关闸后三页全否」「二级页永不播」「同锚点不重定位」「采样台阶 < 5% 且 20Hz」
- docs(spec): 新增 `docs/specs/2026-10-30-根页切换规范.md`——把根页切换的话题固化成硬约定（切 tab 只做位移 / 入场只播一次 / 定位只认锚点），含根因认定、真机实测对照、验证命令、单测清单、反模式条目与**已知遗留**（纵向滚动位置仍会回到顶部，本次三条路线均未通过真机复验，已全部撤回不留半成品）
- feat(jw): **成绩跟随课表抓取覆盖入库**——`JwAdapter.fetchGrades` 能力化（返回空 = 未适配，空结果/失败静默跳过，绝不覆盖旧成绩），`JwSyncManager` 在课表抓取成功后 best-effort 同步，成绩页手动刷新同链路；七家既有适配器各自实现（强智 HTML 表、正方新 `xs_kccj_query.do` 嵌套解析、青果/URP/树维候选轮询 + 通用表头解析、gxgc CIP 三步一循环 `CipGradeFetcher`——CSRF 强制、403 视为令牌轮换重试一次）。新增 `JwUrlGuard` 安全闸门：新抓取路径拼 URL 前只放行 http(s) 公网主机，拒绝 localhost / 环回 / 私有 / 保留地址
- feat(jw): **新增五家教务适配器**，教务类型 7 → 12，学校目录 1602 → 1935 条（`gen_school_catalog.py` 扩协议映射，上游社区目录零丢失）：超星 `*.jw.chaoxing.com` 租户域（encodeId 会话 + `sdpkkbList` 整学期 JSON + jqGrid 成绩）；金智 `/eams/`（与树维靠 `courseTableStudent` 端点指纹区分，新增 `EamsTaskParser` 解析页内嵌 TaskActivity JS——unitCount / 周次位图下标 0 占位 / index=D×unitCount+P 0 基 / 停课标记跳过）；乘方新旧两代（`week.page` 学期下拉 + businessHours 作息 + `getCalendarWeekDatas`，旧版内嵌 `var kbxx` 且 JS 反斜杠房间名先补无效转义再解析）；正方旧版（`default2.aspx` 指纹 + `xh=` 会话参数，全链路 GBK 解码，`fetchViaCandidates` 增加 charset 参数）；联奕（`lyuapServer` CAS 指纹，React 课表页仅 SSR 可解析、SPA 壳给明确「改用截图导入」提示）。端点证据来自 GitHub 爬虫仓库与拾光课程表逐校适配脚本的多源交叉验证
- test(jw): 新增 34 例——五家适配器解析 fixture（连堂合并 / 教室分周 / TaskActivity 逗号课名 / GBK 成绩表全链路 MockWebServer）、`JwUrlGuardTest`（5 例）、`JwAssetCacheTest`（6 例），全量 708 例全绿

### Fixed

- fix(jw): 输入法收起时底部「每日自动同步」整条抬起挡住 WebView 页面与输入框——footer 去掉 `imePadding` 改随导航栏内边距
- fix(jw): gxgc 的 `getTimetableRuleTime` 恒返回空却每次白发一个请求——空过一次即记忆化跳过，教务哪天真配了钟点重启一次 App 即可拿到

### Changed

- perf(jw): 教务导入提速——识别到课表页即后台预取（点「抓取」直接出预览），WebView 静态资源磁盘缓存（`JwAssetCache`：js/css/图片按 7 天 TTL 落盘，元信息四行 + 正文长度校验防半截文件，8MB 目标 / 16MB 上限自动清理，登录页路径一律不缓存），教务二次打开明显变快
- feat(jw): 教务导入优先落统一认证入口（`ssoEntry`）——本地登录页常被 WAF 拦或甩校内地址；统一认证打不开时给「改用本地登录」的双向回退按钮

- chore(repo): 仓库规范化——补 `.gitattributes`（只钉死 `gradlew`/`gradlew.bat` 的换行符 + 二进制标记，不做全仓 renormalize）；`.editorconfig` 补 Room schema 生成物的尾换行豁免（生成器不写尾换行，之前规则与工具互相打架）
- docs: 把散在各处的陈旧统计按实测重算并写清统计口径（`.kt` 300 个 / 42924 行 / 超 120 列 32 行；提交 135 个、`git log --merges` 为空；截图 12 张），`CHANGELOG` 的 v1.0.13 / v1.0.14 段补回缺失的发布日期、提交区间与版本号表条目
- test(jw): 去掉 `JwScriptOutputTest.kt` 的 UTF-8 BOM（`.editorconfig` 声明的是 `charset = utf-8`，BOM 会让首个 token 带不可见前缀）
- chore(quality): 重新生成 `config/ktlint/baseline.xml`（3551 → 3383 条）——`c3c1488` 改过 `SettingsStore` / `TimetableImportService` 等文件后旧记录的行号整体漂移，`AppModule` / `JwImportWebView` 的既有违例也因本次编辑而错位；重新生成只是把同类违例的定位跟上新代码，没有新增豁免，新写的 `ExpiredCertTolerance` / `ExpiredCertTrustManager` / `ToleratedTls` 全部零违例、不在 baseline 里

## [1.0.14] - 2026-10-28

*提交区间：v1.0.13..v1.0.14（23 个提交）— 作息时间跟随课表、多厂商实时通知适配、底部胶囊果冻与深度阶梯*

### Added

- feat(jw): 接入青果 KINGOSOFT 教务（`/jwweb/`、`/qzhgjw/`）——WebView 登录后重放课表页，支持框架页下钻与登录态判定
- feat(jw): 接入 URP 综合教务——新 URP 走 `dateList` JSON（`classWeek` 位图 / `classSessions`+`continuingSession` 换算节次），老 URP 走 `showTimetable.do` HTML 表格；已停在课表页时直接复用当前页地址
- feat(jw): 接入树维经典 EAMS（`/eams/`、`courseTableForStd!courseTable.action`），与 eams5 三段式 JSON 明确区分
- feat(jw): 接入树维 eams5（`/eams5-student/`）——`print-data` 为主、`get-data` → `ws/schedule-table/datum` 兜底；只认「响应里带 HTML 课表表格」的形态，不猜 JSON 字段
- feat(jw): 新增 `HtmlTableScheduleParser` 通用「星期 × 节次」表格解析器：rowspan/colspan 展开、合并表头、纯数字节次行标签、周次/节次/教师/教室识别，青果 / URP 老版 / 树维 classic 共用
- feat(jw): 「选校自动填 URL」——内置 1144 条学校目录（`assets/jw/schools.tsv`，随构建打包），支持按校名 / 拼音缩写 / 拼音全拼 / 域名检索、首字母分组，并区分「已验证」与「未实测」两类条目
- feat(jw): 抓取指引按厂商定制（`JwAdapter.steps`）——引导条第二段与失败提示改由适配器提供，强智「学生课表」、URP「个人管理 → 本学期课表」、eams5「我的课表」各有专属文案与注意事项，未识别时退回通用文案
- feat(tools): 新增 `tools/gen_school_catalog.py`，从学校目录快照重新生成 `schools.tsv`（可复现，不把快照本身放进仓库）
- test(jw): 新增 `QingGuoParseTest`（4 例）、`UrpParseTest`（6 例）、`ShuWeiClassicParseTest`（6 例）、`Eams5ParseTest`（6 例）、`SchoolCatalogTest`（10 例）、`AdapterStepsTest`（10 例）
- docs(testing): 新增真机实测记录 `docs/testing/2026-10-27-real-device-jw.md`——6 个适配器的识别链路在 OnePlus PKG110 / Android 16 上全部通过，强智（东莞职院）另跑通了「抓取 → 解析 → 预览」全链路，附 12 张截图（`docs/testing/shots/jw-real-device/`）
- feat(capsule): 抽出厂商无关的实时通知适配层——`LiveContent` 内容投影 + `LiveSurfaceRenderer` 渲染器接口 + `LiveSurfaceRenderers` 注册表，`CapsuleNotifier` 只保留「状态机 → 内容 → 原生骨架」，后续接 vivo / 华为 / OPPO 泛在服务不必再改核心文件
- feat(capsule): 接入小米超级岛（HyperOS OS3）——按官方 `param_v2` 协议挂 `miui.focus.param` 扩展参数，无需 SDK 与额外权限；处理了 `timeout`（分钟）与 `islandTimeout`（秒）单位不同、图标走 `miui.focus.pics` Bundle 不内联、整串 3072 字节超限降级三个易错点
- feat(capsule): 新增 `LiveSurfaceSupport` 能力探测——把「能否请求提升」（API 36 即可）与「能否真正被提升」（需 Android 16 QPR1 / API 36.1）拆成两个判断，避免 API 36.0 用户把「胶囊不出现」误当 bug
- test(capsule): 新增 `HyperOsIslandParamTest`（6 例）——校验超级岛参数根节点必填字段、岛超时上下限夹取、3072 字节上限、引号转义、文案裁剪与颜色格式
- feat(ui): 底部浮岛选中胶囊的果冻改成**移动途中先拉长、然后回收**——形变由位移进度驱动（`islandJellyWave`：前半程 `sin²` 瓣拉长 +16%、中点归位、后半程反向瓣回收 −8.8%），抵达那一刻形状已归位；不再有「滑过去 → 站定 → 原地蹦两下」的第二段时间线
- feat(ui): 果冻几何支持**带符号**拉伸——回收相能把胶囊压到比静止更窄（88→80.3dp）同时变高（48→50.9dp），体积守恒由同一个 `squash` 系数在宽度与高度两轴反向实现；此前拉伸量被夹在 0..1，结构上只能变宽
- refactor(ui): 行程与形变收进 `rememberJellyTravel`——进度由 `slide` 实时值在 `from..to` 之间反算，方向由 `sign(to−from)` 给出（不读 velocity，停稳时符号会丢），结构上只可能有一条时间线
- refactor(ui): 浮岛指示器拆出 `IslandIndicatorSkin`（玻璃水滴 / 纸面渐变胶囊两种外观互斥）与 `IslandBarMetrics`（逐帧不变的量测），`IslandIndicator` 与 `islandIndicatorRect` 的参数回到「只收逐帧变动的那几个」
- test(ui): 新增 `IslandJellyWaveTest`（9 例）——钉住两端为 0、接缝斜率连续、拉长在前回收在后、两峰都在行程内、拉得比收得重、带符号几何真的能窄过静止、方向镜像、边界不越舱
- test(ui): `IslandIndicatorLayoutTest` 扩到 12 例——补齐「行程四分之一处最宽、四分之三处最窄、抵达即归位」「方向决定哪条边多探」「越界 slide 不超演」「无跨度行程渲染为原形」四条端到端不变量
- docs(research): 新增 `docs/research/2026-10-28-jelly-capsule-motion.md`——六条外部规范、波形推导的逐值表，以及**真机逐帧实测**（一加 PKG110 / Android 16：宽度 312→357→282→309，峰谷都落在位移途中，实测 +15.5%/−8.7% vs 推导 +16%/−8.8%）
- docs(spec): 新增 `docs/specs/2026-10-27-multi-vendor-live-notification-design.md`——把流体云胶囊抽象成统一适配层，给出原生提升 / 通知扩展参数 / 厂商生态卡片三档路线的成本判断与逐厂商接入契约
- docs(research): 新增四份实时通知厂商文档证据档——Android 16 与 Apple 原生、OPPO / 小米 / 荣耀、vivo / 华为分册，按【官网原文】/【二手】/【未取到】分级并逐条附 URL
- feat(jw): **作息时间跟随导入的课表，不再硬编码**——设置页原本写死 12 节（08:20 起、每节 45 分钟），换学校换学期都不变；现在抓取教务时会一并读出课表页的节次时间并写入，课程用到的节次也跟着补齐。手动抓取只在用户点「确认导入」时落库，取消则完全不变；自动同步随课表一起生效。预览页顶部会提示「作息时间将同步更新（第 N 节 HH:mm 起，共 M 节）」
- feat(jw): 作息解析覆盖 6 个后端的页面形态——强智 jsxsd 读表头行首的大节时段、正方新版与青果 / 树维 classic / URP 读「星期 × 节次」表格的时间列（含 `08:20<br>09:55` 这种分行写法）、树维 eams5 在 `print-data` 与 `get-data` 兜底两路都取；行首写「第一大节 08:20-09:55」与纯节次数字两种标签都能认，出现时间倒退则整批丢弃、退回本地值
- feat(jw): 截图 / 文本 / 脚本导入也带作息——识别出的时段文字走同一条管线，脚本解析结果新增可选字段 `sectionTimes`；时段头「上午 08:20 - 11:45」按表头丢弃，大节再切成 4 小节
- refactor(jw): 出厂的 12 节时间表从 `ScheduleRepository.defaultSections()` 删除，改为 `SectionTimes.defaults()` 由 6 个大节区间派生，全仓库只剩一处时间来源
- test(jw): 新增 `SectionTimesTest`、`SectionTimesLinesTest`、`SectionTimePlanTest`、`QiangZhiFetchTest`、`QingGuoFetchTest`、`OcrSectionTimesTest`、`JwScriptSectionTimesTest`、`ImportPreviewSectionHintTest`、`ScreenshotSectionTimesAcceptanceTest`、`ScreenshotToSettingsEndToEndTest`——含按真实课表截图与设置页截图逐行比对的端到端验收

### Changed

- docs(research): 四份实时通知证据档就地勘误——把 10-27 会话期「抓不到」的工具状态与「页面拿不到」的页面事实分开记录，主档 §9 改为逐页正文可取状态总表（13 条中 9 条确认可取、3 条确认不可取、1 条属工具边界）；更正三处会误导实现的错误：`Settings.ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS` 实为 `ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS`（android-36 常量表双向确认）、`MetricStyle` 属 API 37 而非与 `ProgressStyle` 同期、华为实况窗正文实际在 `liveview-introduction` 而非 `liveview-scenes`；被更正的原文一律用删除线留痕
- feat(jw): 教务类型提示与未识别文案改为按 `JwAdapterRegistry` 动态生成，不再硬编码厂商名单
- refactor(jw): 协议识别打分集中到 `JwMatchScore` 常量，适配器不再散落魔法数字
- refactor(jw): 学校目录拆出 `SchoolCatalogAssets.kt`——assets 读取走 `ensureLoaded` 扩展，`SchoolCatalog` 保持纯 JVM，单测直接喂目录文本，符合「纯逻辑文件不 import android.*」的项目约定
- fix(jw): 强智 / 正方新版的学校目录兜底改为「仅当目录标注的协议与自身一致」才命中，避免 URP / 树维 / 青果学校被误判成强智
- fix(jw): 抓取优先使用 WebView 当前停留的课表页（同 host 时），URP / 树维 带学期与类型参数的页面不再因地址栏只填基路径而取不到课表
- fix(jw): 「用脚本导入」弹层快速上甩时不再反复回弹——`NestedScrollConnection` 就地消费向上方向的剩余拖动与甩动速度，弹层本体收不到增量即无从过顶回弹；列表内部滚动与下拉关闭手势均保留（Material3 已知嵌套滚动缺陷的针对性修复）
- chore(quality): 重新生成 `config/ktlint/baseline.xml`（既有文件行号随本次改动漂移）

### Fixed

- fix(capsule): 用户划掉的实时卡片不再自动重发——原实现每 30s 检测 `activeNotifications`，卡片不在就无条件重建，无法区分「系统 `timeoutAfter` 正常退场」与「用户手动划掉」；官方明确要求不得重新发布用户已关闭的动态，否则可能被撤销整个应用的通知权限。改用 `setDeleteIntent` 区分两者，并新增 `CapsuleDismissTracker` 按场次记账，同一节课内不再重发、离开实时态自动清账
- fix(capsule): 实时卡片移除遗留的 `setColor` 调用——它并非失格项（真正的一票否决是 `setColorized`），但与「提升通知不着色」的语义冲突，课程色统一只走进度段 `Segment.setColor`；注释中写明两者区别防止后人误加 `setColorized`

## [1.0.13] - 2026-10-26

*提交区间：v1.0.12..v1.0.13（4 个提交）— 代码规范化：包结构重整、超长文件拆分、静态检查与 CI 基建*

### Added

- feat(ui): 今日页课程卡与课表色块共用色调，并让倾动透视真正生效
- chore(quality): 接入 ktlint 14.2.0 + detekt 1.23.8 与仓库根 `.editorconfig`（存量违例冻结在 `config/*/baseline.xml`，增量违规即失败）
- ci: 新增 GitHub Actions 工作流（JDK 21 + Gradle 缓存，跑 `assembleDebug testDebugUnitTest ktlintCheck detekt`）
- docs: 补 `docs/README.md` 索引、`CHANGELOG.md`（Keep a Changelog 1.1.0）、`CONTRIBUTING.md`、`docs/adr/` 四篇架构决策记录

### Changed

- refactor: 包结构规范化——`alarm`/`calendar`/`capsule`/`sync`/`update`/`widget` 六个系统集成包迁入 `core/`（`notifications`/`calendar`/`capsule`/`sync`/`update`/`widget`），`AndroidManifest.xml` 类名同步
- refactor: 测试目录镜像主源码包结构（42 个测试文件按被测类所在包归位）
- refactor: 拆分超长文件（`Reveal` 596→3 文件、`CardTilt` 547→4、`Motion` 492→4、`ApkDownloader` 1159→多文件、`ProfileScreen` 930→343、`SettingsScreen` 585→230、`AppRoot` 908→258、`TodayScreen` 860→203、`WeekGrid` 678→185、`JwImportScreen` 887→317、`OcrTimetableParser` 607→354 等）
- refactor: `ScheduleRepository` 470 行拆为门面 + `TimetableImportService` + `CourseMapping`（导入流水线与映射逻辑分离）
- refactor: 合并重复实现——两套系统动画开关（`MotionPrefs`）合并为单一真源；重复的 `smoothstep`/`lerpFloat`/`lerpRect` 收进 `core/util/MathUtils`
- docs: `docs/superpowers/{plans,specs}` 重整为 `docs/plans`、`docs/specs`，技术总纲移入 `docs/specs/`，全仓库引用同步更新

### Fixed

- fix(ui): 入口卡展开圆角在进度越过 1 时可能算出微小负值（`coerceAtMost` → `coerceIn(0f, 短边一半)`）
- fix(ui): `RevealMath` 里 `revealRadius` 的 KDoc 误挂在 `smoothstep` 上，文档归位
- fix(test): `ProfileEntryGeometryTest` 起手圆角期望未考虑短边夹紧、`IslandIndicatorLayoutTest` 前缘/后缘基准误用网格中心线，两处断言与生产行为对齐

## [1.0.12] - 2026-10-26

*提交区间：v1.0.11..v1.0.12（38 个提交）— 学业中心一期（考试 / 成绩）+ 教务脚本引擎*

### Added

- feat(ui): 开关统一换成速度驱动的果冻开关，并按 M3 补上手柄尺寸分档
- feat(exam): 考试表加 manuallyEdited 标记并迁移到 Room v3
- feat(exam): 强智考试安排 HTML 解析器（含 fixture 单测）
- feat(exam): 考试合并决策（手动项保护）与仓库层 CRUD
- feat(exam): 强智考试安排抓取（会话复用 + 静默恢复）
- feat(exam): 考前两档精确提醒（24h/1h，号段与课程隔离）
- feat(capsule): 考试当天映射伪课程，交卷倒计时复用提醒节点
- feat(grades): 最新学期绩点口径与按学期趋势卡（排除补考重修）
- feat(exam): 考试列表页与编辑（手动添加 / 教务导入 / 删除确认）
- feat(exam): 「我的」页考试入口（复用共享容器转场）
- feat(today): 今日页考试倒计时卡（14 天窗口）
- feat(script): 脚本 manifest 头部解析与校验
- feat(script): 脚本输出信封校验与 CourseDraft 归一化
- feat(script): 脚本本地安装登记 ScriptStore
- feat(script): 远程清单解析、sha256 与版本比较
- feat(script): 脚本仓库地址设置项
- feat(script): 脚本目录/下载器与 Hilt 装配
- feat(script): WebView 页面上下文脚本执行器
- feat(script): 教务导入页脚本路径状态与方法
- feat(script): 教务导入页脚本入口、选择器与脚本管理页
- feat(script): 内置强智/正方脚本范本（页面上下文版）
- feat(script): 脚本仓库种子、mock 强智课表页与契约文档
- feat(ui): 底栏切页整页等距滑动、级联入场只播一次；补齐考试/脚本页路由
- feat(script): 新增旧正方 / 金智 / 通用表格三份内置脚本

### Fixed

- fix(today): 无课日也显示考试倒计时卡
- fix(alarm): 删除考试后撤销其残留闹钟，Receiver 加存在性守卫
- fix(exam): 考试行支持长按删除，已结束考试也可删
- fix(script): 通用脚本（hosts 为空）被误判为不可运行
- fix(script): 桥永久注入 + 选择器改底部弹层

### Changed

- 设计文档：考试安排与成绩统计（学业中心一期）
- 实施计划：考试安排与成绩统计（学业中心一期）
- chore(db): 提交 Room v3 导出 schema
- test(mock-jw): 强智 jsxsd 考试安排页，打通考试导入 E2E
- docs(spec): 教务脚本引擎设计（页面上下文注入 + 最小契约 + 三件套分发）
- docs(plan): 教务脚本引擎 12 任务实施计划
- docs(mock-jw): 脚本导入 E2E 步骤
- 版本号提升至 v1.0.12（versionCode 13）准备发布构建
- test(mock-jw): 旧正方 / 金智 / 通用课表页与脚本 E2E 文档

## [1.0.11] - 2026-10-23

*提交区间：v1.0.10..v1.0.11（7 个提交）— 以卡片触感与转场动效为主*

### Added

- feat(ui): 我的课表卡片跟随触摸做 3D 透视倾动与径向流光
- feat(ui): 主题切换与加号进出改为从点击处圆形扩散
- feat(ui): 我的课表卡片改指腹阻尼跟随，并补齐业界对照的抬升/视差/背光
- feat(ui): 今日页「正在上课」大卡复刻「我的课表」卡的指腹交互

### Fixed

- fix(update): 修复点击下载时页面卡顿与取消/继续后进度不一致
- fix(ui): 修返回收回时背景课表的硬切闪烁，加号张页改用加速曲线

### Changed

- 版本号提升至 v1.0.11（versionCode 12）准备发布构建

## [1.0.10] - 2026-10-21

*提交区间：v1.0.9..v1.0.10（6 个提交）— 教务兼容性与触觉反馈收敛*

### Added

- feat(jw): 支持正方新版并修正强智适配器识别
- feat(ui): 课表课块与今日课程行点击时给一次轻震
- feat(ui): 重构「我的」页层级并修复二级页中途返回
- feat(jw): 教务本地登录 5xx 时提供统一认证兜底

### Changed

- style(ui): 收敛全局触觉反馈
- 版本号提升至 v1.0.10（versionCode 11）准备发布构建

## [1.0.9] - 2026-10-19

*提交区间：v1.0.8..v1.0.9（2 个提交）*

### Changed

- 今日/我的页视觉改版与统一按钮反馈，修复设置页数据回滚
- 版本号提升至 v1.0.9（versionCode 10）准备发布构建

## [1.0.8] - 2026-10-19

*提交区间：v1.0.7..v1.0.8（6 个提交）— 课表网格双风格与胶囊分段提醒*

### Added

- 课表网格双风格：编辑式 / 色块制 + 同色系课程块与字体缩放适配
- 流体云分段提醒：保留秒级倒计时与进度，上课中按课程总时长在剩余 1/3 和最后 5 分钟提示「距下课 N 分」，2 分钟后回落实时显示

### Fixed

- 修复安装包清理后无法重下，并重做检查更新窗口

### Changed

- 课程交互优化与连堂归并：详情面板全展开改版，编辑页按钮反馈与空表单默认值调整
- 更新 README.md
- 版本号提升至 v1.0.8（versionCode 9）准备发布构建

## [1.0.7] - 2026-10-17

*提交区间：v1.0.6..v1.0.7（2 个提交）*

### Fixed

- 修复胶囊状态切换与更新下载，打通日历权限授权

### Changed

- 版本号提升至 v1.0.7（versionCode 8）准备发布构建

## [1.0.6] - 2026-10-16

*提交区间：v1.0.4..v1.0.6（7 个提交；**v1.0.5 未发布**，打 tag 时跳号）*

### Added

- 教务会话后台静默恢复 + 同步失败通知直达导入页
- 课表变更自动重刷系统日历（内容指纹护栏 + 互斥锁）
- 二维码互传全套：扫码导入 / 生成分享码 / 相册选码 / 分享图片

### Fixed

- 流体云胶囊可靠性修复：切换丢失自愈心跳 + 倒计时结束系统级撤卡
- 应用内更新完善：下载失效根因修复、检查更新独立弹窗、启动自动检查

### Changed

- 补充设计文档：液态玻璃主题、应用内更新下载（含加速方案）
- 版本号提升至 v1.0.6（versionCode 7）准备发布构建

## [1.0.4] - 2026-10-16

*提交区间：v1.0.3..v1.0.4（1 个提交）*

### Fixed

- 修复取消下载时的真机闪退（HTTP/2 流重置异常逃逸）并提升版本至 v1.0.4

## [1.0.3] - 2026-10-16

*提交区间：v1.0.2..v1.0.3（26 个提交）— 应用内下载全链路 + 并发分片 + 镜像加速*

### Added

- 新增第 6 套主题「液态玻璃」：底部清水玻璃浮岛（零模糊实时折射）
- 新增更新下载的断点续传判定与元数据（纯逻辑 + 单测）
- 新增下载校验与展示的纯逻辑：SHA-256 比对、字节与剩余时间格式化
- 新增更新残留清理规则与通知节流（纯逻辑 + 单测）
- 新增 UpdateStore：更新安装包的目录布局、断点元数据与占用统计
- 新增 ApkDownloader：下载状态唯一来源与断点续传下载体
- 新增下载通知与 dataSync 前台服务（进度通知带取消动作、超时收尾）
- 接入 FileProvider 与「安装未知应用」引导，交付安装包给系统安装器
- 新增加载分片规划：固定 4MiB 切片与末片取短（纯逻辑 + 单测）
- 新增分片进度聚合、续传点判定与 .meta v1→v2 兼容解析（纯逻辑 + 单测）
- 新增分片响应的降级判据：200 退回单连接，500/IO 不降级（纯逻辑 + 单测）
- 新增下载源链候选构造：直连优先、无 digest 强制禁用镜像（纯逻辑 + 单测）
- 新增「镜像加速」设置项（默认关闭）

### Changed

- 流体云胶囊与今日页改进：进度倒着消耗、状态栏 chip 显示剩余分钟
- 更新检查补上安装包大小与官方摘要字段（校验与进度分母用）
- 为更新下载提供独立的 OkHttpClient（不限总时长、放宽读超时）
- 应用启动时清理已装版本的更新残留文件
- 设置页接线应用内下载：开始/取消/安装/清理缓存与状态观察
- 设置页更新卡片改为应用内下载并显示进度，顺手修掉硬编码的版本号
- UpdateStore 支持 .meta v2 兼容解析与不删元数据的分片清空
- 下载器改为 8 路并发分片 + 源链换源，v1 单连接路径保留为 Range 降级路径
- 下载通知带上来来源标签，直连时不显示
- 设置页接线镜像开关与无摘要时的强制禁用
- 设置页新增镜像加速开关与下载来源标签
- 版本号提升至 v1.0.3（versionCode 4）准备发布构建

### Fixed

- 修复下载中「清理下载缓存」的两个缺陷：入口隐藏 + 拦住确认框与下载并发

## [1.0.2] - 2026-10-15

*提交区间：v1.0.1..v1.0.2（3 个提交）*

### Fixed

- 教务导入修复：会话失效死路页（强智本地登录表单/裸 JSON）自动改跳统一认证，学校外壳页 Frame0 高度塌缩导致的主内容区空白补上高度，关于页版本号改动态读取

### Changed

- 流体云胶囊状态切换改精确闹钟驱动（进程冻结也准时；重启/应用更新后自动恢复）
- 版本号提升至 v1.0.2（versionCode 3）准备发布构建

## [1.0.1] - 2026-10-14

*提交区间：v1.0.0..v1.0.1（7 个提交）— 底栏与动效改版*

### Added

- release 构建支持正式签名
- 课程点击动效重设计、周选择面板、图标重构与流体云放行引导
- 底部导航图标果冻弹跳与课程方块级联入场动效

### Fixed

- 修复流体云剩余时间停更（倒计时改系统自绘）与「我的」页入口重构
- 修复周选择面板打开瞬间选中格上下被裁（入场透明层裁剪溢出绘制）
- 底栏改灵动岛式纸感浮岛、二级页隐藏过渡与周面板选中格错渲染修复

### Changed

- 版本号提升至 v1.0.1（versionCode 2）准备发布构建

## [1.0.0] - 2026-10-13

*首个发布版本（3 个提交，含初始提交）*

### Added

- 初始提交：纸间课表 Android 应用（MVP + 实时胶囊）
- 新增成绩查询（加权绩点）与节假日/调休标注

### Changed

- 检查更新指向实际发布仓库 Suife-yuanxing/zhijian-schedule

---

## 版本号约定

Android 侧 `versionName` 与 SemVer 对齐，`versionCode` 单调递增且与补丁号同步：

| versionName | versionCode | 发布 tag |
| --- | --- | --- |
| 1.0.0 | 1 | v1.0.0 |
| 1.0.1 | 2 | v1.0.1 |
| 1.0.2 | 3 | v1.0.2 |
| 1.0.3 | 4 | v1.0.3 |
| 1.0.4 | 5 | v1.0.4 |
| 1.0.6 | 7 | v1.0.6（v1.0.5 / versionCode 6 未发布） |
| 1.0.7 | 8 | v1.0.7 |
| 1.0.8 | 9 | v1.0.8 |
| 1.0.9 | 10 | v1.0.9 |
| 1.0.10 | 11 | v1.0.10 |
| 1.0.11 | 12 | v1.0.11 |
| 1.0.12 | 13 | v1.0.12 |
| 1.0.13 | 14 | v1.0.13 |
| 1.0.14 | 15 | v1.0.14 |
| 1.0.15 | 16 | v1.0.15 |
| 1.0.16 | 17 | v1.0.16 |
| 1.0.17 | 18 | v1.0.17 |
| 1.0.18 | 19 | v1.0.18（当前 versionName / versionCode，见 `app/build.gradle.kts`） |

发版流程见 [CONTRIBUTING.md](CONTRIBUTING.md#7-发版)。

[Unreleased]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.18...HEAD
[1.0.18]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.17...v1.0.18
[1.0.17]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.16...v1.0.17
[1.0.16]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.15...v1.0.16
[1.0.15]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.14...v1.0.15
[1.0.14]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.13...v1.0.14
[1.0.13]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.12...v1.0.13
[1.0.12]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.11...v1.0.12
[1.0.11]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.10...v1.0.11
[1.0.10]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.9...v1.0.10
[1.0.9]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.8...v1.0.9
[1.0.8]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.7...v1.0.8
[1.0.7]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.6...v1.0.7
[1.0.6]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.4...v1.0.6
[1.0.4]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.3...v1.0.4
[1.0.3]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.2...v1.0.3
[1.0.2]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.1...v1.0.2
[1.0.1]: https://github.com/Suife-yuanxing/zhijian-schedule/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/Suife-yuanxing/zhijian-schedule/releases/tag/v1.0.0
