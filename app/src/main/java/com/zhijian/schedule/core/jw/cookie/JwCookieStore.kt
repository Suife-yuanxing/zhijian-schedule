package com.zhijian.schedule.core.jw.cookie

import android.content.Context
import com.zhijian.schedule.core.jw.credential.CredentialCrypto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 教务会话 Cookie 的加密快照存储。
 *
 * ## 三条硬约束（与 [com.zhijian.schedule.core.jw.credential.JwCredentialStore] 同源）
 * 1. **不进备份**：文件放在 [Context.getNoBackupFilesDir]，全量备份与 `adb backup` 都不带它。
 *    Keystore 密钥本来就不出设备，密文跟着云备份走只会在新机变成解不开的字节。
 * 2. **不参与导出**：`BackupManager.exportJson()` 只导 Room 数据，本类与它无关。
 * 3. **原子写**：先写 `.tmp` 再 rename，中途被杀不会留下半截密文。
 *
 * ## 为什么要有「作用域」
 * OkHttp 的 CookieJar 是全局的：门户静态资源缓存、镜像探测、脚本下载都走同一个
 * `OkHttpClient`。不加限制的话，任何一次响应都会往快照里塞 Cookie，
 * 把无关站点的会话也持久化了。所以写入必须显式 [beginScope]——只有抓取链路
 * 会开这个作用域，且只允许当前教务域与已记录的认证域。
 */
