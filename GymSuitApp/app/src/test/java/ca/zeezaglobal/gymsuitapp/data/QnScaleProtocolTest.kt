package ca.zeezaglobal.gymsuitapp.data

import ca.zeezaglobal.gymsuitapp.data.scale.QnScaleProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QnScaleProtocolTest {

    private fun frame(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun protocol() = QnScaleProtocol(nowSeconds = { 946_684_800L + 0x01020304 })

    private fun info(divisorFlag: Int) = frame(0x12, 0x0B, 0xFF, 0, 0, 0, 0, 0, 0, 0, divisorFlag)

    @Test
    fun handshakeRepliesEchoProtocolTypeAndCarryChecksums() {
        val p = protocol()
        val config = p.handle(info(1)).replies
        assertArrayEquals(frame(0x13, 0x09, 0xFF, 0x01, 0x10, 0, 0, 0, 0x2C), config[0])
        assertArrayEquals(frame(0x02, 0x04, 0x03, 0x02, 0x01), config[1])

        val sync = p.handle(frame(0x14, 0x0B, 0xFF)).replies.single()
        assertArrayEquals(frame(0x20, 0x08, 0xFF, 0x04, 0x03, 0x02, 0x01, 0x31), sync)

        val setup = p.handle(frame(0x21, 0x05, 0xFF)).replies
        assertEquals(listOf(0xAF, 0x9D), setup.map { it.last().toInt() and 0xFF })
    }

    @Test
    fun decodesLiveAndStableWeight() {
        val p = protocol()
        p.handle(info(1))
        // 0x1C52 = 7250 -> 72.50 kg
        val live = p.handle(frame(0x10, 0x0B, 0xFF, 0x1C, 0x52, 0x00, 0, 0, 0, 0))
        assertEquals(72.5, live.reading!!.kg, 0.001)
        assertFalse(live.reading!!.stable)
        assertTrue(live.replies.isEmpty())

        val stable = p.handle(frame(0x10, 0x0B, 0xFF, 0x1C, 0x52, 0x01, 0, 0, 0, 0))
        assertTrue(stable.reading!!.stable)
        assertArrayEquals(frame(0x1F, 0x05, 0xFF, 0x10, 0x33), stable.replies.single())
    }

    @Test
    fun decodesFlagFirstLayout() {
        val p = protocol()
        p.handle(info(0))
        // 0x02D5 = 725 -> 72.5 kg
        val r = p.handle(frame(0x10, 0x0B, 0xFF, 0x00, 0x02, 0x02, 0xD5, 0, 0, 0, 0)).reading!!
        assertEquals(72.5, r.kg, 0.001)
        assertTrue(r.stable)
    }

    @Test
    fun ignoresShortAndUnknownFrames() {
        val p = protocol()
        assertNull(p.handle(frame(0x10, 0x01)).reading)
        assertNull(p.handle(frame(0x10, 0x04, 0xFF, 0x1C)).reading)
        assertTrue(p.handle(frame(0xA1, 0x05, 0xFF)).replies.isEmpty())
    }
}
