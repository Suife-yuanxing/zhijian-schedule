# 教务 Cookie 加密持久化实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 课表成功抓取一次后把教务域与实际认证域的会话 Cookie 加密落盘，后续抓取前只补回系统缺失项。

**Architecture:** 纯逻辑（身份键、合并、过期、作用域、恢复计划）与 Android 落盘（Keystore 加密 + 原子写）、CookieManager 协调分成三层；`JwSyncManager` 在适配器请求前统一恢复，`WebViewCookieJar` 在响应时增量合并。

**Tech Stack:** Kotlin 2.2 · Hilt · kotlinx.serialization · OkHttp 4 · Android `CookieManager` · JUnit4

**设计依据：** [2026-12-07-jw-cookie-persistence-design.md](../specs/2026-12-07-jw-cookie-persistence-design.md)

---

## 文件结构

| 文件 | 职责 |
| --- | --- |
| `core/jw/cookie/JwCookieSnapshot.kt` | 纯逻辑：记录模型、身份键、合并、过期、作用域、恢复计划 |
| `core/jw/cookie/JwCookieStore.kt` | 密文落盘、读写锁、响应增量合并、WebView 补存 |
| `core/jw/cookie/JwCookieRestorer.kt` | CookieManager 读取/回填协调与 WebView 侧捕获 |
| `core/net/WebViewCookieJar.kt` | 响应 Cookie 交给 store（保持原有系统写入） |
| `core/sync/JwSyncManager.kt` | 抓取前开作用域 → 恢复 → 抓取 → 关作用域 |
| `feature/jw/JwImportViewModel.kt` | 成功抓取后补存 WebView 会话 |
| `di/AppModule.kt` | 把 store 注入 CookieJar |
| `app/src/test/.../JwCookieSnapshotTest.kt` | 纯逻辑单测 |

## Task 1：纯逻辑快照模型

**Files:** Create `app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieSnapshot.kt`

- [x] 记录模型 `JwCookieRecord`（name/value/domain/path/expiresAt/secure/httpOnly/hostOnly/savedAt/fromWebView/observedUrl）
- [x] 分组 `JwCookieGroup(group, hosts, records, savedAt)` 与 `JwCookieSnapshot(version, groups)`
- [x] `JwCookiePlan`：`toRecord`、`isDeletion`、`upsert`、`remove`、`purgeExpired`、`applyResponse`、`restorePlan`、`mergeWebView`、`hostOfUrl`、`defaultPath`、`looksLikeAuthHost`、`isAllowedHost`

## Task 2：加密存储

**Files:** Create `core/jw/cookie/JwCookieStore.kt`

- [x] 复用 `CredentialCrypto` 加解密，密文写 `noBackupFilesDir/jw-cookies.bin`
- [x] `.tmp` + rename 原子写；读失败按空快照降级
- [x] `Mutex` 串行化读改写；响应合并在 IO 协程内执行
- [x] `beginScope/endScope` 限定允许写入的 host

## Task 3：CookieManager 协调

**Files:** Create `core/jw/cookie/JwCookieRestorer.kt`

- [x] `restore(jwUrl, extraHosts)`：读分组 → 过滤过期 → 算缺失 → `setCookie` 带回调 + 超时 → `flush()`
- [x] `captureFromWebView(group, jwHost, visitedUrls)`：按访问过的 URL 取 Cookie 并补存

## Task 4：接入抓取与 WebView

**Files:** Modify `core/net/WebViewCookieJar.kt`、`core/sync/JwSyncManager.kt`、`feature/jw/JwImportViewModel.kt`、`di/AppModule.kt`

- [x] CookieJar 增加可选 store，响应后增量合并
- [x] `JwSyncManager` 在 `fetchWithRetry` 前后开合作用域，并在之前调用恢复
- [x] ViewModel 记录访问过的 HTTP(S) 页面，成功抓取后补存

## Task 5：验证

- [x] `JwCookieSnapshotTest` 覆盖 8 类纯逻辑行为
- [x] `build(mode=compile)`、`test`、`lint`、`arch_check`

## 自审

- 设计要求的「第三方域不写入」由 `beginScope` 白名单与 `isAllowedHost` 双重把关
- 设计要求的「系统现有值优先」由 `restorePlan` 的 `existingNamesByHost` 保证
- 设计要求的「WebView 多路径不猜」由 `mergeWebView` 的候选唯一性判断保证

## 执行记录（2026-12-07）

| 检查 | 结果 |
| --- | --- |
| `build(mode=compile)` | 通过（`:app:compileDebugKotlin`，exit 0） |
| 单元测试（全量） | 1135/1135 通过，含新增 `JwCookieSnapshotTest` 20 项 |
| ktlint | 0 条 |
| detekt | 0 条（新增 0） |
| 架构检查 | 通过，包结构合规，Room schema 同步 |
| 文档索引 | 通过 |

### 实施中发现并修正的真实缺陷

1. **`parentDomain` 把 `.edu.cn` 当注册域**：`jw.dgpt.edu.cn` 与 `jw.other.edu.cn` 会被判成同校，导致跨校串号。改为识别二级公共后缀，多取一段。
2. **`looksLikeAuthHost` 用主机名关键词兜底会串号**：`authserver.other.edu.cn` 含关键词却属另一所学校。改为只认同注册域。
3. **WebView 回退记录与完整记录共用身份键**：会把完整属性覆盖成猜测值。回退记录单独占键，完整记录到达时替换它。

### 未执行

- mock 教务的「抓取一次 → 杀进程 → 冷启动再抓」完整链路：**未完成**。已完成的现场是——mock 服务在 8080 启动、debug APK 构建并安装成功、应用冷启动进入课表页；随后设备（PKG110 / 3B6F6DE7EB6P9WV5）从 adb 列表掉线，无法继续点击「导入课表」并完成抓取与冷却重启验证。mock 服务已停止，不留后台进程。
- 真实学校 CAS 续期：未实测。
