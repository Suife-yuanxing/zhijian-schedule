# 教务 Cookie 加密持久化设计

- 日期：2026-12-07
- 状态：设计已确认，待实施计划
- 范围：原生教务适配器的 HTTP 重放会话；不改变脚本注入取数模型

## 1. 目标与边界

用户在教务 WebView 登录并成功抓取一次课表后，应用保存本次会话所需的 Cookie。之后手动抓取或 WorkManager 自动同步时，即使应用进程曾被终止，也先尝试恢复会话，减少重复登录。

保存范围包括当前教务域，以及该次登录、抓取或 SSO 恢复实际经过的统一认证域。教务域 Cookie 用于直接重放课表请求，统一认证域 Cookie（例如 `CASTGC`）用于现有 `JwSessionRecovery` 的免密续期。

本功能只保存和恢复客户端会话，不延长学校服务端的会话有效期。服务端拒绝会话后，仍走现有 SSO 恢复、失败通知和重新登录流程。

### 必须保持不变

- WebView 登录与 OkHttp HTTP 重放的主线不变。
- `CookieManager` 仍是 WebView 与 OkHttp 的实时共享层。
- 脚本注入取数、课表解析、预览、合并和自动应用流程不变。
- 下载专用 OkHttpClient 继续隔离，不读取教务 Cookie。
- 不新增账号云同步，不上传 Cookie，不自动重放登录 POST，不绕过验证码或风控。

### 本次不做

- 不新增多账号模型或 WebView 多数据目录。
- 不新增设置页开关、Cookie 查看器或“退出所有网站”入口。
- 不改变“清除记住的账号密码”的语义；该操作仍只清除密码凭据。
- 不把 Cookie 纳入 Room、课表 JSON 导出或系统备份。
- 不引入 EncryptedSharedPreferences、Room 表或其他新依赖。

## 2. 现状依据

- `core/net/WebViewCookieJar.kt` 已把 OkHttp 响应 Cookie 写入系统 `CookieManager` 并调用 `flush()`，但应用没有自己的加密快照。
- `core/sync/JwSyncManager.kt` 是手动预抓取、手动正式抓取和自动同步共用的抓取入口，适合在请求前统一恢复会话。
- `core/jw/JwSessionRecovery.kt` 已能沿统一认证 GET 链恢复教务会话，并依赖共享 CookieJar 保存新票据。
- `core/jw/credential/CredentialCrypto.kt` 已提供 Android Keystore AES-GCM 加解密，可直接复用。
- `core/jw/credential/JwCredentialStore.kt` 已确立 `noBackupFilesDir`、密文文件、临时文件加 rename 的本地敏感信息存储模式。

只增强 `CookieManager.flush()` 不足以覆盖无过期时间的会话 Cookie；仅保存 `CookieManager.getCookie()` 返回的 `name=value` 又会丢失 OkHttp 能取得的属性。因此采用独立快照，并对两种来源分别记录能力边界。

## 3. 方案比较与选择

| 方案 | 优点 | 缺点 | 结论 |
| --- | --- | --- | --- |
| 只增强系统 CookieManager 落盘 | 改动最少 | 会话 Cookie 跨进程保存不可控，没有应用侧恢复机制 | 不采用 |
| 只保存 getCookie 字符串 | 实现简单 | 无 domain/path/expires 等属性，恢复容易失真 | 不采用 |
| 独立加密快照，OkHttp 完整记录加 WebView 补存 | 可覆盖 HTTP 重放与登录页会话，安全边界清晰 | 需要合并、过期和恢复协调 | 采用 |

## 4. 组件与职责

### 4.1 JwCookieStore

新增教务 Cookie 快照存储，职责仅限于：

- 保存带版本的快照记录。
- 串行化读取、合并和写回。
- 复用 `CredentialCrypto` 加密与解密。
- 在 `noBackupFilesDir/jw-cookies.bin` 原子写入密文。
- 解密、反序列化或写盘失败时向调用方返回失败或空快照，不抛出到抓取主流程。

存储不暴露 Cookie 明文 StateFlow，不提供日志摘要，也不被 `BackupManager` 引用。

