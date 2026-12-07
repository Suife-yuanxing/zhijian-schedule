# 教务会话主动保活实施计划

> **给执行者：** 本计划按 `docs/specs/2026-12-07-jw-session-keepalive-design.md` 逐条落地。
> 每个任务都可独立编译、独立测试、可单独提交；不要一次改完再跑测试。

**目标：** 在教务会话接近失效前，由应用主动发一次只读课表请求，争取让学校服务端刷新会话有效期。

**架构：** 纯逻辑判断（`JwKeepAlivePolicy`）与执行（`JwSyncManager.keepAlive`）分离；`JwKeepAliveWorker` 每小时唤醒但默认只读本地，满足条件才发网络请求。与既有每日同步共用同一把会话互斥锁，并在拿到锁后重新判断条件。

**技术栈：** Kotlin、Hilt、WorkManager、OkHttp、kotlinx.serialization、JUnit4。

---

## 文件结构

**新建：**

| 文件 | 职责 |
| --- | --- |
| `app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicy.kt` | 纯逻辑：判断此刻是否需要保活，不碰 Android、不读写文件 |
| `app/src/main/java/com/zhijian/schedule/core/sync/JwKeepAliveWorker.kt` | 每小时 Worker：读设置与快照，条件满足时调 `JwSyncManager.keepAlive` |
| `app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt` | 策略单测 |

**修改：**

| 文件 | 改动 |
| --- | --- |
| `core/jw/cookie/JwCookieSnapshot.kt` | `JwCookieGroup` 增 `lastKeepAliveAttemptAt: Long = 0` |
| `core/jw/cookie/JwCookieStore.kt` | 增 `markKeepAliveAttempt(group, at)`；`recordResponse` / `mergeFromWebView` 保留新字段 |
| `core/sync/JwSyncManager.kt` | 增会话互斥锁、`keepAlive()`、`persistLastKeepAliveAttempt()` |
| `core/sync/SyncScheduler.kt` | 增 `enableKeepAlive()` / `disableKeepAlive()` |
| `core/sync/JwSyncWorker.kt` | 记录正常同步活动（用 `savedAt` 覆盖即可，无需改动；见任务 3 说明） |
| `ZhiJianApp.kt` | 冷启动同时恢复保活排程 |
| `feature/jw/JwImportViewModel.kt` | 自动同步开关同时管两类排程 |
| `docs/README.md` | 索引新增本文档 |

**不新建：** 保活专用网络接口、通知通道、Room 表、设置项开关、日志埋点。

---

## Task 1：`JwCookieGroup` 增字段并保证读写不丢

**Files:**
- Modify: `app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieSnapshot.kt:66-73`
- Modify: `app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieStore.kt:113-156`
- Test: `app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt`

**背景：** `JwCookieStore.mergeFromWebView` 现在用 `JwCookieGroup(...)` **重建**分组对象
（`JwCookieStore.kt:146-151`），不是 `copy()`。新增字段后这里会把保活时间重置成默认值，
每轮巡检都当成「从没保活过」。这是本任务必须一起修掉的真实缺陷。

- [ ] **Step 1: 写失败测试**

新建 `app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt`：

```kotlin
package com.zhijian.schedule.core.jw.cookie

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** 保活字段的序列化与保留：旧快照读得进、合并时不丢 */
class JwKeepAlivePolicyTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun oldSnapshotWithoutKeepAliveFieldReadsAsZero() {
        val text = """{"version":1,"groups":[{"group":"jw.dgpt.edu.cn","hosts":["jw.dgpt.edu.cn"]}]}"""
        val snapshot = json.decodeFromString<JwCookieSnapshot>(text)
        assertEquals(0L, snapshot.groups.single().lastKeepAliveAttemptAt)
    }

    @Test
    fun keepAliveAttemptSurvivesSerialization() {
        val group = JwCookieGroup(group = "jw.dgpt.edu.cn", lastKeepAliveAttemptAt = 1_700_000_000_000L)
        val round = json.decodeFromString<JwCookieSnapshot>(json.encodeToString(JwCookieSnapshot(groups = listOf(group))))
        assertEquals(1_700_000_000_000L, round.groups.single().lastKeepAliveAttemptAt)
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

```
mcp__zhijian__test classes=["com.zhijian.schedule.core.jw.cookie.JwKeepAlivePolicyTest"]
```

预期：编译失败，`unresolved reference: lastKeepAliveAttemptAt`。

- [ ] **Step 3: 加字段并改成 copy**

`JwCookieSnapshot.kt` 的 `JwCookieGroup` 改成：

```kotlin
/** 一个教务配置下的会话快照：[group] 是教务地址的主机，[hosts] 是允许恢复的主机集合 */
@Serializable
internal data class JwCookieGroup(
    val group: String,
    val hosts: List<String> = emptyList(),
    val records: List<JwCookieRecord> = emptyList(),
    val savedAt: Long = 0L,
    /**
     * 上次保活尝试时间，仅用于节流。
     * 默认 0 让旧快照（没有这个字段）按「从未保活」读取，版本号不用升。
     */
    val lastKeepAliveAttemptAt: Long = 0L,
)
```

`JwCookieStore.mergeFromWebView` 里那段重建改成基于既有分组 copy：

```kotlin
val base = existing ?: JwCookieGroup(group = group)
val hosts =
    if (host != null && JwCookiePlan.looksLikeAuthHost(host, group)) {
        (base.hosts + host).distinct()
    } else {
        base.hosts.ifEmpty { listOf(group) }
    }
