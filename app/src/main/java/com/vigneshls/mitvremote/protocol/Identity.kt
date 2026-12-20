package com.vigneshls.mitvremote.protocol

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/** The phone's own RSA key and self-signed certificate. The TV remembers this certificate once paired. */
class ClientIdentity(val privateKey: PrivateKey, val certificate: X509Certificate) {

    fun keyStore(): KeyStore {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        ks.load(null, null)
        ks.setKeyEntry(ALIAS, privateKey, PASSWORD, arrayOf(certificate))
        return ks
    }

    companion object {
        const val ALIAS = "atvremote"
        val PASSWORD = CharArray(0)

        fun generate(commonName: String = "atvremote"): ClientIdentity {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048, SecureRandom())
            val kp = kpg.generateKeyPair()
            val name = X500Name("CN=$commonName, O=MI-Remote, C=IN")
            val now = System.currentTimeMillis()
            val builder = JcaX509v3CertificateBuilder(
                name,
                BigInteger(64, SecureRandom()).abs().add(BigInteger.ONE),
                Date(now - 24L * 3600 * 1000),
                Date(now + 10L * 365 * 24 * 3600 * 1000),
                name,
                kp.public,
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
            val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
            return ClientIdentity(kp.private, cert)
        }

        /** Loads the identity kept in [dir], creating and saving a new one on first use. */
        fun loadOrCreate(dir: File): ClientIdentity {
            val keyFile = File(dir, "client_key.pk8")
            val certFile = File(dir, "client_cert.der")
            if (keyFile.exists() && certFile.exists()) {
                runCatching {
                    val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                    val cert = CertificateFactory.getInstance("X.509")
                        .generateCertificate(certFile.inputStream()) as X509Certificate
                    return ClientIdentity(key, cert)
                }
            }
            val id = generate()
            dir.mkdirs()
            keyFile.writeBytes(id.privateKey.encoded)
            certFile.writeBytes(id.certificate.encoded)
            return id
        }
    }
}

object PairingSecret {
    /** Unsigned big-endian bytes with no sign byte, as the TV computes them. */
    fun unsignedBytes(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        return if (b.size > 1 && b[0] == 0.toByte()) b.copyOfRange(1, b.size) else b
    }

    fun isValidCode(code: String): Boolean = code.length == Polo.CODE_LENGTH && code.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }

    /**
     * SHA-256 over client modulus, client exponent, server modulus, server exponent and the last
     * four hex digits of the code. The first byte of the hash must equal the first two hex digits,
     * which lets us reject a mistyped code before sending it.
     */
    fun compute(client: X509Certificate, server: X509Certificate, code: String): ByteArray {
        require(isValidCode(code)) { "The code must be 6 characters, 0-9 and A-F" }
        val c = client.publicKey as RSAPublicKey
        val s = server.publicKey as RSAPublicKey
        val md = MessageDigest.getInstance("SHA-256")
        md.update(unsignedBytes(c.modulus))
        md.update(unsignedBytes(c.publicExponent))
        md.update(unsignedBytes(s.modulus))
        md.update(unsignedBytes(s.publicExponent))
        md.update(hexToBytes(code.substring(2)))
        return md.digest()
    }

    fun matchesCheckByte(secret: ByteArray, code: String): Boolean =
        (secret[0].toInt() and 0xFF) == code.substring(0, 2).toInt(16)

    fun hexToBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

fun X509Certificate.sha256Hex(): String =
    MessageDigest.getInstance("SHA-256").digest(encoded).joinToString("") { "%02x".format(it) }
