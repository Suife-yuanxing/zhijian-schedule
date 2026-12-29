package com.zhijian.schedule.core.jw.cookie

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话快照的纯逻辑约束。
 *
 * 这些用例钉的都是「会安静出错」的地方：同名 Cookie 写错作用域、旧快照覆盖新登录、
 * 删除的 Cookie 在下次恢复里复活。它们不会抛异常，只表现为「用户又得登录一次」。
 */
class JwCookieSnapshotTest {
    private val now = 1_700_000_000_000L
    private val host = "jw.dgpt.edu.cn"

    private fun cookie(
        name: String,
        value: String,
        domain: String = host,
        path: String = "/",
        expiresAt: Long = Long.MAX_VALUE,
        hostOnly: Boolean = true,
        secure: Boolean = false,
    ): Cookie {
        val builder =
            Cookie
                .Builder()
                .name(name)
                .value(value)
                // hostOnlyDomain 会把 Cookie 标成 host-only（无 Domain 属性），
                // 与服务端下发 Domain=... 的普通 Cookie 是两种不同的匹配语义
                .apply { if (hostOnly) hostOnlyDomain(domain) else domain(domain) }
                .path(path)
        if (expiresAt != Long.MAX_VALUE) builder.expiresAt(expiresAt)
        if (secure) builder.secure()
        return builder.build()
    }

