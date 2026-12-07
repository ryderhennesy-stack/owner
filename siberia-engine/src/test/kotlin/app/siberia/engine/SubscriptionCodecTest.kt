package app.siberia.engine

import app.siberia.engine.parser.SubscriptionCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubscriptionCodecTest {

    @Test
    fun decodesPlainList() {
        val lines = SubscriptionCodec.decode("ss://x@1.1.1.1:1#n\n\nvless://y@2.2.2.2:2#m")
        assertEquals(2, lines.size)
    }

    @Test
    fun decodesBase64Subscription() {
        val body = listOf(
            "trojan://pw@3.3.3.3:443#a",
            "tuic://u:p@4.4.4.4:443#b",
        ).joinToString("\n")
        val encoded = java.util.Base64.getEncoder().encodeToString(body.toByteArray())
        val lines = SubscriptionCodec.decode(encoded)
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("trojan://"))
    }

    @Test
    fun decodesUrlSafeBase64WithoutPadding() {
        val body = "ss://YWVzLTI1Ni1nY206cHc@5.5.5.5:443#c"
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(body.toByteArray()).replace("+", "-").replace("/", "_")
        val lines = SubscriptionCodec.decode(encoded)
        assertEquals(1, lines.size)
        assertTrue(lines[0].startsWith("ss://"))
    }

    @Test
    fun rejectsJson() {
        assertEquals(0, SubscriptionCodec.decode("""{"outbounds":[]}""").size)
        assertEquals(0, SubscriptionCodec.decode("").size)
    }
}
