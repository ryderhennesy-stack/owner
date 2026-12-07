package com.vbrowser.vpnclient.vpn.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Socket
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Потоковое AEAD-шифрование Shadowsocks (aes-128-gcm / aes-256-gcm / chacha20-poly1305). */
internal class AeadCipher(key: ByteArray, cipherName: String) {
    private val cipherSpec: String
    private val keySpec: SecretKeySpec
    private var nonceCounter = 0L

    init {
        cipherSpec = when (cipherName) {
            CIPHER_AES_128, CIPHER_AES_256 -> "AES/GCM/NoPadding"
            CIPHER_CHACHA20 -> "ChaCha20/Poly1305/NoPadding"
            else -> throw IOException("Unsupported cipher: $cipherName")
        }
        keySpec = SecretKeySpec(key, if (cipherName.startsWith("aes")) "AES" else "ChaCha20")
    }

    @Synchronized
    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(cipherSpec)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, nextNonce()))
        return cipher.doFinal(plain)
    }

    @Synchronized
    fun decrypt(cipherText: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(cipherSpec)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, nextNonce()))
        return cipher.doFinal(cipherText)
    }

    private fun nextNonce(): ByteArray {
        val nonce = ByteArray(12)
        val counter = nonceCounter
        for (i in 0 until 8) {
            nonce[11 - i] = ((counter ushr (8 * i)) and 0xFF).toByte()
        }
        nonceCounter++
        return nonce
    }

    companion object {
        const val CIPHER_AES_128 = "aes-128-gcm"
        const val CIPHER_AES_256 = "aes-256-gcm"
        const val CIPHER_CHACHA20 = "chacha20-poly1305"
        const val TAG_BITS = 128
        const val TAG_BYTES = 16

        fun keyLength(method: String): Int = when (method.lowercase()) {
            CIPHER_AES_128 -> 16
            CIPHER_AES_256, CIPHER_CHACHA20 -> 32
            else -> throw IOException("Unsupported Shadowsocks method: $method (используйте aes-128-gcm / aes-256-gcm)")
        }

        fun saltLength(method: String): Int = keyLength(method)

        fun supported(method: String): Boolean = try {
            keyLength(method)
            if (method.lowercase() == CIPHER_CHACHA20 &&
                android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q
            ) {
                false
            } else {
                true
            }
        } catch (_: IOException) {
            false
        }
    }
}

/**
 * Shadowsocks AEAD TCP-туннель.
 * Формат: [salt][AEAD-чанки: len(2)+tag, payload+tag], подключа через HKDF-SHA1("ss-subkey").
 */
internal class ShadowsocksTunnel(
    socket: Socket,
    private val method: String,
    password: String,
    targetHeader: ByteArray
) : Tunnel {
    private val rawInput = BufferedInputStream(socket.getInputStream(), BUFFER_SIZE)
    private val rawOutput = BufferedOutputStream(socket.getOutputStream(), BUFFER_SIZE)

    private val keyLength = AeadCipher.keyLength(method)
    private val masterKey = CoreCrypto.evpBytesToKey(password, keyLength)
    private val saltLength = AeadCipher.saltLength(method)

    override val input: InputStream = object : InputStream() {
        private var buffer = ByteArray(0)
        private var position = 0
        private var reader: AeadChunkReader? = null

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (reader == null) {
                val serverSalt = ByteArray(saltLength)
                readFully(this@ShadowsocksTunnel.rawInput, serverSalt)
                val subKey = CoreCrypto.hkdfSha1(masterKey, serverSalt, INFO, keyLength)
                reader = AeadChunkReader(this@ShadowsocksTunnel.rawInput, subKey, method)
            }
            while (position >= buffer.size) {
                buffer = reader!!.readChunk() ?: return -1
                position = 0
            }
            val count = minOf(len, buffer.size - position)
            buffer.copyInto(b, off, position, position + count)
            position += count
            return count
        }

        override fun read(): Int {
            val one = ByteArray(1)
            val read = read(one, 0, 1)
            return if (read < 0) -1 else one[0].toInt() and 0xFF
        }
    }

    override val output: OutputStream = object : OutputStream() {
        private val salt = CoreCrypto.randomBytes(saltLength)
        private val subKey = CoreCrypto.hkdfSha1(masterKey, salt, INFO, keyLength)
        private val cipher = AeadCipher(subKey, method)
        private var saltSent = false
        private var headerSent = false

        override fun write(b: ByteArray, off: Int, len: Int) {
            var offset = off
            var remaining = len
            while (remaining > 0) {
                val chunkSize = minOf(remaining, MAX_CHUNK)
                val payload: ByteArray = if (!headerSent) {
                    headerSent = true
                    val combined = ByteArray(targetHeader.size + chunkSize)
                    targetHeader.copyInto(combined)
                    b.copyInto(combined, targetHeader.size, offset, offset + chunkSize)
                    combined
                } else {
                    b.copyOfRange(offset, offset + chunkSize)
                }
                writeChunk(payload)
                offset += chunkSize
                remaining -= chunkSize
            }
        }

        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun flush() {
            this@ShadowsocksTunnel.rawOutput.flush()
        }

        private fun writeChunk(payload: ByteArray) {
            if (!saltSent) {
                saltSent = true
                this@ShadowsocksTunnel.rawOutput.write(salt)
            }
            val lengthBytes = byteArrayOf(
                ((payload.size ushr 8) and 0xFF).toByte(),
                (payload.size and 0xFF).toByte()
            )
            val encryptedLength = cipher.encrypt(lengthBytes)
            val encryptedPayload = cipher.encrypt(payload)
            this@ShadowsocksTunnel.rawOutput.write(encryptedLength)
            this@ShadowsocksTunnel.rawOutput.write(encryptedPayload)
            this@ShadowsocksTunnel.rawOutput.flush()
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) throw IOException("Truncated Shadowsocks stream")
            offset += read
        }
    }

    override fun close() {
        try {
            rawInput.close()
        } catch (_: Exception) {
        }
        try {
            rawOutput.close()
        } catch (_: Exception) {
        }
    }

    private inner class AeadChunkReader(
        private val stream: InputStream,
        subKey: ByteArray,
        method: String
    ) {
        private val cipher = AeadCipher(subKey, method)

        fun readChunk(): ByteArray? {
            val lengthBytes = readEncrypted(2) ?: return null
            val length = ((lengthBytes[0].toInt() and 0xFF) shl 8) or (lengthBytes[1].toInt() and 0xFF)
            if (length <= 0 || length > MAX_CHUNK) throw IOException("Invalid Shadowsocks chunk length: $length")
            return readEncrypted(length)
        }

        private fun readEncrypted(size: Int): ByteArray? {
            val data = ByteArray(size)
            readFully(stream, data)
            val tag = ByteArray(AeadCipher.TAG_BYTES)
            readFully(stream, tag)
            return cipher.decrypt(data + tag)
        }
    }

    companion object {
        private const val INFO = "ss-subkey"
        private const val BUFFER_SIZE = 16384
        const val MAX_CHUNK = 0x3FFF
    }
}

