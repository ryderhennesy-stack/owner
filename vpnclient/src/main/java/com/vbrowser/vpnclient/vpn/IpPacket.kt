package com.vbrowser.vpnclient.vpn

import java.net.Inet4Address
import java.net.InetAddress

internal const val PROTOCOL_TCP = 6
internal const val PROTOCOL_UDP = 17
internal const val UDP_HEADER_LENGTH = 8

internal fun readU16(data: ByteArray, offset: Int): Int =
    ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

internal fun readU32(data: ByteArray, offset: Int): Long =
    ((data[offset].toLong() and 0xFF) shl 24) or
        ((data[offset + 1].toLong() and 0xFF) shl 16) or
        ((data[offset + 2].toLong() and 0xFF) shl 8) or
        (data[offset + 3].toLong() and 0xFF)

private fun writeU16(data: ByteArray, offset: Int, value: Int) {
    data[offset] = ((value ushr 8) and 0xFF).toByte()
    data[offset + 1] = (value and 0xFF).toByte()
}

private fun writeU32(data: ByteArray, offset: Int, value: Long) {
    data[offset] = ((value ushr 24) and 0xFF).toByte()
    data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
    data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
    data[offset + 3] = (value and 0xFF).toByte()
}

private fun internetChecksum(data: ByteArray, offset: Int, length: Int): Int {
    var sum = 0L
    var index = offset
    var remaining = length
    while (remaining > 1) {
        sum += readU16(data, index)
        index += 2
        remaining -= 2
    }
    if (remaining == 1) sum += (data[index].toInt() and 0xFF) shl 8
    while (sum ushr 16 != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
    return (sum.toInt().inv()) and 0xFFFF
}

fun interface TunWriter {
    fun write(packet: ByteArray)
}

class Ip4Packet(private val data: ByteArray, private val length: Int) {
    val protocol: Int get() = data[9].toInt() and 0xFF
    val isTcp: Boolean get() = protocol == PROTOCOL_TCP
    val isUdp: Boolean get() = protocol == PROTOCOL_UDP
    val headerLength: Int get() = (data[0].toInt() and 0x0F) * 4
    val totalLength: Int get() = minOf(readU16(data, 2), length)
    val sourceAddress: InetAddress get() = InetAddress.getByAddress(data.copyOfRange(12, 16))
    val destinationAddress: InetAddress get() = InetAddress.getByAddress(data.copyOfRange(16, 20))
    val transportOffset: Int get() = headerLength
    val transportLength: Int get() = (totalLength - headerLength).coerceAtLeast(0)

    companion object {
        fun buildTcpPacket(
            sourceAddress: InetAddress,
            destinationAddress: InetAddress,
            sourcePort: Int,
            destinationPort: Int,
            sequenceNumber: Long,
            acknowledgmentNumber: Long,
            flags: Int,
            window: Int,
            payload: ByteArray?
        ): ByteArray {
            val payloadLength = payload?.size ?: 0
            val totalLength = IP_HEADER_LENGTH + TCP_HEADER_LENGTH + payloadLength
            val packet = ByteArray(totalLength)
            packet[0] = 0x45
            writeU16(packet, 2, totalLength)
            packet[6] = 0x40
            packet[8] = 64
            packet[9] = PROTOCOL_TCP.toByte()
            sourceAddress.address.copyInto(packet, 12)
            destinationAddress.address.copyInto(packet, 16)
            val tcp = IP_HEADER_LENGTH
            writeU16(packet, tcp, sourcePort)
            writeU16(packet, tcp + 2, destinationPort)
            writeU32(packet, tcp + 4, sequenceNumber)
            writeU32(packet, tcp + 8, acknowledgmentNumber)
            packet[tcp + 12] = 0x50
            packet[tcp + 13] = flags.toByte()
            writeU16(packet, tcp + 14, window)
            payload?.copyInto(packet, tcp + TCP_HEADER_LENGTH)
            writeU16(packet, 10, internetChecksum(packet, 0, IP_HEADER_LENGTH))
            writeU16(packet, tcp + 16, transportChecksum(packet, IP_HEADER_LENGTH, totalLength, PROTOCOL_TCP))
            return packet
        }

        fun buildUdpPacket(
            sourceAddress: InetAddress,
            destinationAddress: InetAddress,
            sourcePort: Int,
            destinationPort: Int,
            payload: ByteArray
        ): ByteArray {
            val udpLength = UDP_HEADER_LENGTH + payload.size
            val totalLength = IP_HEADER_LENGTH + udpLength
            val packet = ByteArray(totalLength)
            packet[0] = 0x45
            writeU16(packet, 2, totalLength)
            packet[6] = 0x40
            packet[8] = 64
            packet[9] = PROTOCOL_UDP.toByte()
            sourceAddress.address.copyInto(packet, 12)
            destinationAddress.address.copyInto(packet, 16)
            val udp = IP_HEADER_LENGTH
            writeU16(packet, udp, sourcePort)
            writeU16(packet, udp + 2, destinationPort)
            writeU16(packet, udp + 4, udpLength)
            payload.copyInto(packet, udp + UDP_HEADER_LENGTH)
            writeU16(packet, 10, internetChecksum(packet, 0, IP_HEADER_LENGTH))
            val checksum = transportChecksum(packet, IP_HEADER_LENGTH, totalLength, PROTOCOL_UDP)
            writeU16(packet, udp + 6, if (checksum == 0) 0xFFFF else checksum)
            return packet
        }

        private fun transportChecksum(
            packet: ByteArray,
            transportOffset: Int,
            totalLength: Int,
            protocol: Int
        ): Int {
            val transportLength = totalLength - transportOffset
            val pseudoHeader = ByteArray(12 + transportLength + (transportLength % 2))
            packet.copyInto(pseudoHeader, 0, 12, 20)
            pseudoHeader[9] = protocol.toByte()
            pseudoHeader[10] = ((transportLength ushr 8) and 0xFF).toByte()
            pseudoHeader[11] = (transportLength and 0xFF).toByte()
            packet.copyInto(pseudoHeader, 12, transportOffset, totalLength)
            return internetChecksum(pseudoHeader, 0, pseudoHeader.size)
        }

        private const val IP_HEADER_LENGTH = 20
        private const val TCP_HEADER_LENGTH = 20
    }
}

class TcpSegment(private val data: ByteArray, private val offset: Int, private val length: Int) {
    val sourcePort: Int get() = readU16(data, offset)
    val destinationPort: Int get() = readU16(data, offset + 2)
    val sequenceNumber: Long get() = readU32(data, offset + 4)
    val acknowledgmentNumber: Long get() = readU32(data, offset + 8)
    private val headerLength: Int get() = ((data[offset + 12].toInt() ushr 4) and 0x0F) * 4
    val flags: Int get() = data[offset + 13].toInt() and 0x3F
    val window: Int get() = readU16(data, offset + 14)
    val payloadLength: Int get() = (length - headerLength).coerceAtLeast(0)
    val payload: ByteArray get() = data.copyOfRange(offset + headerLength, offset + length)
}

class UdpSegment(private val data: ByteArray, private val offset: Int, private val length: Int) {
    val sourcePort: Int get() = readU16(data, offset)
    val destinationPort: Int get() = readU16(data, offset + 2)
    private val datagramLength: Int get() = readU16(data, offset + 4)

    val payload: ByteArray
        get() {
            val end = (offset + minOf(length, datagramLength)).coerceAtLeast(offset + UDP_HEADER_LENGTH)
            return data.copyOfRange(offset + UDP_HEADER_LENGTH, end)
        }
}
