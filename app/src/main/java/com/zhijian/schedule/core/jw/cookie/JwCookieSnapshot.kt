package com.zhijian.schedule.core.jw.cookie

import kotlinx.serialization.Serializable
import okhttp3.Cookie

/**
 * 一条教务会话 Cookie 的快照记录。
 *
 * ## 为什么不用 `CookieManager.getCookie()` 的字符串
 * 那个接口只回 `name=value`，拿不到 `domain/path/expires/secure/httpOnly`。
 * 跨进程恢复时缺了这些属性，同一名字的 Cookie 会被写回错误的作用域，
 * 表现为「看起来恢复了、但抓取仍然落到登录页」。
 *
 * ## 两个来源的能力不同，必须分开记
 * OkHttp 的 [Cookie] 属性齐全；WebView 只能确认名字、值和观测到的页面地址，
 * 所以 WebView 来源的记录用 [fromWebView] 标记，恢复时按保守的 host-only 处理，
 * 不把猜出来的属性当成事实。
 *
 * @param observedUrl WebView 来源才有值：这条 Cookie 是在哪个页面观测到的
 */
@Serializable
internal data class JwCookieRecord(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = DEFAULT_PATH,
    /** null = 会话 Cookie（没有 Expires / Max-Age），不是「已过期」 */
    val expiresAt: Long? = null,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val hostOnly: Boolean = true,
    val savedAt: Long = 0L,
    val fromWebView: Boolean = false,
    val observedUrl: String = "",
) {
    /**
     * 身份键：同名不同域或不同路径是三条不同的 Cookie，不能互相覆盖。
     *
     * ## 为什么 WebView 回退记录要单独占一个键
     * 回退记录的 domain/path 是按观测 URL 推出来的，可能与某条完整记录**恰好相同**。
     * 若共用身份键，那次「不猜」的补存反而会把完整属性覆盖成猜测值——
     * 恰好是设计要防的事。加上来源标记后两者共存，等完整记录再到达时由
     * [JwCookiePlan.upsert] 把回退记录替换掉。
     */
    val key: String
        get() {
            val base = name + KEY_SEPARATOR + domain + KEY_SEPARATOR + path
            return if (fromWebView) base + KEY_SEPARATOR + WEBVIEW_TAG else base
        }

    /** 不区分来源的三元组：用来判断「这条完整记录是不是能替掉那条回退记录」 */
    val targetKey: String
        get() = name + KEY_SEPARATOR + domain + KEY_SEPARATOR + path

    /** 记录所属主机（去掉 domain 属性常见的引导点） */
    val host: String
        get() = JwCookiePlan.normalizeHost(domain)

    internal companion object {
        const val DEFAULT_PATH = "/"
        private const val KEY_SEPARATOR = "\u0000"
        private const val WEBVIEW_TAG = "wv"
    }
}

/** 一个教务配置下的会话快照：[group] 是教务地址的主机，[hosts] 是允许恢复的主机集合 */
@Serializable
internal data class JwCookieGroup(
    val group: String,
    val hosts: List<String> = emptyList(),
    val records: List<JwCookieRecord> = emptyList(),
    val savedAt: Long = 0L,
    /**
     * 上次保活尝试时间，只用于节流。
     *
     * 默认 0 让旧快照（没有这个字段）按「从未保活」读取，所以快照版本号不用升。
     * 落盘而不是只放内存：进程被杀 + Worker 重排后内存值就丢了，
     * 明确失败的保活会被每小时重跑一次。
     */
    val lastKeepAliveAttemptAt: Long = 0L,
)

/** 落盘的完整快照；[version] 供将来换格式时识别旧文件 */
@Serializable
internal data class JwCookieSnapshot(
    val version: Int = VERSION,
    val groups: List<JwCookieGroup> = emptyList(),
) {
    internal companion object {
        const val VERSION = 1
    }
}

/**
 * 快照的纯逻辑：身份、合并、过期、作用域与恢复计划。
 *
 * 整个对象不碰 Android，也不读写文件——落盘与 `CookieManager` 分别由
 * [JwCookieStore] 与 [JwCookieRestorer] 负责，因此这些规则可以进本机 JVM 单测。
 */
internal object JwCookiePlan {
    /** 恢复单个 Cookie 时等待 `CookieManager.setCookie` 回调的预算 */
    const val RESTORE_CALLBACK_TIMEOUT_MS = 800L

