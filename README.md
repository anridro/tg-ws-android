# TG WS Proxy Android
Экспериментальная оболочка локального MTProto-прокси на основе [Flowseal/tg-ws-proxy](https://github.com/Flowseal/tg-ws-proxy) (MIT). Не официальный продукт Telegram или Flowseal.
## Сборка
JDK 17, Android SDK 35, Gradle 8.9, Python 3.11. Выполните bash fetch-upstream.sh, затем gradle :app:assembleDebug. GitHub Actions собирает debug APK автоматически. Ядро закреплено на коммите 22e3bb111c68856f873bd1514be59afadc07e605.
## Проверка
Установите APK, запустите прокси, откройте Telegram и подтвердите добавление прокси. Доступность локального порта не означает доступность Telegram. Проверьте сообщения, медиа, Wi-Fi/LTE, экран выключен и повторный запуск. При ошибке смотрите adb logcat -s TgWsProxy python.stderr python.stdout. Не публикуйте секреты.
## Ограничения
Сборка и работа на устройстве пока не подтверждены. Android 8+, arm64-v8a и x86_64. Остановка завершает отдельный процесс прокси. Резервные маршруты могут использовать сторонние домены upstream. Автозапуск и расширенная диагностика не реализованы.