val updatedGroup =
    base.copy(
        hosts = hosts,
        records = JwCookiePlan.purgeExpired(records, now),
        savedAt = now,
    )
```

`recordResponse` 里的 `group.copy(...)` 已经是 copy，无需改动——顺带确认它没有显式重建。

- [ ] **Step 4: 跑测试确认通过**

```
mcp__zhijian__test classes=["com.zhijian.schedule.core.jw.cookie.JwKeepAlivePolicyTest"]
```

预期：2 tests passed。

- [ ] **Step 5: 提交**

```powershell
git add -- app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieSnapshot.kt `
  app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieStore.kt `
  app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt
git commit -m "feat(jw): 会话快照记录上次保活时间"
```

---

## Task 2：`JwCookieStore.markKeepAliveAttempt`

**Files:**
- Modify: `app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieStore.kt`（在 `load` 之后新增方法）
- Test: `app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt`（加用例）

**说明：** 节流时间必须落在快照里，不能只放内存——后台进程被杀后重排，内存值就丢了，
明确失败的保活会被每小时重跑一次，正是设计 §6 要防的事。

- [ ] **Step 1: 写失败测试**

在 `JwKeepAlivePolicyTest` 追加（纯逻辑层面先钉住 `JwCookieGroup` 的更新语义）：

```kotlin
@Test
fun markingAttemptKeepsRecordsAndHosts() {
    val group =
        JwCookieGroup(
            group = "jw.dgpt.edu.cn",
            hosts = listOf("jw.dgpt.edu.cn", "authserver.dgpt.edu.cn"),
            records = listOf(JwCookieRecord(name = "JSESSIONID", value = "v", domain = "jw.dgpt.edu.cn")),
            savedAt = 100L,
        )
    val marked = group.copy(lastKeepAliveAttemptAt = 200L)
    assertEquals(group.records, marked.records)
    assertEquals(group.hosts, marked.hosts)
    assertEquals(100L, marked.savedAt)
    assertEquals(200L, marked.lastKeepAliveAttemptAt)
}
```

- [ ] **Step 2: 跑测试确认失败**

预期：编译失败（`JwCookieRecord` 的 `internal` 可见性没问题，但 `JwCookieGroup` 未加字段前也会失败；
本任务在 Task 1 之后执行，此时应能编译，测试应当**通过**）。

若此时直接通过，说明 Task 1 已覆盖数据语义，本任务只补落盘入口。

- [ ] **Step 3: 实现落盘入口**

在 `JwCookieStore` 的 `load()` 之后加：

```kotlin
/**
 * 记一次保活尝试。
 *
 * ## 为什么要写盘
 * 只放内存的话，进程被杀 + Worker 重排后，明确失败的保活会被每小时重跑一次。
 * 写进快照后 throttle 跨重启有效。
 *
 * 失败一律吞掉：保活节流不该影响抓取或保存会话本身。
 */
suspend fun markKeepAliveAttempt(
    group: String,
    at: Long = System.currentTimeMillis(),
) {
    val key = JwCookiePlan.normalizeHost(group)
    if (key.isEmpty()) return
    runCatching {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val snapshot = readLocked() ?: return@withLock
                val existing = snapshot.groups.firstOrNull { it.group == key } ?: return@withLock
                writeLocked(snapshot.withGroup(existing.copy(lastKeepAliveAttemptAt = at)))
            }
        }
    }
}
```

注意：`readLocked()` 返回 null（没有快照）时**不新建分组**——没有会话就没有保活对象，
凭空造一个空分组会让策略误判「有快照可用」。

- [ ] **Step 4: 编译**

```
mcp__zhijian__build mode=compile
```

预期：`BUILD SUCCESSFUL`。

- [ ] **Step 5: 提交**

```powershell
git add -- app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwCookieStore.kt `
  app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt
git commit -m "feat(jw): 会话快照支持记录保活尝试时间"
```

---

## Task 3：`JwKeepAlivePolicy` 纯逻辑

**Files:**
- Create: `app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicy.kt`
- Test: `app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt`

**决策摘要（对应设计 §4）：**

| 情况 | 判据 |
| --- | --- |
| 持久 Cookie | 最早 `expiresAt` 进入「到期前 6 小时」 |
| 会话 Cookie（无过期） | 距最近活动满 6 小时 |
| 最近活动 | `max(lastSyncTime, group.savedAt, group.lastKeepAliveAttemptAt)` |
| 节流 | 距 `lastKeepAliveAttemptAt` 不足 30 分钟不重复尝试 |
| 无快照 / 全过期 / 记录为空 | 不触发 |

