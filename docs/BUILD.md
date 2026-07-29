# Сборка

## Требования

- Android Studio с JDK 17;
- Android SDK Platform 36;
- Build Tools 35.0.0 или новее;
- интернет для первой загрузки зависимостей.

Проект содержит Gradle Wrapper 8.14.3 и использует Android Gradle Plugin 8.13.0 / Kotlin 2.2.20.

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

Инструментальный Room-тест требует подключённое устройство или эмулятор API 26+:

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

## GitHub Actions: проверочная сборка

Workflow `.github/workflows/build-apk.yml` запускается при push в `main`, для pull request и вручную через **Actions → Build APK → Run workflow**. Он выполняет unit-тесты и lint, собирает R8-оптимизированный release APK с временной debug-подписью, проверяет подпись и публикует APK вместе с SHA-256 в артефакте запуска.

APK из CI предназначен для установки и тестирования. Для production-релиза используйте собственный защищённый keystore.

## GitHub Actions: production release

Workflow `.github/workflows/release-apk.yml` создаёт тег из `versionName`, собирает APK с постоянным production-ключом и публикует GitHub Release с APK, SHA-256 и автоматически сформированными примечаниями к выпуску.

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

1. Увеличьте `versionCode` и задайте SemVer в `versionName` внутри `app/build.gradle.kts`, например `0.0.2`.
2. Зафиксируйте изменение и отправьте ветку `main` на GitHub.
3. Откройте **Actions → Release APK → Run workflow**, выберите `main` и запустите workflow.

Workflow сформирует тег `v<versionName>`, например `v0.0.2`, и создаст раздел **Releases** с файлами `Box-Control-0.0.2.apk` и `Box-Control-0.0.2.apk.sha256`.

Альтернативный вариант — самостоятельно отправить тег `v*`. В этом случае workflow проверит, что тег точно совпадает с `versionName`, и опубликует release. Версии с суффиксом (`0.0.2-alpha.1`) автоматически отмечаются как prerelease.
