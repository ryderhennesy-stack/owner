package app.siberia.engine

import app.siberia.engine.parser.SubscriptionInfoParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionInfoParserTest {

    @Test
    fun parsesFullHeader() {
        val info = SubscriptionInfoParser.parse(
            "upload=1073741824; download=5368709120; total=10737418240; expire=1893456000",
        )!!
        assertEquals(1_073_741_824L, info.uploadBytes)
        assertEquals(5_368_709_120L, info.downloadBytes)
        assertEquals(10_737_418_240L, info.totalBytes)
        assertEquals(1_893_456_000L, info.expireTimestampSeconds)
    }

    @Test
    fun usedBytesAndRatio() {
        val info = SubscriptionInfoParser.parse(
            "upload=1000; download=3000; total=10000; expire=1893456000",
        )!!
        assertEquals(4000L, info.usedBytes)
        assertEquals(0.4, info.usedRatio, 0.0001)
        assertTrue(info.totalKnown)
    }

    @Test
    fun missingHeaderReturnsNull() {
        assertNull(SubscriptionInfoParser.parse(null))
        assertNull(SubscriptionInfoParser.parse(""))
        assertNull(SubscriptionInfoParser.parse("   "))
    }

    @Test
    fun garbageValuesAreSkipped() {
        assertNull(SubscriptionInfoParser.parse("upload=abc; download=xyz"))
    }

    @Test
    fun zeroExpireMeansUnlimited() {
        val info = SubscriptionInfoParser.parse("upload=1; download=1; total=100; expire=0")!!
        assertNull(info.expireTimestampSeconds)
        assertFalse(info.expired)
    }
}
