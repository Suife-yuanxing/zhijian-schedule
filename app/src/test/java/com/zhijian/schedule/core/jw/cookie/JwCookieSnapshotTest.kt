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
    fun webViewUpdateKeepsFullAttributes() {
        val okhttp = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "old", path = "/jsxsd", secure = true), now)
        val merged =
            JwCookiePlan.mergeWebView(
                records = listOf(okhttp),
                name = "JSESSIONID",
                value = "new",
                observedUrl = "https://$host/jsxsd/xskb_list.do",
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
    fun webViewWithAmbiguousCandidatesDoesNotGuess() {
        // 两条同名记录都可能适用这个页面：猜错一条就把值写到错误作用域
        val root = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "a", path = "/"), now)
        val sub = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "b", path = "/jsxsd"), now)
        val merged =
            JwCookiePlan.mergeWebView(
                records = listOf(root, sub),
                name = "JSESSIONID",
                value = "observed",
                observedUrl = "https://$host/jsxsd/xskb_list.do",
                now = now + 5,
            )
        // 不覆盖任何一条完整记录，只多出一条 WebView 回退记录
        assertEquals(3, merged.size)
        assertEquals("a", merged.first { it.path == "/" }.value)
        assertEquals("b", merged.first { it.path == "/jsxsd" && !it.fromWebView }.value)
    }

    @Test
    fun restorePlanSkipsNamesAlreadyInSystem() {
        val snapshot = JwCookiePlan.fromOkHttp(cookie("JSESSIONID", "old"), now)
        val plan =
            JwCookiePlan.restorePlan(
                records = listOf(snapshot),
                allowedHosts = listOf(host),
                existingNamesByHost = mapOf(host to setOf("JSESSIONID")),
                now = now,
            )
        // 系统里已有同名 Cookie = 用户刚登录过，旧快照不得覆盖
        assertTrue(plan.isEmpty())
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
                existingNamesByHost = emptyMap(),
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
