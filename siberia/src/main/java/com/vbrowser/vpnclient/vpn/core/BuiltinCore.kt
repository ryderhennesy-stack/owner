package com.vbrowser.vpnclient.vpn.core

import android.net.VpnService
import com.vbrowser.vpnclient.vpn.Socks5Client
import com.vbrowser.vpnclient.vpn.ShareLinkParser
import com.vbrowser.vpnclient.vpn.VpnConfig
import com.vbrowser.vpnclient.vpn.XrayProfile
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Встроенное ядро на чистом Kotlin: собирает TunnelFactory под протокол профиля.
 * Поддерживает: Trojan (TLS), VLESS (TCP + TLS, без Reality), Shadowsocks AEAD, SOCKS5.
 * Reality / XTLS / VMess / WS-транспорты — только через ядро Xray.
 */
object BuiltinCore {

    fun factory(vpnService: VpnService, profile: XrayProfile): TunnelFactory = when (profile.protocol) {
        ShareLinkParser.PROTOCOL_SOCKS5 -> Socks5Factory(vpnService, profile)
        ShareLinkParser.PROTOCOL_TROJAN -> TrojanFactory(vpnService, profile)
        ShareLinkParser.PROTOCOL_VLESS -> VlessFactory(vpnService, profile)
        ShareLinkParser.PROTOCOL_SHADOWSOCKS -> ShadowsocksFactory(vpnService, profile)
        else -> UnsupportedFactory(profile.protocol)
    }
}

internal abstract class BaseFactory(protected val vpnService: VpnService) : TunnelFactory {
    protected fun protect(socket: Socket) {
        runCatching { vpnService.protect(socket) }
    }

    protected fun protect(socket: DatagramSocket) {
        runCatching { vpnService.protect(socket) }
    }

    protected fun resolveTarget(host: String): InetAddress =
        InetAddress.getByName(host)
}

internal class Socks5Factory(
    vpnService: VpnService,
    private val profile: XrayProfile
) : BaseFactory(vpnService) {

    private val config = VpnConfig(
        mode = VpnConfig.MODE_SOCKS5,
        serverHost = profile.address,
        serverPort = profile.port,
        username = profile.id,
        password = profile.method
    )

    override fun connectTcp(targetHost: String, targetPort: Int): Tunnel {
        val socket = Socket()
        protect(socket)
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(profile.address, profile.port), 15000)
        try {
            Socks5Client.connect(socket, config, resolveTarget(targetHost), targetPort)
            return SocketTunnel(socket)
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw IOException("SOCKS5 connect failed: ${e.message}", e)
        }
    }

    override fun udpSupported(): Boolean = true

    override fun connectUdp(targetHost: String, targetPort: Int): UdpChannel {
        val controlSocket = Socket()
        protect(controlSocket)
        controlSocket.connect(InetSocketAddress(profile.address, profile.port), 15000)
        val relay = Socks5Client.udpAssociate(controlSocket, config)
        val datagramSocket = DatagramSocket()
        protect(datagramSocket)
        return Socks5UdpChannel(
            datagramSocket,
            relay.relayAddress,
            relay.relayPort,
            resolveTarget(targetHost),
            targetPort,
            controlSocket
        )
    }
}

internal class TrojanFactory(
    vpnService: VpnService,
    private val profile: XrayProfile
) : BaseFactory(vpnService) {

    override fun connectTcp(targetHost: String, targetPort: Int): Tunnel =
        TrojanTunnel.connect(profile, resolveTarget(targetHost), targetPort, ::protect)
}

internal class VlessFactory(
    vpnService: VpnService,
    private val profile: XrayProfile
) : BaseFactory(vpnService) {

    override fun connectTcp(targetHost: String, targetPort: Int): Tunnel =
        VlessTunnel.connect(profile, resolveTarget(targetHost), targetPort, ::protect)
}

internal class ShadowsocksFactory(
    vpnService: VpnService,
    private val profile: XrayProfile
) : BaseFactory(vpnService) {

    override fun connectTcp(targetHost: String, targetPort: Int): Tunnel {
        val method = profile.method.ifEmpty { AeadCipher.CIPHER_AES_128 }
        if (!AeadCipher.supported(method)) {
            throw IOException(
                "Метод $method не поддерживается встроенным ядром — используйте aes-128-gcm / aes-256-gcm"
            )
        }
        val socket = Socket()
        protect(socket)
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(profile.address, profile.port), 15000)
        try {
            return ShadowsocksTunnel(
                socket,
                method,
                profile.id,
                ShadowsocksUdpChannel.addressHeader(targetHost, targetPort)
            )
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw IOException("Shadowsocks connect failed: ${e.message}", e)
        }
    }

    override fun udpSupported(): Boolean =
        AeadCipher.supported(profile.method.ifEmpty { AeadCipher.CIPHER_AES_128 })

    override fun connectUdp(targetHost: String, targetPort: Int): UdpChannel {
        val method = profile.method.ifEmpty { AeadCipher.CIPHER_AES_128 }
        val socket = DatagramSocket()
        protect(socket)
        return ShadowsocksUdpChannel(
            socket,
            resolveTarget(profile.address),
            profile.port,
            method,
            profile.id,
            targetHost,
            targetPort
        )
    }
}

internal class UnsupportedFactory(private val protocol: String) : TunnelFactory {
    override fun connectTcp(targetHost: String, targetPort: Int): Tunnel =
        throw IOException(
            "Протокол ${protocol.uppercase()} поддерживается только ядром Xray — переключите ядро в настройках"
        )
}

internal class Socks5UdpChannel(
    private val socket: DatagramSocket,
    private val relayAddress: InetAddress,
    private val relayPort: Int,
    private val targetAddress: InetAddress,
    private val targetPort: Int,
    private val controlSocket: Socket
) : UdpChannel {
    @Volatile private var closed = false

    override fun send(payload: ByteArray) {
        val request = ByteArray(10 + payload.size)
        request[3] = 1
        targetAddress.address.copyInto(request, 4)
        request[8] = ((targetPort ushr 8) and 0xFF).toByte()
        request[9] = (targetPort and 0xFF).toByte()
        payload.copyInto(request, 10)
        socket.send(DatagramPacket(request, request.size, relayAddress, relayPort))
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
                    if (packet.length <= 10) continue
                    val addressType = buffer[3].toInt() and 0xFF
                    if (addressType != 1) continue
                    onReceive(buffer.copyOfRange(10, packet.length))
                }
            } finally {
                close()
            }
        }.apply {
            isDaemon = true
            name = "socks5-udp-receive"
            start()
        }
    }

    override fun close() {
        closed = true
        socket.close()
        try {
            controlSocket.close()
        } catch (_: Exception) {
        }
    }
}
