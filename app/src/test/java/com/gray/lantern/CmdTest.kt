package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Test

// Expected strings are copied from the hand tests and the capture; a wrong byte fails the build.
class CmdTest {
    private fun eq(expected: String, b: ByteArray) = assertEquals(expected, Cmd.hex(b))

    @Test fun pinRemap() {
        eq("7E0005030000FF00EF", Cmd.color(255, 0, 0))
        eq("7E000503FF000000EF", Cmd.color(0, 255, 0))
        eq("7E00050300FF0000EF", Cmd.color(0, 0, 255))
    }

    @After fun resetPins() { Cmd.pins = "GBR"; Cmd.fmt1 = 0; Cmd.fmt7 = 0 }

    // slots are (pins[0], pins[1], pins[2]) in bytes 4, 5, 6
    @Test fun configurablePins() {
        Cmd.pins = "RGB"
        eq("7E000503FF000000EF", Cmd.color(255, 0, 0))
        eq("7E00050300FF0000EF", Cmd.color(0, 255, 0))
        eq("7E0005030000FF00EF", Cmd.color(0, 0, 255))
        Cmd.pins = "RBG" // slot4=r=0A, slot5=b=1E, slot6=g=14
        eq("7E0005030A1E1400EF", Cmd.color(0x0A, 0x14, 0x1E))
        Cmd.pins = "BRG" // slot4=b, slot5=r, slot6=g
        eq("7E00050300FF0000EF", Cmd.color(255, 0, 0))
    }

    @Test fun configurableFormat() {
        Cmd.pins = "RGB"; Cmd.fmt1 = 0x07; Cmd.fmt7 = 0x20
        eq("7E07050301020320EF", Cmd.color(1, 2, 3))
    }

    @Test fun onOffBright() {
        eq("7E00013200000000EF", Cmd.bright(50))
        eq("7E0404F00001FF00EF", Cmd.on())
        eq("7E0404000000FF00EF", Cmd.off())
    }

    @Test fun fromCapture() {
        eq("7E05032706FFFF00EF", Cmd.effect(0x27))
        eq("7E04022FFFFFFF00EF", Cmd.speed(0x2F))
        eq("7E040264FFFFFF00EF", Cmd.speed(0x64))
        eq("7E040701FFFFFF00EF", Cmd.mic(true))
        eq("7E040700FFFFFF00EF", Cmd.mic(false))
        eq("7E07038004FFFF00EF", Cmd.micFx(0x80))
        eq("7E040632FFFFFF00EF", Cmd.sens(0x32))
    }

    @Test fun colorFormats() {
        eq("7E070503FFFC0D10EF", Cmd.rawFmt(0x07, 0x10, 0xFF, 0xFC, 0x0D))
        eq("7E070503FF00FF20EF", Cmd.rawFmt(0x07, 0x20, 0xFF, 0x00, 0xFF))
        eq("7E07050322331110EF", Cmd.colorFmt(0x07, 0x10, 0x11, 0x22, 0x33))
    }

    @Test fun clampsOutOfRange() {
        eq("7E00016400000000EF", Cmd.bright(250))
        eq("7E0005030000FF00EF", Cmd.color(999, -5, 0))
    }

    @Test fun parseHex() {
        eq("7E0005030000FF00EF", Cmd.parseHex("7e 00 05 03 00 00 ff 00 ef")!!)
        assertNull(Cmd.parseHex("7E0"))
        assertNull(Cmd.parseHex("zz"))
        assertNull(Cmd.parseHex(""))
    }
}