- [ ] **Step 1: 写失败测试**

在 `JwKeepAlivePolicyTest` 追加（保留 Task 1、2 的用例）：

```kotlin
private val hour = 3_600_000L
private val now = 1_700_000_000_000L
private val host = "jw.dgpt.edu.cn"

private fun record(
    name: String = "JSESSIONID",
    expiresAt: Long? = null,
    savedAt: Long = 0L,
) = JwCookieRecord(name = name, value = "v", domain = host, expiresAt = expiresAt, savedAt = savedAt)

private fun group(
    records: List<JwCookieRecord> = listOf(record()),
    savedAt: Long = now,
    lastKeepAliveAttemptAt: Long = 0L,
) = JwCookieGroup(
    group = host,
    hosts = listOf(host),
    records = records,
    savedAt = savedAt,
    lastKeepAliveAttemptAt = lastKeepAliveAttemptAt,
)

@Test
fun noSnapshotDoesNotTrigger() {
    assertFalse(JwKeepAlivePolicy.isDue(group = null, lastSyncTime = 0L, now = now))
}

@Test
fun emptyRecordsDoesNotTrigger() {
    assertFalse(JwKeepAlivePolicy.isDue(group(records = emptyList()), lastSyncTime = 0L, now = now))
}

@Test
fun allExpiredDoesNotTrigger() {
    val expired = listOf(record(expiresAt = now - hour))
    assertFalse(JwKeepAlivePolicy.isDue(group(records = expired), lastSyncTime = 0L, now = now))
}

@Test
fun persistentCookieOutsideWindowDoesNotTrigger() {
    val far = listOf(record(expiresAt = now + 12 * hour))
    assertFalse(JwKeepAlivePolicy.isDue(group(records = far), lastSyncTime = 0L, now = now))
}

@Test
fun persistentCookieInsideWindowTriggers() {
    val soon = listOf(record(expiresAt = now + 2 * hour))
    assertTrue(JwKeepAlivePolicy.isDue(group(records = soon), lastSyncTime = 0L, now = now))
}

@Test
fun earliestExpiryWins() {
    val records =
        listOf(
            record(name = "a", expiresAt = now + 20 * hour),
            record(name = "b", expiresAt = now + 1 * hour),
        )
    assertTrue(JwKeepAlivePolicy.isDue(group(records = records), lastSyncTime = 0L, now = now))
}

@Test
fun recentSyncSuppressesPersistentWindow() {
    val soon = listOf(record(expiresAt = now + 2 * hour))
    assertFalse(
        JwKeepAlivePolicy.isDue(group(records = soon), lastSyncTime = now - hour, now = now),
    )
}

@Test
fun sessionCookieBeforeSixHoursDoesNotTrigger() {
    assertFalse(
        JwKeepAlivePolicy.isDue(group(), lastSyncTime = now - 3 * hour, now = now),
    )
}

@Test
fun sessionCookieAfterSixHoursTriggers() {
    assertTrue(
        JwKeepAlivePolicy.isDue(group(), lastSyncTime = now - 7 * hour, now = now),
    )
}

@Test
fun recentSnapshotSaveSuppressesSessionCookie() {
    assertTrue(
        JwKeepAlivePolicy.isDue(group(savedAt = now - 7 * hour), lastSyncTime = 0L, now = now),
    )
    assertFalse(
        JwKeepAlivePolicy.isDue(group(savedAt = now - hour), lastSyncTime = 0L, now = now),
    )
}

@Test
fun recentAttemptThrottlesEvenInsideWindow() {
    val soon = listOf(record(expiresAt = now + 2 * hour))
    assertFalse(
        JwKeepAlivePolicy.isDue(
            group(records = soon, lastKeepAliveAttemptAt = now - 10 * 60_000L),
            lastSyncTime = 0L,
            now = now,
        ),
    )
}
```

- [ ] **Step 2: 跑测试确认失败**

预期：编译失败，`unresolved reference: JwKeepAlivePolicy`。

- [ ] **Step 3: 实现策略**

新建 `JwKeepAlivePolicy.kt`：