@Singleton
class JwCookieStore
    @Inject
    constructor(
        private val crypto: CredentialCrypto,
        private val json: Json,
        @ApplicationContext context: Context,
    ) {
        private val file = File(context.noBackupFilesDir, FILE_NAME)
        private val mutex = Mutex()

        /** 当前允许写入的 (组名, 主机集合)；null = 不接收任何写入 */
        private val scope = AtomicReference<Scope?>(null)

        /** 打开写入作用域：抓取链路在请求前调用，结束后必须 [endScope] */
        fun beginScope(
            group: String,
            hosts: Collection<String>,
        ) {
            val normalized =
                hosts
                    .map { JwCookiePlan.normalizeHost(it) }
                    .filter { it.isNotEmpty() }
                    .toSet()
            if (group.isBlank() || normalized.isEmpty()) {
                scope.set(null)
                return
            }
            scope.set(Scope(group, normalized))
        }

        fun endScope() {
            scope.set(null)
        }

        /**
         * 把一次 OkHttp 响应里的 Cookie 合并进快照。
         *
         * 不在作用域内、或响应主机不属于作用域时**直接返回**——这是「第三方域不进快照」
         * 的执行点，不是可选的优化。
         *
         * 任何失败都吞掉：Cookie 持久化是附加能力，不能让它拖垮抓取。
         */
        suspend fun recordResponse(
            url: String,
            cookies: List<Cookie>,
        ) {
            val active = scope.get() ?: return
            if (cookies.isEmpty()) return
            val host = JwCookiePlan.hostOfUrl(url) ?: return
            if (!JwCookiePlan.isAllowedHost(host, active.hosts)) return
            val now = System.currentTimeMillis()
            runCatching {
                withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val snapshot = readLocked() ?: JwCookieSnapshot()
                        val group =
                            snapshot.groups.firstOrNull { it.group == active.group }
                                ?: JwCookieGroup(group = active.group, hosts = active.hosts.toList())
                        val merged =
                            JwCookiePlan.applyResponse(group.records, cookies, now)
                        val updatedGroup =
                            group.copy(
                                hosts = (group.hosts + active.hosts).distinct(),
                                records = merged,
                                savedAt = now,
                            )
                        writeLocked(snapshot.withGroup(updatedGroup))
                    }
                }
            }
        }

        /**
         * WebView 观测到的会话补存。
         *
         * @param group 教务配置的组名（教务主机）
         * @param observedUrl 页面地址
         * @param cookieHeader `CookieManager.getCookie(observedUrl)` 的原始返回
         */
        suspend fun mergeFromWebView(
            group: String,
            observedUrl: String,
            cookieHeader: String?,
        ) {
            if (group.isBlank()) return
            val pairs = JwCookiePlan.parseCookieHeader(cookieHeader)
            if (pairs.isEmpty()) return
            val now = System.currentTimeMillis()
            runCatching {
                withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val snapshot = readLocked() ?: JwCookieSnapshot()
                        val existing = snapshot.groups.firstOrNull { it.group == group }
                        var records = existing?.records.orEmpty()
                        pairs.forEach { (name, value) ->
                            records =
                                JwCookiePlan.mergeWebView(
                                    records = records,
                                    name = name,
                                    value = value,
                                    observedUrl = observedUrl,
                                    now = now,
                                )
                        }
                        val host = JwCookiePlan.hostOfUrl(observedUrl)
                        // 必须基于已有分组 copy，不能重建：重建会把 lastKeepAliveAttemptAt
                        // 和将来新增的字段一起重置成默认值，表现为「每轮巡检都当成从没保活过」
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
                        writeLocked(snapshot.withGroup(updatedGroup))
                    }
                }
            }
        }

        /**
         * 读出一个分组的可恢复记录；已过期项在这里就被剔掉。
         *
         * 读盘失败、密文损坏、JSON 不合法一律按「没有快照」处理——
         * 上层继续用系统 CookieManager 的现有会话，用户看到的是正常的登录页。
         */
        internal suspend fun load(
            group: String,
            now: Long = System.currentTimeMillis(),
        ): JwCookieGroup? =
            withContext(Dispatchers.IO) {
                runCatching {
                    mutex.withLock {
                        readLocked()
                            ?.groups
                            ?.firstOrNull { it.group == JwCookiePlan.normalizeHost(group) }
                            ?.let { it.copy(records = JwCookiePlan.purgeExpired(it.records, now)) }
                    }
                }.getOrNull()
            }

        /**
         * 记一次保活尝试。
         *
         * ## 为什么要写盘
         * 只放内存的话，进程被杀 + Worker 重排后，明确失败的保活会被每小时重跑一次。
         * 写进快照后节流跨重启有效。
         *
         * 没有快照时**不新建分组**：没有会话就没有保活对象，凭空造一个空分组
         * 会让触发判断误以为「有快照可用」。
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

        /** 清空全部快照（换号 / 排障用；当前不挂 UI） */
        suspend fun clear() {
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    runCatching { file.delete() }
                    runCatching { tempFile().delete() }
                }
            }
        }

        private fun readLocked(): JwCookieSnapshot? {
            if (!file.isFile) return null
            val sealed = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
            val plain = crypto.decrypt(sealed) ?: return null
            val snapshot = runCatching { json.decodeFromString<JwCookieSnapshot>(plain) }.getOrNull() ?: return null
            // 版本不认识就别按新格式硬解：宁可当作「没存过」，也不能把字段错位当有效会话
            if (snapshot.version != JwCookieSnapshot.VERSION) return null
            return snapshot
        }

        private fun writeLocked(snapshot: JwCookieSnapshot): Boolean =
            runCatching {
                val sealed = crypto.encrypt(json.encodeToString(snapshot)) ?: return@runCatching false
                file.parentFile?.mkdirs()
                val temp = tempFile()
                temp.writeText(sealed, Charsets.UTF_8)
                if (!temp.renameTo(file)) {
                    file.delete()
                    temp.renameTo(file)
                }
                true
            }.getOrDefault(false)

        private fun tempFile(): File = File(file.parentFile, FILE_NAME + ".tmp")

        private data class Scope(
            val group: String,
            val hosts: Set<String>,
        )

        private companion object {
            const val FILE_NAME = "jw-cookies.bin"
        }
    }

/** 同组替换、异组追加；组名统一规范化，避免 `jw.x.edu.cn` 与 `jw.x.edu.cn.` 分成两份 */
internal fun JwCookieSnapshot.withGroup(group: JwCookieGroup): JwCookieSnapshot {
    val key = JwCookiePlan.normalizeHost(group.group)
    val rest = groups.filterNot { JwCookiePlan.normalizeHost(it.group) == key }
    return copy(groups = rest + group.copy(group = key))
}