### 4.2 快照纯逻辑

将 Cookie 身份、合并、过期、作用域筛选和恢复决策写成不依赖 Android 的纯逻辑，便于 JVM 单测。

OkHttp 来源记录至少保留：

- `name`、`value`
- `domain`、`path`
- `expiresAt`，会话 Cookie 允许为空
- `secure`、`httpOnly`、`hostOnly`
- `savedAt`

WebView 来源只能确认 `name=value` 和观测到的页面 URL。无法确认的 `expires/secure/httpOnly/domain/path` 不伪造为已知事实；需要记录来源和观测 URL，以便恢复时采用保守的 host-only 语义，路径只能按观测 URL 的默认路径规则推导，不能宣称还原了原始 Path。

同一 Cookie 的身份键为 `name + domain + path`。WebView 补存时，只有“同名、适用于观测 URL 的 OkHttp 记录唯一”才允许更新该记录的值与保存时间并保留完整属性；存在多个同名不同域或路径的候选时不得猜测，只能保留独立的 WebView 回退记录。后续取得唯一匹配的 OkHttp 完整记录后，用完整记录替换对应回退记录。

### 4.3 WebViewCookieJar

保留现有系统 CookieManager 读写行为，并增加：

- `saveFromResponse()` 把 OkHttp 的完整 Cookie 同步合并进快照，但写入前必须确认响应 URL 属于当前教务配置或本次 SSO 重放链；门户静态资源缓存经过的第三方域不进入快照。
- `Max-Age=0`、已经过期的 `Expires` 或已经过期的 OkHttp Cookie 表示删除，不得作为有效快照继续保存。
- 普通响应没有重新发送某个 Cookie，不表示删除该 Cookie。
- 快照失败不影响系统 CookieManager 写入和本次网络响应。

### 4.4 教务抓取入口

`JwSyncManager` 在适配器发起请求前执行会话恢复：

1. 读取当前 `jwUrl` 对应的快照分组。
2. 过滤本地明确过期项。
3. 只选择该教务域与分组内记录的统一认证域。
4. 读取系统 CookieManager 当前已有的 Cookie，现有值优先；同一请求 URL 下系统若已出现某个名称，就不再补入该名称的旧快照，避免制造同名 Cookie 竞争。
5. 只补回系统缺失项，等待必要的 `setCookie` 回调完成。
6. 恢复失败或超时后仍可按系统现有会话抓取，最终错误分类保持原状。

预抓取、正式抓取与自动同步共用此入口，避免三条链路各自实现恢复。

### 4.5 WebView 成功抓取后的补存

首次课表抓取成功后，补存当前教务页和本次实际经过的统一认证页的会话 Cookie。导航过程中只记录实际访问过的 HTTP(S) 页面，不枚举、不读取无关网站。

WebView 补存发生在成功抓取之后，避免把仅访问登录页、尚未形成可用教务会话的状态当成一次成功快照。

## 5. 数据流

### 5.1 首次登录与抓取

```text
WebView 登录 / 统一认证跳转
        ↓
系统 CookieManager 形成实时会话
        ↓
OkHttp 抓取课表
        ↓
WebViewCookieJar 写系统 Cookie + 合并完整 Cookie 到加密快照
        ↓
课表抓取成功
        ↓
补存教务页与实际认证页的 WebView 会话 Cookie
```

### 5.2 冷启动后的抓取

```text
手动抓取或 WorkManager 自动同步
        ↓
读取并解密当前教务配置的快照
        ↓
过滤过期项与无关域
        ↓
只补回 CookieManager 当前缺失的 Cookie
        ↓
适配器按原逻辑抓取；新 Set-Cookie 再更新快照
```

## 6. 作用域与换校

- 快照按教务配置分组，恢复时以当前 `jwUrl` 为入口。
- 当前教务域和该分组内实际记录的统一认证域才允许恢复。
- 不因两个学校共用某个 Cookie 名称就互相复用。
- 切换学校时，不将旧学校分组注入新学校请求；新学校成功抓取后形成自己的分组。
- 同一分组的新账号成功抓取后，覆盖该分组旧账号的会话快照，避免旧会话与新登录并存。

