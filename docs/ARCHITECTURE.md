# Архитектура

Приложение написано на Kotlin и Jetpack Compose. UI использует один `AndroidViewModel`, состояния публикуются через `StateFlow`; профили и история хранятся в Room.

```mermaid
flowchart TD
    UI["Compose UI"] --> VM["BoxControlViewModel"]
    VM --> ROOM["Room: профили и история"]
    VM --> SM["AdbSessionManager"]
    FGS["TransferService"] --> SM
    SM --> CONN["AdbConnection"]
    CONN --> RSA["Android Keystore RSA"]
    SM --> TLS["Wireless pairing SPAKE2 / TLS 1.3"]
    CONN --> SHELL["ADB shell / exec"]
    CONN --> SYNC["Бинарный ADB Sync"]
    CONN --> NET["TCP по указанному IP-адресу"]
```

`AdbConnection` реализует 24-байтовый заголовок ADB, `CNXN/AUTH/OPEN/OKAY/WRTE/CLSE`, мультиплексирование logical streams, TCP timeout 5 секунд и повторы через 1, 2 и 5 секунд. Обычная команда ограничена 30 секундами, подтверждение нового RSA-ключа — 60 секундами.

Для Wireless Debugging используется Apache-2.0 вариант `libadb-android`: SPAKE2 pairing и TLS 1.3 работают с тем же RSA-ключом Android Keystore. После сопряжения пользователь вручную указывает рабочий TLS-порт; mDNS не требуется.

`AdbSyncClient` разбирает фрагментированный поток Sync, использует блоки до 64 КиБ, не создаёт пустые Sync-блоки при ошибке источника и не загружает файл целиком в RAM. Папки обходятся последовательно. При отмене foreground service удаляет неполный целевой файл или созданное дерево.

Обычные файлы сначала пишутся с суффиксом `.boxcontrol-partial` и атомарно переименовываются после успеха. Для объединения с существующей папкой создаётся `.boxcontrol-incomplete`; при отмене маркер остаётся, не уничтожая исходное содержимое.

Скриншот — единственная целиком буферизуемая бинарная операция. Для неё установлены пределы 64 МиБ и 12 миллионов пикселей; для файлов применяется только потоковая передача.
