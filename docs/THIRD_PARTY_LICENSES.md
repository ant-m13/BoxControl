# Библиотеки и лицензии

Прямые зависимости проекта:

| Компонент | Версия | Лицензия |
|---|---:|---|
| AndroidX Core, Activity, Lifecycle, Navigation, Security Crypto, DocumentFile | см. `app/build.gradle.kts` | Apache License 2.0 |
| Jetpack Compose / Material 3 | BOM 2025.12.00 | Apache License 2.0 |
| Room | 2.8.4 | Apache License 2.0 |
| Kotlin / kotlinx.coroutines | 2.2.20 / 1.10.2 | Apache License 2.0 |
| JUnit 4 | 4.13.2 | Eclipse Public License 1.0 |
| AndroidX Test / Espresso | 1.3.0 / 3.7.0 | Apache License 2.0 |
| libadb-android | 3.1.1 | Apache License 2.0 (выбранный вариант dual license) |
| Conscrypt Android | 2.5.3 | Apache License 2.0 |
| Bouncy Castle / spake2-java (транзитивно через libadb-android) | см. dependency report | MIT/Bouncy Castle и LGPL-3.0-or-later; уведомления поставляются с зависимостями |

Классический wire protocol и Sync реализованы в исходном коде проекта. `libadb-android` применяется для Wireless Debugging pairing/TLS. Полный транзитивный отчёт можно получить командой:

```powershell
.\gradlew.bat app:dependencies
```
