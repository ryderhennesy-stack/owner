package com.xrayvpn.systeminfo

import java.util.Locale

private val byteUnits = arrayOf("B", "KB", "MB", "GB", "TB", "PB", "EB")

fun formatBytes(bytes: Long): String {
    require(bytes >= 0) { "bytes must be non-negative" }
    if (bytes == 0L) return "0 B"

    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < byteUnits.lastIndex) {
        value /= 1024.0
        unit++
    }

    return if (unit == 0) {
        "$bytes B"
    } else {
        String.format(Locale.US, "%.1f %s", value, byteUnits[unit])
    }
}
