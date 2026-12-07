package com.securetunnel.vpn.ui

import java.util.Locale

object FormatUtils {
    fun bytes(bytes: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024 && idx < units.size - 1) {
            value /= 1024
            idx++
        }
        return String.format(Locale.US, "%.1f %s", value, units[idx])
    }
}
