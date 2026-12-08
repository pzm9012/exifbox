package com.fmyron.exifbox.domain.usecase

import java.util.TimeZone

actual fun currentUtcOffsetMinutes(): Int {
    val now = System.currentTimeMillis()
    return TimeZone.getDefault().getOffset(now) / 60_000
}

actual fun currentEpochMillis(): Long = System.currentTimeMillis()
