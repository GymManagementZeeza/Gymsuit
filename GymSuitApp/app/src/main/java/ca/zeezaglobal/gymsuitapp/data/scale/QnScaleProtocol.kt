package ca.zeezaglobal.gymsuitapp.data.scale

/**
 * Wire format of "QN-Scale" Bluetooth scales (Tracky TR-CS10B and relatives).
 * There is no vendor documentation; this is written from community
 * reverse-engineering notes. Only live weight is decoded.
 *
 * Handshake, each step triggered by a frame from the scale:
 *   0x12 info  -> unit config (0x13) + time push (0x02)
 *   0x14       -> time sync (0x20)
 *   0x21       -> two fixed setup frames (0xA0)
 *   0x10       -> live weight
 *
 * Frames end in a checksum: the sum of all earlier bytes, modulo 256.
 */
class QnScaleProtocol(private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }) {

    data class Result(
        val replies: List<ByteArray> = emptyList(),
        val reading: Reading? = null
    )

    data class Reading(val kg: Double, val stable: Boolean)

    /** Echoed back to the scale in every command. */
    private var protocolType: Byte = 0
    private var weightDivisor = 100.0

    fun handle(frame: ByteArray): Result {
        if (frame.size < 3) return Result()
        return when (frame.u8(0)) {
            0x12 -> onInfo(frame)
            0x14 -> Result(replies = listOf(timeSync()))
            0x21 -> Result(replies = listOf(SETUP_1, SETUP_2).map(::withChecksum))
            0x10 -> onWeight(frame)
            else -> Result()
        }
    }

    private fun onInfo(frame: ByteArray): Result {
        protocolType = frame[2]
        if (frame.size > 10) weightDivisor = if (frame.u8(10) == 1) 100.0 else 10.0
        val unitKg = withChecksum(bytes(0x13, 0x09, protocolType.toInt(), 0x01, 0x10, 0, 0, 0))
        return Result(replies = listOf(unitKg, bytes(0x02) + scaleTime()))
    }

    private fun onWeight(frame: ByteArray): Result {
        // Two layouts: some models put the stability flag before the weight.
        val flagFirst = weightDivisor == 10.0 && frame.size >= 11 && frame.u8(4) <= 0x02
        if (frame.size < 6) return Result()
        val weightAt = if (flagFirst) 5 else 3
        val stable = if (flagFirst) frame.u8(4) == 0x02 else frame.u8(5) == 0x01

        var kg = (frame.u8(weightAt) * 256 + frame.u8(weightAt + 1)) / weightDivisor
        if (kg >= 250) kg /= 10 // divisor not announced correctly by some firmware
        if (kg <= 0) return Result()

        val ack = stable && protocolType == 0xFF.toByte()
        return Result(
            replies = if (ack) listOf(withChecksum(bytes(0x1F, 0x05, 0xFF, 0x10))) else emptyList(),
            reading = Reading(kg, stable)
        )
    }

    private fun timeSync() = withChecksum(bytes(0x20, 0x08, protocolType.toInt()) + scaleTime())

    /** Seconds since 2000-01-01, little-endian. */
    private fun scaleTime(): ByteArray {
        val t = nowSeconds() - SCALE_EPOCH
        return ByteArray(4) { (t shr (8 * it)).toByte() }
    }

    private fun ByteArray.u8(index: Int) = this[index].toInt() and 0xFF

    companion object {
        private const val SCALE_EPOCH = 946_684_800L

        private val SETUP_1 = bytes(0xA0, 0x0D, 0x04, 0xFE, 0, 0, 0, 0, 0, 0, 0, 0)
        private val SETUP_2 = bytes(0xA0, 0x0D, 0x02, 0x01, 0x00, 0x08, 0x00, 0x21, 0x06, 0xB8, 0x04, 0x02)

        private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        fun withChecksum(body: ByteArray): ByteArray = body + body.sumOf { it.toInt() }.toByte()
    }
}
