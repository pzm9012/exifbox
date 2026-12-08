package com.fmyron.exifbox.domain

/**
 * 一次批量写入/撤销任务的后台保活会话。
 *
 * - Android：大批量（> 20 张）启动 dataSync 前台服务并刷新通知栏进度，防止切后台被系统挂起；
 * - iOS：调用 `UIApplication.beginBackgroundTaskWithName`，系统即将回收后台时间时置位 [isExpiring]，
 *   写循环在下一张开始前安全暂停，保留已完成历史与未处理选区。
 */
interface BackgroundTaskSession {
    /** 系统即将终止后台执行时变为 true；批处理循环在每张照片开始前轮询此标记。 */
    val isExpiring: Boolean

    /** 刷新当前处理进度（completed / total），供前台服务通知展示。 */
    fun updateProgress(completed: Int, total: Int)

    /** 结束保活会话（停止前台服务或 endBackgroundTask），需保证幂等。 */
    fun finish()
}

interface BackgroundTaskGuard {
    fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession

    companion object {
        /** Android 前台服务启动阈值（小批量不弹常驻通知打扰用户，见 PROJECT §4.6）。 */
        const val FOREGROUND_SERVICE_THRESHOLD: Int = 20
    }
}

/** 无需保活或单测默认使用的空实现。 */
object NoOpBackgroundTaskGuard : BackgroundTaskGuard {
    private object NoOpSession : BackgroundTaskSession {
        override val isExpiring: Boolean = false
        override fun updateProgress(completed: Int, total: Int) = Unit
        override fun finish() = Unit
    }

    override fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession = NoOpSession
}
