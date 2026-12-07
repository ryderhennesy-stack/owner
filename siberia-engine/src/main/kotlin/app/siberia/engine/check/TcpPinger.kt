package app.siberia.engine.check

import app.siberia.engine.model.ServerProfile
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object TcpPinger {

    fun ping(profile: ServerProfile, timeoutMs: Int = 3000): Int? {
        return try {
            val socket = Socket()
            val start = System.nanoTime()
            socket.connect(InetSocketAddress(profile.server, profile.serverPort), timeoutMs)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            socket.close()
            elapsedMs.toInt()
        } catch (_: Exception) {
            null
        }
    }

    fun pingAll(
        profiles: List<ServerProfile>,
        timeoutMs: Int = 3000,
        parallelism: Int = 8,
    ): Map<String, Int?> {
        val results = ConcurrentHashMap<String, Int?>()
        val executor = Executors.newFixedThreadPool(parallelism.coerceIn(1, 16))
        try {
            val futures = profiles.map { profile ->
                executor.submit<Int?> { ping(profile, timeoutMs) }
            }
            profiles.forEachIndexed { index, profile ->
                results[profile.id] = try {
                    futures[index].get()
                } catch (_: Exception) {
                    null
                }
            }
        } finally {
            executor.shutdown()
        }
        return results
    }

    fun best(results: Map<String, Int?>): String? =
        results.filterValues { it != null }.minByOrNull { it.value!! }?.key
}
