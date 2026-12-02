package com.vbrowser.vpnclient.vpn.core

import java.io.BufferedOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket

/** Trojan-протокол: TLS + hex(SHA224(пароль)) + CRLF + CMD + адрес + CRLF. */
internal object TrojanTunnel {

    fun connect(
        profile: com.vbrowser.vpnclient.vpn.XrayProfile,
        target: InetAddress,
        targetPort: Int,
        protect: (Socket) -> Unit
    ): SocketTunnel {
        val socket = TlsHelper.openTls(
            serverHost = profile.address,
            serverPort = profile.port,
            sni = profile.sni.ifEmpty { profile.address },
            allowInsecure = profile.allowInsecure,
            protect = protect
        )
        try {
            val output = BufferedOutputStream(socket.getOutputStream())
            val header = buildRequest(profile.id, target, targetPort)
            output.write(header)
            output.flush()
            return SocketTunnel(socket)
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw IOException("Trojan connect failed: ${e.message}", e)
        }
    }

    fun buildRequest(password: String, target: InetAddress, targetPort: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(CoreCrypto.sha224Hex(password).toByteArray(Charsets.US_ASCII))
        out.write(CRLF)
        out.write(CMD_CONNECT)
        out.write(addressBytes(target, targetPort))
        out.write(CRLF)
        return out.toByteArray()
    }

    internal fun addressBytes(target: InetAddress, targetPort: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val bytes = target.address
        when (bytes.size) {
            4 -> {
                out.write(ATYP_IPV4)
                out.write(bytes)
            }
            16 -> {
                out.write(ATYP_IPV6)
                out.write(bytes)
            }
            else -> throw IOException("Unsupported address length: ${bytes.size}")
        }
        out.write((targetPort ushr 8) and 0xFF)
        out.write(targetPort and 0xFF)
        return out.toByteArray()
    }

    private val CRLF = byteArrayOf(0x0D, 0x0A)
    private const val CMD_CONNECT = 0x01
    private const val ATYP_IPV4 = 0x01
    private const val ATYP_IPV6 = 0x04
}

/** VLESS-протокол: [ver=0][addonsLen][cmd][port][atyp][addr] — TCP, опционально TLS. */
internal object VlessTunnel {

    fun connect(
        profile: com.vbrowser.vpnclient.vpn.XrayProfile,
        target: InetAddress,
        targetPort: Int,
        protect: (Socket) -> Unit
    ): SocketTunnel {
        val socket: Socket = if (profile.tlsMode == com.vbrowser.vpnclient.vpn.ShareLinkParser.SECURITY_NONE) {
            val plain = Socket()
            protect(plain)
            plain.tcpNoDelay = true
            plain.connect(InetSocketAddress(profile.address, profile.port), 15000)
            plain
        } else {
            if (profile.tlsMode == com.vbrowser.vpnclient.vpn.ShareLinkParser.SECURITY_REALITY) {
                throw IOException("Reality не поддерживается встроенным ядром — используйте ядро Xray")
            }
            TlsHelper.openTls(
                serverHost = profile.address,
                serverPort = profile.port,
                sni = profile.sni.ifEmpty { profile.address },
                allowInsecure = profile.allowInsecure,
                protect = protect
            )
        }
        try {
            val output = socket.getOutputStream()
            val input = socket.getInputStream()
            output.write(buildRequest(profile.id, target, targetPort))
            output.flush()
            // Ответ: [version][addonsLen][addons...]
            val version = input.read()
            if (version < 0) throw IOException("VLESS server closed connection")
            val addonLength = input.read()
            if (addonLength > 0) {
                val addons = ByteArray(addonLength)
                var offset = 0
                while (offset < addonLength) {
                    val read = input.read(addons, offset, addonLength - offset)
                    if (read < 0) throw IOException("Truncated VLESS addons")
                    offset += read
                }
            }
            return SocketTunnel(socket)
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw IOException("VLESS connect failed: ${e.message}", e)
        }
    }

    fun buildRequest(uuid: String, target: InetAddress, targetPort: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(0x00) // version
        out.write(0x00) // addons length
        out.write(0x01) // command: TCP
        out.write((targetPort ushr 8) and 0xFF)
        out.write(targetPort and 0xFF)
        val bytes = target.address
        when (bytes.size) {
            4 -> {
                out.write(0x01)
                out.write(bytes)
            }
            16 -> {
                out.write(0x04)
                out.write(bytes)
            }
            else -> throw IOException("Unsupported address length: ${bytes.size}")
        }
        return out.toByteArray()
    }

    fun uuidToBytes(uuid: String): ByteArray {
        val clean = uuid.replace("-", "")
        require(clean.length == 32) { "Invalid UUID: $uuid" }
        return ByteArray(16) { i ->
            ((Character.digit(clean[i * 2], 16) shl 4) or Character.digit(clean[i * 2 + 1], 16)).toByte()
        }
    }
}
