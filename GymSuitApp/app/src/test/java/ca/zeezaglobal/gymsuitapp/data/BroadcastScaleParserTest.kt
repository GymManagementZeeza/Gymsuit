package ca.zeezaglobal.gymsuitapp.data

import ca.zeezaglobal.gymsuitapp.data.scale.BroadcastScaleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastScaleParserTest {

    private fun hex(s: String) = s.split(' ').map { it.toInt(16).toByte() }.toByteArray()

    private val address = "FE:FA:00:47:56:32"

    @Test
    fun readsLiveWeightFromCapturedAdvert() {
        val r = BroadcastScaleParser.parse(
            hex("04 09 74 7A 63 10 FF C0 C0 23 C3 00 00 00 02 24 FE FA 00 47 56 32"), address
        )!!
        assertEquals(91.55, r.kg, 0.001)
        assertFalse(r.final)
    }

    @Test
    fun readsFinalWeight() {
        val r = BroadcastScaleParser.parse(
            hex("04 09 74 7A 63 10 FF C0 F6 23 B4 13 88 00 02 25 FE FA 00 47 56 32"), address
        )!!
        assertEquals(91.40, r.kg, 0.001)
        assertTrue(r.final)
    }

    @Test
    fun ignoresOtherDevices() {
        // Same layout, but the trailing address is not the sender's.
        assertNull(BroadcastScaleParser.parse(
            hex("04 09 74 7A 63 10 FF C0 C0 23 C3 00 00 00 02 24 FE FA 00 47 56 32"), "11:22:33:44:55:66"
        ))
        // Apple device seen nearby.
        assertNull(BroadcastScaleParser.parse(
            hex("02 01 1A 02 0A 08 0B FF 4C 00 10 06 33 1D 74 5D B4 48"), "56:F8:82:E1:95:D1"
        ))
    }
}
