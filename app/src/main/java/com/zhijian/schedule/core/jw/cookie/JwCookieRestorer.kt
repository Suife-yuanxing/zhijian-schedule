package com.zhijian.schedule.core.jw.cookie

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * 会话恢复：把快照里的 Cookie 补回系统 `CookieManager`，并收集 WebView 侧的会话。
 *
 * ## 为什么恢复要挑「缺失项」而不是整份写回
 * `CookieManager` 是 WebView 与 OkHttp 的实时共享层。用户刚在 WebView 里重新登录过，
 * 系统里的会话比快照新。整份写回等于用旧会话覆盖新会话，用户会看到
 * 「刚登录完，一切换页面又要求登录」。所以只补系统当前没有的项。
 *
 * ## 为什么判重必须精确到路径
 * 东莞职院真机实测：教务域同时有 `Path=/` 与 `Path=/jsxsd` 两个 `JSESSIONID`，
 * 统一认证域也有自己的 `JSESSIONID`。只按主机 + 名字判重时，只要 `/` 上有一条，
 * 就会把 `/jsxsd` 那条当成「系统已有」而跳过，抓取仍然落到登录页。
 * 现在按 (主机, 路径) 分别判断，并用「该路径返回的名字数比上一级多出来的部分」
 * 识别系统真正拥有的路径 Cookie（见 [JwCookiePlan.namesScopedAtPath]）。
 *
 * ## 为什么带超时
 * `setCookie` 的回调由 Chromium 内部线程驱动，个别机型在页面销毁边缘会不回调。
 * 恢复是抓取的前置步骤，不能因为一个不回调的写入把 WorkManager 挂死，
 * 所以给整轮恢复一个预算，超时后按「尽力而为」继续抓取。
 */