    /**
     * 把 OkHttp 的响应 Cookie 转成记录。
     *
     * 会话 Cookie 在 OkHttp 里表现为 `persistent = false` + `expiresAt = Long.MAX_VALUE`，
     * 直接照抄那个极大值会让「会话 Cookie」在快照里看起来像永久有效，所以这里转成 null。
     */
    fun fromOkHttp(
        cookie: Cookie,
        now: Long,
    ): JwCookieRecord =
        JwCookieRecord(
            name = cookie.name,
            value = cookie.value,
            domain = normalizeHost(cookie.domain),
            path = cookie.path.ifBlank { JwCookieRecord.DEFAULT_PATH },
            expiresAt = if (cookie.persistent) cookie.expiresAt else null,
            secure = cookie.secure,
            httpOnly = cookie.httpOnly,
            hostOnly = cookie.hostOnly,
            savedAt = now,
        )

    /**
     * 这次响应是不是在删除这个 Cookie。
     *
     * OkHttp 已经把 `Max-Age=0` 与过期的 `Expires` 归一成「过期时间在过去」，
     * 所以判据只有一条：持久 Cookie 且过期时间不晚于现在。
     */
    fun isDeletion(
        cookie: Cookie,
        now: Long,
    ): Boolean = cookie.persistent && cookie.expiresAt <= now

    /** 一条记录是否已在本地过期；会话 Cookie（null）永不算过期 */
    fun isExpired(
        record: JwCookieRecord,
        now: Long,
    ): Boolean = record.expiresAt != null && record.expiresAt <= now

    fun purgeExpired(
        records: List<JwCookieRecord>,
        now: Long,
    ): List<JwCookieRecord> = records.filterNot { isExpired(it, now) }

    /**
     * 合并一次 OkHttp 响应：删除项移出，其余按身份键覆盖。
     *
     * 没有出现在响应里的旧记录原样保留——普通响应不重新发送某个 Cookie，
     * 不表示它被删除了。
     */
    fun applyResponse(
        records: List<JwCookieRecord>,
        cookies: List<Cookie>,
        now: Long,
    ): List<JwCookieRecord> {
        if (cookies.isEmpty()) return records
        val removed = cookies.filter { isDeletion(it, now) }.map { fromOkHttp(it, now).key }.toSet()
        val kept = records.filterNot { it.key in removed }
        val replaced = cookies.filterNot { isDeletion(it, now) }.map { fromOkHttp(it, now) }
        return upsert(kept, replaced)
    }

    /**
     * 按身份键覆盖写入：[incoming] 里同键的替换旧值，其余追加。
     *
     * 完整记录（OkHttp 来源）到达时，同三元组的 WebView 回退记录必须一起退场：
     * 否则同一份会话会留两条，恢复时可能把猜测值写回去。
     */
    fun upsert(
        records: List<JwCookieRecord>,
        incoming: List<JwCookieRecord>,
    ): List<JwCookieRecord> {
        if (incoming.isEmpty()) return records
        val replacedTargets = incoming.filterNot { it.fromWebView }.map { it.targetKey }.toSet()
        val byKey = LinkedHashMap<String, JwCookieRecord>(records.size + incoming.size)
        records
            .filterNot { it.fromWebView && it.targetKey in replacedTargets }
            .forEach { byKey[it.key] = it }
        incoming.forEach { byKey[it.key] = it }
        return byKey.values.toList()
    }

    /**
     * WebView 侧补存：把页面观测到的 `name=value` 并进快照。
     *
     * ## 为什么不能无条件覆盖
     * WebView 给不出 domain/path。如果同名 Cookie 在快照里有多条（不同路径或不同子域），
     * 猜错一条就会把值写到错误的作用域上。所以：
     * - 适用该页面的同名记录**唯一**：只更新它的值与时间，属性原样保留；
     * - 没有候选：新增一条 host-only 的回退记录；
     * - 有多个候选：不猜，单独留一条回退记录，等后续 OkHttp 的完整记录来替换它。
     *
     * 回退记录与完整记录的身份键不同（见 [JwCookieRecord.key]），因此即使推出来的
     * domain/path 恰好相同，也不会把完整属性覆盖成猜测值。
     */
    fun mergeWebView(
        records: List<JwCookieRecord>,
        name: String,
        value: String,
        observedUrl: String,
        now: Long,
    ): List<JwCookieRecord> {
        if (name.isBlank()) return records
        val host = hostOfUrl(observedUrl) ?: return records
        val candidates = records.filter { it.name == name && appliesTo(it, observedUrl) }
        if (candidates.size == 1) {
            val target = candidates.single()
            // 命中回退记录时也要按完整记录的键更新：回退记录没有可信属性，
            // 直接改它的值等价于「还是猜测值」，而这条记录本来就要被后续完整记录替换
            return records.map { if (it.key == target.key) it.copy(value = value, savedAt = now) else it }
        }
        val fallback =
            JwCookieRecord(
                name = name,
                value = value,
                domain = host,
                path = defaultPath(observedUrl),
                expiresAt = null,
                secure = observedUrl.startsWith("https", ignoreCase = true),
                httpOnly = false,
                hostOnly = true,
                savedAt = now,
                fromWebView = true,
                observedUrl = observedUrl,
            )
        return upsert(records, listOf(fallback))
    }

