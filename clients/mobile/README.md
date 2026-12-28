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
VITE_KEYCLOAK_URL=http://10.0.2.2:8180 VITE_IDENTITY_URL=http://10.0.2.2:8081 \
VITE_FACILITIES_URL=http://10.0.2.2:8082 VITE_REFERRALS_URL=http://10.0.2.2:8083 \
VITE_NOTIFICATIONS_URL=http://10.0.2.2:8086 npm run mobile:sync
```

On a phone, `adb reverse` is simpler (see "Try it on a phone"): the default `localhost` addresses
then work as they are.

## Sign-in

The app shows its own sign-in form and sends it to Keycloak with the password grant of the public
client `meditrack-android` (owner decision of 2026-12-27, the same as the desktop app; see
`deploy/keycloak/README.md`). The password is sent once and never stored. A wrong password, a
disabled account or an account locked after 5 failed tries all show "Invalid credentials". MS-01 is
still called for the patient self-registration.

## Network security

- Requests go through the native HTTP layer of Capacitor (`CapacitorHttp`), so CORS does not apply.
- Capacitor writes nothing to the log of the phone (`"loggingBehavior": "none"` in
  `capacitor.config.json`), not even in debug builds: with logging on, the answers of Keycloak,
  tokens included, would stay in `logcat`.
- Plain HTTP is allowed only in debug builds (`src/debug/res/xml/network_security_config.xml`);
  release builds accept HTTPS only.

The verification link of the registration email points to the MS-01 address of the environment;
locally it is `localhost`, so open it on the computer.

## Session storage

The refresh token of Keycloak is kept in the Android Keystore through the plugin
`@aparajita/capacitor-secure-storage` (`clients/web/src/nativeSession.ts`). The plugin is loaded
only inside the app. Never return the plugin object from an `async` function: Capacitor takes the
check for `then` as a call to the plugin and fails with `"SecureStorage.then()" is not implemented`.

## Try it on a phone

With the local environment running (`bash automation/n8n/run-local.sh`) and the phone connected by
USB with USB debugging on, `adb reverse` lets the phone reach `localhost` of the computer:

```bash
# Keycloak, MS-01, MS-02, MS-03 and MS-06
for port in 8180 8081 8082 8083 8086; do adb reverse tcp:$port tcp:$port; done
npm run mobile:sync
cd clients/mobile/android && ./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To see the console of the page, open `chrome://inspect` in Chrome on the computer while the phone is
connected and choose the MediTrack WebView (debug builds only). `logcat` shows nothing of the page,
on purpose. Repeat `adb reverse` after reconnecting the cable.

## Icon

The launcher icons in `android/app/src/main/res/mipmap-*` are drawn from
`clients/web/public/favicon.svg`, which stays the single source of the logo: the mark in white over
the brand green `#0B6E6E` (`values/ic_launcher_background.xml`). The foreground sizes are 108, 162,
216, 324 and 432 px, the square and round icons 48, 72, 96, 144 and 192 px. If the logo changes,
draw them again at those sizes.
