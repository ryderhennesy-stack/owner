package com.xrayvpn

import com.xrayvpn.handler.SubscriptionParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionParserTest {
    private fun b64(data: String): String =
        java.util.Base64.getEncoder().encodeToString(data.toByteArray(Charsets.UTF_8))

    @Test
    fun `parses base64 subscription body`() {
        val body = b64(
            "vless://uuid@example.com:443#S1\ntrojan://pass@t.example.com:443#S2\n",
        )
        val links = SubscriptionParser.parse(body)
        assertEquals(2, links.size)
        assertTrue(links[0].startsWith("vless://"))
        assertTrue(links[1].startsWith("trojan://"))
    }

    @Test
    fun `parses plain text subscription body`() {
        val body = "vless://uuid@example.com:443#S1\nhttps://example.com/ignored\nss://YWVzLTI1Ni1nY206cGFzcw@example.com:8388#S3\n"
        val links = SubscriptionParser.parse(body)
        assertEquals(2, links.size)
    }

    @Test
    fun `base64 with padding and newlines decodes`() {
        val body = b64("vless://uuid@example.com:443#S1").chunked(24).joinToString("\n")
        val links = SubscriptionParser.parse(body)
        assertEquals(1, links.size)
    }

    @Test
    fun `unsupported body returns empty list`() {
        assertEquals(emptyList<String>(), SubscriptionParser.parse("<html>error</html>"))
        assertEquals(emptyList<String>(), SubscriptionParser.parse(""))
    }

    @Test
    fun `parses url-safe base64 without padding`() {
        val raw = "vless://uuid@example.com:443#S1\ntrojan://pass@t.example.com:443#S2\n"
        val b64 = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(raw.toByteArray(Charsets.UTF_8))
        val links = SubscriptionParser.parse(b64)
        assertEquals(2, links.size)
    }

    @Test
    fun `strips byte order mark`() {
        val body = "\uFEFF" + b64("vless://uuid@example.com:443#S1\n")
        val links = SubscriptionParser.parse(body)
        assertEquals(1, links.size)
    }

    @Test
    fun `parses crlf separated body`() {
        val body = "vless://uuid@example.com:443#S1\r\ntrojan://pass@t.example.com:443#S2\r\n"
        val links = SubscriptionParser.parse(body)
        assertEquals(2, links.size)
    }
}
