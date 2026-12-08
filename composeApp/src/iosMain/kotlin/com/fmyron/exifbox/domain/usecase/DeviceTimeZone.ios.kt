package com.fmyron.exifbox.domain.usecase

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970

actual fun currentUtcOffsetMinutes(): Int {
    val seconds = NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate())
    return (seconds / 60L).toInt()
}

actual fun currentEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
