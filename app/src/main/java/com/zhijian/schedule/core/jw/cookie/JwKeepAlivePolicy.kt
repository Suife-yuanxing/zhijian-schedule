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
            isPersistentDue(earliestExpiry, lastActivity, now)
        } else {
            // 会话 Cookie：真实失效时间只在服务端，只能按最近活动时间算固定周期
            now - lastActivity >= SESSION_INTERVAL_MS
        }
    }

    /**
     * 持久 Cookie：进入到期前窗口才动。
     *
     * 「窗口内已有活动」的判据是活动时间晚于窗口起点——那说明这个会话
     * 在窗口里已经被用过一次（每日同步、打开 App 的补抓都算），
     * 再请求一次只是给学校多添一次无用会话。
     */
    private fun isPersistentDue(
        earliestExpiry: Long,
        lastActivity: Long,
        now: Long,
    ): Boolean {
        val windowStart = earliestExpiry - EXPIRY_WINDOW_MS
        if (now < windowStart) return false
        return lastActivity < windowStart
    }
}
