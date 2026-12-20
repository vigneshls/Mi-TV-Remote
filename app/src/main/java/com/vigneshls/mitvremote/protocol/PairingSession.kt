package com.vigneshls.mitvremote.protocol

import java.io.Closeable

/**
 * Pairing on port 6467. Blocking: call from a background thread.
 *
 * 1. [start] sends the pairing request, options and configuration. The TV then shows a 6-character code.
 * 2. [finish] sends the secret derived from that code and waits for the TV to accept it.
 */
class PairingSession(
    private val host: String,
    private val identity: ClientIdentity,
    private val clientName: String,
    private val port: Int = PAIRING_PORT,
) : Closeable {
    private var connection: Tls.Connection? = null

    val serverCertificate get() = connection?.serverCertificate

    fun start() {
        val conn = Tls.connect(host, port, identity, readTimeoutMs = 15000)
        connection = conn
        val out = conn.socket.outputStream
        val input = conn.socket.inputStream
        Framing.write(out, Polo.pairingRequest(clientName))
        while (true) {
            val msg = Polo.parse(Framing.read(input))
            checkStatus(msg)
            when (msg.kind) {
                Polo.Kind.PAIRING_REQUEST_ACK -> Framing.write(out, Polo.options())
                Polo.Kind.OPTIONS -> Framing.write(out, Polo.configuration())
                Polo.Kind.CONFIGURATION_ACK -> {
                    // The TV is now showing the code; give the user time to type it.
                    conn.socket.soTimeout = 0
                    return
                }
                else -> throw ProtocolException("Unexpected pairing message: ${msg.kind}")
            }
        }
    }

    /** Returns the TV certificate's SHA-256 fingerprint, to pin for later connections. */
    fun finish(rawCode: String): String {
        val conn = connection ?: throw IllegalStateException("start() first")
        val code = rawCode.trim().uppercase()
        if (!PairingSecret.isValidCode(code)) throw WrongCodeException(sentToTv = false)
        val secret = PairingSecret.compute(identity.certificate, conn.serverCertificate, code)
        if (!PairingSecret.matchesCheckByte(secret, code)) throw WrongCodeException(sentToTv = false)
        conn.socket.soTimeout = 15000
        Framing.write(conn.socket.outputStream, Polo.secret(secret))
        val msg = Polo.parse(Framing.read(conn.socket.inputStream))
        if (msg.status == Polo.STATUS_BAD_SECRET) throw WrongCodeException(sentToTv = true)
        checkStatus(msg)
        if (msg.kind != Polo.Kind.SECRET_ACK) throw ProtocolException("Unexpected pairing message: ${msg.kind}")
        return conn.serverCertificate.sha256Hex()
    }

    private fun checkStatus(msg: Polo.Received) {
        if (msg.status != Polo.STATUS_OK) throw ProtocolException("TV refused pairing (status ${msg.status})")
    }

    override fun close() {
        runCatching { connection?.socket?.close() }
        connection = null
    }

    companion object {
        const val PAIRING_PORT = 6467
    }
}
