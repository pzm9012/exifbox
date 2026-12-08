package com.fmyron.exifbox.domain.usecase

/**
 * 设备当前 UTC 偏移（分钟，东八区 = 480）。
 *
 * 应用不提供时区编辑能力：EXIF 里已有的 `OffsetTime*` 只读不写，
 * 需要把「本地墙钟时间」换算成时间戳（如按文件名里的毫秒时间戳还原拍摄时间、
 * 展示相册显示时间）时，一律以设备当前时区为准。平台实现见 androidMain / iosMain。
 */
expect fun currentUtcOffsetMinutes(): Int

/** 当前设备墙钟 UTC 毫秒时间戳（供历史批次落盘与过期清理使用）。 */
expect fun currentEpochMillis(): Long
