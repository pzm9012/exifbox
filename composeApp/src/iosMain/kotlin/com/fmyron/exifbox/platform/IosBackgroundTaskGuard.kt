package com.fmyron.exifbox.platform

import com.fmyron.exifbox.domain.BackgroundTaskGuard
import com.fmyron.exifbox.domain.BackgroundTaskSession
import platform.Foundation.NSLock
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * iOS 端后台保活守卫：申请 `UIApplication.beginBackgroundTaskWithName`，
 * 系统即将回收后台时间时在 expirationHandler 里置位 `isExpiring = true` 并释放任务 ID，
 * 由上层写循环安全停步并保留已完成历史与剩余选区。
 */
class IosBackgroundTaskGuard : BackgroundTaskGuard {

    override fun beginBatchTask(title: String, totalCount: Int): BackgroundTaskSession {
        if (totalCount <= 0) return NoOpSession

        val session = IosBackgroundTaskSession()
        val taskId = UIApplication.sharedApplication.beginBackgroundTaskWithName(title) {
            session.markExpiringAndEnd()
        }
        session.attach(taskId)
        return session
    }

    private class IosBackgroundTaskSession : BackgroundTaskSession {
        private val lock = NSLock()
        private var expiring: Boolean = false
        private var taskId: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid

        override val isExpiring: Boolean
            get() {
                lock.lock()
                return try {
                    expiring
                } finally {
                    lock.unlock()
                }
            }

        fun attach(id: UIBackgroundTaskIdentifier) {
            val idToEnd: UIBackgroundTaskIdentifier
            lock.lock()
            try {
                if (expiring) {
                    idToEnd = id
                } else {
                    taskId = id
                    idToEnd = UIBackgroundTaskInvalid
                }
            } finally {
                lock.unlock()
            }
            if (idToEnd != UIBackgroundTaskInvalid) {
                endOnMain(idToEnd)
            }
        }

        fun markExpiringAndEnd() {
            val idToEnd: UIBackgroundTaskIdentifier
            lock.lock()
            try {
                expiring = true
                idToEnd = taskId
                taskId = UIBackgroundTaskInvalid
            } finally {
                lock.unlock()
            }
            if (idToEnd != UIBackgroundTaskInvalid) {
                // expiration handler 里必须同步结束：再 dispatch 到下一个主队列轮次已经太晚，
                // 系统可能先挂起进程（历史还没落盘，重启后就撤不回来）
                endNow(idToEnd)
            }
        }

        override fun updateProgress(completed: Int, total: Int) = Unit

        override fun finish() {
            val idToEnd: UIBackgroundTaskIdentifier
            lock.lock()
            try {
                idToEnd = taskId
                taskId = UIBackgroundTaskInvalid
            } finally {
                lock.unlock()
            }
            if (idToEnd != UIBackgroundTaskInvalid) {
                endOnMain(idToEnd)
            }
        }

        private fun endOnMain(id: UIBackgroundTaskIdentifier) {
            dispatch_async(dispatch_get_main_queue()) {
                endNow(id)
            }
        }

        private fun endNow(id: UIBackgroundTaskIdentifier) {
            UIApplication.sharedApplication.endBackgroundTask(id)
        }
    }

    private object NoOpSession : BackgroundTaskSession {
        override val isExpiring: Boolean = false
        override fun updateProgress(completed: Int, total: Int) = Unit
        override fun finish() = Unit
    }
}