```kotlin
package com.zhijian.schedule.core.jw.cookie

/**
 * 保活触发规则（设计 §4）：只做判断，不碰 Android、不读写文件、不发请求。
 *
 * ## 两套口径为什么必须并存
 * 持久 Cookie 有 `Expires`，可以在本地算出「快到期了」；会话 Cookie 没有过期时间，
 * 真实失效时刻只存在学校服务端，客户端唯一能做的是「按固定周期用一次」。
 * 用一套规则覆盖两者，要么对会话 Cookie 永不保活，要么对持久 Cookie 狂发请求。
 */
internal object JwKeepAlivePolicy {
    /** 到期前多久进入保活窗口 */
    const val EXPIRY_WINDOW_MS = 6 * 60 * 60 * 1000L

    /** 无过期时间的会话 Cookie 保活间隔 */
    const val SESSION_INTERVAL_MS = 6 * 60 * 60 * 1000L

    /**
     * 两次保活尝试之间的最小间隔。
     *
     * 明确失败的保活不该每小时重跑一次；这个值只挡「刚试过」，
     * 不改变窗口与周期判据本身。
     */
    const val RETRY_INTERVAL_MS = 30 * 60 * 1000L

    /**
     * 此刻是否需要保活。
     *
     * @param group 教务分组的快照；null = 没有快照（读盘失败 / 从未保存）
     * @param lastSyncTime 上次**成功同步**时间，来自设置；0 = 从未同步
     * @param now 当前时间
     */
    fun isDue(
        group: JwCookieGroup?,
        lastSyncTime: Long,
        now: Long,
    ): Boolean {
        if (group == null) return false
        val alive = JwCookiePlan.purgeExpired(group.records, now)
        if (alive.isEmpty()) return false

        val lastAttempt = group.lastKeepAliveAttemptAt
        if (lastAttempt > 0 && now - lastAttempt < RETRY_INTERVAL_MS) return false

        val lastActivity = maxOf(lastSyncTime, group.savedAt, lastAttempt)

        val earliestExpiry = alive.mapNotNull { it.expiresAt }.minOrNull()
        return if (earliestExpiry != null) {
            // 持久 Cookie：进入到期前窗口才动，且窗口内已有活动就不再打扰学校
            val inWindow = earliestExpiry - now <= EXPIRY_WINDOW_MS
            inWindow && (lastActivity <= earliestExpiry - EXPIRY_WINDOW_MS || lastActivity <= now - RETRY_INTERVAL_MS)
        } else {
            // 会话 Cookie：按最近活动时间算固定周期
            now - lastActivity >= SESSION_INTERVAL_MS
        }
    }
}
```

注释里写清「窗口内已有活动就不打扰」，因为真实语义是：
若上次活动已经晚于「窗口开始时间」，说明窗口内已被使用过一次。

- [ ] **Step 4: 跑测试确认通过**

```
mcp__zhijian__test classes=["com.zhijian.schedule.core.jw.cookie.JwKeepAlivePolicyTest"]
```

预期：全部通过。若有 `recentSyncSuppressesPersistentWindow` 之类用例失败，先核对
`lastActivity` 的比较方向，不要为了让测试变绿放宽判据。

- [ ] **Step 5: 提交**

```powershell
git add -- app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicy.kt `
  app/src/test/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicyTest.kt
git commit -m "feat(jw): 保活触发策略"
```

---

## Task 4：`JwSyncManager` 会话互斥锁与保活入口

**Files:**
- Modify: `app/src/main/java/com/zhijian/schedule/core/sync/JwSyncManager.kt`

**说明：** 保活与正常同步都会恢复 Cookie、都会访问学校。设计 §6 要求共用一把锁，
并且**拿到锁后重新判断条件**——等待期间每日同步可能已经成功，这次就不该再请求。

- [ ] **Step 1: 加互斥锁并包住现有抓取**

在 `JwSyncManager` 类体内加：

```kotlin
/**
 * 会话级互斥：保活与正常同步都恢复 Cookie、都访问学校。
 * 并发执行会同时写 `CookieManager`、同时占用学校会话配额。
 */
private val sessionMutex = Mutex()
```

把 `fetchWithSession` 整体包进 `sessionMutex.withLock { ... }`：

```kotlin
private suspend fun fetchWithSession(
    adapter: JwAdapter,
    url: String,
    totalWeeks: Int,
): JwFetchResult =
    sessionMutex.withLock {
        val host = JwCookiePlan.hostOfUrl(url)
        var scoped = false
        if (host != null) {
            val recordedHosts = runCatching { cookieRestorer.restore(url) }.getOrDefault(emptySet())
            cookieStore.beginScope(group = host, hosts = recordedHosts + host)
            scoped = true
        }
        try {
            fetchWithRetry(adapter, url, totalWeeks)
        } finally {
            if (scoped) cookieStore.endScope()
        }
    }
```

- [ ] **Step 2: 加保活入口**

在 `persistWebViewSession` 之前加：

```kotlin
/**
 * 主动保活（设计 §5.3）：只让学校看见「这个会话还在用」，不改课表。
 *
 * ## 为什么拿到锁后还要再判断一次
 * 等锁的时间里，每日同步或用户手动抓取可能已经成功——那本身就是一次活动。
 * 不再判断就会多打一次注定的重复请求。
 *
 * ## 为什么丢弃课程结果
 * 保活不是同步：写 Room、跑 Diff、发通知都会让「保持登录」变成一次数据变更，
 * 用户会在毫不知情的时候收到课表变更提示。
 *
 * @return true = 确实发出了请求（无论学校回什么）
 */
