# VBrowser

VBrowser — полноценный браузер для Android со встроенным VPN-клиентом на ядре **Xray** (той же основе, на которой построены Happ, v2rayNG и другие Xray-клиенты). Написан на Kotlin, целевая платформа — **Android 16 (API 36)**, минимальная — Android 8.0 (API 26).

## Возможности браузера

- **Вкладки**: сколько угодно открытых страниц, переключатель вкладок со счётчиком, закрытие долгим нажатием.
- **Адресная строка**: поиск и ввод адреса в одном поле, автодобавление `https://`, поиск через DuckDuckGo.
- **Навигация**: назад/вперёд/обновить/домой, индикатор загрузки страницы.
- **Закладки**: добавление кнопкой-звёздочкой, список закладок (долгое нажатие — удалить).
- **История**: последние 200 посещений, очистка одной кнопкой.
- **Загрузки**: файлы скачиваются через системный DownloadManager в папку «Загрузки».

## Встроенный VPN (ядро Xray)

VPN построен на связке:

1. **Ядро Xray** (`libv2ray.aar` из [2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite) — gomobile-обвязка [Xray-core](https://github.com/XTLS/Xray-core), как в v2rayNG/Happ). Поддерживаемые протоколы: **VLESS** (включая Reality и XTLS Vision), **VMess**, **Trojan**, **Shadowsocks**; транспорты TCP, WebSocket, gRPC, H2; TLS и Reality.
2. **Подключение**: вставьте ключ `vless://…`, `vmess://…`, `trojan://…`, `ss://…` (тот же формат, что в Happ/v2rayNG) **или ссылку на подписку** (plain или base64) и нажмите «Подключить».
3. **Туннель**: сервис на базе Android `VpnService` поднимает TUN-интерфейс (`10.111.0.2`, маршрут `0.0.0.0/0`, DNS `1.1.1.1`/`8.8.8.8`), собственный мини-стек TCP/IP транслирует трафик устройства в SOCKS5-инбанд ядра (`127.0.0.1:10808`). Реализованы: рукопожатие TCP, сегментация, ACK, ретрансмиссии, контроль окна, корректные контрольные суммы IPv4/TCP/UDP, UDP через `UDP ASSOCIATE`.

Также доступен режим обычного **SOCKS5-прокси** (свой сервер, с аутентификацией или без).

## Сборка

Требуется JDK 17 и Android SDK (platform 36). Перед сборкой положите `libv2ray.aar` в `app/libs/`:

```bash
mkdir -p app/libs && curl -fsSL -o app/libs/libv2ray.aar \
  "https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.11.26/libv2ray.aar"
./gradlew assembleDebug     # отладочный APK
./gradlew testDebugUnitTest # юнит-тесты парсера ключей
./gradlew assembleRelease   # релизный APK
```

Готовые APK: `app/build/outputs/apk/{debug,release}/`.

## CI и релизы

- [`.github/workflows/ci.yml`](.github/workflows/ci.yml) — на каждый push/PR в `main`: юнит-тесты, сборка debug-APK, загрузка в артефакты.
- [`.github/workflows/release.yml`](.github/workflows/release.yml) — на тег `v*`: сборка подписанного release-APK и публикация в GitHub Releases.

```bash
git tag v1.1.0 && git push origin v1.1.0
```

Готовый APK скачивается на странице Releases репозитория.

### Подпись релиза

По умолчанию workflow генерирует временный ключ. Для стабильного ключа задайте secrets репозитория:

- `RELEASE_KEYSTORE_B64` — keystore в base64;
- `KEYSTORE_PASSWORD`, `KEY_PASSWORD` — пароли (иначе используются значения по умолчанию).

## Ограничения и безопасность

- Ядро Xray встроено как есть; шифрование и безопасность трафика определяются вашим сервером и выбранным протоколом.
- Маршрутизируется только IPv4; IPv6-трафик идёт вне туннеля, ICMP отбрасывается.
- Используется упрощённая userspace TCP-реализация: без congestion control, с базовыми ретрансмиссиями.
- Встроенного бесплатного VPN-сервера нет — приложение подключается к серверам, которые настраивает пользователь.

## Лицензия

[MIT](LICENSE)
