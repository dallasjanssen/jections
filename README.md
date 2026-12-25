# Jections

**A GLP-1 shot and progress journal for Android. Free, offline, no account, no tracking.**

[![Licence: GPL v3](https://img.shields.io/badge/licence-GPL--3.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84.svg)](#requirements)
[![No internet permission](https://img.shields.io/badge/INTERNET%20permission-none-success.svg)](#your-data-never-leaves-your-phone)
[![Tests](https://img.shields.io/badge/tests-224-success.svg)](#testing)

Jections keeps track of your injections, how you feel and how your weight changes — entirely on
your own phone. There is no account to make, no server to trust and no way for the app to send
your health data anywhere, because it has no permission to use the network at all.

| Summary | Estimated levels | Daily log |
|---|---|---|
| ![The summary screen, showing today's entry, the next shot countdown and the estimated level](docs/screenshots/01-summary.png) | ![The estimated levels screen, showing a steady-state curve on a weekly dose](docs/screenshots/06-levels.png) | ![The day entry screen, with food and fluid fields and tiered symptom chips](docs/screenshots/08-day-edit.png) |

<sub>Every screenshot in this repository uses generated sample data.</sub>

---

## Contents

- [Why this exists](#why-this-exists)
- [What you can do](#what-you-can-do)
- [Your data never leaves your phone](#your-data-never-leaves-your-phone)
- [Where the level estimates come from](#where-the-level-estimates-come-from)
- [Safety, and what this app will not do](#safety-and-what-this-app-will-not-do)
- [Screenshots](#screenshots)
- [Install](#install)
- [Build from source](#build-from-source)
- [How it is put together](#how-it-is-put-together)
- [Testing](#testing)
- [Documentation](#documentation)
- [Health disclaimer](#health-disclaimer)
- [Licence](#licence)

---

## Why this exists

Shot trackers are not hard to find. Nearly all of them want an account, and once there is an
account there is a server, and once there is a server your injection history, your weight and
your symptoms live on somebody else's computer. Several of the popular ones also put basic
features behind a subscription.

That trade is a bad one for this kind of data. Jections takes the other path: everything is
stored locally in SQLite, every feature is included, and the app cannot phone home because
`android.permission.INTERNET` is not in its manifest. That is not a privacy policy you have to
believe — it is a property of the binary that you, or anyone, can check in about ten seconds.

## What you can do

### Log a shot in a few taps

Medication, dose, injection site, pain and a note. The next site in your rotation is
pre-selected, and you can always pick a different one. If you log a shot on a day that is not
the scheduled one, the app says so rather than silently moving your schedule.

| Shot history | Injection site rotation |
|---|---|
| ![Shot history grouped by date, each row showing dose, site and pain](docs/screenshots/02-shots.png) | ![The injection site rotation list, showing which site comes next](docs/screenshots/11-sites.png) |

Sites rotate either **in order** through your list or by **longest unused**, and any site can be
switched off without losing its history.

### Track the days between

Weight, calories, protein, carbohydrate, fibre, water and symptoms. Symptoms carry three tiers,
and the tier changes what the app shows you — see
[safety](#safety-and-what-this-app-will-not-do) below.

| Calendar | Results |
|---|---|
| ![A month grid with distinct marks for logged shots, predicted shots and day entries](docs/screenshots/03-calendar.png) | ![Weight chart with shot markers, plus summary statistics](docs/screenshots/04-results.png) |

The calendar distinguishes three marks — a **shot** you logged, a **predicted** upcoming shot
and a **day entry** — so a prediction is never mistaken for something that happened.

### Share a summary with your prescriber

A PDF built on the device, with the date range and sections you choose. Name and date of birth
are optional, appear in the PDF only, and are never written to the database.

<p align="center">
  <img src="docs/screenshots/13-report.png" width="340" alt="The PDF report screen, offering a date range, optional personal details and selectable sections">
</p>

You can also export daily metrics as CSV, back up everything to a file you control, and restore
from a backup — including from another tracker's export.

### Both themes

<p align="center">
  <img src="docs/screenshots/14-summary-dark.png" width="300" alt="The summary screen in the dark theme">
  <img src="docs/screenshots/15-calendar-dark.png" width="300" alt="The calendar screen in the dark theme">
</p>

Light, dark, or follow the system. Text contrast was measured against the rendered pixels rather
than assumed — see `docs/DECISIONS.md` for which accent failed and why.

### Supported medications

Built-in dose ladders and level models for **Zepbound**, **Mounjaro**, **Wegovy**, **Ozempic**,
**Saxenda**, **Victoza** and **Trulicity**, plus a **Custom** type for anything else, including
compounded vials.

<p align="center">
  <img src="docs/screenshots/12-medications.png" width="340" alt="The medications screen, listing available products with their molecule as a subtitle">
</p>

The app calls your medication whatever you call it. If you log Zepbound, the level card says
Zepbound, not "Tirzepatide".

## Your data never leaves your phone

This is the central claim, so here is exactly what backs it.

**The shipped release APK declares eight permissions. These are all of them:**

| Permission | What it is for |
|---|---|
| `POST_NOTIFICATIONS` | The optional shot reminder |
| `SCHEDULE_EXACT_ALARM` | Firing that reminder at the right time |
| `RECEIVE_BOOT_COMPLETED` | Restoring the reminder after a restart |
| `health.READ_WEIGHT` | Optional, read-only Health Connect import |
| `health.READ_NUTRITION` | Optional, read-only Health Connect import |
| `health.READ_HYDRATION` | Optional, read-only Health Connect import |
| `health.READ_HEALTH_DATA_HISTORY` | Optional, read-only Health Connect import |
| `app.jections.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Generated by the Android framework |

There is no `INTERNET`, no `ACCESS_NETWORK_STATE`, no location and no contacts. The app works
identically in airplane mode, because as far as Android is concerned it is always in airplane
mode.

**Verify it yourself, without trusting this file:**

```sh
aapt2 dump permissions app-release.apk | grep uses-permission
```

**What else has been checked, and how:**

- **No networking code in the compiled app.** The release DEX contains no `java/net` class, no
  `Socket`, no `URL`, no `URLConnection` and no `WebView`. This is conclusive rather than
  suggestive: R8 cannot rename JDK classes, so their absence from the bytecode means no code
  path can open a connection.
- **No analytics, crash reporting, advertising or attribution SDK**, across all 306 resolved
  transitive dependencies.
- **`INTERNET` has never appeared in any commit** in the repository's history.
- **The release workflow fails the build** if `INTERNET`, `ACCESS_NETWORK_STATE`, location or
  contacts permissions ever appear in the APK. The claim is enforced on every release, not just
  documented — which matters, because a permission did once creep in transitively through a
  library without a line of app code changing.
- **Cloud backup excludes your health data.** Android's device-to-device transfer carries the
  database so a new phone keeps your history, while `backup_rules.xml` and
  `data_extraction_rules.xml` exclude it from Google's cloud backup.
- **Deletion actually deletes.** The database runs with `PRAGMA secure_delete = ON` and is
  vacuumed after a wipe, so deleted rows are overwritten rather than left in free pages.

Exports leave the app only through the Android file picker, to a location you choose.

<p align="center">
  <img src="docs/screenshots/09-data.png" width="340" alt="The manage my data screen, offering backup, restore, CSV and PDF export, and delete everything">
</p>

## Where the level estimates come from

The "estimated level" is a model of how much medication is still in your body. It is built on
**published pharmacokinetic literature**, and the app tells you which model backs each
medication, in plain language, with the citation.

| Medication | Model | Parameter source |
|---|---|---|
| Tirzepatide, semaglutide | Two-compartment population PK | Published popPK analyses — absorption rate **measured** from concentration-time data, and exposure scales with your body weight |
| Liraglutide, dulaglutide, retatrutide, Custom | One-compartment Bateman | Label tmax, half-life and bioavailability — absorption rate **inferred** |

**Tirzepatide** — Schneck K, Urva S. *Population pharmacokinetics of the GIP/GLP receptor
agonist tirzepatide.* CPT Pharmacometrics Syst Pharmacol. 2024;13(3):494–503.
[doi:10.1002/psp4.13099](https://doi.org/10.1002/psp4.13099) — fitted to 39,644 observations
from 5,802 participants across 19 trials.

**Semaglutide** — Overgaard RV et al. *Population Pharmacokinetics of Semaglutide for Type 2
Diabetes.* Diabetes Ther. 2019;10(2):649–662.
[doi:10.1007/s13300-019-0581-y](https://doi.org/10.1007/s13300-019-0581-y)

<p align="center">
  <img src="docs/screenshots/07-levels-sources.png" width="340" alt="The levels sources screen, naming the model and citing the publication behind it">
</p>

The two-compartment solution is a closed form that agrees with fourth-order Runge-Kutta
integration of the underlying differential equations to **twelve significant figures**, asserted
by tests at six checkpoints per medication.

**The honest limits**, which the app states on screen rather than burying here: this is a
population estimate, not a measurement of your blood. Individual exposure varies several-fold
around these averages. The headline figure is shown as a **percentage of your usual level**
rather than a raw milligram number, specifically so it is not mistaken for a dose. Read
[`docs/PK_MODEL.md`](docs/PK_MODEL.md) for the full derivation and where the model stops being
trustworthy.

## Safety, and what this app will not do

Symptom logging carries three tiers, each with its own glyph and its own wording:

| Tier | Mark | Meaning |
|---|---|---|
| Information | ⓘ | Worth raising with your prescriber |
| Urgent | ⚠ (outline) | Worth contacting someone today |
| Emergency | ⚠ (filled, red) | Needs help straight away |

Logging a symptom reveals the more serious one it can progress to — constipation surfaces "no
bowel movement with a swollen belly", diarrhoea surfaces "dehydrated or passing little urine" —
so the escalation is visible at the moment it is relevant rather than buried in a list.

The app **will not** suggest a dose, recommend a change, or tell you to skip or delay an
injection. The level screen says so explicitly, because a number that moves is an invitation to
act on it.

## Screenshots

| | | |
|---|---|---|
| ![Summary](docs/screenshots/01-summary.png) | ![Shots](docs/screenshots/02-shots.png) | ![Calendar](docs/screenshots/03-calendar.png) |
| **Summary** | **Shots** | **Calendar** |
| ![Results](docs/screenshots/04-results.png) | ![Settings](docs/screenshots/05-settings.png) | ![Levels](docs/screenshots/06-levels.png) |
| **Results** | **Settings** | **Estimated levels** |
| ![Sources](docs/screenshots/07-levels-sources.png) | ![Day entry](docs/screenshots/08-day-edit.png) | ![Manage data](docs/screenshots/09-data.png) |
| **Model sources** | **Day entry** | **Manage my data** |
| ![Restore](docs/screenshots/10-import.png) | ![Sites](docs/screenshots/11-sites.png) | ![Medications](docs/screenshots/12-medications.png) |
| **Restore summary** | **Injection sites** | **Medications** |

More detail in [`docs/screenshots/README.md`](docs/screenshots/README.md).

## Install

Signed APKs are published on the [releases page](../../releases). Download the `.apk`, allow
installation from your browser or file manager when Android asks, and open it.

Each release ships a `.sha256` checksum beside the APK. To confirm you have the file that was
built:

```sh
shasum -a 256 -c jections-1.0.0.apk.sha256
```

Every published APK is signed with the same certificate. Its SHA-256 fingerprint is:

```
72:D6:CB:0F:B3:A0:55:45:A4:9D:D5:75:F3:33:FD:35:F9:CA:BC:60:3E:F1:12:35:1D:59:41:1A:30:07:08:85
```

```sh
apksigner verify --print-certs jections-1.0.0.apk
```

If that fingerprint does not match, the file did not come from this project.

### Requirements

Android 8.0 (API 26) or newer. No Google Play Services required.

## Build from source

```sh
git clone https://github.com/dallasjanssen/jections.git
cd jections
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`. You need JDK 17 and the Android SDK; nothing
else, and no API keys.

To build a signed release, create `keystore.properties` in the repository root:

```properties
storeFile=release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Both that file and `*.jks` are git-ignored. The same values can be supplied as `JECTIONS_*`
environment variables instead, which is how CI does it. See
[`docs/RELEASING.md`](docs/RELEASING.md).

## How it is put together

One Gradle module, one activity, packages as boundaries — about 12,600 lines of Kotlin across 66
files.

```
┌──────────────────────────────────────────────┐
│ ui/            Compose screens, components   │  knows: core, domain, data
│ widget/        Glance widgets                │
│ report/        PDF                           │
├──────────────────────────────────────────────┤
│ core/          TrackerData, LevelCharts      │  knows: domain, data
├──────────────────────────────────────────────┤
│ data/          Room, DataStore, backup       │  knows: domain
├──────────────────────────────────────────────┤
│ domain/        pure Kotlin, no Android       │  knows: nothing
└──────────────────────────────────────────────┘
```

`domain/` holds everything worth testing without a device: the PK models, unit conversions,
validators, site rotation, scheduling and the results analytics. It imports no Android classes,
so its tests are plain JVM tests.

- **UI:** Jetpack Compose, Material 3, Navigation Compose
- **Storage:** Room over SQLite, with DataStore for settings
- **Widgets:** Glance
- **Dependency injection:** manual, in `AppContainer` — roughly ten objects that never vary did
  not justify a compiler plugin
- **Health Connect:** optional, read-only

Full reasoning in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Testing

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease
```

224 unit tests across 24 files cover the PK maths against hand-checked golden values, database
migrations, backup and legacy-import round trips, unit conversions, scheduling and site rotation.

Every tagged release additionally runs the full suite, verifies the APK signature against a
pinned certificate fingerprint, and asserts the permission invariants described above before
publishing anything.

## Documentation

| Document | What is in it |
|---|---|
| [`USER_GUIDE.md`](docs/USER_GUIDE.md) | How to use the app |
| [`PK_MODEL.md`](docs/PK_MODEL.md) | The level model, its parameters, citations and limits |
| [`ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Module boundaries and state flow |
| [`DEVELOPMENT.md`](docs/DEVELOPMENT.md) | Getting a build running |
| [`RELEASING.md`](docs/RELEASING.md) | Signing and the release workflow |
| [`DECISIONS.md`](docs/DECISIONS.md) | Why things are the way they are, including what was declined |
| [`UI_REVIEW.md`](docs/UI_REVIEW.md) | Review findings and what was done about them |
| [`QA.md`](docs/QA.md) | Manual test plan and screenshot capture |
| [`LEGACY_IMPORT.md`](docs/LEGACY_IMPORT.md) | Importing another tracker's export |

`DECISIONS.md` and `UI_REVIEW.md` are kept candid on purpose. They record the criticism, the
measurements behind each fix and the things deliberately **not** done — including known
limitations. An app asking you to trust its privacy claims should be willing to show its
reasoning.

## Health disclaimer

**Jections is a personal journal, not a medical device.** It is not reviewed or approved by any
regulator.

Medication levels are estimates calculated from published population averages and can differ
substantially from what is actually in your body. **Never change, skip or delay a dose based on
this app.** Talk to your prescriber about your treatment.

If you are having a medical emergency, contact your local emergency services.

Medication names are trademarks of their respective owners. Jections is not affiliated with,
endorsed by or sponsored by any drug maker.

## Licence

[GNU General Public License v3.0](LICENSE).

Copyleft here is a deliberate choice rather than a default. This app's value is a claim you can
check for yourself — that your data never leaves your phone — and the GPL means anyone who
redistributes a modified Jections has to publish their changes too. A fork that quietly adds
tracking cannot stay closed, so the claim survives the code being copied.

You are free to use, study, modify and share it. If you distribute a modified version, it must
carry the same licence and its source must be available.
