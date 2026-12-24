# Jections: GLP-1 Shot Tracker

A private, offline GLP-1 shot and progress journal for Android.

Jections logs injections (medication, dose, site, pain, notes), daily weight, nutrition, water and
side effects, estimates how much medication is in your body from published pharmacokinetics, manages
injection-site rotation, and turns all of it into charts, widgets, a reminder and shareable reports.

Everything is free and unlocked. There are no accounts, no subscriptions and no feature gates.

## Screenshots

| Summary | Levels | Day entry |
|---|---|---|
| ![Summary](docs/screenshots/01-summary.png) | ![Estimated levels](docs/screenshots/06-levels.png) | ![Day entry](docs/screenshots/08-day-edit.png) |

More, with what each one shows, in [docs/screenshots](docs/screenshots/). All of them use
generated sample data. They were taken before the rename, so some still show the old name, Tidemark.

## Offline by design

- The app does **not** declare `android.permission.INTERNET`. It cannot reach the network at all.
  You can confirm this with `aapt2 dump permissions app-release.apk`.
- No analytics, crash reporting, advertising, attribution, remote config or telemetry SDKs.
- A local SQLite database (Room) is the only source of truth. Backups are files you create yourself.
- Android cloud backup is disabled for the database; device-to-device transfer is allowed.
- Health Connect integration is optional and read-only. Health Connect is an on-device store.

`ACCESS_NETWORK_STATE`, `WAKE_LOCK` and `FOREGROUND_SERVICE` appear in the merged manifest because
Jetpack Glance (the widget library) depends on WorkManager. Without `INTERNET` they grant no network
access; see `docs/DECISIONS.md` for the detail.

## Features

| Area | What it does |
|---|---|
| Shots | Taken and planned shots, dose presets or custom mg, site, pain 0–10, notes up to 300 chars, duplicate ("log again"), delete with confirmation |
| Next shot | Countdown with upcoming / shot day / past due states, one-tap "mark as taken" |
| Levels | Estimated mg over time per medication type, current and peak values, cited sources, projection including planned shots. Tirzepatide and semaglutide use published population PK models scaled to your weight; the rest use label values |
| Calendar | Month grid with markers, per-day editor for weight, calories, protein, carbs, fibre, water, notes and side effects with severity |
| Rotation | 15 built-in sites plus your own, enable/disable, reorder, "in order" or "longest unused" modes |
| Results | Weight, levels, calories, side effects and maintenance charts; per-dose and per-site tables; 1M / 3M / 6M / all-time |
| Dashboard | Reorderable, hideable sections |
| Widgets | Next shot, compact level, full level chart (configurable medication and period) |
| Reminder | One notification before a shot, with your own wording and lead time |
| Data | JSON backup and restore (merge or replace), import from other tracker apps, CSV exports, PDF report, All Records cleanup, delete everything |
| Health Connect | Optional read-only import of calories, protein, carbs, fibre, water and weight |
| Personalisation | Light/dark/system, six accents plus Material You, alternate icon, units (lb/kg/st, in/cm/ft, ml/fl oz), optional confetti and haptics |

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

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): module boundaries, data flow, file formats
- [`docs/PK_MODEL.md`](docs/PK_MODEL.md): the level model, its maths, parameters and limits
- [`docs/DECISIONS.md`](docs/DECISIONS.md): what was decided and why, including departures from the brief
- [`docs/QA.md`](docs/QA.md): manual test checklist
- [`docs/IMPROVEMENTS.md`](docs/IMPROVEMENTS.md): what was improved over the original brief, and why
- [`docs/BRIEF.md`](docs/BRIEF.md): the original build brief
- [`docs/LEGACY_IMPORT.md`](docs/LEGACY_IMPORT.md): reading exports from other tracker apps
- [`docs/PERSONA_REVIEW.md`](docs/PERSONA_REVIEW.md): findings from the persona review
- [`docs/USER_GUIDE.md`](docs/USER_GUIDE.md): how to use the app

## Health disclaimer

Jections is a personal journal, not a medical device. Medication levels are estimates calculated
from published population averages and can differ substantially from what is actually in your body.
Never change a dose based on this app. Talk to your prescriber about your treatment.

## Licence

No licence has been chosen yet; all rights reserved by the repository owner until one is added.
