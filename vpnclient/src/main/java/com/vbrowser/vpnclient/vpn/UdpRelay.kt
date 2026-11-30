package com.vbrowser.vpnclient.vpn

import android.net.VpnService
import android.util.Log
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

class UdpRelay(
    private val vpnService: VpnService,
    private val config: VpnConfig,
    private val tun: TunWriter
) {
    private val flows = HashMap<String, Flow>()
    private val lock = Any()
    @Volatile private var running = true

    fun handleClientPacket(packet: Ip4Packet, segment: UdpSegment) {
        if (!running) return
        val key = "${packet.sourceAddress.hostAddress}:${segment.sourcePort}-" +
            "${packet.destinationAddress.hostAddress}:${segment.destinationPort}"
        val flow = synchronized(lock) { flows[key] } ?: createFlow(packet, segment, key) ?: return
        try {
            flow.forward(segment.payload)
        } catch (e: IOException) {
            Log.w(TAG, "UDP flow $key failed", e)
            removeFlow(key, flow)
        }
    }

    fun shutdown() {
        running = false
        val snapshot: List<Flow>
        synchronized(lock) {
            snapshot = flows.values.toList()
            flows.clear()
        }
        snapshot.forEach { it.stop() }
    }

    private fun createFlow(packet: Ip4Packet, segment: UdpSegment, key: String): Flow? {
        return try {
            val controlSocket = Socket()
            vpnService.protect(controlSocket)
            controlSocket.connect(InetSocketAddress(config.serverHost, config.serverPort), CONNECT_TIMEOUT_MS)
            val relay = Socks5Client.udpAssociate(controlSocket, config)
            val datagramSocket = DatagramSocket()
            vpnService.protect(datagramSocket)
            val flow = Flow(
                key = key,
                controlSocket = controlSocket,
                socket = datagramSocket,
                relayAddress = relay.relayAddress,
                relayPort = relay.relayPort,
                targetAddress = packet.destinationAddress,
                targetPort = segment.destinationPort,
                clientAddress = packet.sourceAddress,
                clientPort = segment.sourcePort
            )
            synchronized(lock) { flows[key] = flow }
            flow.start()
            flow
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Failed to create UDP flow to ${packet.destinationAddress.hostAddress}:${segment.destinationPort}",
                e
            )
            null
        }
    }

    private fun removeFlow(key: String, flow: Flow) {
        synchronized(lock) {
            if (flows[key] === flow) flows.remove(key)
        }
        flow.stop()
    }

    private inner class Flow(
        private val key: String,
        private val controlSocket: Socket,
        private val socket: DatagramSocket,
        private val relayAddress: InetAddress,
        private val relayPort: Int,
        private val targetAddress: InetAddress,
        private val targetPort: Int,
        private val clientAddress: InetAddress,
        private val clientPort: Int
    ) {
        @Volatile private var stopped = false
        private val thread = Thread { receiveLoop() }

        fun start() {
            thread.isDaemon = true
            thread.name = "vbrowser-udp-$targetPort"
            thread.start()
        }

        fun forward(payload: ByteArray) {
            val request = ByteArray(SOCKS_UDP_HEADER_LENGTH + payload.size)
            request[2] = 0
            request[3] = ADDRESS_TYPE_IPV4.toByte()
            targetAddress.address.copyInto(request, 4)
            request[8] = ((targetPort ushr 8) and 0xFF).toByte()
            request[9] = (targetPort and 0xFF).toByte()
            payload.copyInto(request, SOCKS_UDP_HEADER_LENGTH)
            socket.send(DatagramPacket(request, request.size, relayAddress, relayPort))
        }

        private fun receiveLoop() {
            val buffer = ByteArray(MAX_DATAGRAM_SIZE)
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.soTimeout = FLOW_IDLE_TIMEOUT_MS
                while (!stopped) {
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        break
                    } catch (_: IOException) {
                        break
                    }
                    val payload = parseRelayDatagram(buffer, packet.length) ?: continue
                    val response = Ip4Packet.buildUdpPacket(
                        targetAddress,
                        clientAddress,
                        targetPort,
                        clientPort,
                        payload
                    )
                    tun.write(response)
                }
            } finally {
                stop()
                removeFlow(key, this)
            }
        }

        private fun parseRelayDatagram(buffer: ByteArray, length: Int): ByteArray? {
            if (length <= SOCKS_UDP_HEADER_LENGTH) return null
            val addressType = buffer[3].toInt() and 0xFF
            if (addressType != ADDRESS_TYPE_IPV4) return null
            if (length < SOCKS_UDP_HEADER_LENGTH) return null
            return buffer.copyOfRange(SOCKS_UDP_HEADER_LENGTH, length)
        }

        fun stop() {
            stopped = true
            socket.close()
            try {
                controlSocket.close()
            } catch (_: IOException) {
            }
        }
    }

    companion object {
        private const val TAG = "UdpRelay"
        private const val CONNECT_TIMEOUT_MS = 15000
        private const val MAX_DATAGRAM_SIZE = 65535
        private const val FLOW_IDLE_TIMEOUT_MS = 300000
        private const val SOCKS_UDP_HEADER_LENGTH = 10
        private const val ADDRESS_TYPE_IPV4 = 1
    }
}