    @Test
    fun sessionCookieHasNoExpiry() {
        // OkHttp 的会话 Cookie 是 persistent=false + expiresAt=MAX_VALUE：
        // 直接照抄那个极大值，快照里它就变成了「永不过期」
        val record = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "abc"), now)
        assertNull(record.expiresAt)
        assertFalse(JwCookiePlan.isExpired(record, now))
    }

    @Test
    fun persistentCookieKeepsExpiry() {
        val at = now + 3_600_000
        val record = JwCookiePlan.fromOkHttp(cookie("token", "v", expiresAt = at), now)
        assertEquals(at, record.expiresAt)
        assertFalse(JwCookiePlan.isExpired(record, now))
        assertTrue(JwCookiePlan.isExpired(record, at + 1))
    }

    @Test
    fun sameNameDifferentPathAreSeparateRecords() {
        val root = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "a", path = "/"), now)
        val sub = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "b", path = "/jsxsd"), now)
        val merged = JwCookiePlan.upsert(listOf(root), listOf(sub))
        assertEquals(2, merged.size)
    }

    @Test
    fun responseReplacesSameKeyOnly() {
        val old = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "old"), now)
        val other = JwCookiePlan.fromOkHttp(cookie("route", "r1"), now)
        val updated = JwCookiePlan.applyResponse(listOf(old, other), listOf(cookie("JSESSIONID", "new")), now + 10)
        assertEquals(2, updated.size)
        assertEquals("new", updated.first { it.name == "JSESSIONID" }.value)
        assertEquals("r1", updated.first { it.name == "route" }.value)
    }

    @Test
    fun deletionRemovesRecord() {
        val existing = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "abc"), now)
        // Max-Age=0 在 OkHttp 里就是「过期时间在过去」
        val deleted = cookie("JSESSIONID", "", expiresAt = now - 1000)
        assertTrue(JwCookiePlan.isDeletion(deleted, now))
        assertTrue(JwCookiePlan.applyResponse(listOf(existing), listOf(deleted), now).isEmpty())
    }

    @Test
    fun expiredRecordsArePurged() {
        val live = JwCookiePlan.fromOkHttp(cookie("a", "1"), now)
        val dead = JwCookiePlan.fromOkHttp(cookie("b", "2", expiresAt = now - 1), now)
        assertEquals(listOf("a"), JwCookiePlan.purgeExpired(listOf(live, dead), now).map { it.name })
    }

    @Test
    fun webViewScopedUpdateKeepsFullAttributes() {
        val okhttp = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "old", path = "/jsxsd", secure = true), now)
        val merged =
            JwCookieWebViewPlan.mergeHostCookies(
                records = listOf(okhttp),
                host = host,
                path = "/jsxsd",
                pairs = listOf("JSESSIONID" to "new"),
                observedUrl = "https://$host/jsxsd",
                now = now + 5,
            )
        assertEquals(1, merged.size)
        assertEquals("new", merged.single().value)
        // 属性不能被 WebView 的「只知道名字和值」冲掉
        assertEquals("/jsxsd", merged.single().path)
        assertTrue(merged.single().secure)
        assertFalse(merged.single().fromWebView)
    }

    @Test
    fun webViewScopedUpdateKeepsSameNameAcrossPathsSeparate() {
        // 东莞职院真机实测：根路径与 /jsxsd 各有一条 JSESSIONID，必须各改各的
        val root = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "a", path = "/"), now)
        val sub = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "b", path = "/jsxsd"), now)
        val afterRoot =
            JwCookieWebViewPlan.mergeHostCookies(
                records = listOf(root, sub),
                host = host,
                path = "/",
                pairs = listOf("JSESSIONID" to "a2"),
                observedUrl = "https://$host/",
                now = now + 5,
            )
        val afterSub =
            JwCookieWebViewPlan.mergeHostCookies(
                records = afterRoot,
                host = host,
                path = "/jsxsd",
                pairs = listOf("JSESSIONID" to "b2"),
                observedUrl = "https://$host/jsxsd",
                now = now + 10,
            )
        assertEquals(2, afterSub.size)
        assertEquals("a2", afterSub.first { it.path == "/" }.value)
        assertEquals("b2", afterSub.first { it.path == "/jsxsd" }.value)
    }

    @Test
    fun extraPairsSubtractsShallowerCookiesByCount() {
        val baseline = listOf("JSESSIONID" to "root", "SERVERID" to "1")
        val probe = listOf("JSESSIONID" to "sub", "SERVERID" to "1", "JSESSIONID" to "root")
        assertEquals(listOf("JSESSIONID" to "sub"), JwCookieWebViewPlan.extraPairs(probe, baseline))
        // 同名同值的两条 Cookie 分属两个路径时，多出来的一条也必须被认出来
        val sameValue = listOf("JSESSIONID" to "root", "JSESSIONID" to "root")
        assertEquals(
            listOf("JSESSIONID" to "root"),
            JwCookieWebViewPlan.extraPairs(sameValue, listOf("JSESSIONID" to "root")),
        )
    }

    @Test
    fun shallowerObservationCleansDeeperFallbackGuess() {
        // 旧版本把 CASTGC 记在 /authserver/reAuthCheck；新采集在 /authserver 看到同值，应清掉旧路径
        val stale =
            JwCookieRecord(
                name = "CASTGC",
                value = "tgt",
                domain = "authserver.dgpt.edu.cn",
                path = "/authserver/reAuthCheck",
                fromWebView = true,
                savedAt = now - 100,
            )
        val fresh =
            JwCookieWebViewPlan.mergeHostCookies(
                records = listOf(stale),
                host = "authserver.dgpt.edu.cn",
                path = "/authserver",
                pairs = listOf("CASTGC" to "tgt"),
                observedUrl = "https://authserver.dgpt.edu.cn/authserver",
                now = now,
            )
        assertEquals(1, fresh.size)
        assertEquals("/authserver", fresh.single().path)
        // 同名不同值（根路径与 /jsxsd 各一条 JSESSIONID）不能被当成旧猜测清掉
        val root =
            JwCookieRecord(
                name = "JSESSIONID",
                value = "root",
                domain = host,
                path = "/",
                fromWebView = true,
                savedAt = now,
            )
        val sub =
            JwCookieRecord(
                name = "JSESSIONID",
                value = "sub",
                domain = host,
                path = "/jsxsd",
                fromWebView = true,
                savedAt = now,
            )
        val both =
            JwCookieWebViewPlan.mergeHostCookies(
                records = listOf(root, sub),
                host = host,
                path = "/",
                pairs = listOf("JSESSIONID" to "root"),
                observedUrl = "https://$host/",
                now = now,
            )
        assertEquals(2, both.size)
        assertEquals("sub", both.first { it.path == "/jsxsd" }.value)
    }

    @Test
    fun probePathsWalkFromRootToLeaf() {
        assertEquals(
            listOf("/", "/jsxsd", "/jsxsd/xskb", "/jsxsd/xskb/xskb_list.do"),
            JwCookieWebViewPlan.probePaths("https://$host/jsxsd/xskb/xskb_list.do?x=1"),
        )
        assertEquals(listOf("/"), JwCookieWebViewPlan.probePaths("https://$host/"))
        assertEquals("/", JwCookieWebViewPlan.parentPath("/jsxsd"))
        assertEquals("/authserver", JwCookieWebViewPlan.parentPath("/authserver/login"))
        assertNull(JwCookieWebViewPlan.parentPath("/"))
    }

    @Test
    fun namesScopedAtPathOnlyCountsCookiesOwnedByThatPath() {
        // 根路径同名 Cookie 会被 getCookie(/jsxsd) 一起带出来，不能算作 /jsxsd 自己已有
        assertEquals(
            setOf("JSESSIONID"),
            JwCookieWebViewPlan.namesScopedAtPath(
                pathHeader = "JSESSIONID=sub; SERVERID=1; JSESSIONID=root",
                parentHeader = "JSESSIONID=root; SERVERID=1",
            ),
        )
        val shared =
            JwCookieWebViewPlan.namesScopedAtPath(
                pathHeader = "JSESSIONID=root; SERVERID=1",
                parentHeader = "JSESSIONID=root; SERVERID=1",
            )
        assertTrue(shared.isEmpty())
        assertEquals(setOf("CASTGC"), JwCookieWebViewPlan.namesScopedAtPath("CASTGC=x", parentHeader = null))
    }

    @Test
    fun webViewProbeSequenceSplitsRootAndPathScopedCookies() {
        // 模拟 2026-12-29 真机 getCookie 实测结构：根路径与 /jsxsd、/authserver 各自一条
        val jwRoot = listOf("SERVERID" to "139", "name" to "x", "JSESSIONID" to "root")
        var jwRecords =
            JwCookieWebViewPlan.mergeHostCookies(
                records = emptyList(),
                host = host,
                path = "/",
                pairs = jwRoot,
                observedUrl = "https://$host/",
                now = now,
            )
        val jsxsdHeader = "JSESSIONID=sub; SERVERID=139; name=x; JSESSIONID=root"
        val jsxsdExtras = JwCookieWebViewPlan.extraPairs(JwCookiePlan.parseCookieHeader(jsxsdHeader), jwRoot)
        assertEquals(listOf("JSESSIONID" to "sub"), jsxsdExtras)
        jwRecords =
            JwCookieWebViewPlan.mergeHostCookies(
                records = jwRecords,
                host = host,
                path = "/jsxsd",
                pairs = jsxsdExtras,
                observedUrl = "https://$host/jsxsd",
                now = now,
            )
        assertEquals(4, jwRecords.size)
        assertEquals("root", jwRecords.first { it.path == "/" && it.name == "JSESSIONID" }.value)
        assertEquals("sub", jwRecords.first { it.path == "/jsxsd" && it.name == "JSESSIONID" }.value)

        val authHost = "authserver.dgpt.edu.cn"
        val authRoot = listOf("MULTIFACTOR_BROWSER_FINGERPRINT" to "fp", "happyVoyage" to "h")
        var authRecords =
            JwCookieWebViewPlan.mergeHostCookies(
                records = emptyList(),
                host = authHost,
                path = "/",
                pairs = authRoot,
                observedUrl = "https://$authHost/",
                now = now,
            )
        val serverHeader = "route=r; JSESSIONID=sid; CASTGC=tgt; MULTIFACTOR_BROWSER_FINGERPRINT=fp; happyVoyage=h"
        val authExtras = JwCookieWebViewPlan.extraPairs(JwCookiePlan.parseCookieHeader(serverHeader), authRoot)
        assertEquals(
            listOf("route" to "r", "JSESSIONID" to "sid", "CASTGC" to "tgt"),
            authExtras,
        )
        authRecords =
            JwCookieWebViewPlan.mergeHostCookies(
                records = authRecords,
                host = authHost,
                path = "/authserver",
                pairs = authExtras,
                observedUrl = "https://$authHost/authserver",
                now = now,
            )
        assertEquals("/", authRecords.first { it.name == "MULTIFACTOR_BROWSER_FINGERPRINT" }.path)
        assertEquals("/authserver", authRecords.first { it.name == "CASTGC" }.path)
    }

    @Test
    fun restorePlanSkipsNamesAlreadyInSystemAtSamePath() {
        val snapshot = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "old"), now)
        val plan =
            JwCookiePlan.restorePlan(
                records = listOf(snapshot),
                allowedHosts = listOf(host),
                existingNamesByPath = mapOf(JwCookiePlan.pathKey(host, "/") to setOf("JSESSIONID")),
                now = now,
            )
        // 系统里已有同名 Cookie = 用户刚登录过，旧快照不得覆盖
        assertTrue(plan.isEmpty())
    }

    @Test
    fun restorePlanChecksPathSoOtherPathDoesNotSkipMissingCookie() {
        val root = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "root", path = "/"), now)
        val sub = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "sub", path = "/jsxsd"), now)
        val plan =
            JwCookiePlan.restorePlan(
                records = listOf(root, sub),
                allowedHosts = listOf(host),
                existingNamesByPath =
                    mapOf(
                        JwCookiePlan.pathKey(host, "/") to setOf("JSESSIONID"),
                        JwCookiePlan.pathKey(host, "/jsxsd") to emptySet(),
                    ),
                now = now,
            )
        // 根路径已有 JSESSIONID 不能把 /jsxsd 那条也一起跳过
        assertEquals(listOf("/jsxsd"), plan.map { it.path })
    }

    @Test
    fun restorePlanSkipsExpiredAndForeignHosts() {
        val live = JwCookiePlan.fromOkHttp(cookie("a", "1"), now)
        val dead = JwCookiePlan.fromOkHttp(cookie("b", "2", expiresAt = now - 1), now)
        val foreign = JwCookiePlan.fromOkHttp(cookie("c", "3", domain = "other.edu.cn"), now)
        val plan =
            JwCookiePlan.restorePlan(
                records = listOf(live, dead, foreign),
                allowedHosts = listOf(host),
                existingNamesByPath = emptyMap(),
                now = now,
            )
        assertEquals(listOf("a"), plan.map { it.name })
    }

    @Test
    fun allowedHostCoversSubdomainOnly() {
        assertTrue(JwCookiePlan.isAllowedHost("authserver.dgpt.edu.cn", listOf("dgpt.edu.cn")))
        assertFalse(JwCookiePlan.isAllowedHost("dgpt.edu.cn.evil.com", listOf("dgpt.edu.cn")))
    }

    @Test
    fun authHostIsRecordedOnlyForSameSchool() {
        assertTrue(JwCookiePlan.looksLikeAuthHost("authserver.dgpt.edu.cn", host))
        assertTrue(JwCookiePlan.looksLikeAuthHost(host, host))
        // 关键词不算证据：不同学校的 authserver 不能进本组作用域
        assertFalse(JwCookiePlan.looksLikeAuthHost("cas.other.edu.cn", host))
        assertFalse(JwCookiePlan.looksLikeAuthHost("cdn.example.com", host))
    }

    @Test
    fun cookieHeaderParsing() {
        val pairs = JwCookiePlan.parseCookieHeader("a=1; b=2; broken; c=")
        assertEquals(listOf("a" to "1", "b" to "2", "c" to ""), pairs)
    }

    @Test
    fun defaultPathFollowsRfc() {
        assertEquals("/", JwCookiePlan.defaultPath("https://$host/xskb_list.do"))
        assertEquals("/jsxsd", JwCookiePlan.defaultPath("https://$host/jsxsd/xskb_list.do"))
    }

    @Test
    fun hostOnlyRecordDoesNotApplyToSibling() {
        val record = JwCookiePlan.fromOkHttp(cookie("a", "1", domain = host), now)
        assertTrue(JwCookiePlan.appliesTo(record, "https://$host/jsxsd/"))
        assertFalse(JwCookiePlan.appliesTo(record, "https://authserver.dgpt.edu.cn/"))
    }

    @Test
    fun secureRecordSkipsHttpUrl() {
        val record = JwCookiePlan.fromOkHttp(cookie("a", "1", secure = true), now)
        assertFalse(JwCookiePlan.appliesTo(record, "http://$host/"))
        assertTrue(JwCookiePlan.appliesTo(record, "https://$host/"))
    }

    @Test
    fun groupNameIsNormalizedOnReplace() {
        val snapshot =
            JwCookieSnapshot()
                .withGroup(JwCookieGroup(group = host, records = emptyList()))
                .withGroup(JwCookieGroup(group = host.uppercase(), records = emptyList()))
        assertEquals(1, snapshot.groups.size)
        assertEquals(host, snapshot.groups.single().group)
    }

    @Test
    fun hostParsing() {
        assertEquals(host, JwCookiePlan.hostOfUrl("https://$host:8443/jsxsd/xskb_list.do?x=1"))
        assertNull(JwCookiePlan.hostOfUrl("about:blank"))
        // edu.cn 是二级公共后缀：注册域必须多取一段，否则两所学校会被判成同校
        assertEquals("dgpt.edu.cn", JwCookiePlan.parentDomain("authserver.dgpt.edu.cn"))
        assertEquals("other.edu.cn", JwCookiePlan.parentDomain("jw.other.edu.cn"))
        assertEquals("example.com", JwCookiePlan.parentDomain("a.example.com"))
    }

    @Test
    fun differentSchoolsShareNoAuthScope() {
        // 这条钉的是串号：A 校的认证主机不能因为共用 edu.cn 就被 B 校当成自己的认证域
        assertFalse(JwCookiePlan.looksLikeAuthHost("authserver.other.edu.cn", "jw.dgpt.edu.cn"))
    }

    @Test
    fun okhttpCookieParsesRoundTrip() {
        // 快照里存的是属性而非原文，这里确认解析出的字段能被 Cookie.parse 认回来
        val url = "https://$host/".toHttpUrl()
        val parsed = Cookie.parse(url, "JSESSIONID=abc; Path=/jsxsd; Secure")
        val record = JwCookiePlan.fromOkHttp(requireNotNull(parsed), now)
        assertEquals("JSESSIONID", record.name)
        assertEquals("/jsxsd", record.path)
        assertTrue(record.secure)
    }
}
