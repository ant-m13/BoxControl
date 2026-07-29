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

## GitHub Actions

Workflow `.github/workflows/build-apk.yml` запускается при push в `main`, для pull request и вручную через **Actions → Build APK → Run workflow**. Он выполняет unit-тесты и lint, собирает R8-оптимизированный release APK с временной debug-подписью, проверяет подпись и публикует APK вместе с SHA-256 в артефакте запуска.

APK из CI предназначен для установки и тестирования. Для production-релиза используйте собственный защищённый keystore.
