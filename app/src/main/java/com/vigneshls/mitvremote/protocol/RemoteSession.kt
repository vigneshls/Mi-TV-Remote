package com.vigneshls.mitvremote.protocol

import java.io.Closeable
import java.io.EOFException
import java.net.SocketException
import javax.net.ssl.SSLException

/**
 * Control connection on port 6466. [connect] blocks until the TV has finished the handshake,
 * then a background thread answers the TV's pings and reports events to [listener].
 */
class RemoteSession(
    private val host: String,
    private val identity: ClientIdentity,
    private val pinnedSha256: String?,
    private val listener: Listener,
    private val port: Int = REMOTE_PORT,
) : Closeable {

    interface Listener {
        fun onReady(model: String, vendor: String) {}
        fun onError(message: String) {}
        fun onPowerState(on: Boolean) {}
        fun onVolume(level: Int, max: Int, muted: Boolean) {}
        fun onDisconnected(error: Throwable?) {}
    }

    private var connection: Tls.Connection? = null
    private val writeLock = Any()
    @Volatile private var closed = false
    @Volatile var isReady = false
        private set

    /** Feature bits the TV reported (Remote.FEATURE_*); -1 until the TV has sent its configuration. */
    @Volatile var tvFeatures: Int = -1
        private set

    /** Features both sides support; we only announce what the TV can do, as the reference client does. */
    private val activeFeatures: Int get() = if (tvFeatures < 0) Remote.FEATURES else Remote.FEATURES and tvFeatures

    val supportsAppLinks: Boolean get() = tvFeatures >= 0 && (tvFeatures and Remote.FEATURE_APP_LINK) != 0

    fun connect() {
        val conn = try {
            Tls.connect(host, port, identity, pinnedSha256, readTimeoutMs = READ_TIMEOUT_MS)
        } catch (e: TvCertificateChangedException) {
            throw e
        } catch (e: SSLException) {
            // The TV drops the TLS handshake when it doesn't know our certificate.
            throw NotPairedException(e)
        }
        connection = conn
        val input = conn.socket.inputStream
        var model = ""
        var vendor = ""
        // Handshake: TV sends configure, then set_active. Answer both.
        try {
            while (!isReady) {
                when (val ev = Remote.parse(Framing.read(input))) {
                    is Remote.Event.Configure -> {
                        model = ev.model; vendor = ev.vendor
                        tvFeatures = ev.features
                        send(Remote.configure(activeFeatures))
                    }
                    is Remote.Event.SetActive -> {
                        send(Remote.setActive(activeFeatures))
                        isReady = true
                    }
                    else -> handle(ev)
                }
            }
        } catch (e: EOFException) {
            close()
            throw NotPairedException(e)
        } catch (e: SSLException) {
            close()
            throw NotPairedException(e)
        } catch (e: Exception) {
            close()
            throw e
        }
        listener.onReady(model, vendor)
        Thread({ readLoop(input) }, "tv-remote-reader").apply { isDaemon = true }.start()
    }

    private fun readLoop(input: java.io.InputStream) {
        var error: Throwable? = null
        try {
            while (!closed) handle(Remote.parse(Framing.read(input)))
        } catch (e: Throwable) {
            if (!closed) error = e
        } finally {
            isReady = false
            val wasClosed = closed
            close()
            if (!wasClosed) listener.onDisconnected(error)
        }
    }

    private fun handle(ev: Remote.Event) {
        when (ev) {
            is Remote.Event.Ping -> send(Remote.pingResponse(ev.val1))
            is Remote.Event.Start -> listener.onPowerState(ev.started)
            is Remote.Event.Volume -> listener.onVolume(ev.level, ev.max, ev.muted)
            is Remote.Event.Error -> listener.onError("The TV rejected the last command")
            is Remote.Event.Configure -> { tvFeatures = ev.features; send(Remote.configure(activeFeatures)) }
            is Remote.Event.SetActive -> send(Remote.setActive(activeFeatures))
            else -> Unit
        }
    }

    fun sendKey(keyCode: Int, direction: Remote.Direction = Remote.Direction.SHORT) = send(Remote.keyInject(keyCode, direction))

    fun launchApp(linkOrPackage: String) = send(Remote.appLink(linkOrPackage))

    private fun send(bytes: ByteArray) {
        val conn = connection ?: throw SocketException("Not connected")
        synchronized(writeLock) { Framing.write(conn.socket.outputStream, bytes) }
    }

    override fun close() {
        closed = true
        isReady = false
        runCatching { connection?.socket?.close() }
    }

    companion object {
        const val REMOTE_PORT = 6466
        /** The TV pings every few seconds; silence longer than this means the link is dead. */
        const val READ_TIMEOUT_MS = 20000
    }
}
