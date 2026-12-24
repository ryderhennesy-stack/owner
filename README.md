# Xray VPN

Собственный VPN-клиент для Android 10+ (API 29+) на ядре [Xray-core](https://github.com/XTLS/Xray-core).

## Возможности

- Все протоколы ядра Xray: **VLESS** (включая **Reality** и XTLS Vision), **VMess**, **Trojan**, **Shadowsocks**
- Транспорты: TCP, WebSocket, gRPC, HTTPUpgrade; TLS и Reality
- Туннель через `VpnService` со встроенным **tun inbound** ядра Xray (fd передаётся напрямую, внешние tun2socks не нужны)
- Импорт серверов по share-ссылкам: `vless://`, `vmess://`, `trojan://`, `ss://` (в том числе из браузера/буфера обмена)
- UI: Jetpack Compose + Material 3, локализация EN/RU

## Архитектура

- `app/src/main/java/com/xrayvpn/core` — генерация JSON-конфига Xray (`XrayConfigBuilder`) и управление ядром (`CoreManager`, обёртка над libv2ray)
- `app/src/main/java/com/xrayvpn/service` — `XrayVpnService` (VpnService, TUN, foreground-нотификация)
- `app/src/main/java/com/xrayvpn/handler` — парсер и генератор share-ссылок (`ShareLink`)
- `app/src/main/java/com/xrayvpn/data` — хранение профилей (`ProfileStore`)
- `app/src/main/java/com/xrayvpn/ui` — Compose UI

Ядро подключается как AAR `libv2ray.aar`, собранный из [2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite) (gomobile bind). AAR не хранится в репозитории — CI скачивает его из релизов.

## Сборка

```sh
# скачать ядро (libv2ray.aar) в app/libs/
gh release download --repo 2dust/AndroidLibXrayLite --pattern 'libv2ray.aar' --dir app/libs/

./gradlew assembleRelease          # release APK
./gradlew test                     # unit-тесты
```

SDK: compileSdk 37.1, targetSdk 37, minSdk 29, JDK 21, AGP 9.5.3, Gradle 9.9.3.

## CI

`.github/workflows/build.yml`:
- `push` в `main` — сборка и выгрузка APK-артефактов
- `push` тега `v*` или ручной запуск с `release_tag` — сборка и публикация GitHub Release с подписанными APK (keystore генерируется, если секреты не заданы)

## System Info APK

Отдельный модуль `systeminfo` — приложение для Android 17 (targetSdk 37) с информацией об устройстве, ОС, процессоре, памяти, хранилище, батарее и самом приложении. Интерфейс на Jetpack Compose, локализация EN/RU. VPN-модуль `app` не затрагивается.

```sh
./gradlew :systeminfo:testDebugUnitTest
./gradlew :systeminfo:assembleDebug
```

APK: `systeminfo/build/outputs/apk/debug/SystemInfo_1.0.0_debug.apk`.

CI `.github/workflows/system-info.yml` запускает тесты, собирает APK и загружает артефакт `system-info-apk`.

## Лицензия

MIT
