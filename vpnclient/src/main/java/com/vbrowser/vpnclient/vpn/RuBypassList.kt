package com.vbrowser.vpnclient.vpn

import android.content.Context

/**
 * Встроенный список российских приложений для режима
 * «Авто: российские в обход VPN» (VpnSettings.SPLIT_MODE_RU).
 *
 * Учитываются только реально установленные пакеты: несуществующие
 * имена просто не резолвятся и пропускаются. Список дополняется
 * без правок логики — достаточно добавить пакет в PACKAGES.
 */
object RuBypassList {

    /** Пакеты российских банков, гос-сервисов, мессенджеров и экосистем. */
    val PACKAGES: List<String> = listOf(
        // Банки
        "com.sberbankmobile",                       // СберБанк Онлайн
        "com.tinkoff.bank",                         // Т-Банк (Тинькофф)
        "one.tbank.app",                            // Т-Банк (новый клиент)
        "ru.vtb24.mobilebanking.android",           // ВТБ Онлайн
        "ru.alfabank.mobile.app",                   // Альфа-Банк
        "ru.gazprombank.android.mobilebank.app",    // Газпромбанк
        "ru.rshb",                                  // Россельхозбанк
        "ru.pochtabank",                            // Почта Банк
        "ru.sovcombank",                            // Совкомбанк
        "ru.psbank",                                // Промсвязьбанк
        "ru.raiffeisen.mobile",                     // Райффайзен
        // Гос-сервисы
        "ru.gosuslugi",                             // Госуслуги
        "ru.rtlabs.gosuslugi",                      // Госуслуги (вариант пакета)
        // Мессенджеры и соцсети
        "ru.oneme.app",                             // Макс
        "com.vkontakte.android",                    // ВКонтакте
        "ru.ok.android",                            // Одноклассники
        "ru.mail.mailapp",                          // Почта Mail.ru
        "ru.mail.agent",                            // Mail Агент
        "ru.dzen.client.android",                   // Дзен
        "ru.rutube.app",                            // RUTUBE
        // Яндекс
        "com.yandex.browser",                       // Яндекс Браузер
        "ru.yandex.searchplugin",                   // Яндекс (с Алисой)
        "ru.yandex.taxi",                           // Яндекс Go
        "ru.yandex.mail",                           // Яндекс Почта
        "ru.yandex.disk",                           // Яндекс Диск
        "ru.yandex.music",                          // Яндекс Музыка
        "ru.kinopoisk",                             // Кинопоиск
        "ru.yandex.market",                         // Яндекс Маркет
        "ru.yandex.eda",                            // Яндекс Еда
        // Магазины и сервисы
        "com.wildberries.ru",                       // Wildberries
        "ru.ozon.app",                              // Ozon
        "ru.instamart",                             // Купер (СберМаркет)
        "com.avito.android",                        // Авито
        "ru.dublgis.dgismobile",                    // 2ГИС
        "ru.auto.ru"                                // Авто.ру
    )

    /** Установленные российские пакеты (для VPN-режима: addDisallowedApplication). */
    fun installed(context: Context): List<String> =
        PACKAGES.filter { pkg ->
            runCatching { context.packageManager.getPackageUid(pkg, 0) > 0 }.getOrDefault(false)
        }

    /** UID установленных российских приложений (для root-режима: iptables owner). */
    fun installedUids(context: Context): List<Int> =
        PACKAGES.mapNotNull { pkg ->
            try {
                val uid = context.packageManager.getPackageUid(pkg, 0)
                if (uid > 0) uid else null
            } catch (_: Exception) {
                null
            }
        }.distinct()
}