/** Shadowsocks AEAD UDP-канал: каждый пакет — [salt][AEAD(header+payload)][tag]. */
internal class ShadowsocksUdpChannel(
    private val socket: DatagramSocket,
    private val serverAddress: InetAddress,
    private val serverPort: Int,
    private val method: String,
    password: String,
    private val targetHost: String,
    private val targetPort: Int
) : UdpChannel {
    private val keyLength = AeadCipher.keyLength(method)
    private val masterKey = CoreCrypto.evpBytesToKey(password, keyLength)
    private val saltLength = AeadCipher.saltLength(method)
    @Volatile private var closed = false

    override fun send(payload: ByteArray) {
        val salt = CoreCrypto.randomBytes(saltLength)
        val subKey = CoreCrypto.hkdfSha1(masterKey, salt, "ss-subkey", keyLength)
        val cipher = AeadCipher(subKey, method)
        val header = addressHeader(targetHost, targetPort)
        val plain = header + payload
        val encrypted = cipher.encrypt(plain)
        val packet = salt + encrypted
        socket.send(DatagramPacket(packet, packet.size, serverAddress, serverPort))
    }

    override fun startReceive(onReceive: (ByteArray) -> Unit) {
        Thread {
            val buffer = ByteArray(65535)
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.soTimeout = 300000
                while (!closed) {
                    try {
                        socket.receive(packet)
                    } catch (_: Exception) {
                        break
                    }
                    val payload = decryptDatagram(buffer, packet.length) ?: continue
                    onReceive(payload)
                }
            } finally {
                close()
            }
        }.apply {
            isDaemon = true
            name = "ss-udp-receive"
            start()
        }
    }

    private fun decryptDatagram(buffer: ByteArray, length: Int): ByteArray? {
        return try {
            if (length <= saltLength + AeadCipher.TAG_BYTES) return null
            val salt = buffer.copyOfRange(0, saltLength)
            val subKey = CoreCrypto.hkdfSha1(masterKey, salt, "ss-subkey", keyLength)
            val cipher = AeadCipher(subKey, method)
            val body = buffer.copyOfRange(saltLength, length)
            val plain = cipher.decrypt(body)
            // пропускаем адрес заголовка ответа
            var offset = parseAddressLength(plain)
            if (offset < 0) return null
            plain.copyOfRange(offset, plain.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseAddressLength(plain: ByteArray): Int {
        if (plain.isEmpty()) return -1
        return when (plain[0].toInt() and 0xFF) {
            1 -> 1 + 4 + 2
            4 -> 1 + 16 + 2
            3 -> 1 + 1 + (plain[1].toInt() and 0xFF) + 2
            else -> -1
        }
    }

    override fun close() {
        closed = true
        socket.close()
    }

    companion object {
        fun addressHeader(host: String, port: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val address = runCatching { InetAddress.getByName(host) }.getOrNull()
            val addressBytes = address?.address
            when {
                addressBytes != null && addressBytes.size == 4 -> {
                    out.write(1)
                    out.write(addressBytes)
                }
                addressBytes != null && addressBytes.size == 16 -> {
                    out.write(4)
                    out.write(addressBytes)
                }
                else -> {
                    val domain = host.toByteArray(Charsets.US_ASCII)
                    out.write(3)
                    out.write(domain.size)
                    out.write(domain)
                }
            }
            out.write((port ushr 8) and 0xFF)
            out.write(port and 0xFF)
            return out.toByteArray()
        }
    }
}