    /** 解析 `CookieManager.getCookie()` 的返回值：`a=1; b=2` */
    fun parseCookieHeader(header: String?): List<Pair<String, String>> {
        if (header.isNullOrBlank()) return emptyList()
        return header.split(";").mapNotNull { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            trimmed.substring(0, eq).trim() to trimmed.substring(eq + 1).trim()
        }
    }

    /**
     * 恢复计划：从快照里挑出**确实需要补回**的记录。
     *
     * 三条过滤，缺一条都会造成事故：
     * 1. 已过期的不要——补回去只会让适配器多打一次注定失败的请求；
     * 2. 不在本组作用域里的不要——换学校后把旧学校的 Cookie 注入新学校是串号；
     * 3. 系统里已经存在的名字不要——旧快照覆盖新登录，用户会「刚登录就被踢」。
     *
     * @param existingNamesByHost 每个主机上系统当前已有的 Cookie 名字
     */
    fun restorePlan(
        records: List<JwCookieRecord>,
        allowedHosts: Collection<String>,
        existingNamesByHost: Map<String, Set<String>>,
        now: Long,
    ): List<JwCookieRecord> =
        records.filter { record ->
            !isExpired(record, now) &&
                isAllowedHost(record.host, allowedHosts) &&
                record.name !in existingNamesByHost[record.host].orEmpty()
        }

    /** 一条记录在给定 URL 上是否适用（域 + 路径 + secure） */
    fun appliesTo(
        record: JwCookieRecord,
        url: String,
    ): Boolean {
        val host = hostOfUrl(url) ?: return false
        if (!domainMatches(host, record)) return false
        if (!pathMatches(pathOfUrl(url), record.path)) return false
        return !record.secure || url.startsWith("https", ignoreCase = true)
    }

    /** 主机是否落在允许集合里：精确命中，或是它的子域 */
    fun isAllowedHost(
        host: String,
        allowedHosts: Collection<String>,
    ): Boolean {
        val target = normalizeHost(host)
        if (target.isEmpty()) return false
        return allowedHosts.any { allowed ->
            val base = normalizeHost(allowed)
            base.isNotEmpty() && (target == base || target.endsWith(".$base"))
        }
    }

    /**
     * 某个访问过的主机是否该纳入本组作用域（用于记账允许恢复的统一认证域）。
     *
     * ## 判据只有一条：同注册域
     * 起初还想用主机名关键词（`authserver` / `cas` / `sso`）兜底，但那会串号：
     * `authserver.other.edu.cn` 含 `authserver`，却属于**另一所学校**——
     * 允许它进入本组作用域，等于把 B 校的会话写进 A 校的快照。
     *
     * 同注册域这条规则覆盖真实拓扑：统一认证与教务同校不同子域
     * （`jw.dgpt.edu.cn` 与 `authserver.dgpt.edu.cn` 共享 `dgpt.edu.cn`）。
     * 跨校统一认证（如各校共用某个省级平台）不记——那种票据本来也不该跨校复用。
     */
    fun looksLikeAuthHost(
        host: String,
        jwHost: String,
    ): Boolean {
        val target = normalizeHost(host)
        val base = normalizeHost(jwHost)
        if (target.isEmpty() || base.isEmpty()) return false
        if (target == base) return true
        val targetParent = parentDomain(target)
        return targetParent.isNotEmpty() && targetParent == parentDomain(base)
    }

