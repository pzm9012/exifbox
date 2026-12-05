package com.fmyron.exifbox.domain.usecase

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone

actual fun currentUtcOffsetMinutes(): Int {
    val seconds = NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate())
    return (seconds / 60L).toInt()
}
