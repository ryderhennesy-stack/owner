package com.vbrowser.vpnclient.vpn

import java.io.DataOutputStream
import java.util.concurrent.TimeUnit

/**
 * Root-режим: прозрачное проксирование через su + iptables (цель REDIRECT).
 * Трафик уходит на dokodemo-door инбаунды ядра без системного VPN-диалога и без VpnService.
 * Совместим с Magisk/KernelSU/APatch и временным root (su из эксплойт-инструментов):
 * - пробует и «su» со скриптом через stdin, и «su -c <скрипт>»;
 * - не зависит от кода возврата su (временные su часто возвращают не 0);
 * - сам находит iptables (command -v, фолбэк на /system/bin и /system/xbin);
 * - реальная проверка — вывод «iptables -t nat -L» содержит нашу цепочку;
 * - lastError хранит вывод shell для журнала подключений.
 */
object RootManager {
    private const val CHAIN = "xvpn_nat"
    private const val TIMEOUT_SEC = 20L

    /** Последняя ошибка shell (для журнала подключений и тостов). */
    var lastError: String = ""
        private set

    fun hasSu(): Boolean {
        val out = execScript("id\n") ?: return false
        val ok = out.contains("uid=0")
        if (!ok) lastError = out.take(300)
        return ok
    }

    /**
     * Заворачивает весь исходящий TCP на прозрачный порт ядра (followRedirect),
     * а DNS-запросы (udp 53) — на отдельный DNS-порт. Собственный трафик приложения
     * (по UID) и loopback не перенаправляются, чтобы ядро не зациклилось.
     */
    fun applyRedirects(
        tcpPort: Int,
        dnsPort: Int,
        appUid: Int,
        bypassLan: Boolean,
        blockUids: List<Int> = emptyList(),
        allowUids: List<Int> = emptyList()
    ): Boolean {
        val script = buildString {
            appendLine("IPTABLES=\$(command -v iptables 2>/dev/null || true)")
            appendLine("[ -z \"\$IPTABLES\" ] && [ -x /system/bin/iptables ] && IPTABLES=/system/bin/iptables")
            appendLine("[ -z \"\$IPTABLES\" ] && [ -x /system/xbin/iptables ] && IPTABLES=/system/xbin/iptables")
            appendLine("[ -z \"\$IPTABLES\" ] && IPTABLES=iptables")
            appendLine("\$IPTABLES -t nat -N $CHAIN 2>/dev/null")
            appendLine("\$IPTABLES -t nat -F $CHAIN 2>/dev/null")
            appendLine("\$IPTABLES -t nat -A $CHAIN -m owner --uid-owner $appUid -j RETURN")
            appendLine("\$IPTABLES -t nat -A $CHAIN -o lo -j RETURN")
            if (bypassLan) {
                for (net in listOf(
                    "10.0.0.0/8",
                    "172.16.0.0/12",
                    "192.168.0.0/16",
                    "127.0.0.0/8",
                    "169.254.0.0/16",
                    "100.64.0.0/10"
                )) {
                    appendLine("\$IPTABLES -t nat -A $CHAIN -d $net -j RETURN")
                }
            }
            if (allowUids.isNotEmpty()) {
                // Белый список: через ядро идут только выбранные приложения (по UID).
                for (uid in allowUids) {
                    appendLine("\$IPTABLES -t nat -A $CHAIN -m owner --uid-owner $uid -p udp --dport 53 -j REDIRECT --to-ports $dnsPort")
                    appendLine("\$IPTABLES -t nat -A $CHAIN -m owner --uid-owner $uid -p tcp -j REDIRECT --to-ports $tcpPort")
                }
            } else {
                // Обычный режим или чёрный список: все (кроме исключённых) идут через ядро.
                for (uid in blockUids) {
                    appendLine("\$IPTABLES -t nat -A $CHAIN -m owner --uid-owner $uid -j RETURN")
                }
                appendLine("\$IPTABLES -t nat -A $CHAIN -p udp --dport 53 -j REDIRECT --to-ports $dnsPort")
                appendLine("\$IPTABLES -t nat -A $CHAIN -p tcp -j REDIRECT --to-ports $tcpPort")
            }
            appendLine("\$IPTABLES -t nat -C OUTPUT -j $CHAIN 2>/dev/null || \$IPTABLES -t nat -I OUTPUT 1 -j $CHAIN")
            // Реальная проверка: цепочка должна существовать и содержать правила.
            appendLine("\$IPTABLES -t nat -L $CHAIN")
        }
        val output = execScript(script)
        if (output == null) {
            lastError = "su не отвечает (таймаут или отказ)"
            return false
        }
        val ok = output.contains("Chain $CHAIN")
        if (!ok) lastError = output.takeLast(400).ifBlank { "пустой ответ su" }
        return ok
    }

    /** Снимает все правила и удаляет цепочку. */
    fun removeRedirects() {
        val script = buildString {
            appendLine("IPTABLES=\$(command -v iptables 2>/dev/null || echo iptables)")
            appendLine("\$IPTABLES -t nat -D OUTPUT -j $CHAIN 2>/dev/null")
            appendLine("\$IPTABLES -t nat -F $CHAIN 2>/dev/null")
            appendLine("\$IPTABLES -t nat -X $CHAIN 2>/dev/null")
        }
        execScript(script)
    }

    /**
     * Выполняет скрипт с правами root. Сначала — классический вариант: «su» + скрипт
     * через stdin (Magisk/KernelSU/APatch). Если вывод пустой — вариант «su -c <скрипт>»
     * (часть временных su поддерживает только его). Возвращает собранный вывод,
     * даже если код возврата ненулевой.
     */
    private fun execScript(script: String): String? {
        val viaStdin = runSu(listOf("su"), script + "\nexit\n")
        if (!viaStdin.isNullOrBlank()) return viaStdin
        val viaC = runSu(listOf("su", "-c", script), null)
        if (!viaC.isNullOrBlank()) return viaC
        return viaStdin ?: viaC
    }

    private fun runSu(command: List<String>, stdin: String?): String? {
        return try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            if (stdin != null) {
                val writer = DataOutputStream(process.outputStream)
                writer.writeBytes(stdin)
                writer.flush()
            }
            val output = StringBuilder()
            val reader = Thread {
                try {
                    process.inputStream.bufferedReader().forEachLine { output.appendLine(it) }
                } catch (_: Exception) {
                }
            }
            reader.start()
            if (!process.waitFor(TIMEOUT_SEC, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            reader.join(1000)
            output.toString()
        } catch (_: Exception) {
            null
        }
    }
}