@Singleton
class JwCookieRestorer
    @Inject
    constructor(
        private val store: JwCookieStore,
    ) {
        /**
         * 按教务地址恢复会话。
         *
         * @param jwUrl 用户配置的教务入口（组名与首个允许主机都来自它）
         * @return 本组允许写入/恢复的主机集合；空集表示没有快照或读盘失败，
         *   调用方据此仍可用「教务主机」这一个安全默认值继续抓取
         */
        suspend fun restore(jwUrl: String): Set<String> =
            withContext(Dispatchers.IO) {
                val group = JwCookiePlan.hostOfUrl(jwUrl) ?: return@withContext emptySet()
                val snapshot = store.load(group) ?: return@withContext setOf(group)
                val allowed = (snapshot.hosts + group).distinct()
                if (snapshot.records.isEmpty()) return@withContext allowed.toSet()
                val now = System.currentTimeMillis()
                val manager = CookieManager.getInstance()
                val existing = existingNamesByPath(manager, snapshot.records)
                val plan = JwCookiePlan.restorePlan(snapshot.records, allowed, existing, now)
                plan.forEach { record ->
                    // secure 属性只影响「能不能带」，恢复时必须用协议一致的目标地址：
                    // 把 secure Cookie 写到 http:// 下，Chromium 会直接丢弃。
                    val scheme = if (record.secure) "https://" else "http://"
                    val target = scheme + record.host + record.path
                    val line = record.toSetCookieLine()
                    withTimeoutOrNull(JwCookiePlan.RESTORE_CALLBACK_TIMEOUT_MS) {
                        suspendCancellableCoroutine { cont ->
                            manager.setCookie(target, line) { cont.resume(it) }
                        }
                    }
                }
                manager.flush()
                allowed.toSet()
            }

        /**
         * 收集一次登录成功或抓取成功后 WebView 侧的会话。
         *
         * 只读本组教务域与同校认证域（[JwCookiePlan.looksLikeAuthHost]），不碰其他站点。
         * 对每个主机按 `/` → 一级目录 → 更深目录的顺序探测 `CookieManager.getCookie`，
         * 用 [JwCookiePlan.extraPairs] 扣掉浅层已经见过的 `name=value`，剩下的按探测路径
         * 交给 [JwCookieStore.mergeObserved] 落进快照。这样 `/jsxsd`、`/authserver`
         * 这类路径 Cookie 不会因为根路径上存在同名 Cookie 而被漏掉。
         */
        suspend fun captureFromWebView(
            jwUrl: String,
            visitedUrls: Collection<String>,
        ) {
            val group = JwCookiePlan.hostOfUrl(jwUrl) ?: return
            val visited =
                visitedUrls
                    .map { it.trim() }
                    .filter { it.startsWith("http", ignoreCase = true) }
                    .distinct()
            val hosts = LinkedHashSet<String>()
            hosts += group
            visited.forEach { url ->
                val host = JwCookiePlan.hostOfUrl(url) ?: return@forEach
                if (host == group || JwCookiePlan.looksLikeAuthHost(host, group)) hosts += host
            }
            // 快照里已经记过的认证域也一起刷新：本次页面没经过统一认证（会话仍有效）
            // 时也要把它的 Cookie 重新观测一遍，才能把旧版本猜错路径的回退记录清掉。
            val snapshot = runCatching { store.load(group) }.getOrNull()
            snapshot
                ?.hosts
                .orEmpty()
                .filter { JwCookiePlan.looksLikeAuthHost(it, group) }
                .forEach { hosts += it }
            val manager = CookieManager.getInstance()
            val now = System.currentTimeMillis()
            for (host in hosts) {
                val paths = LinkedHashSet<String>()
                paths += JwCookieRecord.DEFAULT_PATH
                visited
                    .filter { JwCookiePlan.hostOfUrl(it) == host }
                    .forEach { paths += JwCookieWebViewPlan.probePaths(it) }
                snapshot
                    ?.records
                    .orEmpty()
                    .filter { it.host == host }
                    // 旧记录里可能是一条偏深的猜测路径（如 /authserver/reAuthCheck），
                    // 连它的每一级上级路径一起探测，才能先在 /authserver 看到 CASTGC 并归位
                    .forEach { record -> paths += JwCookieWebViewPlan.probePaths("https://$host${record.path}") }
                val ordered =
                    paths.sortedWith(
                        compareBy<String> { it.count { c -> c == '/' } }.thenBy { it.length },
                    )
                var baseline = emptyList<Pair<String, String>>()
                for (path in ordered) {
                    val url = "https://$host$path"
                    val header = runCatching { manager.getCookie(url) }.getOrNull() ?: continue
                    val pairs = JwCookiePlan.parseCookieHeader(header)
                    val extras = JwCookieWebViewPlan.extraPairs(pairs, baseline)
                    if (extras.isNotEmpty()) {
                        store.mergeObserved(
                            group = group,
                            host = host,
                            path = path,
                            pairs = extras,
                            observedUrl = url,
                            now = now,
                        )
                    }
                    baseline = baseline + extras
                }
            }
        }

        /**
         * 每个 (主机, 路径) 上系统自己拥有的 Cookie 名字。
         *
         * 对同一主机分别取该路径与上一级路径的 `getCookie` 结果，数量差就是该路径
         * 新增的 Cookie（同名不同路径也能分辨）。上一级为 null（即 `/`）时全部算根路径。
         */
        private fun existingNamesByPath(
            manager: CookieManager,
            records: Collection<JwCookieRecord>,
        ): Map<String, Set<String>> {
            val cache = HashMap<String, String?>()

            fun headerOf(
                host: String,
                path: String,
            ): String? {
                val key = JwCookiePlan.pathKey(host, path)
                if (cache.containsKey(key)) return cache[key]
                val header = runCatching { manager.getCookie("https://$host$path") }.getOrNull()
                cache[key] = header
                return header
            }
            val out = HashMap<String, Set<String>>()
            records
                .map { it.host to it.path }
                .distinct()
                .forEach { (host, path) ->
                    val parent = JwCookieWebViewPlan.parentPath(path)
                    out[JwCookiePlan.pathKey(host, path)] =
                        JwCookieWebViewPlan.namesScopedAtPath(
                            pathHeader = headerOf(host, path),
                            parentHeader = parent?.let { headerOf(host, it) },
                        )
                }
            return out
        }

        /** 记录 → `Set-Cookie` 行；会话 Cookie 不写 Expires/Max-Age */
        private fun JwCookieRecord.toSetCookieLine(): String {
            val parts = mutableListOf("$name=$value", "Path=$path")
            if (!hostOnly) parts += "Domain=$domain"
            expiresAt?.let {
                val seconds = (it - System.currentTimeMillis()) / MILLIS_PER_SECOND
                parts += "Max-Age=" + seconds.coerceAtLeast(0)
            }
            if (secure) parts += "Secure"
            if (httpOnly) parts += "HttpOnly"
            return parts.joinToString("; ")
        }

        private companion object {
            /** 毫秒 → 秒：`Max-Age` 的单位 */
            const val MILLIS_PER_SECOND = 1000L
        }
    }
