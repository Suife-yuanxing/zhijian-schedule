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
            val totalWeeks = repository.activeTimetable.first()?.totalWeeks ?: 20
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
        ): JwFetchResult {
            val host = JwCookiePlan.hostOfUrl(url)
            var scoped = false
            if (host != null) {
                // 先恢复：restore 会返回本组已记录的教务域与认证域，
                // 写入作用域必须带上它们，否则 SSO 恢复途中换发的新票据落不进快照
                val recordedHosts = runCatching { cookieRestorer.restore(url) }.getOrDefault(emptySet())
                cookieStore.beginScope(group = host, hosts = recordedHosts + host)
                scoped = true
            }
            return try {
                fetchWithRetry(adapter, url, totalWeeks)
            } finally {
                if (scoped) cookieStore.endScope()
            }
        }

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
        }
    }
