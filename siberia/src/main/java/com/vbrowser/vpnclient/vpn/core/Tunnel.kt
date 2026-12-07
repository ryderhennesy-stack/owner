package com.vbrowser.vpnclient.vpn.core

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

/** Двусторонний поток данных до цели через прокси-протокол. */
interface Tunnel : Closeable {
    val input: InputStream
    val output: OutputStream
}

/** Туннель поверх обычного сокета (SOCKS5, Trojan, VLESS). */
class SocketTunnel(private val socket: Socket) : Tunnel {
    override val input: InputStream = socket.getInputStream()
    override val output: OutputStream = socket.getOutputStream()

    override fun close() {
        try {
            socket.close()
        } catch (_: Exception) {
        }
    }
}

/** UDP-канал, привязанный к одной цели. */
interface UdpChannel : Closeable {
    fun send(payload: ByteArray)
    fun startReceive(onReceive: (ByteArray) -> Unit)
}

/**
 * Фабрика туннелей для встроенного ядра.
 * Каждая TCP-цель получает отдельное прокси-соединение.
 */
interface TunnelFactory {
    fun connectTcp(targetHost: String, targetPort: Int): Tunnel
    fun udpSupported(): Boolean = false
    fun connectUdp(targetHost: String, targetPort: Int): UdpChannel? = null
    fun shutdown() = Unit
}
