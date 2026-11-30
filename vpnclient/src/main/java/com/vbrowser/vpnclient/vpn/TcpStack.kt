package com.vbrowser.vpnclient.vpn

import android.net.VpnService
import android.util.Log
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

internal const val TCP_FLAG_FIN = 0x01
internal const val TCP_FLAG_SYN = 0x02
internal const val TCP_FLAG_RST = 0x04
internal const val TCP_FLAG_PSH = 0x08
internal const val TCP_FLAG_ACK = 0x10

class TcpStack(
    private val vpnService: VpnService,
    private val config: VpnConfig,
    private val tun: TunWriter
) {
    private val connections = HashMap<String, TcpConnection>()
    private val lock = Any()

    fun handleClientPacket(packet: Ip4Packet, segment: TcpSegment) {
        val key = "${packet.sourceAddress.hostAddress}:${segment.sourcePort}-" +
            "${packet.destinationAddress.hostAddress}:${segment.destinationPort}"
        synchronized(lock) {
            val existing = connections[key]
            if (existing != null) {
                existing.handleSegment(segment)
                return
            }
            val isInitialSyn = (segment.flags and TCP_FLAG_SYN) != 0 &&
                (segment.flags and TCP_FLAG_ACK) == 0
            if (!isInitialSyn) return
            val connection = TcpConnection(
                vpnService = vpnService,
                config = config,
                destinationAddress = packet.destinationAddress,
                destinationPort = segment.destinationPort,
                clientAddress = packet.sourceAddress,
                clientPort = segment.sourcePort,
                tun = tun,
                onClosed = { removed ->
                    synchronized(lock) { connections.values.removeIf { it === removed } }
                },
                clientSequenceNumber = segment.sequenceNumber
            )
            connections[key] = connection
            connection.start()
        }
    }

    fun shutdown() {
        val snapshot: List<TcpConnection>
        synchronized(lock) {
            snapshot = connections.values.toList()
            connections.clear()
        }
        snapshot.forEach { it.shutdown() }
    }
}

