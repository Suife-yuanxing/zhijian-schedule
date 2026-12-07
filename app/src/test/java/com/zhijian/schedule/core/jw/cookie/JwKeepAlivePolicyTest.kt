package com.zhijian.schedule.core.jw.cookie

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        val encoded = json.encodeToString(JwCookieSnapshot(groups = listOf(group)))
        val round = json.decodeFromString<JwCookieSnapshot>(encoded)
        assertEquals(1_700_000_000_000L, round.groups.single().lastKeepAliveAttemptAt)
    }

    // ---------- 触发规则（设计 §4） ----------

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
        savedAt: Long = 0L,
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

    @Test
    fun markingAttemptKeepsRecordsAndHosts() {
        val base =
            JwCookieGroup(
                group = host,
                hosts = listOf(host, "authserver.dgpt.edu.cn"),
                records = listOf(record()),
                savedAt = 100L,
            )
        val marked = base.copy(lastKeepAliveAttemptAt = 200L)
        assertEquals(base.records, marked.records)
        assertEquals(base.hosts, marked.hosts)
        assertEquals(100L, marked.savedAt)
        assertEquals(200L, marked.lastKeepAliveAttemptAt)
    }
}
