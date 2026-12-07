package com.vbrowser.vpnclient.vpn

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket

object Socks5Client {
    data class Socks5UdpRelay(val relayAddress: InetAddress, val relayPort: Int)

    @Throws(IOException::class)
    fun connect(socket: Socket, config: VpnConfig, target: InetAddress, targetPort: Int) {
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        handshake(input, output, config)
        sendRequest(output, COMMAND_CONNECT, target, targetPort)
        readReplyAddress(input)
    }

    @Throws(IOException::class)
    fun udpAssociate(socket: Socket, config: VpnConfig): Socks5UdpRelay {
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        handshake(input, output, config)
        val wildcard = InetAddress.getByAddress(ByteArray(4))
        sendRequest(output, COMMAND_UDP_ASSOCIATE, wildcard, 0)
        val (address, port) = readReplyAddress(input)
        val relayAddress = if (address is Inet4Address && address.isAnyLocalAddress) {
            socket.inetAddress ?: address
        } else {
            address
        }
        return Socks5UdpRelay(relayAddress, port)
    }

    @Throws(IOException::class)
    private fun handshake(input: InputStream, output: OutputStream, config: VpnConfig) {
        output.write(byteArrayOf(VERSION.toByte(), 2, METHOD_NO_AUTH.toByte(), METHOD_USERNAME_PASSWORD.toByte()))
        output.flush()
        val version = input.read()
        val method = input.read()
        if (version != VERSION) throw IOException("Invalid SOCKS version: $version")
        when (method) {
            METHOD_NO_AUTH -> Unit
            METHOD_USERNAME_PASSWORD -> authenticate(input, output, config)
            else -> throw IOException("Unsupported SOCKS5 method: $method")
        }
    }

    @Throws(IOException::class)
    private fun authenticate(input: InputStream, output: OutputStream, config: VpnConfig) {
        if (config.username.isEmpty()) throw IOException("SOCKS5 server requires authentication")
        val user = config.username.toByteArray(Charsets.UTF_8)
        val pass = config.password.toByteArray(Charsets.UTF_8)
        if (user.size > 255 || pass.size > 255) throw IOException("SOCKS5 credentials are too long")
        output.write(byteArrayOf(AUTH_VERSION.toByte(), user.size.toByte()))
        output.write(user)
        output.write(pass.size)
        output.write(pass)
        output.flush()
        val version = input.read()
        val status = input.read()
        if (version != AUTH_VERSION || status != 0) throw IOException("SOCKS5 authentication failed")
    }

    @Throws(IOException::class)
    private fun sendRequest(output: OutputStream, command: Int, target: InetAddress, targetPort: Int) {
        val address = target.address
        val addressType = when (address.size) {
            4 -> ADDRESS_TYPE_IPV4
            16 -> ADDRESS_TYPE_IPV6
            else -> throw IOException("Unsupported address length: ${address.size}")
        }
        val request = ByteArray(6 + address.size)
        request[0] = VERSION.toByte()
        request[1] = command.toByte()
        request[2] = 0
        request[3] = addressType.toByte()
        address.copyInto(request, 4)
        request[4 + address.size] = ((targetPort ushr 8) and 0xFF).toByte()
        request[5 + address.size] = (targetPort and 0xFF).toByte()
        output.write(request)
        output.flush()
    }

    @Throws(IOException::class)
    private fun readReplyAddress(input: InputStream): Pair<InetAddress, Int> {
        val version = input.read()
        val reply = input.read()
        input.read()
        val addressType = input.read()
        if (version != VERSION) throw IOException("Invalid SOCKS reply version: $version")
        if (reply != REPLY_SUCCEEDED) throw IOException("SOCKS5 error code: $reply")
        val address = when (addressType) {
            ADDRESS_TYPE_IPV4 -> {
                val bytes = ByteArray(4)
                readFully(input, bytes)
                InetAddress.getByAddress(bytes)
            }
            ADDRESS_TYPE_IPV6 -> {
                val bytes = ByteArray(16)
                readFully(input, bytes)
                InetAddress.getByAddress(bytes)
            }
            ADDRESS_TYPE_DOMAIN -> {
                val domainLength = input.read()
                if (domainLength <= 0) throw IOException("Truncated SOCKS5 reply")
                val bytes = ByteArray(domainLength)
                readFully(input, bytes)
                InetAddress.getByName(String(bytes, Charsets.US_ASCII))
            }
            else -> throw IOException("Unsupported SOCKS5 address type: $addressType")
        }
        val portHigh = input.read()
        val portLow = input.read()
        if (portHigh < 0 || portLow < 0) throw IOException("Truncated SOCKS5 reply")
        return address to ((portHigh shl 8) or portLow)
    }

    @Throws(IOException::class)
    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) throw IOException("Truncated SOCKS5 reply")
            offset += read
        }
    }

    private const val VERSION = 5
    private const val METHOD_NO_AUTH = 0
    private const val METHOD_USERNAME_PASSWORD = 2
    private const val COMMAND_CONNECT = 1
    private const val COMMAND_UDP_ASSOCIATE = 3
    private const val REPLY_SUCCEEDED = 0
    private const val AUTH_VERSION = 1
    private const val ADDRESS_TYPE_IPV4 = 1
    private const val ADDRESS_TYPE_DOMAIN = 3
    private const val ADDRESS_TYPE_IPV6 = 4
}