## 7. 失效、删除与降级

- 本地清理明确过期的 Cookie。
- 服务端通过 `Max-Age=0` 或过期 `Expires` 删除 Cookie 时，同步删除快照记录，防止下次恢复复活。
- 抓取返回 `NeedsLogin` 时不清空整个分组；统一认证票据可能仍能用于后续恢复。
- 新账号成功抓取后替换同分组旧会话。
- 解密失败、密文损坏或读盘失败按无快照处理，继续使用系统 CookieManager。
- 写盘失败不影响本次抓取，只在内存中保留当次系统会话。
- 恢复 Cookie 的回调失败或超时不得让 WorkManager 无限等待；可继续按系统现有会话尝试，最终走原有错误分类。
- Cookie 值、完整密文和可还原明文的诊断内容不得进入日志。

## 8. 并发与原子性

- 预抓取、手动抓取和自动同步共享同一快照存储。
- “读取—合并—写回”必须由同一把锁串行执行，防止后完成的旧读覆盖新 Cookie。
- 每次写入先写 `.tmp`，成功后再替换正式密文文件。
- 同名不同路径的 Cookie 不互相覆盖。
- 恢复和文件 IO 在后台线程执行；主线程只承担必要的 CookieManager 回调协调。
- 恢复过程中系统实时 Cookie 优先，禁止旧快照无条件覆盖新登录。

## 9. 安全与隐私

- 密钥继续使用 Android Keystore，不可导出，不要求额外指纹或锁屏确认。
- 密文放在 `noBackupFilesDir`，不参与 Android 备份或 adb 备份。
- 不参与 `BackupManager.exportJson()`。
- 下载客户端不共享此 CookieJar。
- 不读取或保存与本次教务、统一认证无关的网站 Cookie。
- 不新增网络发送通道，不把 Cookie 交给脚本桥或远端脚本仓库。
- WebView 对属性的观测能力有限，设计不声称能还原浏览器完整 Cookie 数据库。

## 10. 测试与验收

### 10.1 JVM 单测

- 完整 OkHttp Cookie 属性序列化与反序列化。
- 会话 Cookie 的可空过期时间。
- 相同身份键合并、同名不同路径隔离。
- `Max-Age=0`、过期 `Expires` 和本地过期过滤。
- WebView 补存更新值时不破坏已有完整属性。
- 系统实时 Cookie 优先于快照。
- 跨学校、未记录认证域和无关域不恢复。
- 损坏密文或非法 JSON 按空快照降级。

### 10.2 mock 教务真实链路

1. 登录并成功抓取课表一次。
2. 保持 mock 教务服务运行，只强制停止并冷启动 App。
3. 不重新打开登录页，再次触发抓取。
4. 预期仍返回课表而非登录页。

追加三项回归：

- Cookie 轮换后，新值覆盖旧值。
- 服务端删除 Cookie 后，快照不得在下次恢复复活。
- 服务端使会话失效后，仍按现有流程提示登录或走 SSO 恢复。

### 10.3 安全检查

- 密文文件不包含原始 Cookie 值。
- 文件位于不备份目录。
- 课表 JSON 导出不包含 Cookie。
- 日志不包含 Cookie 值。

### 10.4 项目门禁

实施完成后执行：编译、单元测试、ktlint、detekt、架构检查和文档索引检查。

mock 只能证明客户端持久化与恢复链路，不能证明所有学校的服务端会话都长期有效。真实学校 CAS 续期若未实测，交付时必须标为未验证。

## 11. 完成标准

- 成功抓取一次后形成加密快照。
- 应用进程终止后的下一次抓取能尝试恢复教务与已记录认证域会话。
- 系统现有 Cookie 不被旧快照覆盖。
- 删除和过期 Cookie 不被快照复活。
- 快照损坏、写盘失败或恢复超时不会阻断原有抓取和重新登录流程。
- Cookie 不进备份、导出、日志或第三方网络通道。
- 自动化检查通过；真实设备至少完成 mock 的进程终止后恢复链路。
