package com.vigneshls.mitvremote.protocol

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Pairs with and drives [FakeTv] over real TLS sockets on localhost. */
class EndToEndTest {
    private val tv = FakeTv()
    private val phone = ClientIdentity.generate()
    private val host = "127.0.0.1"

    @After fun tearDown() = tv.close()

    private fun pair(): String {
        PairingSession(host, phone, "Test phone", tv.pairingServer.localPort).use { p ->
            p.start()
            val code = tv.codes.poll(5, TimeUnit.SECONDS)!!
            return p.finish(code)
        }
    }

    private fun nextWith(field: Int): ProtoMessage {
        while (true) {
            val m = tv.received.poll(5, TimeUnit.SECONDS) ?: fail("TV received nothing with field $field") as Nothing
            if (m.has(field)) return m
        }
    }

    @Test fun pairsWithCorrectCodeAndPinsTvCertificate() {
        val fp = pair()
        assertEquals(tv.identity.certificate.sha256Hex(), fp)
        assertTrue(phone.certificate.sha256Hex() in tv.pairedClients)
        val req = nextWith(Polo.F_PAIRING_REQUEST).message(Polo.F_PAIRING_REQUEST)!!
        assertEquals("atvremote", req.string(1))
        assertEquals("Test phone", req.string(2))
    }

    @Test fun ourSecretMatchesIndependentImplementation() {
        val suffix = byteArrayOf(0x3C, 0x0A)
        val expected = FakeTv.nodeStyleHash(phone.certificate, tv.identity.certificate, suffix)
        val code = "%02X3C0A".format(expected[0])
        val ours = PairingSecret.compute(phone.certificate, tv.identity.certificate, code)
        assertTrue(expected.contentEquals(ours))
        assertTrue(PairingSecret.matchesCheckByte(ours, code))
    }

    @Test fun mistypedCodeIsCaughtBeforeSending() {
        PairingSession(host, phone, "Test phone", tv.pairingServer.localPort).use { p ->
            p.start()
            val code = tv.codes.poll(5, TimeUnit.SECONDS)!!
            // Change the first byte so the check byte can't match.
            val bad = "%02X".format((code.substring(0, 2).toInt(16) + 1) % 256) + code.substring(2)
            try { p.finish(bad); fail("expected WrongCodeException") } catch (e: WrongCodeException) { assertFalse(e.sentToTv) }
            // The session is still usable with the right code.
            p.finish(code)
        }
        assertTrue(phone.certificate.sha256Hex() in tv.pairedClients)
    }

    @Test fun unpairedPhoneIsReportedAsNotPaired() {
        val session = RemoteSession(host, phone, tv.identity.certificate.sha256Hex(), object : RemoteSession.Listener {}, tv.remoteServer.localPort)
        try { session.connect(); fail("expected NotPairedException") } catch (e: NotPairedException) { /* ok */ }
    }

    @Test fun wrongPinnedCertificateIsRejected() {
        pair()
        val session = RemoteSession(host, phone, "00".repeat(32), object : RemoteSession.Listener {}, tv.remoteServer.localPort)
        try { session.connect(); fail("expected TvCertificateChangedException") } catch (e: TvCertificateChangedException) { /* ok */ }
    }

    @Test fun remoteHandshakeKeysAppsAndPings() {
        val fp = pair()
        tv.received.clear() // drop the pairing messages; field numbers overlap with control messages
        val ready = CountDownLatch(1)
        val volume = CountDownLatch(1)
        var power = false
        val session = RemoteSession(host, phone, fp, object : RemoteSession.Listener {
            override fun onReady(model: String, vendor: String) { ready.countDown() }
            override fun onPowerState(on: Boolean) { power = on }
            override fun onVolume(level: Int, max: Int, muted: Boolean) { if (level == 15 && max == 100) volume.countDown() }
        }, tv.remoteServer.localPort)
        session.connect()
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        assertTrue(session.isReady)

        // We announce only what both sides support: 611 (ours) AND 622 (fake TV) = 610.
        val cfg = nextWith(Remote.F_CONFIGURE).message(Remote.F_CONFIGURE)!!
        assertEquals(Remote.FEATURES and 622, cfg.int(1))
        assertEquals(Remote.FEATURES and 622, nextWith(Remote.F_SET_ACTIVE).message(Remote.F_SET_ACTIVE)!!.int(1))
        assertTrue(session.supportsAppLinks)
        assertEquals(41, nextWith(Remote.F_PING_RESPONSE).message(Remote.F_PING_RESPONSE)!!.int(1))
        assertTrue(volume.await(5, TimeUnit.SECONDS))

        session.sendKey(KeyCodes.DPAD_CENTER)
        val key = nextWith(Remote.F_KEY_INJECT).message(Remote.F_KEY_INJECT)!!
        assertEquals(KeyCodes.DPAD_CENTER, key.int(1))
        assertEquals(Remote.Direction.SHORT.value, key.int(2))

        session.launchApp("https://www.netflix.com/title")
        assertEquals("https://www.netflix.com/title", nextWith(Remote.F_APP_LINK_LAUNCH).message(Remote.F_APP_LINK_LAUNCH)!!.string(1))
        session.launchApp("com.jio.media.jiotvplus")
        assertEquals("market://launch?id=com.jio.media.jiotvplus", nextWith(Remote.F_APP_LINK_LAUNCH).message(Remote.F_APP_LINK_LAUNCH)!!.string(1))

        assertTrue(power)
        session.close()
    }

    @Test fun tvWithoutAppLaunchSupportIsDetected() {
        FakeTv(tvFeatures = Remote.FEATURE_PING or Remote.FEATURE_KEY or Remote.FEATURE_POWER or Remote.FEATURE_VOLUME).use { oldTv ->
            val fp = PairingSession(host, phone, "Test phone", oldTv.pairingServer.localPort).use { p ->
                p.start(); p.finish(oldTv.codes.poll(5, TimeUnit.SECONDS)!!)
            }
            val session = RemoteSession(host, phone, fp, object : RemoteSession.Listener {}, oldTv.remoteServer.localPort)
            session.connect()
            assertFalse(session.supportsAppLinks)
            session.sendKey(KeyCodes.HOME) // keys still work
            session.close()
        }
    }

    @Test fun tvRejectingPackageLinkIsReported() {
        FakeTv(rejectMarketLinks = true).use { tv2 ->
            val fp = PairingSession(host, phone, "Test phone", tv2.pairingServer.localPort).use { p ->
                p.start(); p.finish(tv2.codes.poll(5, TimeUnit.SECONDS)!!)
            }
            val rejected = CountDownLatch(1)
            val session = RemoteSession(host, phone, fp, object : RemoteSession.Listener {
                override fun onError(message: String) = rejected.countDown()
            }, tv2.remoteServer.localPort)
            session.connect()
            session.launchApp("https://www.sunnxt.com") // accepted: no error
            assertFalse(rejected.await(500, TimeUnit.MILLISECONDS))
            session.launchApp("com.suntv.sunnxt") // sent as market://launch?id=... and rejected
            assertTrue(rejected.await(5, TimeUnit.SECONDS))
            session.close()
        }
    }

    @Test fun identityIsSavedAndReloaded() {
        val dir = kotlin.io.path.createTempDirectory("id").toFile()
        val a = ClientIdentity.loadOrCreate(dir)
        val b = ClientIdentity.loadOrCreate(dir)
        assertEquals(a.certificate.sha256Hex(), b.certificate.sha256Hex())
        assertNotNull(b.privateKey)
        dir.deleteRecursively()
    }
}
