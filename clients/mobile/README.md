# Mobile client

Capacitor 8 Android app that packages the build of the web client (`clients/web/dist`).

Requirements: Android Studio with the Android SDK (platform 36), JDK 21 and `ANDROID_HOME` pointing
to the SDK.

Run the commands from the root of the repository. Turborepo builds `meditrack-web` first, because
this client depends on it.

| Command | What it does |
| --- | --- |
| `npm ci` | Installs Capacitor (one lockfile in the root) |
| `npm run mobile:sync` | Builds the web client and copies it into the Android project |

Build the APK from Git Bash (the Windows `gradlew.bat` can fail when the folder path contains
parentheses):

```bash
cd clients/mobile/android && ./gradlew assembleDebug
# clients/mobile/android/app/build/outputs/apk/debug/app-debug.apk
```

## Service addresses

The phone cannot reach `localhost` of the computer. Build the web client with the address it can
reach, then sync:

```bash
# Android emulator: 10.0.2.2 is the computer
VITE_IDENTITY_URL=http://10.0.2.2:8081 VITE_NOTIFICATIONS_URL=http://10.0.2.2:8086 npm run mobile:sync
# Phone on the same Wi-Fi: the IP address of the computer
VITE_IDENTITY_URL=http://192.168.1.10:8081 VITE_NOTIFICATIONS_URL=http://192.168.1.10:8086 npm run mobile:sync
```

## Network security

- Requests go through the native HTTP layer of Capacitor (`CapacitorHttp`), so CORS does not apply.
- Plain HTTP is allowed only in debug builds (`src/debug/res/xml/network_security_config.xml`);
  release builds accept HTTPS only.

The verification link of the registration email points to the MS-01 address of the environment;
locally it is `localhost`, so open it on the computer.
