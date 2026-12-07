package com.zhijian.schedule.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zhijian.schedule.core.jw.JwException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException

/**
 * 教务会话主动保活巡检（设计 §5.2）。
 *
 * ## 为什么每小时唤醒却很少发请求
 * 到期判断全在本地完成：没有进入到期前窗口、没有满周期、刚试过，都直接返回，
 * 一轮巡检的成本只是读一次快照与设置。
 *
 * 用周期任务而不是「按到期时间排一次性任务」，是因为 Cookie 会轮换、会被删除，
 * 一次性任务记下的目标时间会过期；周期巡检每一轮都重新按最新快照算。
 *
 * ## 为什么全程不通知
 * 保活是后台维护，用户没有发起动作，也不产生课表变更。
 * 真正需要用户介入的登录失效，仍由每日同步的现有通知负责。
 */
@HiltWorker
class JwKeepAliveWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val syncManager: JwSyncManager,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result =
            runCatching { syncManager.keepAlive() }
                .fold(
                    onSuccess = { Result.success() },
                    onFailure = { error -> handleFailure(error) },
                )

        /**
         * 只有网络类失败值得重试：登录失效、解析失败重试也还是同样的结果，
         * 反复撞只会让学校侧多出一串无用会话。
         *
         * 任何分支都不通知——保活失败对用户没有可执行的动作。
         */
        private fun handleFailure(error: Throwable): Result {
            val network = error is IOException || error is JwException.NetworkFailed
            return if (network && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        }

        companion object {
            /** 与每日同步一致的三次上限；再多就是在学校 WAF 上反复撞墙 */
            const val MAX_ATTEMPTS = 3
            const val UNIQUE_KEEPALIVE = "jw_session_keepalive"
        }
    }
