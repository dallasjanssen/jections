# Developing Jections

## Offline and permissions

- The app does **not** declare `android.permission.INTERNET`. It cannot reach the network at all.
  You can confirm this with `aapt2 dump permissions app-release.apk`.
- No analytics, crash reporting, advertising, attribution, remote config or telemetry SDKs.
- A local SQLite database (Room) is the only source of truth. Backups are files you create yourself.
- Android cloud backup is disabled for the database; device-to-device transfer is allowed.
- Health Connect integration is optional and read-only. Health Connect is an on-device store.

`ACCESS_NETWORK_STATE`, `WAKE_LOCK` and `FOREGROUND_SERVICE` appear in the merged manifest because
Jetpack Glance (the widget library) depends on WorkManager. Without `INTERNET` they grant no network
access; see [`DECISIONS.md`](DECISIONS.md) for the detail.

## Moving from Tidemark

Jections was previously called Tidemark. It has a new application id, so it installs as a separate
app and does not pick up Tidemark's data automatically. To move over:

1. In Tidemark, open Settings → Manage my data and export a full backup.
2. In Jections, open Settings → Manage my data and restore from that file.
3. Check your records, then uninstall Tidemark.

## Build

Requirements: JDK 17+ (Android Studio's bundled JBR works), Android SDK with API 36 installed.

```bash
git clone https://github.com/dallasjanssen/dosage2.git
cd dosage2
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # or set ANDROID_HOME
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The debug APK lands in `app/build/outputs/apk/debug/`. Debug builds use the
`app.jections.debug` application id so they install alongside a release build.

### Release signing

Release builds are unsigned unless you supply a keystore. Create `keystore.properties` in the
repository root (it is git-ignored):

```properties
storeFile=/absolute/path/to/release.jks
storePassword=…
keyAlias=jections
keyPassword=…
```

Or set `JECTIONS_STOREFILE`, `JECTIONS_STOREPASSWORD`, `JECTIONS_KEYALIAS` and
`JECTIONS_KEYPASSWORD` in the environment, which suits CI. Then:

```bash
./gradlew assembleRelease     # or bundleRelease for an AAB
```

Release builds are minified and resource-shrunk with R8.

## Project layout

```
app/src/main/java/app/jections/
├── domain/          Pure Kotlin: PK model, units, validators, rotation, schedule, analytics
├── data/            Room entities and DAOs, repositories, settings, seed catalog, backup
├── core/            TrackerData snapshot and chart builders shared by screens, PDF and widgets
├── ui/              Compose theme, components, chart renderer, navigation, screens
├── report/          PDF generation
├── widget/          Glance widgets and their configuration
├── health/          Optional Health Connect import
└── reminders/       Shot reminder scheduling
```

## Documentation

- [`ARCHITECTURE.md`](ARCHITECTURE.md): module boundaries, data flow, file formats
- [`PK_MODEL.md`](PK_MODEL.md): the level model, its maths, parameters and limits
- [`DECISIONS.md`](DECISIONS.md): what was decided and why, including departures from the brief
- [`QA.md`](QA.md): manual test checklist
- [`IMPROVEMENTS.md`](IMPROVEMENTS.md): what was improved over the original brief, and why
- [`BRIEF.md`](BRIEF.md): the original build brief
- [`LEGACY_IMPORT.md`](LEGACY_IMPORT.md): reading exports from other tracker apps
- [`PERSONA_REVIEW.md`](PERSONA_REVIEW.md): findings from the persona review
- [`USER_GUIDE.md`](USER_GUIDE.md): how to use the app
