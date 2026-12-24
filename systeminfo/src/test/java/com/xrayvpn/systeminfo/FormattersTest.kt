package com.xrayvpn.systeminfo

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class FormattersTest {
    @Test
    fun `formats bytes`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("5.0 MB", formatBytes(5L * 1024 * 1024))
        assertEquals("8.0 GB", formatBytes(8L * 1024 * 1024 * 1024))
    }

    @Test
    fun `rejects negative bytes`() {
        assertThrows(IllegalArgumentException::class.java) {
            formatBytes(-1)
        }
    }
}
