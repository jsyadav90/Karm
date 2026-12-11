# Offline Reminder

A fully local Android reminder application built with Kotlin, Jetpack Compose, Room, AlarmManager, notifications, and local preferences.

## Build requirements

- Android Studio 2026 or newer
- JDK 17
- Android SDK Platform 36
- Android Build Tools 36.0.0

Open the project folder in Android Studio, wait for Gradle sync, and run `app` on a device or emulator.

## Command-line build

```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.21.103-hotspot"
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
.\gradlew.bat testDebugUnitTest
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

Release APK: `app/build/outputs/apk/release/app-release-unsigned.apk` unless signing is configured.

## Privacy

This app declares no Internet or network-state permission and uses no network SDK, analytics, advertisements, cloud storage, or remote assets.

## Platform limitations

- Android 12+ requires exact-alarm access for exact scheduling. The app explains and links to system settings when denied.
- Android 13+ requires notification permission.
- Loud alarms use a foreground service and vibration where supported. OEM battery settings and Do Not Disturb may affect playback.
- Full-screen alarm presentation depends on Android policy and OEM permission; a foreground alarm notification and local alarm activity are provided.