    /**
     * 取注册域近似值，用于「是不是同一所学校」的判定。
     *
     * ## 为什么不能简单取末两段
     * 中国高校域名普遍是 `xxx.edu.cn`：末两段是 `edu.cn`，于是
     * `jw.dgpt.edu.cn` 与 `jw.other.edu.cn` 会被判成同一个注册域——
     * 那等于允许把 A 校的会话注入 B 校请求，是最严重的一种串号。
     * 所以二级公共后缀要先识别出来，再取它前面一段。
     *
     * 不引入完整的 Public Suffix List：这里只需要判「同校」，
     * 一张覆盖教育网与常见二级后缀的小表足够，且行为可预测、可单测。
     */
    fun parentDomain(host: String): String {
        val normalized = normalizeHost(host)
        val parts = normalized.split('.')
        if (parts.size < MIN_DOMAIN_PARTS) return normalized
        val lastTwo = parts.takeLast(MIN_DOMAIN_PARTS).joinToString(".")
        return if (lastTwo in SECOND_LEVEL_SUFFIXES && parts.size > MIN_DOMAIN_PARTS) {
            parts.takeLast(REGISTERED_DOMAIN_PARTS).joinToString(".")
        } else {
            lastTwo
        }
    }

    /** 注册域最少段数：`host.tld` 两段 */
    private const val MIN_DOMAIN_PARTS = 2

    /** 命中二级公共后缀时注册域的段数：`xxx.edu.cn` 三段 */
    private const val REGISTERED_DOMAIN_PARTS = 3

    /** 常见二级公共后缀：命中时注册域要多取一段 */
    private val SECOND_LEVEL_SUFFIXES =
        setOf(
            "edu.cn",
            "com.cn",
            "net.cn",
            "org.cn",
            "gov.cn",
            "ac.cn",
            "mil.cn",
            "edu.hk",
            "com.hk",
            "org.hk",
            "edu.tw",
            "com.tw",
            "org.tw",
            "edu.mo",
            "com.mo",
            "edu.sg",
            "ac.uk",
            "co.uk",
            "edu.au",
            "edu.my",
        )

    /** 从 URL 取主机名；非 http(s) 返回 null */
    fun hostOfUrl(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http", ignoreCase = true)) return null
        val host =
            trimmed
                .substringAfter("://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringAfter('@')
                .substringBefore(':')
                .lowercase()
        return host.ifBlank { null }
    }

    /** URL 的路径部分；没有则 `/` */
    fun pathOfUrl(url: String): String {
        val trimmed = url.trim()
        val afterHost = trimmed.substringAfter("://", trimmed).substringBefore('?').substringBefore('#')
        val slash = afterHost.indexOf('/')
        if (slash < 0) return JwCookieRecord.DEFAULT_PATH
        return afterHost.substring(slash).ifBlank { JwCookieRecord.DEFAULT_PATH }
    }

    /**
     * RFC 6265 §5.1.4 的默认路径。
     *
     * WebView 给不出原始 Path，只能按这条规则推一个保守值——它在多数教务页上
     * 恰好等于服务端默认值；不等的时候也不至于比「一律 /」更宽。
     */
    fun defaultPath(url: String): String {
        val path = pathOfUrl(url)
        if (!path.startsWith("/")) return JwCookieRecord.DEFAULT_PATH
        if (path.count { it == '/' } <= 1) return JwCookieRecord.DEFAULT_PATH
        return path.substring(0, path.lastIndexOf('/')).ifBlank { JwCookieRecord.DEFAULT_PATH }
    }

    /** domain 属性匹配：host-only 要求主机相等，否则允许子域 */
    private fun domainMatches(
        host: String,
        record: JwCookieRecord,
    ): Boolean {
        val domain = record.host
        if (domain.isEmpty()) return false
        return if (record.hostOnly) host == domain else host == domain || host.endsWith(".$domain")
    }

    /** path 属性匹配：前缀命中且边界是 `/` */
    private fun pathMatches(
        requestPath: String,
        cookiePath: String,
    ): Boolean {
        if (cookiePath.isEmpty() || requestPath == cookiePath) return true
        if (!requestPath.startsWith(cookiePath)) return false
        return cookiePath.endsWith("/") || requestPath[cookiePath.length] == '/'
    }

    /** 统一主机写法：小写、去引导点、去端口 */
    fun normalizeHost(value: String): String =
        value
            .trim()
            .lowercase()
            .substringAfter('@')
            .substringBefore(':')
            .trimStart('.')
}
