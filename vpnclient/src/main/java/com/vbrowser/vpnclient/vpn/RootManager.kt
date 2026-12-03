package com.vbrowser.vpnclient.vpn

import java.io.DataOutputStream
import java.util.concurrent.TimeUnit

/**
 * Root-режим: прозрачное проксирование через su + iptables (цель REDIRECT).
 * Трафик устройств уходит на dokodemo-door инбаунды ядра без системного
 * VPN-диалога и без VpnService. Требуется Magisk/KernelSU/APatch с выданным
 * разрешением su для пакета приложения.
 */
object RootManager {
    private const val TAG = "RootManager"
    private const val CHAIN = "xvpn_nat"

    fun hasSu(): Boolean = exec(listOf("id"), true) != null

    /**
     * Заворачивает весь исходящий TCP на прозрачный порт ядра (followRedirect),
     * а DNS-запросы (udp 53) — на отдельный DNS-порт. Собственный трафик
     * приложения (по UID) не перенаправляется, чтобы ядро не зациклилось.
     */
    fun applyRedirects(tcpPort: Int, dnsPort: Int, appUid: Int, bypassLan: Boolean): Boolean {
        val commands = mutableListOf(
            "iptables -t nat -N $CHAIN 2>/dev/null || true",
            "iptables -t nat -F $CHAIN 2>/dev/null || true",
            "iptables -t nat -A $CHAIN -m owner --uid-owner $appUid -j RETURN"
        )
        if (bypassLan) {
            for (net in listOf(
                "10.0.0.0/8",
                "172.16.0.0/12",
                "192.168.0.0/16",
                "127.0.0.0/8",
                "169.254.0.0/16",
                "100.64.0.0/10"
            )) {
                commands.add("iptables -t nat -A $CHAIN -d $net -j RETURN")
            }
        }
        commands.add("iptables -t nat -A $CHAIN -p udp --dport 53 -j REDIRECT --to-ports $dnsPort")
        commands.add("iptables -t nat -A $CHAIN -p tcp -j REDIRECT --to-ports $tcpPort")
        commands.add(
            "iptables -t nat -C OUTPUT -j $CHAIN 2>/dev/null || iptables -t nat -I OUTPUT 1 -j $CHAIN"
        )
        val output = exec(commands, true) ?: return false
        return output.contains("Chain $CHAIN")
    }

    /** Снимает все правила и удаляет цепочку. */
    fun removeRedirects() {
        exec(
            listOf(
                "iptables -t nat -D OUTPUT -j $CHAIN 2>/dev/null || true",
                "iptables -t nat -F $CHAIN 2>/dev/null || true",
                "iptables -t nat -X $CHAIN 2>/dev/null || true"
            ),
            true
        )
    }

    private fun exec(commands: List<String>, asRoot: Boolean): String? {
        return try {
            val process = ProcessBuilder(if (asRoot) "su" else "sh")
                .redirectErrorStream(true)
                .start()
            val writer = DataOutputStream(process.outputStream)
            commands.forEach { writer.writeBytes(it + "\n") }
            writer.writeBytes("exit\n")
            writer.flush()
            val output = StringBuilder()
            val reader = Thread {
                try {
                    process.inputStream.bufferedReader().forEachLine { output.appendLine(it) }
                } catch (_: Exception) {
                }
            }
            reader.start()
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            reader.join(1000)
            if (process.exitValue() == 0) output.toString() else null
        } catch (_: Exception) {
            null
        }
    }
}