suspend fun keepAlive(now: Long = System.currentTimeMillis()): Boolean {
    val settings = settingsStore.settings.first()
    if (!settings.autoSyncEnabled || settings.jwUrl.isBlank()) return false
    val url = settings.jwUrl
    val host = JwCookiePlan.hostOfUrl(url) ?: return false
    val adapter = JwAdapterRegistry.forUrl(url) ?: return false
    val group = runCatching { cookieStore.load(host, now) }.getOrNull()
    if (!JwKeepAlivePolicy.isDue(group, settings.lastSyncTime, now)) return false

    val totalWeeks = repository.activeTimetable.first()?.totalWeeks ?: DEFAULT_TOTAL_WEEKS
    val fired =
        sessionMutex.withLock {
            // 临界区内重新读取：等锁期间状态可能已经变了
            val fresh = settingsStore.settings.first()
            val freshGroup = runCatching { cookieStore.load(host, now) }.getOrNull()
            if (!JwKeepAlivePolicy.isDue(freshGroup, fresh.lastSyncTime, now)) return@withLock false
            cookieStore.markKeepAliveAttempt(host, now)
            var scoped = false
            val recordedHosts = runCatching { cookieRestorer.restore(url) }.getOrDefault(emptySet())
            if (recordedHosts.isNotEmpty() || cookieRestorer.hasSnapshot(url)) {
                cookieStore.beginScope(group = host, hosts = recordedHosts + host)
                scoped = true
            }
            try {
                // 结果直接丢弃：保活只关心「学校是否还认这个会话」
                adapter.fetchSchedule(client, url, totalWeeks)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: JwException) {
                true
            } catch (e: IOException) {
                true
            } finally {
                if (scoped) cookieStore.endScope()
            }
        }
    return fired
}
```

`hasSnapshot` 需要新增到 `JwCookieRestorer`：返回 `cookieStore.load(group) != null`。
若不想加方法，可改成「`recordedHosts` 非空就开作用域，否则只开教务主机」：

```kotlin
cookieStore.beginScope(group = host, hosts = recordedHosts + host)
scoped = true
```

这种做法更简单，与 `fetchWithSession` 完全一致，**推荐用这一版**，不新增 `hasSnapshot`。

- [ ] **Step 3: 补常量**

在 `private companion object` 里加：

```kotlin
/** 课表还没建过时给适配器的兜底周数，与 fetchPreview 保持一致 */
const val DEFAULT_TOTAL_WEEKS = 20
```

并把 `fetchPreview` 里那行 `?: 20` 换成 `?: DEFAULT_TOTAL_WEEKS`，避免两处数字走散。

- [ ] **Step 4: 编译**

```
mcp__zhijian__build mode=compile
```

预期：`BUILD SUCCESSFUL`。若报 `JwKeepAlivePolicy` 不可见，确认它是 `internal`
且同在 `core.jw.cookie` 包内的 `JwCookieGroup` 同包可见性——跨包使用需要放宽为 public，
本计划允许把 `JwKeepAlivePolicy` 与其参数类型一起放宽，并在提交信息里说明。

- [ ] **Step 5: 提交**

```powershell
git add -- app/src/main/java/com/zhijian/schedule/core/sync/JwSyncManager.kt `
  app/src/main/java/com/zhijian/schedule/core/jw/cookie/JwKeepAlivePolicy.kt
git commit -m "feat(jw): 同步层增加会话保活入口与会话互斥锁"
```

---

## Task 5：`JwKeepAliveWorker`

**Files:**
- Create: `app/src/main/java/com/zhijian/schedule/core/sync/JwKeepAliveWorker.kt`

**说明（对应设计 §7 与 §9.2）：**

| 结果 | 行为 |
| --- | --- |
| 不需要保活 | `Result.success()`，不发请求 |
| 成功发起 | `Result.success()` |
| 网络异常 | 有限重试（`MAX_ATTEMPTS`），最终 `Result.failure()`，**不通知** |
| `NeedsLogin` | `Result.success()`，不重试、不通知 |
| 其他 | `Result.success()` |

- [ ] **Step 1: 写 Worker**

```kotlin
package com.zhijian.schedule.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * 教务会话主动保活巡检（设计 §5.2）。
 *
 * ## 为什么每小时唤醒却很少发请求
 * 到期判断全在本地完成：没有进入窗口、没有满周期、刚试过，都直接返回。
 * 用周期任务而不是「按到期时间排一次性任务」，是因为 Cookie 会轮换、会被删除，
 * 一次性任务的目标时间会过期，而周期巡检每一轮都重新按最新快照算。
 *
 * ## 为什么全程不通知
 * 保活是后台维护，用户没有发起动作，也不产生课表变更。
 * 真正需要用户介入的登录失效，仍由每日同步的现有通知负责。
 */
@HiltWorker
class JwKeepAliveWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val syncManager: JwSyncManager,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result =
            runCatching { syncManager.keepAlive() }
                .fold(
                    onSuccess = { Result.success() },
                    onFailure = { error ->
                        // 只有网络类失败值得重试；登录失效、解析失败重试也还是同样的结果
                        val network = error is java.io.IOException || error is com.zhijian.schedule.core.jw.JwException.NetworkFailed
                        if (network && runAttemptCount < MAX_ATTEMPTS) {
                            Result.retry()
                        } else {
                            Result.success()
                        }
                    },
                )

        companion object {
            /** 与每日同步一致的三次上限；再多就是在学校 WAF 上反复撞墙 */
            const val MAX_ATTEMPTS = 3
            const val UNIQUE_KEEPALIVE = "jw_session_keepalive"
        }
    }
```

