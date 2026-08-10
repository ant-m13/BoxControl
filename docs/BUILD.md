# Сборка

## Требования

- Android Studio с JDK 17;
- Android SDK Platform 36;
- Build Tools 35.0.0 или новее;
- интернет для первой загрузки зависимостей.

Проект содержит Gradle Wrapper 8.14.5 и использует Android Gradle Plugin 8.13.0 / Kotlin 2.2.20.

`compileSdk` и `targetSdk` закреплены на API 36. Более новые Core и Lifecycle требуют одновременной миграции на AGP 9.1 и API 37; не обновляйте их отдельно, пока такая миграция не запланирована и не проверена.

## Debug APK

Windows PowerShell:

```powershell
.\gradlew.bat clean assembleDebug testDebugUnitTest
```

Результат: `app/build/outputs/apk/debug/app-debug.apk`. APK автоматически подписан отладочным ключом Android и пригоден для установки/приёмочных испытаний:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Production release

Production-ключ не включён в репозиторий. В Android Studio откройте **Build → Generate Signed App Bundle or APK**, выберите APK и собственный защищённый keystore. Не добавляйте keystore или его пароли в Git.

Для локального приёмочного release APK без `debuggable` можно временно подписать сборку стандартным debug-сертификатом:

```powershell
.\gradlew.bat assembleRelease -PboxControlUseDebugSigning=true
```

Такой APK устанавливается и оптимизирован R8, но debug-сертификат нельзя использовать как постоянную production-идентичность приложения.

## Проверки

```powershell
.\gradlew.bat testDebugUnitTest lintDebug
```

Инструментальные тесты Room и Android Keystore требуют подключённое устройство или эмулятор API 26+:

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

## GitHub Actions: проверка и production release

Единый workflow `.github/workflows/release-apk.yml` разделяет PR-проверку и публикацию без повторной сборки на одном событии:

- в pull request job `Test pull request` выполняет unit-тесты и lint, собирает R8-оптимизированный APK с временной debug-подписью и сохраняет APK, SHA-256 и отчёты в артефактах запуска;
- после merge событие push в защищённую ветку `main` запускает job `Publish new version`; если тега для текущего `versionName` ещё нет, workflow тестирует проект, собирает APK с production-ключом, создаёт тег и GitHub Release;
- если Release для текущей версии уже существует, production-сборка и публикация пропускаются.

В правилах защиты ветки `main` рекомендуется сделать проверку `Test pull request` обязательной. Ручной запуск оставлен как резервный вариант и разрешён только для `main`.

### 1. Создание ключа

Ключ создаётся один раз. Храните резервную копию отдельно: без этого ключа нельзя будет выпускать обновления поверх уже установленного приложения.

```powershell
keytool -genkeypair -v -keystore box-control-release.jks -alias box-control -keyalg RSA -keysize 2048 -validity 10000
```

Преобразуйте keystore в Base64:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("box-control-release.jks")) | Set-Clipboard
```

### 2. GitHub Secrets

В репозитории откройте **Settings → Secrets and variables → Actions** и добавьте:

- `BOX_CONTROL_RELEASE_KEYSTORE_BASE64` — Base64 из предыдущего шага;
- `BOX_CONTROL_KEYSTORE_PASSWORD` — пароль keystore;
- `BOX_CONTROL_KEY_ALIAS` — alias ключа, например `box-control`;
- `BOX_CONTROL_KEY_PASSWORD` — пароль ключа.

Secrets можно сохранить на уровне репозитория или environment `release`. Файл keystore и пароли нельзя добавлять в Git.

### 3. Выпуск новой версии

1. В рабочей ветке увеличьте `versionCode` и задайте SemVer в `versionName` внутри `app/build.gradle.kts`, например `0.1.0`.
2. Создайте pull request в `main` и дождитесь успешной проверки `Test pull request`.
3. После merge workflow автоматически обнаружит новую версию, создаст тег `v<versionName>` и опубликует GitHub Release.

Workflow сформирует тег `v<versionName>`, например `v0.1.0`, и создаст раздел **Releases** с файлами `Box-Control-0.1.0.apk` и `Box-Control-0.1.0.apk.sha256`.

Если версия в `app/build.gradle.kts` не изменилась, новый тег и Release не создаются. Версии с суффиксом (`0.0.2-alpha.1`) автоматически отмечаются как prerelease. Для повторного запуска можно использовать **Actions → Build and Release APK → Run workflow** на ветке `main`.
