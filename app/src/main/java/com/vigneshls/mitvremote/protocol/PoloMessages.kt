package com.vigneshls.mitvremote.protocol

/**
 * Pairing ("polo") messages sent on port 6467. Field numbers follow polo.proto:
 * OuterMessage { 1 protocol_version, 2 status, 10 pairing_request, 11 pairing_request_ack,
 * 20 options, 30 configuration, 31 configuration_ack, 40 secret, 41 secret_ack }.
 */
object Polo {
    const val PROTOCOL_VERSION = 2
    const val STATUS_OK = 200
    const val STATUS_ERROR = 400
    const val STATUS_BAD_CONFIGURATION = 401
    const val STATUS_BAD_SECRET = 402

    const val F_PAIRING_REQUEST = 10
    const val F_PAIRING_REQUEST_ACK = 11
    const val F_OPTIONS = 20
    const val F_CONFIGURATION = 30
    const val F_CONFIGURATION_ACK = 31
    const val F_SECRET = 40
    const val F_SECRET_ACK = 41

    const val ENCODING_HEXADECIMAL = 3
    const val ROLE_INPUT = 1
    const val CODE_LENGTH = 6

    private fun outer(body: ProtoWriter.() -> Unit, status: Int = STATUS_OK): ByteArray =
        ProtoWriter().int(1, PROTOCOL_VERSION).int(2, status).apply(body).toByteArray()

    fun pairingRequest(clientName: String, serviceName: String = "atvremote"): ByteArray = outer({
        message(F_PAIRING_REQUEST) { string(1, serviceName); string(2, clientName) }
    })

    fun options(): ByteArray = outer({
        message(F_OPTIONS) {
            message(1) { int(1, ENCODING_HEXADECIMAL); int(2, CODE_LENGTH) }
            int(3, ROLE_INPUT)
        }
    })

    fun configuration(): ByteArray = outer({
        message(F_CONFIGURATION) {
            message(1) { int(1, ENCODING_HEXADECIMAL); int(2, CODE_LENGTH) }
            int(2, ROLE_INPUT)
        }
    })

    fun secret(secret: ByteArray): ByteArray = outer({ message(F_SECRET) { bytes(1, secret) } })

    /** Which pairing step a received OuterMessage carries. */
    enum class Kind { PAIRING_REQUEST, PAIRING_REQUEST_ACK, OPTIONS, CONFIGURATION, CONFIGURATION_ACK, SECRET, SECRET_ACK, UNKNOWN }

    data class Received(val status: Int, val kind: Kind, val raw: ProtoMessage)

    fun parse(bytes: ByteArray): Received {
        val m = ProtoMessage.parse(bytes)
        val kind = when {
            m.has(F_PAIRING_REQUEST_ACK) -> Kind.PAIRING_REQUEST_ACK
            m.has(F_OPTIONS) -> Kind.OPTIONS
            m.has(F_CONFIGURATION_ACK) -> Kind.CONFIGURATION_ACK
            m.has(F_SECRET_ACK) -> Kind.SECRET_ACK
            m.has(F_PAIRING_REQUEST) -> Kind.PAIRING_REQUEST
            m.has(F_CONFIGURATION) -> Kind.CONFIGURATION
            m.has(F_SECRET) -> Kind.SECRET
            else -> Kind.UNKNOWN
        }
        return Received(m.int(2), kind, m)
    }
}
