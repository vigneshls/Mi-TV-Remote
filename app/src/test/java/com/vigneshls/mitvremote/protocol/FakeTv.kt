package com.vigneshls.mitvremote.protocol

import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Collections
import java.util.concurrent.LinkedBlockingQueue
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * A stand-in for the Mi TV's "Android TV Remote Service", run on the test machine. It speaks the
 * same TLS + protobuf protocol on two ports, with its own self-signed certificate, and only
 * accepts control connections from a client certificate it has paired with.
 *
 * The pairing secret is computed here independently of PairingSecret, the way the
 * androidtv-remote Node library does it (hex strings of modulus and "0" + exponent).
 */
class FakeTv(private val tvFeatures: Int = 622, private val rejectMarketLinks: Boolean = false) : AutoCloseable {
    val identity = ClientIdentity.generate("FakeMiTV")
    val codes = LinkedBlockingQueue<String>()
    val received = LinkedBlockingQueue<ProtoMessage>()
    val pairedClients: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val ctx: SSLContext
    val pairingServer: SSLServerSocket
    val remoteServer: SSLServerSocket
    @Volatile private var running = true

    init {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(identity.keyStore(), ClientIdentity.PASSWORD)
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, arrayOf(trustAll), null)
        pairingServer = newServer()
        remoteServer = newServer()
        thread { acceptLoop(pairingServer, ::handlePairing) }
        thread { acceptLoop(remoteServer, ::handleRemote) }
    }

    private fun newServer(): SSLServerSocket =
        (ctx.serverSocketFactory.createServerSocket(0, 5, InetAddress.getLoopbackAddress()) as SSLServerSocket).apply { needClientAuth = true }

    private fun thread(block: () -> Unit) = Thread(block).apply { isDaemon = true; start() }

    private fun acceptLoop(server: ServerSocket, handler: (SSLSocket) -> Unit) {
        while (running) {
            val s = runCatching { server.accept() as SSLSocket }.getOrNull() ?: return
            thread { runCatching { s.use(handler) } }
        }
    }

    private fun clientCert(s: SSLSocket): X509Certificate {
        s.startHandshake()
        return s.session.peerCertificates.first() as X509Certificate
    }

    private fun handlePairing(s: SSLSocket) {
        val client = clientCert(s)
        val input = s.inputStream
        val out = s.outputStream
        fun reply(field: Int, status: Int = Polo.STATUS_OK, body: ProtoWriter.() -> Unit = {}) =
            Framing.write(out, ProtoWriter().int(1, 2).int(2, status).message(field, body).toByteArray())

        var expectedSecret: ByteArray? = null
        while (true) {
            val m = ProtoMessage.parse(Framing.read(input))
            received.add(m)
            when {
                m.has(Polo.F_PAIRING_REQUEST) -> reply(Polo.F_PAIRING_REQUEST_ACK) { string(1, "FakeMiTV") }
                m.has(Polo.F_OPTIONS) -> reply(Polo.F_OPTIONS) {
                    message(1) { int(1, Polo.ENCODING_HEXADECIMAL); int(2, 6) }
                    int(3, Polo.ROLE_INPUT)
                }
                m.has(Polo.F_CONFIGURATION) -> {
                    val suffix = ByteArray(2).also { SecureRandom().nextBytes(it) }
                    val hash = nodeStyleHash(client, identity.certificate, suffix)
                    expectedSecret = hash
                    codes.add("%02X%02X%02X".format(hash[0], suffix[0], suffix[1]))
                    reply(Polo.F_CONFIGURATION_ACK)
                }
                m.has(Polo.F_SECRET) -> {
                    val got = m.message(Polo.F_SECRET)!!.bytes(1)
                    if (got != null && expectedSecret != null && got.contentEquals(expectedSecret)) {
                        pairedClients.add(client.sha256Hex())
                        reply(Polo.F_SECRET_ACK) { bytes(1, got) }
                    } else {
                        Framing.write(out, ProtoWriter().int(1, 2).int(2, Polo.STATUS_BAD_SECRET).toByteArray())
                        return
                    }
                }
                else -> return
            }
        }
    }

    private fun handleRemote(s: SSLSocket) {
        val client = clientCert(s)
        if (client.sha256Hex() !in pairedClients) return // the real TV drops unknown clients
        val input = s.inputStream
        val out = s.outputStream
        Framing.write(out, ProtoWriter().message(Remote.F_CONFIGURE) {
            int(1, tvFeatures)
            message(2) { string(1, "MiTV-4X"); string(2, "Xiaomi"); int(3, 1); string(4, "1"); string(5, "com.google.android.tv.remote.service"); string(6, "5.2") }
        }.toByteArray())
        val cfg = ProtoMessage.parse(Framing.read(input)); received.add(cfg)
        Framing.write(out, ProtoWriter().message(Remote.F_SET_ACTIVE) {}.toByteArray())
        val act = ProtoMessage.parse(Framing.read(input)); received.add(act)
        Framing.write(out, ProtoWriter().message(Remote.F_START) { bool(1, true) }.toByteArray())
        Framing.write(out, ProtoWriter().message(Remote.F_SET_VOLUME_LEVEL) { int(6, 100); int(7, 15) }.toByteArray())
        Framing.write(out, ProtoWriter().message(Remote.F_PING_REQUEST) { int(1, 41); int(2, 1) }.toByteArray())
        while (running) {
            val m = ProtoMessage.parse(Framing.read(input))
            received.add(m)
            // Like the Mi TV 4X: package links ("market://launch?id=...") are answered with remote_error.
            val link = m.message(Remote.F_APP_LINK_LAUNCH)?.string(1)
            if (rejectMarketLinks && link != null && link.startsWith("market://")) {
                Framing.write(out, ProtoWriter().message(Remote.F_ERROR) { bool(1, true); bytes(2, m.let { Remote.appLink(link) }) }.toByteArray())
            }
        }
    }

    override fun close() {
        running = false
        runCatching { pairingServer.close() }
        runCatching { remoteServer.close() }
    }

    companion object {
        fun nodeStyleHash(client: X509Certificate, server: X509Certificate, suffix: ByteArray): ByteArray {
            fun hexBytes(h: String): ByteArray { val s = if (h.length % 2 == 1) "0$h" else h; return BigInteger(s, 16).toByteArray().let { if (it.size * 2 > s.length) it.copyOfRange(1, it.size) else it } }
            val c = client.publicKey as RSAPublicKey
            val sv = server.publicKey as RSAPublicKey
            val md = MessageDigest.getInstance("SHA-256")
            md.update(hexBytes(c.modulus.toString(16)))
            md.update(hexBytes("0" + c.publicExponent.toString(16)))
            md.update(hexBytes(sv.modulus.toString(16)))
            md.update(hexBytes("0" + sv.publicExponent.toString(16)))
            md.update(suffix)
            return md.digest()
        }
    }
}
