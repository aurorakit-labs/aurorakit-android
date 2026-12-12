package com.quaytaphoa.app.platform.lan

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Calendar
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

/**
 * TLS for LAN pairing. The host key pair + self-signed certificate live in the
 * Android Keystore; staff devices pin the certificate SHA-256 fingerprint
 * after the owner confirms the pairing. No plaintext fallback: if TLS setup
 * fails, pairing reports an error and offline selling keeps working.
 *
 * Limits (documented in README): the certificate is self-signed (no CA
 * chain); trust comes from fingerprint pinning confirmed by the owner.
 */
object TlsHelper {
    private const val KEY_ALIAS = "quaytaphoa_host_key"

    fun fingerprintOf(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun shortFingerprint(fingerprint: String): String =
        fingerprint.replace(":", "").take(12).chunked(4).joinToString("-")

    private fun hostKeyStore(): KeyStore {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val notBefore = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
            val notAfter = Calendar.getInstance().apply { add(Calendar.YEAR, 5) }
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
            generator.initialize(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setKeySize(2048)
                    .setCertificateSubject(X500Principal("CN=QuayTapHoa Host"))
                    .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                    .setCertificateNotBefore(notBefore.time)
                    .setCertificateNotAfter(notAfter.time)
                    .build(),
            )
            generator.generateKeyPair()
        }
        return keyStore
    }

    fun hostCertificate(): X509Certificate =
        hostKeyStore().getCertificate(KEY_ALIAS) as X509Certificate

    fun hostFingerprint(): String = fingerprintOf(hostCertificate())

    private fun hostSslContext(): SSLContext {
        val keyStore = hostKeyStore()
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, null)
        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, arrayOf(PinningTrustManager(null)), SecureRandom())
        }
    }

    /** Client SSLContext that only trusts the pinned host fingerprint (null = first pairing, owner confirms). */
    fun clientSslContext(pinnedFingerprint: String?): SSLContext =
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(PinningTrustManager(pinnedFingerprint)), SecureRandom())
        }

    fun createServerSocket(port: Int): SSLServerSocket {
        val socket = hostSslContext().serverSocketFactory.createServerSocket(port) as SSLServerSocket
        socket.needClientAuth = false
        return socket
    }

    fun connect(host: String, port: Int, pinnedFingerprint: String?, timeoutMs: Int = 10_000): SSLSocket {
        val socket = clientSslContext(pinnedFingerprint).socketFactory.createSocket() as SSLSocket
        socket.connect(java.net.InetSocketAddress(host, port), timeoutMs)
        socket.soTimeout = 15_000
        socket.startHandshake()
        return socket
    }

    fun peerFingerprint(socket: SSLSocket): String? = runCatching {
        val cert = socket.session.peerCertificates.firstOrNull() as? X509Certificate ?: return null
        fingerprintOf(cert)
    }.getOrNull()

    /** Stable device identity fingerprint shown to the owner during pairing. */
    fun deviceFingerprint(deviceId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(deviceId.toByteArray(Charsets.UTF_8))
        return digest.joinToString(":") { "%02X".format(it) }
    }

    private class PinningTrustManager(private val pinnedFingerprint: String?) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val cert = chain?.firstOrNull() ?: throw java.security.cert.CertificateException("Thiếu chứng chỉ máy chủ")
            if (pinnedFingerprint != null) {
                val actual = fingerprintOf(cert)
                if (!actual.equals(pinnedFingerprint, ignoreCase = true)) {
                    throw java.security.cert.CertificateException("Chứng chỉ máy chủ không khớp dấu vân tay đã ghim")
                }
            }
            // pinnedFingerprint == null only during first pairing; the owner
            // confirms the fingerprint shown on both devices before trust is stored.
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
