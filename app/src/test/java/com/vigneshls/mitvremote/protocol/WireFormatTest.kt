package com.vigneshls.mitvremote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Golden bytes were produced with Google's protobuf library from the polo.proto and
 * remotemessage.proto schemas shipped in androidtvremote2 0.3.3, so these tests check our
 * hand-written encoder against the real schema.
 */
class WireFormatTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun pairingRequest() = assertArrayEquals(hex("080210c80152120a0961747672656d6f7465120550686f6e65"), Polo.pairingRequest("Phone"))
    @Test fun options() = assertArrayEquals(hex("080210c801a201080a04080310061801"), Polo.options())
    @Test fun configuration() = assertArrayEquals(hex("080210c801f201080a04080310061001"), Polo.configuration())
    @Test fun secret() = assertArrayEquals(hex("080210c801c202050a03010203"), Polo.secret(byteArrayOf(1, 2, 3)))

    @Test fun remoteConfigure() {
        assertEquals(611, Remote.FEATURES)
        assertArrayEquals(hex("0a1c08e304121718012201312a0961747672656d6f74653205312e302e30"), Remote.configure())
    }

    @Test fun setActive() = assertArrayEquals(hex("120308e304"), Remote.setActive())
    @Test fun pingResponse() = assertArrayEquals(hex("4a020807"), Remote.pingResponse(7))
    @Test fun keyInject() = assertArrayEquals(hex("520408131003"), Remote.keyInject(KeyCodes.DPAD_UP))

    @Test fun appLinkFromPackageName() =
        assertArrayEquals(hex("d205260a246d61726b65743a2f2f6c61756e63683f69643d696e2e7374617274762e686f7473746172"), Remote.appLink("in.startv.hotstar"))

    @Test fun appLinkKeepsUrls() {
        assertEquals("https://www.youtube.com", Remote.normaliseAppLink("https://www.youtube.com"))
        assertEquals("netflix://", Remote.normaliseAppLink(" netflix:// "))
        assertEquals("market://launch?id=com.jio.media.jiotvplus", Remote.normaliseAppLink("com.jio.media.jiotvplus"))
    }

    @Test fun parseVolume() {
        val ev = Remote.parse(hex("9203043064380c")) as Remote.Event.Volume
        assertEquals(12, ev.level); assertEquals(100, ev.max); assertEquals(false, ev.muted)
    }

    @Test fun parseNegativePing() {
        val ev = Remote.parse(hex("420d08fbffffffffffffffff011001")) as Remote.Event.Ping
        assertEquals(-5, ev.val1)
        // and answer it with the same value, encoded the protobuf way (10-byte varint)
        assertEquals(-5, ProtoMessage.parse(Remote.pingResponse(-5)).message(Remote.F_PING_RESPONSE)!!.int(1))
    }

    @Test fun framingRoundTripAcrossSizes() {
        val out = ByteArrayOutputStream()
        val msgs = listOf(ByteArray(0), ByteArray(5) { 1 }, ByteArray(127) { 2 }, ByteArray(128) { 3 }, ByteArray(70000) { 4 })
        msgs.forEach { Framing.write(out, it) }
        val input = ByteArrayInputStream(out.toByteArray())
        msgs.forEach { assertArrayEquals(it, Framing.read(input)) }
        assertTrue(input.available() == 0)
    }

    @Test fun pairingCodeFormat() {
        assertTrue(PairingSecret.isValidCode("A1B2C3"))
        assertTrue(PairingSecret.isValidCode("a1b2c3"))
        assertEquals(false, PairingSecret.isValidCode("A1B2CG"))
        assertEquals(false, PairingSecret.isValidCode("A1B2C"))
    }
}
