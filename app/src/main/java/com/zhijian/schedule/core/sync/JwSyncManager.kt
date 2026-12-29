package com.zhijian.schedule.core.sync

import android.content.Context
import com.zhijian.schedule.core.data.db.GradeDao
import com.zhijian.schedule.core.data.prefs.SettingsStore
import com.zhijian.schedule.core.jw.JwAdapter
import com.zhijian.schedule.core.jw.JwAdapterRegistry
import com.zhijian.schedule.core.jw.JwException
import com.zhijian.schedule.core.jw.JwFetchResult
import com.zhijian.schedule.core.jw.cookie.JwCookiePlan
import com.zhijian.schedule.core.jw.cookie.JwCookieRestorer
import com.zhijian.schedule.core.jw.cookie.JwCookieStore
import com.zhijian.schedule.core.jw.cookie.JwKeepAlivePolicy
import com.zhijian.schedule.core.jw.toEntity
import com.zhijian.schedule.core.model.ImportPreview
import com.zhijian.schedule.core.model.ImportSource
import com.zhijian.schedule.core.notifications.Notifications
import com.zhijian.schedule.core.repository.ScheduleRepository
import com.zhijian.schedule.core.repository.TimetableInfoAudit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 教务抓取 → Diff → 自动应用 → 变更通知（方案 4.10）。
 * 手动导入与自动同步共用同一套适配器，保证解析结果一致。
 * 课表抓取成功后顺带刷新成绩缓存（仅强智 jsxsd）；会话过期由适配器侧按能力静默恢复。
 *
 * ## 会话快照的接入点
 * 抓取前 [JwCookieRestorer.restore] 把加密快照里系统缺失的 Cookie 补回去，
 * 抓取期间 [JwCookieStore.beginScope] 打开写入作用域，让适配器的响应增量落进快照。
 * 两者都在这里统一开关，预抓取 / 手动抓取 / 自动同步三条链路共用，不会各写一份。
 */
