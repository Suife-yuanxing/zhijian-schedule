package com.zhijian.schedule.core.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val networkConstraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        /** 每日一次（方案 4.10：默认每日 1 次，建议凌晨执行） */
        fun enableDaily() {
            val request =
                PeriodicWorkRequestBuilder<JwSyncWorker>(1, TimeUnit.DAYS)
                    .setConstraints(networkConstraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                    .setInitialDelay(Duration.ofHours(3))
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                JwSyncWorker.UNIQUE_DAILY,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun disableDaily() {
            WorkManager.getInstance(context).cancelUniqueWork(JwSyncWorker.UNIQUE_DAILY)
        }

        /**
         * 会话保活巡检：每小时唤醒一次，本地判断，条件满足才发一次只读请求。
         *
         * ## 为什么仍然要网络约束
         * 巡检本身不需要网络，但「需要保活时必然要网络」。没有网络时让它等网络，
         * 比立刻失败再退避重试更省电，也不会把一次可用的机会耗在无网的时间窗里。
         */
        fun enableKeepAlive() {
            val request =
                PeriodicWorkRequestBuilder<JwKeepAliveWorker>(1, TimeUnit.HOURS)
                    .setConstraints(networkConstraints)
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                JwKeepAliveWorker.UNIQUE_KEEPALIVE,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun disableKeepAlive() {
            WorkManager.getInstance(context).cancelUniqueWork(JwKeepAliveWorker.UNIQUE_KEEPALIVE)
        }

        /** 打开 App 时距上次成功抓取 > 6h 的兜底刷新 */
        fun runCatchUpIfNeeded(lastSyncTime: Long) {
            val sixHours = 6 * 60 * 60 * 1000L
            if (System.currentTimeMillis() - lastSyncTime < sixHours) return
            val request =
                OneTimeWorkRequestBuilder<JwSyncWorker>()
                    .setConstraints(networkConstraints)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                JwSyncWorker.UNIQUE_CATCHUP,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
