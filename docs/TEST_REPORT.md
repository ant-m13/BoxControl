# Отчёт аудита и тестирования

Дата проверки: 10 августа 2026. Проверялась версия `0.1.2` (`versionCode` 5) из ветки полного аудита.

## Выполненные проверки

- `clean testDebugUnitTest lintDebug assembleDebug assembleRelease -PboxControlUseDebugSigning=true` — успешно;
- `testDebugUnitTest` — 21 unit-тест: ADB wire protocol, лимиты payload и скриншота, безопасное экранирование shell-ввода, сканирование IPv4-подсети, пустое чтение ADB Sync и редактирование истории передачи;
- `lintDebug` — 0 ошибок и 7 предупреждений:
  - 4 предложения обновить Core/Lifecycle; эти версии требуют отдельной миграции на AGP 9.1 и API 37, а проект поддерживает AGP 8.13/API 36;
  - 1 рекомендация миграции Room с kapt на KSP для скорости сборки;
  - 2 предупреждения `TrustAllX509TrustManager` из транзитивной Wireless Debugging-библиотеки; она использует trust, установленный успешным SPAKE2 pairing, а не публичные CA;
- `assembleRelease -PboxControlUseDebugSigning=true` — успешно, с R8 и resource shrinking;
- `apksigner verify` — release APK подписан тестовым Android Debug сертификатом по схеме v2, RSA 2048. Production-ключ в этой среде не использовался;
- `aapt dump badging` — пакет `io.github.antm13.boxcontrol`, `versionCode` 5, `versionName` 0.1.2, `minSdk` 26, `targetSdk` 36;
- `aapt dump permissions` — присутствуют только `INTERNET`, `ACCESS_NETWORK_STATE`, foreground data sync, уведомления и внутреннее permission AndroidX. Унаследованные `READ_PHONE_STATE`, `READ_EXTERNAL_STORAGE` и `WRITE_EXTERNAL_STORAGE` в APK отсутствуют.

Проверенный release APK: `app-release.apk`, 14 326 648 байт, SHA-256 `18344F14D17B159FB091D1C72C2FF67763EF6B78F2D62EEE1D56AF079E8E4A9A`.

## Не выполнено в этой среде

В проекте есть 4 инструментальных теста (Room и Android Keystore), но подключённого Android-устройства или эмулятора не было, поэтому `connectedDebugAndroidTest` не запускался. Не выполнен и полевой прогон на реальных Android TV / Box.

Перед production-выпуском необходимо пройти сценарии на Android TV 9, 12 и 14–16: classic ADB, Wireless Debugging pairing, отозванный ключ, закрытый порт, обрыв передачи, отмена папки, недостаток места, SELinux denial, запись экрана и операции с приложениями. Для production APK используйте настоящий release keystore по [инструкции сборки](BUILD.md).

## Итог аудита

Исправлены и покрыты регресс‑проверками проблемы инициализации сертификата Wireless Debugging, пустого чтения ADB Sync, хранения деталей ошибок передачи и устаревшего сетевого API. Документация, лицензии зависимостей, шаблоны PR/issues и политика раскрытия уязвимостей актуализированы.