@Singleton
class JwSyncManager
    @Inject
    constructor(
        private val client: OkHttpClient,
        private val repository: ScheduleRepository,
        private val gradeDao: GradeDao,
        private val settingsStore: SettingsStore,
        private val cookieStore: JwCookieStore,
        private val cookieRestorer: JwCookieRestorer,
        @ApplicationContext private val context: Context,
    ) {
        /**
         * 会话级互斥：保活与正常同步都会恢复 Cookie、都会访问学校。
         * 并发执行会同时写 `CookieManager`、同时占用学校会话配额。
         */
        private val sessionMutex = Mutex()

        sealed interface FetchResult {
            /** [sectionsUpdated] 表示本次抓取顺带改写了作息时间 */
            data class Success(
                val preview: ImportPreview,
                val sectionsUpdated: Boolean = false,
            ) : FetchResult

            data class Failed(
                val message: String,
                val needsLogin: Boolean = false,
                /** false = 重试也不会好（未识别系统 / 护栏暂停），交给用户处理 */
                val retryable: Boolean = true,
            ) : FetchResult

            data object NoConfig : FetchResult
        }

        /**
         * @param urlOverride 用户在 WebView 里实际停留的课表页地址（同 host 时优先）。
         *   URP 老版 / 树维的课表页带学期与类型参数，从基路径猜不如直接复用当前页。
         */
        private suspend fun fetchPreview(
            syncMode: Boolean,
            urlOverride: String? = null,
        ): FetchResult {
            val settings = settingsStore.settings.first()
            val url = urlOverride?.takeIf { it.isNotBlank() } ?: settings.jwUrl
            if (url.isBlank()) return FetchResult.NoConfig
            val totalWeeks = repository.activeTimetable.first()?.totalWeeks ?: DEFAULT_TOTAL_WEEKS
            return try {
                val adapter =
                    JwAdapterRegistry.forUrl(url)
                        ?: return FetchResult.Failed(
                            "暂未识别该教务系统（当前支持：${JwAdapterRegistry.all().joinToString("、") { it.name }}）。" +
                                "可先用 Excel / CSV 导入",
                            retryable = false,
                        )
                val fetched = fetchWithSession(adapter, url, totalWeeks)
                val drafts = fetched.courses
                if (drafts.isEmpty()) {
                    FetchResult.Failed("未解析到课程数据，请确认已进入课表页面")
                } else {
                    // 成绩随课表抓取一起刷新（按适配器能力）；失败静默不影响课表
                    syncGradesBestEffort(adapter, url)
                    // 手动抓取：作息随预览走，用户确认导入时才落库（取消就什么都不改）
                    // 自动同步：没有确认环节，抓到即应与课表一起生效
                    val sectionsUpdated =
                        if (syncMode) {
                            repository.applySectionTimes(fetched.sectionTimes, drafts)
                        } else {
                            fetched.sectionTimes.isNotEmpty()
                        }
                    val preview =
                        repository.buildPreview(
                            drafts,
                            ImportSource.JW,
                            syncMode = syncMode,
                            sectionTimes = fetched.sectionTimes,
                            meta = fetched.meta,
                        )
                    // 记下这次成功同步的时间与主机：下次抓取若换了学校，预览会提示核对课表信息
                    settingsStore.setSyncMark(System.currentTimeMillis(), TimetableInfoAudit.hostOf(url))
                    Notifications.cancelSyncFailed(context)
                    FetchResult.Success(preview, sectionsUpdated)
                }
            } catch (e: JwException.NeedsLogin) {
                FetchResult.Failed(e.message ?: "会话已过期", needsLogin = true)
            } catch (e: JwException) {
                FetchResult.Failed(e.message ?: "抓取失败")
            } catch (e: Exception) {
                FetchResult.Failed(e.message ?: "网络异常")
            }
        }

        /**
         * 会话恢复 + 写入作用域 + 抓取。
         *
         * ## 为什么作用域要包住整个抓取过程
         * 适配器的每个响应都可能轮换会话（`Set-Cookie: JSESSIONID=新值`），
         * 只包住第一次请求会漏掉后面的轮换，快照就永远停在旧会话上。
         * 响应 Cookie 先缓存在作用域里，只有 [fetchWithRetry] 真正返回课表结果
         * （没有抛登录失效/解析失败/网络错误）才提交落盘。
         *
         * ## 为什么恢复失败要继续
         * 快照可能不存在、可能损坏、也可能因为学校改了 Cookie 名而完全对不上。
         * 这些都是「没有快照」的等价情况，抓取本身还能靠系统现有会话成功。
         * 恢复只在有明确收益时写回，失败一律静默。
         */
        private suspend fun fetchWithSession(
            adapter: JwAdapter,
            url: String,
            totalWeeks: Int,
        ): JwFetchResult =
            sessionMutex.withLock {
                val host = JwCookiePlan.hostOfUrl(url)
                val scope =
                    if (host != null) {
                        // 先恢复：restore 会返回本组已记录的教务域与认证域，
                        // 写入作用域必须带上它们，否则 SSO 恢复途中换发的新票据落不进快照
                        val recordedHosts = runCatching { cookieRestorer.restore(url) }.getOrDefault(emptySet())
                        cookieStore.beginScope(
                            group = host,
                            hosts = scopeHosts(adapter, url, host, recordedHosts),
                        )
                    } else {
                        null
                    }
                try {
                    val result = fetchWithRetry(adapter, url, totalWeeks)
                    // 服务端已认可这份会话：此时才把本轮响应里的 Cookie 轮换写进快照
                    cookieStore.commitScope(scope)
                    result
                } finally {
                    cookieStore.endScope(scope)
                }
            }

        /**
         * 写入作用域的主机集合：快照记录过的域 + 教务主机 + 适配器统一认证入口的同校主机。
         *
         * 后者不能省：老快照里可能还没有认证域（历史版本只存了教务 Cookie），
         * 但会话过期时的静默恢复会访问统一认证域并收到新票据，这些 `Set-Cookie`
         * 必须能进快照，否则下一轮又得从头恢复。跨校入口由 [JwCookiePlan.looksLikeAuthHost] 挡掉。
         */
        private fun scopeHosts(
            adapter: JwAdapter,
            url: String,
            host: String,
            recordedHosts: Set<String>,
        ): Set<String> {
            val ssoHost =
                runCatching { adapter.ssoEntry(url) }
                    .getOrNull()
                    ?.let { JwCookiePlan.hostOfUrl(it) }
                    ?.takeIf { JwCookiePlan.looksLikeAuthHost(it, host) }
            return recordedHosts + host + listOfNotNull(ssoHost)
        }

        /**
         * 主动保活（设计 §5.3）：只让学校看见「这个会话还在用」，不改课表。
         *
         * ## 为什么拿到锁后还要再判断一次
         * 等锁的时间里，每日同步或用户手动抓取可能已经成功——那本身就是一次活动。
         * 不再判断就会多打一次注定重复的请求。
         *
         * ## 为什么丢弃课程结果
         * 保活不是同步：写 Room、跑 Diff、发通知会把「保持登录」变成一次数据变更，
         * 用户会在毫不知情时收到课表变更提示。
         *
         * @return true = 确实发出了请求（无论学校回什么）
         */
        suspend fun keepAlive(now: Long = System.currentTimeMillis()): Boolean {
            val target = keepAliveTarget(now) ?: return false
            return sessionMutex.withLock { recheckAndFire(target, now) }
        }

        /** 保活前的本地判断；不满足条件时返回 null，调用方直接跳过、不碰网络 */
        private suspend fun keepAliveTarget(now: Long): KeepAliveTarget? {
            val settings = settingsStore.settings.first()
            val url = settings.jwUrl
            val host = JwCookiePlan.hostOfUrl(url)
            val adapter = JwAdapterRegistry.forUrl(url)
            if (!settings.autoSyncEnabled || host == null || adapter == null) return null
            val group = runCatching { cookieStore.load(host, now) }.getOrNull()
            return if (JwKeepAlivePolicy.isDue(group, settings.lastSyncTime, now)) {
                val totalWeeks = repository.activeTimetable.first()?.totalWeeks ?: DEFAULT_TOTAL_WEEKS
                KeepAliveTarget(url, host, adapter, totalWeeks)
            } else {
                null
            }
        }

        /** 临界区内重新确认条件并发出一次只读抓取 */
        private suspend fun recheckAndFire(
            target: KeepAliveTarget,
            now: Long,
        ): Boolean {
            val fresh = settingsStore.settings.first()
            val freshGroup = runCatching { cookieStore.load(target.host, now) }.getOrNull()
            if (!JwKeepAlivePolicy.isDue(freshGroup, fresh.lastSyncTime, now)) return false
            // 先记尝试时间再发请求：明确失败也要被节流挡住，不能每小时重撞
            cookieStore.markKeepAliveAttempt(target.host, now)
            fireReadOnly(target)
            return true
        }

        /**
         * 发一次只读课表抓取，结果直接丢弃。
         *
         * 失败一律吞掉并返回「请求已发出」：登录失效、解析失败、网络异常都不改变
         * 「学校那边可能已经被这次请求唤醒过」这个事实，Worker 也不需要区分它们来重试。
         */
        private suspend fun fireReadOnly(target: KeepAliveTarget) {
            val recordedHosts = runCatching { cookieRestorer.restore(target.url) }.getOrDefault(emptySet())
            val scope =
                cookieStore.beginScope(
                    group = target.host,
                    hosts = scopeHosts(target.adapter, target.url, target.host, recordedHosts),
                )
            try {
                target.adapter.fetchSchedule(client, target.url, target.totalWeeks)
                // 与正常抓取同一条底线：只有这次保活真的换回课表才提交新会话，失败不覆盖旧快照
                cookieStore.commitScope(scope)
            } catch (e: CancellationException) {
                throw e
            } catch (_: JwException) {
                // 登录失效 / 页面结构变化：请求已经发出去，只是学校没给会话续期
            } catch (_: IOException) {
                // 网络抖动：由 Worker 的有限重试兜住
            } finally {
                cookieStore.endScope(scope)
            }
        }

        /** 一次保活请求的目标：本地判断通过后就不再变，避免临界区内重复解析 */
        private data class KeepAliveTarget(
            val url: String,
            val host: String,
            val adapter: JwAdapter,
            val totalWeeks: Int,
        )

        /**
         * 学校 WAF / 源站抖动时常返回 5xx 或直接断连，单次失败不代表真的不可用。
         * 会话过期（NeedsLogin）交给 WebView 处理，页面结构错误（ParseFailed）重试也不会好，均不重试。
         */
        private suspend fun fetchWithRetry(
            adapter: JwAdapter,
            url: String,
            totalWeeks: Int,
        ): JwFetchResult {
            var last: Exception? = null
            repeat(FETCH_ATTEMPTS) { attempt ->
                try {
                    return adapter.fetchSchedule(client, url, totalWeeks)
                } catch (e: JwException.NeedsLogin) {
                    throw e
                } catch (e: JwException.NetworkFailed) {
                    last = e
                } catch (e: IOException) {
                    last = e
                }
                if (attempt < FETCH_ATTEMPTS - 1) {
                    delay(FETCH_RETRY_DELAY_MS * (attempt + 1))
                }
            }
            throw last ?: JwException.NetworkFailed("网络异常")
        }

        /** 抓课表时顺带抓成绩（同一会话，适配器各自实现）：失败静默，不影响课表结果 */
        private suspend fun syncGradesBestEffort(
            adapter: JwAdapter,
            url: String,
        ) {
            try {
                val records = adapter.fetchGrades(client, url)
                if (records.isNotEmpty()) {
                    gradeDao.replaceAll(records.map { it.toEntity() })
                    settingsStore.setGradesFetchedAt(System.currentTimeMillis())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 成绩页结构变化/网络抖动不应影响课表同步
            }
        }

        /**
         * 手动抓取：返回预览，由用户确认后应用。
         * [urlOverride] 传当前 WebView 地址，可让 URP / 树维 直接复用已带参数的课表页。
         */
        suspend fun fetchForPreview(urlOverride: String? = null): FetchResult =
            fetchPreview(syncMode = false, urlOverride = urlOverride)

        /** 自动同步：抓取 → 护栏检查 → 直接应用 → 通知变更 */
        suspend fun syncNow(notify: Boolean = true): FetchResult =
            when (val result = fetchPreview(syncMode = true)) {
                is FetchResult.Success -> {
                    val warning = result.preview.warning
                    if (warning != null) {
                        if (notify) Notifications.showSyncFailed(context, needsLogin = false, reason = warning)
                        FetchResult.Failed(warning, retryable = false)
                    } else {
                        repository.applyImport(result.preview, applyConflicts = false)
                        val changes =
                            result.preview.addedCount + result.preview.changedCount + result.preview.removedCount
                        if (notify && changes > 0) {
                            Notifications.showSyncChanged(context, result.preview.summary())
                        }
                        result
                    }
                }
                is FetchResult.Failed -> {
                    if (notify) Notifications.showSyncFailed(context, result.needsLogin, result.message)
                    result
                }
                FetchResult.NoConfig -> result
            }

        /**
         * 抓取成功后补存 WebView 侧的会话 Cookie。
         *
         * ## 为什么在同步层而不是 ViewModel
         * 「哪些页面算本次会话」「怎么读 Cookie」「写进哪份快照」都是会话持久化的知识，
         * 与页面无关；放在这里，将来别的入口（脚本导入、考试抓取）要补存时不用重复实现。
         * 教务地址以当前设置为准，与 [fetchPreview] 同一个来源。
         *
         * @param visitedUrls 本次会话实际访问过的 HTTP(S) 页面
         */
        suspend fun persistWebViewSession(visitedUrls: Collection<String>) {
            val jwUrl = settingsStore.settings.first().jwUrl
            if (jwUrl.isBlank() || visitedUrls.isEmpty()) return
            runCatching { cookieRestorer.captureFromWebView(jwUrl = jwUrl, visitedUrls = visitedUrls) }
        }

        private companion object {
            /** 首次 + 一次退避重试，覆盖学校 WAF 的短时抖动；后台同步还有 WorkManager 层重试 */
            const val FETCH_ATTEMPTS = 2
            const val FETCH_RETRY_DELAY_MS = 800L

            /** 课表还没建过时给适配器的兜底周数（与 [fetchPreview] 同源，避免两处数字走散） */
            const val DEFAULT_TOTAL_WEEKS = 20
        }
    }
