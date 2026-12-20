package com.vigneshls.mitvremote.protocol

import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Opens a TLS connection to the TV, presenting the phone's client certificate.
 *
 * The TV uses a self-signed certificate, so there is no CA to check it against. Instead we read
 * its certificate during pairing (the PIN shown on screen proves it is the right TV) and pin
 * its SHA-256 fingerprint for every later connection.
 */
object Tls {
    const val CONNECT_TIMEOUT_MS = 6000

    private class CapturingTrustManager(private val pinnedSha256: String?) : X509TrustManager {
        @Volatile var serverCert: X509Certificate? = null
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw java.security.cert.CertificateException("Not a server")

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw java.security.cert.CertificateException("No certificate from TV")
            if (pinnedSha256 != null && !leaf.sha256Hex().equals(pinnedSha256, ignoreCase = true)) {
                throw TvCertificateChangedException()
            }
            serverCert = leaf
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    class Connection(val socket: SSLSocket, val serverCertificate: X509Certificate)

    fun connect(host: String, port: Int, identity: ClientIdentity, pinnedSha256: String? = null, readTimeoutMs: Int = 15000): Connection {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(identity.keyStore(), ClientIdentity.PASSWORD)
        val tm = CapturingTrustManager(pinnedSha256)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, arrayOf(tm), null)

        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            raw.tcpNoDelay = true
            raw.soTimeout = readTimeoutMs
            val ssl = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            try {
                ssl.startHandshake()
            } catch (e: Exception) {
                ssl.close()
                if (generateSequence<Throwable>(e) { it.cause }.any { it is TvCertificateChangedException }) throw TvCertificateChangedException()
                throw e
            }
            val cert = tm.serverCert ?: (ssl.session.peerCertificates.first() as X509Certificate)
            return Connection(ssl, cert)
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw e
        }
    }
}

class TvCertificateChangedException :
    ProtocolException("The TV's security certificate changed (for example after a reset). Pair again.")

class NotPairedException(cause: Throwable? = null) :
    ProtocolException("This phone isn't paired with the TV yet.", cause)

/** [sentToTv] is false when the code failed our own check and the TV is still waiting for a code. */
class WrongCodeException(val sentToTv: Boolean) :
    ProtocolException("That code doesn't match the one on the TV. Check it and try again.")
