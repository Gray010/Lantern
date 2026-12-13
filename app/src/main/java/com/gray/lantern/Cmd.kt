package com.gray.lantern

// Every command is 9 bytes, 7E ... EF. Sources: hand tests (colour, brightness, on, off) and the btsnoop capture (the rest).
object Cmd {
    private fun cmd(vararg v: Int) = ByteArray(9) { v[it].toByte() }
    private fun pct(v: Int) = v.coerceIn(0, 100)
    private fun byte(v: Int) = v.coerceIn(0, 255)

    fun on() = cmd(0x7E, 0x04, 0x04, 0xF0, 0x00, 0x01, 0xFF, 0x00, 0xEF)
    fun off() = cmd(0x7E, 0x04, 0x04, 0x00, 0x00, 0x00, 0xFF, 0x00, 0xEF)
    // b1/b7: old format 00/00, official app's capture 07/10; which is better is still being tested.
    fun rawFmt(b1: Int, b7: Int, s4: Int, s5: Int, s6: Int) = cmd(0x7E, byte(b1), 0x05, 0x03, byte(s4), byte(s5), byte(s6), byte(b7), 0xEF)
    // order[i] = channel (0 red, 1 green, 2 blue) that slot 4+i lights; saved by Store.pinOrder. Default = this strip's verified pin check: 4 green, 5 blue, 6 red.
    @Volatile var order = intArrayOf(1, 2, 0)
    fun validOrder(o: IntArray) = o.size == 3 && o.sorted() == listOf(0, 1, 2)
    fun colorFmt(b1: Int, b7: Int, r: Int, g: Int, b: Int) = intArrayOf(r, g, b).let { c -> val o = order; rawFmt(b1, b7, c[o[0]], c[o[1]], c[o[2]]) }
    fun color(r: Int, g: Int, b: Int) = colorFmt(0x00, 0x00, r, g, b)
    // Phone music frame: the format the official app streams in its phone-mic mode; the strip's music effect draws it.
    fun music(r: Int, g: Int, b: Int) = colorFmt(0x07, 0x20, r, g, b)
    fun bright(v: Int) = cmd(0x7E, 0x00, 0x01, pct(v), 0x00, 0x00, 0x00, 0x00, 0xEF)
    fun effect(id: Int) = cmd(0x7E, 0x05, 0x03, byte(id), 0x06, 0xFF, 0xFF, 0x00, 0xEF)
    fun speed(v: Int) = cmd(0x7E, 0x04, 0x02, pct(v), 0xFF, 0xFF, 0xFF, 0x00, 0xEF)
    fun mic(on: Boolean) = cmd(0x7E, 0x04, 0x07, if (on) 1 else 0, 0xFF, 0xFF, 0xFF, 0x00, 0xEF)
    fun micFx(id: Int) = cmd(0x7E, 0x07, 0x03, byte(id), 0x04, 0xFF, 0xFF, 0x00, 0xEF)
    fun sens(v: Int) = cmd(0x7E, 0x04, 0x06, pct(v), 0xFF, 0xFF, 0xFF, 0x00, 0xEF)

    fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    fun parseHex(s: String): ByteArray? {
        val h = s.filterNot { it.isWhitespace() }
        if (h.isEmpty() || h.length % 2 != 0 || !h.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
        return h.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
