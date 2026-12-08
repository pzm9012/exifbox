package com.fmyron.exifbox.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.fmyron.exifbox.domain.BackgroundTaskGuard
import com.fmyron.exifbox.domain.BackgroundTaskSession
import com.fmyron.exifbox.i18n.appStrings
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Android 大批量写入/撤销保活前台服务（`foregroundServiceType="dataSync"`）。
 *
 * - 超过 [BackgroundTaskGuard.FOREGROUND_SERVICE_THRESHOLD] 张时由 [AndroidBackgroundTaskGuard] 启动，
 *   防止大批量处理中途切后台被系统挂起；
 * - [onStartCommand] 永远先调用 `startForeground`，即使会话在服务真正拉起前就已结束，
 *   也会先满足 Android 8+ 的 5 秒前台契约再立刻 `stopSelf`，避免 `ForegroundServiceDidNotStartInTimeException`；
 * - 进度更新与停止走进程内直接回调，不在后台二次调 `startService`（避免 Android 8+ 后台启动限制抛异常导致通知卡死）；
 * - API 35+ 若触发 dataSync 6 小时超时，[onTimeout] 置位 [timedOut] 并主动停止服务，让写循环安全暂停。
 */
class BatchProcessingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        activeService = this
        ensureChannel()
        val generation = intent?.getLongExtra(EXTRA_GENERATION, -1L) ?: -1L
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val completed = intent?.getIntExtra(EXTRA_COMPLETED, 0) ?: 0
        val total = intent?.getIntExtra(EXTRA_TOTAL, 0) ?: 0
        val notification = buildNotification(title, completed, total)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // 若任务在 onStartCommand 执行前就已 finish（例如快速批处理），先履行 startForeground 再立刻收尾
        if (pendingStop.get() || (generation > 0L && generation != activeGeneration.get())) {
            stopNow()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut.set(true)
        stopNow()
    }

    override fun onDestroy() {
        if (activeService === this) {
            activeService = null
        }
        super.onDestroy()
    }

    internal fun updateNotification(title: String, completed: Int, total: Int) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(title, completed, total))
    }

    internal fun stopNow() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val s = appStrings()
        val channel = NotificationChannel(
            CHANNEL_ID,
            s.batchNotificationChannelName,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = s.batchNotificationChannelDescription
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, completed: Int, total: Int): Notification {
        val s = appStrings()
        val contentTitle = title.ifBlank { s.batchNotificationChannelName }
        val contentText = s.batchNotificationProgress(completed, total)
        val iconRes = applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.stat_sys_download
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setSmallIcon(iconRes)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), completed.coerceIn(0, total.coerceAtLeast(1)), total <= 0)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "exifbox_batch_processing"
        private const val NOTIFICATION_ID = 4102

        internal const val ACTION_START = "com.fmyron.exifbox.action.BATCH_START"
        internal const val EXTRA_GENERATION = "generation"
        internal const val EXTRA_TITLE = "title"
        internal const val EXTRA_COMPLETED = "completed"
        internal const val EXTRA_TOTAL = "total"

        internal val timedOut = AtomicBoolean(false)
        internal val pendingStop = AtomicBoolean(false)
        internal val activeGeneration = AtomicLong(0L)

        @Volatile
        internal var activeService: BatchProcessingService? = null
    }
}

/**
 * Android 端后台保活守卫：仅当批处理张数超过 [BackgroundTaskGuard.FOREGROUND_SERVICE_THRESHOLD] 时启动前台服务，
 * 并在 [finish] 时幂等停止。启动受系统后台限制拒绝时降级为无保活继续执行，不中断主写入流程。
 */
class AndroidBackgroundTaskGuard(
    context: Context,
) : BackgroundTaskGuard {

    private val appContext = context.applicationContext

    override fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession {
        if (totalCount <= BackgroundTaskGuard.FOREGROUND_SERVICE_THRESHOLD) {
            return NoOpSession
        }
        val generation = BatchProcessingService.activeGeneration.incrementAndGet()
        BatchProcessingService.timedOut.set(false)
        BatchProcessingService.pendingStop.set(false)
        val started = runCatching {
            val intent = Intent(appContext, BatchProcessingService::class.java).apply {
                action = BatchProcessingService.ACTION_START
                putExtra(BatchProcessingService.EXTRA_GENERATION, generation)
                putExtra(BatchProcessingService.EXTRA_TITLE, title)
                putExtra(BatchProcessingService.EXTRA_COMPLETED, 0)
                putExtra(BatchProcessingService.EXTRA_TOTAL, totalCount)
            }
            appContext.startForegroundService(intent)
            true
        }.getOrDefault(false)
        if (!started) return NoOpSession

        return object : BackgroundTaskSession {
            private val finished = AtomicBoolean(false)
            private var lastUpdateMs = 0L

            override val isExpiring: Boolean
                get() = BatchProcessingService.timedOut.get()

            override fun updateProgress(completed: Int, total: Int) {
                if (finished.get() || BatchProcessingService.activeGeneration.get() != generation) return
                val now = System.currentTimeMillis()
                // 避免高速写入时高频刷通知栏；每 250ms 或完成最后一张时刷新一次
                if (completed < total && now - lastUpdateMs < PROGRESS_THROTTLE_MS) return
                lastUpdateMs = now
                try {
                    BatchProcessingService.activeService?.updateNotification(title, completed, total)
                } catch (_: Throwable) {
                    // 进度刷新失败不影响批处理本身
                }
            }

            override fun finish() {
                if (!finished.compareAndSet(false, true)) return
                if (BatchProcessingService.activeGeneration.get() != generation) return
                BatchProcessingService.pendingStop.set(true)
                try {
                    BatchProcessingService.activeService?.stopNow()
                } catch (_: Throwable) {
                    // 服务已停止时忽略
                }
            }
        }
    }

    private object NoOpSession : BackgroundTaskSession {
        override val isExpiring: Boolean = false
        override fun updateProgress(completed: Int, total: Int) = Unit
        override fun finish() = Unit
    }

    private companion object {
        const val PROGRESS_THROTTLE_MS = 250L
    }
}
