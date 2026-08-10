# Поддерживаемые ADB-операции

Пользователь не вводит произвольные shell-команды. Команды создаются только кодом; package name валидируется, пути и текст экранируются как один shell-аргумент.

| Сценарий | Команда / сервис |
|---|---|
| Сведения | `getprop`, `/proc/uptime`, `df -h /data`, `/proc/meminfo` |
| Активная Activity | `dumpsys activity activities` |
| Приложения | `pm list packages -f -3/-s/-d`, `ps -A` |
| Запуск | `monkey -p … -c android.intent.category.LAUNCHER 1` |
| Остановка | `am force-stop …` |
| Установка/обновление | Sync push в `/data/local/tmp`, затем `pm install -r …`, временный APK удаляется |
| Split APK | несколько Sync push, затем `pm install-multiple -r …` |
| Runtime-разрешения | `pm grant`, `pm revoke` |
| Удаление | `pm uninstall --user 0 …` |
| Вкл./выкл. | `pm enable …`, `pm disable-user --user 0 …` |
| Очистка данных | `pm clear …` |
| Файлы | ADB Sync `LIST`, `SEND`, `RECV`; `mkdir`, `mv`, `cp -r`, `rm` для метаопераций |
| Пульт | `input keyevent`, `input text`, `input swipe` |
| Скриншот | ADB-сервис `exec:screencap -p` |
| Запись экрана | `screenrecord --time-limit …`, затем Sync pull и удаление временного MP4 |
| Диагностика | `ip addr`, `ip route`, `ps`, `logcat -d -t 200` |
| Перезагрузка | `reboot` после подтверждения |

Developer console включается отдельно, показывает предупреждение и не сохраняет команды после выключения режима. В обычном режиме произвольный shell недоступен.

Совместимость зависит от прошивки. В частности, формат `ps`, доступ к Logcat, `monkey`, power keyevent и package management могут быть ограничены производителем.