class TcpConnection(
    private val vpnService: VpnService,
    private val config: VpnConfig,
    private val destinationAddress: InetAddress,
    private val destinationPort: Int,
    private val clientAddress: InetAddress,
    private val clientPort: Int,
    private val tun: TunWriter,
    private val onClosed: (TcpConnection) -> Unit,
    clientSequenceNumber: Long
) {
    private val closed = AtomicBoolean(false)
    private val socketLock = Any()
    private val sendLock = Any()
    private val unacknowledged = ArrayDeque<Pair<ByteArray, Long>>()
    private var socket: Socket? = null
    private var socketInput: InputStream? = null
    private var socketOutput: OutputStream? = null

    private val initialSequenceNumber = Random.nextInt(1, Int.MAX_VALUE / 2).toLong()
    private var sendNext = initialSequenceNumber + 1
    private var sendUnacknowledged = initialSequenceNumber + 1
    @Volatile private var receiveNext = clientSequenceNumber + 1
    @Volatile private var peerWindow = DEFAULT_WINDOW
    @Volatile private var lastSendTime = 0L
    @Volatile private var lastAckTime = System.currentTimeMillis()

    fun start() {
        Thread {
            val connection = Socket()
            try {
                vpnService.protect(connection)
                connection.tcpNoDelay = true
                connection.connect(InetSocketAddress(config.serverHost, config.serverPort), CONNECT_TIMEOUT_MS)
                Socks5Client.connect(connection, config, destinationAddress, destinationPort)
                synchronized(socketLock) {
                    socket = connection
                    socketInput = connection.getInputStream()
                    socketOutput = connection.getOutputStream()
                }
                sendRawPacket(initialSequenceNumber, TCP_FLAG_SYN or TCP_FLAG_ACK, receiveNext, null)
                startRetransmitLoop()
                readFromProxy(connection.getInputStream())
            } catch (e: Exception) {
                Log.w(TAG, "Connection to $destinationAddress:$destinationPort failed", e)
                sendReset()
                shutdown()
            }
        }.apply {
            isDaemon = true
            name = "vbrowser-tcp"
            start()
        }
    }

    fun handleSegment(segment: TcpSegment) {
        if (closed.get()) return
        if ((segment.flags and TCP_FLAG_RST) != 0) {
            shutdown()
            return
        }
        peerWindow = segment.window
        if ((segment.flags and TCP_FLAG_ACK) != 0) {
            val ack = segment.acknowledgmentNumber
            synchronized(sendLock) {
                if (ack > sendUnacknowledged && ack <= sendNext) sendUnacknowledged = ack
            }
            synchronized(unacknowledged) {
                while (true) {
                    val head = unacknowledged.peekFirst() ?: break
                    if (head.second <= ack) {
                        unacknowledged.pollFirst()
                        lastAckTime = System.currentTimeMillis()
                    } else {
                        break
                    }
                }
            }
        }
        val payloadLength = segment.payloadLength
        if (payloadLength > 0) {
            val output = synchronized(socketLock) { socketOutput }
            if (output == null || segment.sequenceNumber != receiveNext) {
                sendPacket(TCP_FLAG_ACK, null)
                return
            }
            try {
                output.write(segment.payload)
                output.flush()
            } catch (_: IOException) {
                sendReset()
                shutdown()
                return
            }
            receiveNext += payloadLength
            sendPacket(TCP_FLAG_ACK, null)
        }
        if ((segment.flags and TCP_FLAG_FIN) != 0) {
            receiveNext += 1
            sendPacket(TCP_FLAG_ACK or TCP_FLAG_FIN, null)
            shutdown()
        }
    }

    fun shutdown() {
        if (!closed.compareAndSet(false, true)) return
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        onClosed(this)
    }

    private fun readFromProxy(input: InputStream) {
        val buffer = ByteArray(SEGMENT_SIZE)
        while (!closed.get()) {
            val read = try {
                input.read(buffer)
            } catch (_: IOException) {
                break
            }
            if (read <= 0) break
            sendPacket(TCP_FLAG_PSH or TCP_FLAG_ACK, buffer.copyOf(read))
        }
        if (!closed.get()) {
            sendPacket(TCP_FLAG_ACK or TCP_FLAG_FIN, null)
            var waited = 0
            while (waited < FIN_WAIT_MS && synchronized(unacknowledged) { unacknowledged.isNotEmpty() }) {
                try { Thread.sleep(50) } catch (_: InterruptedException) { break }
                waited += 50
            }
            shutdown()
        }
    }

    private fun startRetransmitLoop() {
        Thread {
            while (!closed.get()) {
                try {
                    Thread.sleep(RETRANSMIT_CHECK_MS.toLong())
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (closed.get()) break
                val now = System.currentTimeMillis()
                val head = synchronized(unacknowledged) { unacknowledged.peekFirst()?.first }
                if (head != null &&
                    now - lastSendTime > RETRANSMIT_TIMEOUT_MS &&
                    now - lastAckTime > RETRANSMIT_TIMEOUT_MS
                ) {
                    tun.write(head)
                    lastSendTime = now
                }
            }
        }.apply {
            isDaemon = true
            name = "vbrowser-tcp-retransmit"
            start()
        }
    }

    private fun sendPacket(flags: Int, data: ByteArray?) {
        val payloadSize = data?.size ?: 0
        val fin = (flags and TCP_FLAG_FIN) != 0
        val consumed = payloadSize + (if (fin) 1 else 0)
        if (consumed > 0) waitForWindow(payloadSize)
        if (closed.get()) return
        val sequenceNumber: Long
        synchronized(sendLock) {
            sequenceNumber = sendNext
            if (consumed > 0) {
                sendNext += consumed
                lastSendTime = System.currentTimeMillis()
            }
        }
        val packet = Ip4Packet.buildTcpPacket(
            sourceAddress = destinationAddress,
            destinationAddress = clientAddress,
            sourcePort = destinationPort,
            destinationPort = clientPort,
            sequenceNumber = sequenceNumber,
            acknowledgmentNumber = receiveNext,
            flags = flags,
            window = DEFAULT_WINDOW,
            payload = data
        )
        tun.write(packet)
        if (consumed > 0) {
            synchronized(unacknowledged) { unacknowledged.addLast(packet to (sequenceNumber + consumed)) }
        }
    }

    private fun sendRawPacket(sequenceNumber: Long, flags: Int, acknowledgmentNumber: Long, data: ByteArray?) {
        val packet = Ip4Packet.buildTcpPacket(
            sourceAddress = destinationAddress,
            destinationAddress = clientAddress,
            sourcePort = destinationPort,
            destinationPort = clientPort,
            sequenceNumber = sequenceNumber,
            acknowledgmentNumber = acknowledgmentNumber,
            flags = flags,
            window = DEFAULT_WINDOW,
            payload = data
        )
        tun.write(packet)
    }

    private fun sendReset() {
        sendRawPacket(receiveNext, TCP_FLAG_RST, 0L, null)
    }

    private fun waitForWindow(payloadSize: Int) {
        val limit = minOf(peerWindow, 16384).coerceAtLeast(1024)
        while (!closed.get()) {
            val inFlight = synchronized(sendLock) { sendNext - sendUnacknowledged }
            if (inFlight + payloadSize <= limit) return
            try {
                Thread.sleep(5)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    companion object {
        private const val TAG = "TcpConnection"
        private const val CONNECT_TIMEOUT_MS = 15000
        private const val RETRANSMIT_TIMEOUT_MS = 1000
        private const val RETRANSMIT_CHECK_MS = 400
        private const val SEGMENT_SIZE = 1400
        private const val FIN_WAIT_MS = 10000
        private const val DEFAULT_WINDOW = 65535
    }
}
