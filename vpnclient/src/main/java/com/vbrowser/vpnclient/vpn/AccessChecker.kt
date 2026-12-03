package com.vbrowser.vpnclient.vpn

import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Проверка реального доступа к известным сайтам и платформам.
 *
 * Список разделён на две группы:
 *  - зарубежные платформы, которые часто ограничены из России (YouTube, Instagram, ...);
 *  - российские ресурсы из «белого списка» (Госуслуги, Сбер, Яндекс, ...) — они
 *    работают без VPN и служат индикатором: если РФ-ресурсы отвечают, а зарубежные нет,
 *    значит сработал белый список РФ.
 *
 * Статус: OK (сервер ответил без юридической блокировки 451), RESTRICTED (нет ответа,
 * таймаут, сброс соединения или код 451).
 */
object AccessChecker {

    enum class Status { OK, RESTRICTED }

    data class Platform(val name: String, val url: String, val isRf: Boolean)

    data class Result(val platform: Platform, val status: Status, val latencyMs: Int)

    val PLATFORMS: List<Platform> = listOf(
        // Зарубежные
        Platform("YouTube", "https://www.youtube.com/generate_204", false),
        Platform("Instagram", "https://www.instagram.com", false),
        Platform("Facebook", "https://www.facebook.com", false),
        Platform("X (Twitter)", "https://x.com", false),
        Platform("Discord", "https://discord.com", false),
        Platform("ChatGPT", "https://chat.openai.com", false),
        Platform("Google", "https://www.google.com/generate_204", false),
        Platform("Wikipedia", "https://www.wikipedia.org", false),
        Platform("Telegram Web", "https://web.telegram.org", false),
        Platform("Twitch", "https://www.twitch.tv", false),
        Platform("WhatsApp", "https://web.whatsapp.com", false),
        Platform("Viber", "https://www.viber.com", false),
        Platform("Signal", "https://signal.org", false),
        Platform("Skype", "https://www.skype.com", false),
        Platform("Snapchat", "https://www.snapchat.com", false),
        Platform("TikTok", "https://www.tiktok.com", false),
        Platform("Reddit", "https://www.reddit.com", false),
        Platform("LinkedIn", "https://www.linkedin.com", false),
        Platform("Pinterest", "https://www.pinterest.com", false),
        Platform("Threads", "https://threads.net", false),
        // Белый список РФ
        Platform("Госуслуги", "https://www.gosuslugi.ru", true),
        Platform("СберБанк", "https://www.sberbank.ru", true),
        Platform("Яндекс", "https://ya.ru", true),
        Platform("VK", "https://vk.com", true),
        Platform("Mail.ru", "https://mail.ru", true),
        Platform("СберМаркет", "https://sbermarket.ru", true)
    )

    /** Проверяет одну платформу: любой ответ сервера (кроме 451) = доступен. */
    fun check(platform: Platform): Result {
        val started = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(platform.url).openConnection() as HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
            )
            connection.setRequestProperty("Accept", "*/*")
            val code = connection.responseCode
            val latency = (System.currentTimeMillis() - started).toInt()
            // 451 = доступ ограничен по требованию правообладателя/регулятора
            val ok = code in 200..450 && code != 451
            Result(platform, if (ok) Status.OK else Status.RESTRICTED, latency)
        } catch (_: Exception) {
            Result(platform, Status.RESTRICTED, -1)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /** Проверяет список платформ параллельно, результат — в исходном порядке списка. */
    fun checkAll(platforms: List<Platform> = PLATFORMS, threads: Int = 8): List<Result> {
        val pool = Executors.newFixedThreadPool(threads)
        val results = Collections.synchronizedList(mutableListOf<Result>())
        val latch = CountDownLatch(platforms.size)
        platforms.forEach { platform ->
            pool.execute {
                try {
                    results.add(check(platform))
                } catch (_: Exception) {
                    results.add(Result(platform, Status.RESTRICTED, -1))
                }
                latch.countDown()
            }
        }
        latch.await(35, TimeUnit.SECONDS)
        pool.shutdownNow()
        return platforms.mapNotNull { p -> results.firstOrNull { it.platform == p } }
    }
}
