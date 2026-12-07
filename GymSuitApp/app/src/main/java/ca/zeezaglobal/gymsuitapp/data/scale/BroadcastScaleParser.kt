package ca.zeezaglobal.gymsuitapp.data.scale

/**
 * Scales that never accept a connection and put the weight in their Bluetooth
 * advertisement instead (e.g. the Tracky scale that advertises as "tzc").
 *
 * The weight sits in a 15-byte manufacturer-data block, worked out from
 * captures of the real scale:
 *
 *   0     0xC0
 *   1     packet counter
 *   2-3   weight, big-endian, in 0.01 kg      (23 C3 = 91.55 kg)
 *   4-5   always 13 88, even with nobody on the scale (not impedance)
 *   6-7   unknown (00 02)
 *   8     status: bit 0 set = final reading   (24 measuring, 25 final)
 *   9-14  the scale's own Bluetooth address
 *
 * Captures over three weigh-ins show the scale broadcasts nothing else: no
 * impedance, so body fat and the other body metrics cannot be read from it.
 *
 * The trailing address is what identifies the format: other devices nearby
 * don't repeat their own address there.
 */
object BroadcastScaleParser {

    data class Reading(val kg: Double, val final: Boolean)

    private const val MANUFACTURER_DATA = 0xFF
    private const val BLOCK_SIZE = 15

    /** [advert] is the raw scan record, [address] the device address ("FE:FA:00:47:56:32"). */
    fun parse(advert: ByteArray, address: String): Reading? {
        val mac = address.split(':').map { it.toInt(16).toByte() }
        if (mac.size != 6) return null
        var i = 0
        while (i < advert.size) {
            val length = advert[i].toInt() and 0xFF
            if (length == 0 || i + length >= advert.size) break
            val type = advert[i + 1].toInt() and 0xFF
            if (type == MANUFACTURER_DATA && length - 1 == BLOCK_SIZE) {
                val data = advert.copyOfRange(i + 2, i + 1 + length)
                if (data.copyOfRange(9, 15).toList() == mac) return decode(data)
            }
            i += length + 1
        }
        return null
    }

    private fun decode(d: ByteArray): Reading {
        fun u16(at: Int) = (d[at].toInt() and 0xFF) * 256 + (d[at + 1].toInt() and 0xFF)
        return Reading(
            kg = u16(2) / 100.0,
            final = d[8].toInt() and 0x01 != 0
        )
    }
}
