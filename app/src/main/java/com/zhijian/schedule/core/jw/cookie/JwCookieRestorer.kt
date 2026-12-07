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
 * 「刚登录完，一切换页面又要求登录」。所以只补系统当前没有的名字。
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
                val existing = existingNamesByHost(manager, snapshot.records, allowed)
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
         * 收集一次成功抓取后 WebView 侧的会话。
         *
         * 只读 [visitedUrls] 里实际访问过的地址——不遍历 CookieManager 的全部内容，
         * 也不碰用户访问过的其他站点。
         */
        suspend fun captureFromWebView(
            jwUrl: String,
            visitedUrls: Collection<String>,
        ) {
            val group = JwCookiePlan.hostOfUrl(jwUrl) ?: return
            val manager = CookieManager.getInstance()
            visitedUrls
                .asSequence()
                .mapNotNull { it.trim().takeIf(String::isNotBlank) }
                .filter { it.startsWith("http", ignoreCase = true) }
                .distinct()
                .forEach { url ->
                    val host = JwCookiePlan.hostOfUrl(url) ?: return@forEach
                    val inScope =
                        host == group ||
                            JwCookiePlan.looksLikeAuthHost(host, group)
                    if (!inScope) return@forEach
                    val header = runCatching { manager.getCookie(url) }.getOrNull() ?: return@forEach
                    store.mergeFromWebView(group = group, observedUrl = url, cookieHeader = header)
                }
        }

        /**
         * 每个允许主机上系统已有的 Cookie 名字：恢复时用来跳过「更新的系统值」。
         *
         * 必须按**每条记录自己的 path** 去问 `CookieManager`：只问 `https://host/`
         * 看不到 `Path=/jsxsd` 这类子路径 Cookie，会误判成缺失，进而用旧快照
         * 覆盖用户刚登录得到的新值——正是设计要避免的事。
         */
        private fun existingNamesByHost(
            manager: CookieManager,
            records: Collection<JwCookieRecord>,
            hosts: Collection<String>,
        ): Map<String, Set<String>> =
            hosts.associateWith { host ->
                val paths =
                    records
                        .filter { it.host == host }
                        .map { it.path }
                        .distinct()
                        .ifEmpty { listOf(JwCookieRecord.DEFAULT_PATH) }
                paths
                    .flatMap { path ->
                        val header =
                            runCatching { manager.getCookie("https://" + host + path) }
                                .getOrNull()
                                ?: runCatching { manager.getCookie("http://" + host + path) }.getOrNull()
                        JwCookiePlan.parseCookieHeader(header).map { it.first }
                    }.toSet()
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
