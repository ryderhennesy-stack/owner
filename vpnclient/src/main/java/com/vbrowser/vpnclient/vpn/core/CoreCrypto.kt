package com.vbrowser.vpnclient.vpn.core

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SNIHostName
import javax.net.ssl.SNIServerName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** TLS-помощник: сокет с SNI и опциональным отключением проверки сертификата. */
object TlsHelper {

    @Throws(IOException::class)
    fun openTls(
        serverHost: String,
        serverPort: Int,
        sni: String,
        allowInsecure: Boolean,
        protect: (Socket) -> Unit
    ): SSLSocket {
        val factory: SSLSocketFactory = if (allowInsecure) {
            val context = SSLContext.getInstance("TLS")
            context.init(null, arrayOf<TrustManager>(InsecureTrustManager), SecureRandom())
            context.socketFactory
        } else {
            SSLContext.getDefault().socketFactory
        }
        val socket = factory.createSocket() as SSLSocket
        try {
            protect(socket)
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(serverHost, serverPort), CONNECT_TIMEOUT_MS)
            val params = socket.sslParameters
            val names = ArrayList<SNIServerName>()
            names.add(SNIHostName(sni))
            params.serverNames = names
            socket.sslParameters = params
            socket.startHandshake()
            return socket
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw IOException("TLS handshake failed: ${e.message}", e)
        }
    }

    private object InsecureTrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }

    private const val CONNECT_TIMEOUT_MS = 15000
}

/** Крипто-утилиты для Shadowsocks AEAD и Trojan. */
object CoreCrypto {

    fun sha224Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-224")
        return digest.digest(value.toByteArray(Charsets.UTF_8)).toHex()
    }

    fun md5(vararg chunks: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("MD5")
        chunks.forEach { digest.update(it) }
        return digest.digest()
    }

    /** OpenSSL EVP_BytesToKey (MD5, 1 итерация) — как в Shadowsocks. */
    fun evpBytesToKey(password: String, keyLength: Int): ByteArray {
        val md5 = MessageDigest.getInstance("MD5")
        val passwordBytes = password.toByteArray(Charsets.UTF_8)
        val result = ByteArray(keyLength)
        var generated = 0
        var previous: ByteArray? = null
        while (generated < keyLength) {
            if (previous != null) md5.update(previous)
            val chunk = md5.digest(passwordBytes)
            md5.reset()
            val toCopy = minOf(chunk.size, keyLength - generated)
            chunk.copyInto(result, generated, 0, toCopy)
            generated += toCopy
            previous = chunk
        }
        return result
    }

    /** HKDF-SHA1 (RFC 5869) — вывод подключа из соли, как в Shadowsocks AEAD. */
    fun hkdfSha1(key: ByteArray, salt: ByteArray, info: String, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(salt, "HmacSHA1"))
        val prk = mac.doFinal(key)
        mac.init(SecretKeySpec(prk, "HmacSHA1"))
        val infoBytes = info.toByteArray(Charsets.US_ASCII)
        val output = ByteArray(length)
        var offset = 0
        var counter = 1
        var previous: ByteArray = ByteArray(0)
        while (offset < length) {
            mac.reset()
            mac.update(previous)
            mac.update(infoBytes)
            mac.update(counter.toByte())
            previous = mac.doFinal()
            val toCopy = minOf(previous.size, length - offset)
            previous.copyInto(output, offset, 0, toCopy)
            offset += toCopy
            counter++
        }
        return output
    }

    fun randomBytes(length: Int): ByteArray = ByteArray(length).also { SecureRandom().nextBytes(it) }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
