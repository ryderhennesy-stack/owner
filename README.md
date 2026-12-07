# SecureTunnel

VPN-клиент для Android на ядре **Xray**. Поддерживаемые протоколы: **VLESS, VMess, Trojan, Shadowsocks** (TCP, WebSocket, gRPC, HTTPUpgrade, TLS, Reality, XTLS Vision).

## Возможности

- Подключение через Android VpnService (TUN-инбаунд ядра Xray, без сторонних tun2socks).
- Импорт конфигов: QR-код, ссылка `vless:// / vmess:// / trojan:// / ss://`, буфер обмена, ссылка-подписка (base64-список), ручное создание.
- Открытие ссылок-конфигов из браузера и мессенджеров (intent-filter).
- Список серверов с выбором, редактированием, удалением, шарингом ссылки и проверкой задержки.
- Счётчики трафика (upload/download) на главном экране и в уведомлении.
- Тёмная тема, языки интерфейса: русский / английский / как в системе.
- Настройка TUN MTU.

## Сборка

Требуются JDK 17 и Android SDK (API 35).

```bash
# универсальный APK (все архитектуры: arm64-v8a, armeabi-v7a, x86, x86_64)
./gradlew assembleRelease

# только arm64 (большинство современных телефонов)
./gradlew -PABI_FILTERS=arm64-v8a assembleRelease

# только armeabi-v7a
./gradlew -PABI_FILTERS=armeabi-v7a assembleRelease
```

Готовые APK: `app/build/outputs/apk/release/`.

Release-сборка подписана debug-ключом для установки напрямую на устройство. Для публикации в Google Play подключите свой ключ подписи в `app/build.gradle.kts` (`signingConfigs`).

## Как пользоваться

1. Установите APK (разрешите установку из неизвестных источников).
2. Откройте приложение → «Серверы» → «Добавить»: отсканируйте QR-код, вставьте ссылку-конфиг или добавьте ссылку-подписку.
3. Выберите сервер и нажмите «Подключить», выдайте разрешение на VPN.

## Структура

```
app/src/main/java/com/securetunnel/vpn/
  core/   VpnTunnelService (VpnService + TUN), XrayManager, XrayConfigBuilder
  data/   ServerProfile, ProfileStore, ShareLinkParser
  ui/     MainActivity, ServersActivity, EditorActivity, SettingsActivity
app/libs/libv2ray.aar   ядро Xray (2dust/AndroidLibXrayLite), включает geoip/geosite
```

## Лицензии

Код приложения — MIT. Ядро Xray (libv2ray.aar) — собственные лицензии Xray-core (MPL 2.0) и включённых библиотек.
