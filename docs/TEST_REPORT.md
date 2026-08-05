# Отчёт о тестировании

Дата выпускной проверки: 5 августа 2026.

## Автоматические проверки

- `assembleDebug` — сборка Android APK с `compileSdk 36`, `minSdk 26`;
- `testDebugUnitTest` — 19 unit-тестов: wire round-trip и контроль checksum ADB-пакета, согласование max payload с приставкой, защита от пустого socket read, валидация shell-ввода/путей, разбор PNG и ограничение разрешения скриншота;
- Room instrumentation test — round-trip профиля и истории (требует эмулятор/устройство);
- `lintDebug` — 0 ошибок, 14 предупреждений. Оставшиеся относятся к обновлениям, которые требуют AGP 9.1/compileSdk 37, возможной миграции kapt→KSP, корректному `mipmap-anydpi-v26` adaptive icon и TrustManager из pairing/TLS-библиотеки (доверие закрепляется успешным SPAKE2 pairing, а не публичным CA).
- `assembleRelease -PboxControlUseDebugSigning=true` — R8/resource shrinking успешно, release APK не содержит флаг `debuggable`.
- `apksigner verify` — APK Signature Scheme v2 проверена; RSA 2048, один signer. Проверенный тестовый APK: `versionCode 3`, `versionName 0.1.0`, размер 11 737 992 байт, SHA-256 `faef9eea66ffc194512be061f6459e3f8b976d67b568cbd79308060e09c973a0f`.
- `aapt dump permissions` — в release APK есть только Internet, состояние сети, foreground data sync, уведомления и системное внутреннее permission AndroidX; лишние `READ_PHONE_STATE`, `READ_EXTERNAL_STORAGE` и `WRITE_EXTERNAL_STORAGE` отсутствуют.

## Матрица платформ

| Платформа | Статус |
|---|---|
| Телефон Android 8–16 (API 26–36) | Ограничение зафиксировано Gradle/Manifest; физические устройства в этой рабочей среде не подключены |
| Android TV / Box Android 9–16 | Требуется полевой прогон на конкретной прошивке и доступном по IP-адресу `adbd` |
| Классический ADB over TCP | Реализован; нужен приёмочный прогон с реальной приставкой |
| Wireless Debugging pairing | Реализован через libadb-android; требуется полевой прогон с Android 11–16 |

Подключённых Android-устройств/эмуляторов в момент выпускной проверки не было, поэтому `connectedDebugAndroidTest` и ручной прогон с Android TV/Box не запускались. Инструментальный тест включён в исходный код и готов к запуску командой из `docs/BUILD.md`.

## Ручной приёмочный прогон

Перед релизом выполнить все 20 пунктов исходного ТЗ минимум на Android TV 9, 12 и 14/16, отдельно проверить: отозванный ключ, закрытый порт, потерю сетевого соединения посередине передачи, файл больше порога, отмену папки, недостаток места и SELinux denial. Фактические результаты следует дописать в этот документ; проект не заявляет о не выполненном аппаратном тестировании.
