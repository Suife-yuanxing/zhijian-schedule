package com.zhijian.schedule.core.jw.cookie

/**
 * WebView 侧 Cookie 采集的纯逻辑：按路径探测、多重集扣减、按 (主机, 路径) 合并。
 *
 * 从 [JwCookiePlan] 拆出来只为让两个对象的职责各自单一（也避开 detekt 的对象函数数阈值）。
 *
 * 东莞职院真机取证（2026-12-29）：
 * - `jw.dgpt.edu.cn` 同时有 `Path=/` 与 `Path=/jsxsd` 两条 `JSESSIONID`；
 * - `authserver.dgpt.edu.cn` 的 `route` / `JSESSIONID` / `CASTGC` 在 `Path=/authserver`，
 *   而 `MULTIFACTOR_BROWSER_FINGERPRINT` / `happyVoyage` / locale 在 `Path=/`。
 *
 * `CookieManager.getCookie(url)` 只返回 `name=value`，不告诉路径。因此由
 * [JwCookieRestorer] 从 `/` 开始逐级探测，用 [extraPairs] 扣掉浅层已经见过的项，
 * 剩下的就是该路径新增的 Cookie，再由 [mergeHostCookies] 按精确路径并入快照。
 */
internal object JwCookieWebViewPlan {
    /**
     * 把「在 [path] 这一路径探测到的额外 Cookie」并进快照。
     *
     * 同路径已有完整 OkHttp 记录时只更新值，属性原样保留（并用 [JwCookiePlan.upsert]
     * 顺手清掉同目标的回退记录）；只有回退记录时更新它的值；都没有才新建回退记录。
     */
    fun mergeHostCookies(
        records: List<JwCookieRecord>,
        host: String,
        path: String,
        pairs: List<Pair<String, String>>,
        observedUrl: String,
        now: Long,
    ): List<JwCookieRecord> {
        if (pairs.isEmpty()) return records
        val normalizedHost = JwCookiePlan.normalizeHost(host)
        val normalizedPath = path.ifBlank { JwCookieRecord.DEFAULT_PATH }
        var result = records
        pairs.forEach { (name, value) ->
            if (name.isBlank()) return@forEach
            // 旧版本按页面 URL 猜出的路径往往偏深（例如把 Path=/authserver 的 CASTGC
            // 记成 /authserver/reAuthCheck）。现在在更浅的真实路径上又看到同一个
            // name=value，就把同值的更深回退记录清掉，避免恢复时同一 Cookie 被写两份。
            val stale =
                result.filter {
                    it.fromWebView &&
                        it.name == name &&
                        it.host == normalizedHost &&
                        it.value == value &&
                        isDeeper(it.path, normalizedPath)
                }
            if (stale.isNotEmpty()) {
                val staleKeys = stale.map { it.key }.toSet()
                result = result.filterNot { it.key in staleKeys }
            }
            val matching =
                result.filter {
                    it.name == name && it.host == normalizedHost && it.path == normalizedPath
                }
            val full = matching.firstOrNull { !it.fromWebView }
            result =
                when {
                    full != null -> JwCookiePlan.upsert(result, listOf(full.copy(value = value, savedAt = now)))
                    matching.isNotEmpty() -> {
                        val key = matching.first().key
                        result.map { if (it.key == key) it.copy(value = value, savedAt = now) else it }
                    }
                    else -> {
                        val fallback =
                            JwCookieRecord(
                                name = name,
                                value = value,
                                domain = normalizedHost,
                                path = normalizedPath,
                                expiresAt = null,
                                secure = observedUrl.startsWith("https", ignoreCase = true),
                                httpOnly = false,
                                hostOnly = true,
                                savedAt = now,
                                fromWebView = true,
                                observedUrl = observedUrl,
                            )
                        JwCookiePlan.upsert(result, listOf(fallback))
                    }
                }
        }
        return result
    }