`keepAlive()` 内部已吞掉适配器异常，这里的分支主要覆盖「抛到外层」的意外，
不能因为意外异常让 WorkManager 把任务打成永久失败。

- [ ] **Step 2: 编译**

```
mcp__zhijian__build mode=compile
```

预期：`BUILD SUCCESSFUL`。

- [ ] **Step 3: 提交**

```powershell
git add -- app/src/main/java/com/zhijian/schedule/core/sync/JwKeepAliveWorker.kt
git commit -m "feat(jw): 新增会话保活巡检 Worker"
```

---

## Task 6：排程接入

**Files:**
- Modify: `app/src/main/java/com/zhijian/schedule/core/sync/SyncScheduler.kt`
- Modify: `app/src/main/java/com/zhijian/schedule/ZhiJianApp.kt:79-83`
- Modify: `app/src/main/java/com/zhijian/schedule/feature/jw/JwImportViewModel.kt:784-790`

**说明（设计 §5.1）：** 打开自动同步时两类一起排，关闭时两类一起取消，冷启动恢复两类。
老用户升级后不需要重新开关——`ZhiJianApp` 已有 `autoSyncEnabled` 分支，加上一行即可。

- [ ] **Step 1: `SyncScheduler` 加两个方法**

```kotlin
/**
 * 会话保活巡检：每小时本地判断一次，条件满足才发一次只读请求。
 *
 * 由于没有任何网络约束，`NetworkType.CONNECTED` 仍然要有——
 * 没有网络时保活必然失败，让它等网络比立刻失败重试更省电。
 */
fun enableKeepAlive() {
    val request =
        PeriodicWorkRequestBuilder<JwKeepAliveWorker>(1, TimeUnit.HOURS)
            .setConstraints(networkConstraints)
            .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        JwKeepAliveWorker.UNIQUE_KEEPALIVE,
        ExistingPeriodicWorkPolicy.UPDATE,
        request,
    )
}

fun disableKeepAlive() {
    WorkManager.getInstance(context).cancelUniqueWork(JwKeepAliveWorker.UNIQUE_KEEPALIVE)
}
```

- [ ] **Step 2: 冷启动同时恢复**

`ZhiJianApp.kt:80-83` 改成：

```kotlin
if (settings.autoSyncEnabled && settings.jwUrl.isNotBlank()) {
    syncScheduler.enableDaily()
    syncScheduler.enableKeepAlive()
    syncScheduler.runCatchUpIfNeeded(settings.lastSyncTime)
}
```

- [ ] **Step 3: 开关同时管两类**

`JwImportViewModel.setAutoSync` 改成：

```kotlin
fun setAutoSync(enabled: Boolean) {
    autoSyncEnabled = enabled
    viewModelScope.launch {
        settingsStore.setAutoSync(enabled)
        if (enabled) {
            scheduler.enableDaily()
            scheduler.enableKeepAlive()
        } else {
            scheduler.disableDaily()
            scheduler.disableKeepAlive()
        }
    }
}
```

- [ ] **Step 4: 编译**

```
mcp__zhijian__build mode=compile
```

预期：`BUILD SUCCESSFUL`。

- [ ] **Step 5: 提交**

```powershell
git add -- app/src/main/java/com/zhijian/schedule/core/sync/SyncScheduler.kt `
  app/src/main/java/com/zhijian/schedule/ZhiJianApp.kt `
  app/src/main/java/com/zhijian/schedule/feature/jw/JwImportViewModel.kt
git commit -m "feat(jw): 自动同步开关与冷启动管理保活排程"
```

---

## Task 7：文档与全量验证

**Files:**
- Modify: `docs/README.md`（索引）
- Modify: `docs/specs/2026-12-07-jw-session-keepalive-design.md:4`（状态改为已实现）

- [ ] **Step 1: 更新索引与状态**

`docs/README.md` 在 Cookie 持久化条目附近加本文档链接；
设计文档状态行改为「已实现，待真机验证」。

- [ ] **Step 2: 跑全部项目门禁**

```
mcp__zhijian__build mode=compile
mcp__zhijian__test
mcp__zhijian__lint
mcp__zhijian__arch_check
mcp__zhijian__docs_check
```

预期：编译成功；单测全绿（基线 1135 + 本次新增）；ktlint/detekt 零命中；
架构检查通过；文档索引完整。

- [ ] **Step 3: 记录真机验证结果（能做就做）**

```
mcp__zhijian__mock_jw action=start
mcp__zhijian__device action=install
mcp__zhijian__mock_jw action=status
```

真机步骤与预期：

