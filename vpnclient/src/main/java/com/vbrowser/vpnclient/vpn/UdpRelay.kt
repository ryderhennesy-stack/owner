package com.vbrowser.vpnclient.vpn

import android.util.Log
import com.vbrowser.vpnclient.vpn.core.Tunnel
import com.vbrowser.vpnclient.vpn.core.TunnelFactory
import com.vbrowser.vpnclient.vpn.core.UdpChannel
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress

/**
 * Ретранслятор UDP-пакетов из TUN через ядро.
 *
 * Если фабрика поддерживает UDP-каналы — пакеты идут напрямую по UdpChannel.
 * Иначе для DNS (порт 53) используется запасной путь: DNS-запрос поверх TCP-туннеля
 * (2-байтовая префиксация длиной, как в DNS over TCP).
 */
class UdpRelay(
    private val factory: TunnelFactory,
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
        val targetAddress = packet.destinationAddress
        val targetPort = segment.destinationPort
        return try {
            val flow: Flow = if (factory.udpSupported()) {
                val channel = factory.connectUdp(targetAddress.hostAddress, targetPort)
                    ?: return null
                ChannelFlow(
                    key = key,
                    channel = channel,
                    targetAddress = targetAddress,
                    targetPort = targetPort,
                    clientAddress = packet.sourceAddress,
                    clientPort = segment.sourcePort
                )
            } else if (targetPort == 53) {
                // UDP не поддерживается протоколом — DNS через TCP-туннель.
                DnsTcpFlow(
                    key = key,
                    factory = factory,
                    targetAddress = targetAddress,
                    targetPort = targetPort,
                    clientAddress = packet.sourceAddress,
                    clientPort = segment.sourcePort
                )
            } else {
                return null
            }
            synchronized(lock) { flows[key] = flow }
            flow.start()
            flow
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Failed to create UDP flow to ${targetAddress.hostAddress}:$targetPort",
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

    /** Отвечает UDP-пакетом из туннеля обратно в TUN. */
    private fun deliverResponse(
        targetAddress: InetAddress,
        targetPort: Int,
        clientAddress: InetAddress,
        clientPort: Int,
        payload: ByteArray
    ) {
        val response = Ip4Packet.buildUdpPacket(
            targetAddress,
            clientAddress,
            targetPort,
            clientPort,
            payload
        )
        tun.write(response)
    }

    /** UDP-поток поверх UdpChannel фабрики (Shadowsocks UDP, SOCKS5 UDP associate). */
    private inner class ChannelFlow(
        private val key: String,
        private val channel: UdpChannel,
        private val targetAddress: InetAddress,
        private val targetPort: Int,
        private val clientAddress: InetAddress,
        private val clientPort: Int
    ) : Flow {
        @Volatile private var stopped = false

        override fun start() {
            channel.startReceive { payload ->
                if (stopped) return@startReceive
                deliverResponse(targetAddress, targetPort, clientAddress, clientPort, payload)
            }
        }

        override fun forward(payload: ByteArray) {
            channel.send(payload)
        }

        override fun stop() {
            if (stopped) return
            stopped = true
            try {
                channel.close()
            } catch (_: Exception) {
            }
            removeFlow(key, this)
        }
    }

    /** DNS over TCP: каждый запрос — отдельный TCP-туннель с 2-байтовой длиной. */
    private inner class DnsTcpFlow(
        private val key: String,
        private val factory: TunnelFactory,
        private val targetAddress: InetAddress,
        private val targetPort: Int,
        private val clientAddress: InetAddress,
        private val clientPort: Int
    ) : Flow {
        @Volatile private var stopped = false

        override fun start() = Unit

        override fun forward(payload: ByteArray) {
            if (stopped) return
            Thread {
                var tunnel: Tunnel? = null
                try {
                    val active = factory.connectTcp(targetAddress.hostAddress, targetPort)
                    tunnel = active
                    val query = ByteArray(2 + payload.size)
                    query[0] = ((payload.size ushr 8) and 0xFF).toByte()
                    query[1] = (payload.size and 0xFF).toByte()
                    payload.copyInto(query, 2)
                    active.output.write(query)
                    active.output.flush()
                    val response = readDnsResponse(active.input) ?: return@Thread
                    deliverResponse(targetAddress, targetPort, clientAddress, clientPort, response)
                } catch (e: Exception) {
                    Log.w(TAG, "DNS-over-TCP query failed: ${e.message}")
                } finally {
                    try {
                        tunnel?.close()
                    } catch (_: Exception) {
                    }
                }
            }.apply {
                isDaemon = true
                name = "vbrowser-dns-tcp"
                start()
            }
        }

        override fun stop() {
            stopped = true
            removeFlow(key, this)
        }

        private fun readDnsResponse(input: InputStream): ByteArray? {
            val header = ByteArray(2)
            var read = 0
            while (read < 2) {
                val chunk = input.read(header, read, 2 - read)
                if (chunk <= 0) return null
                read += chunk
            }
            val length = ((header[0].toInt() and 0xFF) shl 8) or (header[1].toInt() and 0xFF)
            if (length <= 0 || length > MAX_DATAGRAM_SIZE) return null
            val data = ByteArray(length)
            var total = 0
            while (total < length) {
                val chunk = input.read(data, total, length - total)
                if (chunk <= 0) return null
                total += chunk
            }
            return data
        }
    }

    private interface Flow {
        fun start()
        fun forward(payload: ByteArray)
        fun stop()
    }

    companion object {
        private const val TAG = "UdpRelay"
        private const val MAX_DATAGRAM_SIZE = 65535
    }
}