    /** [candidate] 是不是 [base] 之下严格更深的路径（`/jsxsd` 比 `/` 深，`/authserver/reAuthCheck` 比 `/authserver` 深） */
    private fun isDeeper(
        candidate: String,
        base: String,
    ): Boolean {
        if (candidate == base) return false
        val prefix = if (base == "/") "/" else base.trimEnd('/') + "/"
        return candidate.startsWith(prefix)
    }

    /**
     * 多重集差：`probePairs` 里多出来的 `name=value`。
     *
     * 用计数而不是集合：同名同值的两条 Cookie 可能分别属于 `/` 与 `/jsxsd`，
     * 删掉基准里那一条后，深路径多出来的那一条仍要被认出来。
     */
    fun extraPairs(
        probePairs: List<Pair<String, String>>,
        baselinePairs: List<Pair<String, String>>,
    ): List<Pair<String, String>> {
        if (probePairs.isEmpty()) return emptyList()
        val counts = HashMap<String, Int>()
        baselinePairs.forEach { pair ->
            val key = pairKey(pair)
            counts[key] = (counts[key] ?: 0) + 1
        }
        val extras = mutableListOf<Pair<String, String>>()
        probePairs.forEach { pair ->
            val key = pairKey(pair)
            val left = counts[key] ?: 0
            if (left > 0) {
                counts[key] = left - 1
            } else {
                extras += pair
            }
        }
        return extras
    }

    /**
     * 一次页面访问沿途该探测的路径：从根 `/` 到该 URL 的每一级目录与完整路径。
     *
     * 从浅到深探测才能把路径 Cookie 归到最浅的生效位置：
     * `https://jw.dgpt.edu.cn/jsxsd/xskb/xskb_list.do` → `/`、`/jsxsd`、`/jsxsd/xskb`、完整路径。
     */
    fun probePaths(url: String): List<String> {
        val path = JwCookiePlan.pathOfUrl(url)
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return listOf(JwCookieRecord.DEFAULT_PATH)
        val out = LinkedHashSet<String>()
        out += JwCookieRecord.DEFAULT_PATH
        var acc = ""
        segments.forEach { segment ->
            acc += "/$segment"
            out += acc
        }
        return out.toList()
    }

    /** Cookie 路径的上一级：`/jsxsd` → `/`；`/authserver/login` → `/authserver`；`/` 没有上一级 */
    fun parentPath(path: String): String? {
        val normalized = path.ifBlank { JwCookieRecord.DEFAULT_PATH }
        if (normalized == JwCookieRecord.DEFAULT_PATH) return null
        val trimmed = normalized.trimEnd('/')
        val cut = trimmed.lastIndexOf('/')
        return if (cut <= 0) JwCookieRecord.DEFAULT_PATH else trimmed.substring(0, cut)
    }

    /**
     * 系统在某一层**自己拥有**的 Cookie 名字：数量比上一级多出来的那些。
     *
     * 不能只看「按该路径请求时返回了哪些名字」：`getCookie("https://host/jsxsd")`
     * 会把 `Path=/` 的同名 Cookie 一起带出来，于是 `/jsxsd` 自己那条缺失时也会被
     * 误判成已存在，恢复计划就把真正需要补的那条跳过了。
     */
    fun namesScopedAtPath(
        pathHeader: String?,
        parentHeader: String?,
    ): Set<String> {
        val here = nameCounts(pathHeader)
        if (here.isEmpty()) return emptySet()
        val parent = nameCounts(parentHeader)
        return here
            .filter { (name, count) -> count > (parent[name] ?: 0) }
            .keys
    }

    private fun nameCounts(header: String?): Map<String, Int> {
        val counts = HashMap<String, Int>()
        JwCookiePlan.parseCookieHeader(header).forEach { pair ->
            counts[pair.first] = (counts[pair.first] ?: 0) + 1
        }
        return counts
    }

    private fun pairKey(pair: Pair<String, String>): String = pair.first + "\u0000" + pair.second
}