1. 打开自动同步并成功抓取一次（快照落盘）。
2. 用 `adb shell` 强制触发一次保活 Worker：
   `adb shell cmd jobscheduler run -f com.zhijian.schedule.debug <jobId>`，
   或在系统设置里用「应用 → 强制运行」调试入口。
3. mock 服务端日志应看到**一次**课表请求。
4. 再触发一次，30 分钟节流内应**没有**新请求。

如果设备不可用或 mock 无法被学校端会话逻辑覆盖，**明确标注未验证**，
不要把「代码写完」写成「功能可用」。

- [ ] **Step 4: 提交**

```powershell
git add -- docs/README.md docs/specs/2026-12-07-jw-session-keepalive-design.md `
  docs/plans/2026-12-07-jw-session-keepalive.md
git commit -m "docs(jw): 保活实施计划与验证记录"
```

---

## 自查清单

**设计覆盖：**

| 设计条款 | 对应任务 |
| --- | --- |
| §4.1 持久 Cookie 窗口 | Task 3 |
| §4.2 会话 Cookie 周期 | Task 3 |
| §4.3 不触发情况 | Task 3 |
| §5.1 排程 | Task 6 |
| §5.2 Worker | Task 5 |
| §5.3 同步层入口 | Task 4 |
| §5.4 快照字段 | Task 1、2 |
| §6 并发与节流 | Task 3、4 |
| §7 失败与降级 | Task 5 |
| §8 安全与隐私 | 全程不加日志、不加通道 |
| §9 测试 | Task 1-7 |

**明确不做：**

- 不新增保活专用网络接口（复用适配器只读抓取）。
- 不加保活 UI 开关（跟随自动同步）。
- 不加保活日志（设计 §8）。
- 不升快照版本号（新字段有默认值）。

**已知限制（必须写进最终报告）：**

- mock 无法证明学校会延长服务端会话。
- WorkManager 执行时间受休眠与厂商策略影响，不精确。

---

## 实施记录（2026-12-07）

### 实际落地与计划的差异

| 项 | 计划 | 实际 | 原因 |
| --- | --- | --- | --- |
| 保活入口结构 | 单个 `keepAlive()` 方法 | 拆成 `keepAlive` / `keepAliveTarget` / `recheckAndFire` / `fireReadOnly` + `KeepAliveTarget` | detekt `ReturnCount`：单方法里 5 个 return 超限；拆分后语义更清楚，也避免临界区内重复解析 |
| 保活作用域 | 计划里曾考虑新增 `hasSnapshot` | 直接 `beginScope(group, recordedHosts + host)` | 与既有 `fetchWithSession` 完全一致，不多加 API |
| 测试数量 | 策略用例约 11 条 | 14 条（含 2 条序列化 + 1 条字段保留） | 把「旧快照兼容」「字段不被重建丢」也钉住 |

### 实施中发现并修正的真实缺陷

`JwCookieStore.mergeFromWebView` 原来用 `JwCookieGroup(...)` **重建**分组对象而不是 `copy()`。
新增 `lastKeepAliveAttemptAt` 后，这个写法会让每次 WebView 补存都把保活时间重置为 0，
表现为「每轮巡检都以为从没保活过」，节流彻底失效。已在 Task 1 一并改成基于 `base.copy()`。

### 验证结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 编译 | `build(mode=compile)` | 成功，8.4s / 8s |
| 策略单测 | `test(classes=JwKeepAlivePolicyTest)` | 14/14 通过 |
| 全量单测 | `test` | 1156/1156 通过，60s |
| ktlint + detekt | `lint` | 0 条 / 0 条 |
| 架构检查 | `arch_check` | 通过，310 文件，Room schema 同步 |
| 文档检查 | `docs_check` | 通过，索引完整 |

### 真机 mock 验证（PKG110 / 3B6F6DE7EB6P9WV5，2026-12-07 18:34-18:52）

**已实际验证：**

| 项 | 证据 |
| --- | --- |
| 两类巡检都按周期排上 | `dumpsys jobscheduler` 同时列出 `JwSyncWorker`（TIME=+2h59m）与 `JwKeepAliveWorker`（TIME=+58m） |
| 保活巡检真的会执行 | 执行历史里出现 `START: #JwKeepAliveWorker` → `STOP: app called jobFinished`，每次 20-30ms |
| 无快照时不发请求 | 快照未生成期间巡检照常执行；当时用临时计数端点观察，课表请求数未增加（该端点已随 mock 还原一并撤回） |
| 刚抓取后不重复请求 | 抓取后冷启动，巡检执行；当时临时计数显示仍为 1（仅手动抓取那次），该端点已撤回 |
| 快照确实落盘 | 抓取成功后 `/data/data/.../no_backup/jw-cookies.bin` 生成 512 字节 |
| 开关与排程联动 | 打开「每日自动同步」后两个 job 同时出现 |

**未验证项（明确标注）：**

- **「条件满足时发出保活请求」未在真机观察到。** 该条件要求「上次活动早于窗口起点」，
  而抓取本身就会刷新活动时间，所以必须等真实时间窗。本轮用的是 `am force-stop` + 重启，
  WorkManager 的 `UPDATE` 策略把周期任务首次执行重排到 58 分钟后，本轮的观察窗口内不会执行。
  因此本轮无法区分「判断正确拦截」与「巡检还没跑」——两者都可解释计数不变，
  不能拿它当作「判断生效」的证据。
- **学校是否延长服务端会话未验证，也无法由 mock 证明。** mock 只能证明客户端按条件发了请求，
  不能证明真实教务在收到请求后刷新了会话有效期。
- **WorkManager 时机不精确**：每小时巡检受休眠与厂商省电策略影响，实际执行可能延迟。

**HyperOS 限制：** `cmd jobscheduler run -f <pkg> <jobId>` 被系统拒绝（`Could not find job`），
无法手动强制触发 Worker，所以真机验证只能依赖自然排程。

### 真实学校 Cookie 真机验证（PKG110 / 3B6F6DE7EB6P9WV5，2026-12-07 19:14-19:27）

用真实教务（`https://jw.dgpt.edu.cn/jsxsd/`，强智 jsxsd）完成一次真实登录与抓取后，
对保活链路做了端到端验证。

**真实快照的实际形态（诊断日志实录）：**

```
snapshot group=jw.dgpt.edu.cn hosts=[jw.dgpt.edu.cn, authserver.dgpt.edu.cn] records=9
  expiries=[name:null, JSESSIONID:null, SERVERID:null, route:null, JSESSIONID:null,
            CASTGC:null, ...CookieLocaleResolver.LOCALE:null, MULTIFACTOR_BROWSER_FINGERPRINT:null,
            happyVoyage:null]
```

- 教务域与统一认证域（`authserver.dgpt.edu.cn`）都进了同一组作用域，共 9 条 Cookie；
- **所有记录的 `expiresAt` 都是 `null`**——真实学校下发的是纯会话 Cookie
  （本机侧独立核对也确认 `JSESSIONID` / `SERVERID` 均无 `Expires`）。
  这正好落在设计 §4.2 的判据上：真实场景走「满 6 小时」周期，而不是到期前窗口。

**已实际验证的三条行为：**

| 行为 | 证据 |
| --- | --- |
| 真实快照能落盘 | `jw-cookies.bin` 4160 字节；`jw-credential.bin` 同时写入，说明是真实登录产生的快照 |
| 条件满足时**真的发出请求** | 推进到 16.1 小时后：`isDue=true` → `recheck isDue=true` → `FIRING url=https://jw.dgpt.edu.cn/jsxsd/`；随后快照被写入，`lastAttempt` 落盘 |
| 节流生效，刚保活过不再请求 | 距上次尝试约 1.6 分钟时：`isDue=false`，Worker 直接 `Result.success()`，无 `FIRING` |
| 真实抓取可用 | 抓到 58 门真实课程、学期「2026-2027学年第一学期」、作息 12 节 |

**验证手段与其边界：**

- 触发「条件满足」用的是**临时诊断改动**（在诊断入口把 `now` 推进、加诊断日志、
  启动时排一次性保活任务），验证后已全部撤回；撤回后 `git diff` 为空，
  工作区与已提交版本完全一致。
- 因此可以确认：**产品代码路径**在条件满足时会发出请求、在节流内不会重复请求。
  一次性排程与时钟推进只是把「等到 6 小时后」压缩进验证窗口，不改变判定逻辑。

**仍未验证（无法由客户端证明）：**

- **学校是否因这次请求延长了服务端会话有效期**：这只能在真实使用中观察
  （例如隔天不重新登录仍能抓到课表）。mock 与本轮验证都只能证明请求已按条件发出。
- **WorkManager 时机不精确**：每小时巡检受休眠与厂商省电策略影响，实际执行可能延迟。

**环境限制记录：**

- 设备走蜂窝网络时，学校云防护返回 502（判定为校外访问）；本次验证在设备能访问
  学校源站的网络条件下完成。
- HyperOS 拒绝 `cmd jobscheduler run -f <pkg> <jobId>`（`Could not find job`），
  无法从外部强制触发 Worker。

### mock 工具：验证期间的临时改动已撤回

验证过程中曾在 `tools/mock-jw/server.mjs` 临时加过两样东西（课表接口下发带 `Max-Age`
的持久 Cookie、`/mock-stats` 请求计数端点），用来观察「保活有没有真的发请求」。

按用户要求，**这些改动已全部撤回**，`tools/mock-jw/server.mjs` 恢复原样：
mock 仍然只下发无过期时间的会话 Cookie，也不提供请求计数端点。

mock 阶段的缺口后来由上面的「真实学校 Cookie 真机验证」补齐，也就是说
「条件满足时发出保活请求」与「节流内不重复请求」两条都已在真机上观察到，
不再只有单测覆盖。目前仍缺的只有一条：学校是否真的延长了服务端会话有效期，
那只能在真实使用中观察。
