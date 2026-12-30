# Jections

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/lockup-horizontal-dark.svg">
    <img src="docs/brand/lockup-horizontal.svg" width="320" alt="Jections logo">
  </picture>
</p>

**A GLP-1 shot and progress journal for Android. Free, offline, no account, no tracking.**

[![Licence: GPL v3](https://img.shields.io/badge/licence-GPL--3.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84.svg)](#requirements)
[![No internet permission](https://img.shields.io/badge/INTERNET%20permission-none-success.svg)](#your-data-never-leaves-your-phone)
[![Tests](https://img.shields.io/badge/tests-313-success.svg)](#testing)

Jections keeps track of your injections, how you feel and how your weight changes, entirely on
your own phone. There is no account and no server, and the app cannot send your health data
anywhere, because it has no permission to use the network.

<p align="center">
  <img src="docs/screenshots/01-summary.png" width="250" alt="The summary screen, showing whether today's shot was given, the next shot countdown and the estimated level">
  <img src="docs/screenshots/06-levels.png" width="250" alt="The estimated levels screen, showing a steady-state curve on a weekly dose">
  <img src="docs/screenshots/08-day-edit.png" width="250" alt="The day entry screen, with food and fluid fields and tiered symptom chips">
</p>
<p align="center"><sub>Summary · Estimated levels · Daily log</sub></p>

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

Shot trackers are not hard to find, but nearly all of them want an account, which means your
injection history, your weight and your symptoms end up on somebody else's computer. Several of
the popular ones also put basic features behind a subscription.

Jections stores everything locally in SQLite and includes every feature. It cannot phone home
because `android.permission.INTERNET` is not in its manifest, and the command to confirm that
is below.

## What you can do

### Log a shot

Medication, dose, injection site, pain and a note. The next site in your rotation is
pre-selected, and you can always pick a different one. If you log a shot on a day that is not
the scheduled one, the app says so rather than silently moving your schedule.

If a dose is already recorded for today, every way of logging a shot says so first and names the dose
and the time it was given. That covers the button on the dashboard, **Mark as taken**, **Log again**
and the widget. It is a note rather than a rule, because two doses in one day can be right: a split
dose, a correction being re-entered, a missed week being caught up. The app states what it knows
and leaves the decision to you.

<p align="center">
  <img src="docs/screenshots/02-shots.png" width="250" alt="Shot history grouped by date, each row showing dose, site, vial and pain">
  <img src="docs/screenshots/11-sites.png" width="250" alt="The injection site rotation list, showing which site comes next">
</p>
<p align="center"><sub>Shot history · Injection site rotation</sub></p>

Sites rotate either **in order** through your list or by **longest unused**, and any site can be
switched off without losing its history.

### Draw from a vial

If your medication comes in a vial rather than a pen, your prescription is in milligrams and your
syringe is marked in units. Jections has two tools for that.

<p align="center">
  <img src="docs/screenshots/16-vials.png" width="250" alt="The vials screen, showing each vial's strength, how much is left and its discard countdown">
  <img src="docs/screenshots/17-syringe.png" width="250" alt="The syringe units calculator, converting 10 mg at 20 mg per ml into 50 units">
</p>
<p align="center"><sub>Vials · Syringe units</sub></p>

**Syringe units** converts a dose into units and millilitres, either from the mg/ml on the label
or from the vial's contents and the water you added. It assumes a U-100 insulin syringe and says
so, and it warns that a U-40 or veterinary barrel would deliver about 2.5 times the dose, because
that error runs one way.

It flags a figure worth a second look: a draw that will not fit a 1 ml syringe, one too small to
measure accurately, or a strength unlike any vial you have saved. When you keep more than one
strength, it also says which of them the answer was worked out for. When a dose does not land on a whole mark
it says what the nearest mark actually delivers, and asks you to check with your prescriber only
if rounding would move the dose by more than 5%. It never changes the number itself.

**Vials** records a vial once: strength, volume and the date you opened it, with an optional
beyond-use countdown. A name is optional. Left blank, the vial is called after its strength and
open date. The shot form then gains a **Drawn from** row that shows exactly what to draw and warns
if the vial is short or past its date.

How much is left is derived from the shots logged against the vial rather than kept as a separate
counter, so correcting a dose or deleting a shot corrects the volume too.

### Track the days between

Weight, calories, protein, carbohydrate, fibre, water and symptoms. Symptoms carry three tiers,
and the tier changes what the app shows you (see
[safety](#safety-and-what-this-app-will-not-do) below).

<p align="center">
  <img src="docs/screenshots/03-calendar.png" width="250" alt="A month grid with distinct marks for logged shots, predicted shots and day entries">
  <img src="docs/screenshots/04-results.png" width="250" alt="Weight chart with shot markers, plus summary statistics">
</p>
<p align="center"><sub>Calendar · Results</sub></p>

The calendar distinguishes three marks (a **shot** you logged, a **predicted** upcoming shot
and a **day entry**), so a prediction is never mistaken for something that happened.

### Share a summary with your prescriber

A PDF built on the device, with the date range and sections you choose. Name and date of birth
are optional, appear in the PDF only, and are never written to the database.

<p align="center">
  <img src="docs/screenshots/13-report.png" width="250" alt="The PDF report screen, offering a date range, optional personal details and selectable sections">
</p>

You can also export daily metrics as CSV, back up everything to a file you control, and restore
from a backup, including from another tracker's export.

### Both themes

<p align="center">
  <img src="docs/screenshots/14-summary-dark.png" width="250" alt="The summary screen in the dark theme">
  <img src="docs/screenshots/15-calendar-dark.png" width="250" alt="The calendar screen in the dark theme">
</p>
<p align="center"><sub>Summary · Calendar</sub></p>

Light, dark, or follow the system. Contrast is measured against the rendered pixels rather than
assumed: one accent was darkened after it failed that check, and so was the token that draws an
unselected chip's border, which is the only thing marking it as a control. On the default accent
Android builds the whole palette from your wallpaper, so the same floor is re-applied over it.
Otherwise none of that work would reach the people who never change the setting.

### Supported medications

Built-in dose ladders and level models for **Zepbound**, **Mounjaro**, **Wegovy**, **Ozempic**,
**Glemway**, **Saxenda**, **Victoza** and **Trulicity**, plus a **Custom** type for anything else, including
compounded vials.

<p align="center">
  <img src="docs/screenshots/12-medications.png" width="250" alt="The medications screen, listing available products with their molecule as a subtitle">
</p>

The app calls your medication whatever you call it. If you log Zepbound, the level card says
Zepbound, not "Tirzepatide".

## Your data never leaves your phone

**The release APK declares these eight permissions and no others:**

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

There is no `INTERNET`, no `ACCESS_NETWORK_STATE`, no location and no contacts, so the app
behaves the same in airplane mode as out of it.

**Check it yourself:**

```sh
aapt2 dump permissions app-release.apk | grep uses-permission
```

**What else has been checked, and how:**

- **No networking code in the compiled app.** The release DEX contains no `java/net` class, no
  `Socket`, no `URL`, no `URLConnection` and no `WebView`. R8 cannot rename JDK classes, so
  their absence from the bytecode means no code path can open a connection.
- **No analytics, crash reporting, advertising or attribution SDK**, across all 306 resolved
  transitive dependencies.
- **`INTERNET` has never appeared in any commit** in the repository's history.
- **The release workflow fails the build** if `INTERNET`, `ACCESS_NETWORK_STATE`, location or
  contacts permissions ever appear in the APK. One crept in once, transitively through a
  library, without a line of app code changing.
- **Cloud backup excludes your health data.** Android's device-to-device transfer carries the
  database so a new phone keeps your history, while `backup_rules.xml` and
  `data_extraction_rules.xml` exclude it from Google's cloud backup.
- **Deletion overwrites the data.** The database runs with `PRAGMA secure_delete = ON` and is
  vacuumed after a wipe, so deleted rows are overwritten rather than left in free pages.

Exports leave the app only through the Android file picker, to a location you choose.

<p align="center">
  <img src="docs/screenshots/09-data.png" width="250" alt="The manage my data screen, offering backup, restore, CSV and PDF export, and delete everything">
</p>

## Where the level estimates come from

The "estimated level" is a model of how much medication is still in your body, built on
published pharmacokinetic literature. The app names the model behind each medication in plain
language, with its citation.

| Medication | Model | Parameter source |
|---|---|---|
| Tirzepatide, semaglutide | Two-compartment population PK | Published popPK analyses. Absorption rate **measured** from concentration-time data, and exposure scales with your body weight |
| Glemway, liraglutide, dulaglutide, retatrutide, Custom | One-compartment Bateman | Label tmax, half-life and bioavailability. Absorption rate **inferred** |

**Tirzepatide:** Schneck K, Urva S. *Population pharmacokinetics of the GIP/GLP receptor
agonist tirzepatide.* CPT Pharmacometrics Syst Pharmacol. 2024;13(3):494–503.
[doi:10.1002/psp4.13099](https://doi.org/10.1002/psp4.13099), fitted to 39,644 observations
from 5,802 participants across 19 trials.

**Semaglutide:** Overgaard RV et al. *Population Pharmacokinetics of Semaglutide for Type 2
Diabetes.* Diabetes Ther. 2019;10(2):649–662.
[doi:10.1007/s13300-019-0581-y](https://doi.org/10.1007/s13300-019-0581-y)

<p align="center">
  <img src="docs/screenshots/07-levels-sources.png" width="250" alt="The levels sources screen, naming the model and citing the publication behind it">
</p>

The two-compartment solution is a closed form that agrees with fourth-order Runge-Kutta
integration of the underlying differential equations to **twelve significant figures**, asserted
by tests at six checkpoints per medication.

The limits, which the app also states on screen: this is a population estimate, not a
measurement of your blood, and individual exposure varies several-fold around these averages.
The headline figure is a percentage of your usual level rather than a milligram number, so that
it is not mistaken for a dose. [`docs/PK_MODEL.md`](docs/PK_MODEL.md) gives the full derivation
and says where the model stops being trustworthy.

## Safety, and what this app will not do

Symptom logging carries three tiers, each with its own glyph and its own wording:

| Tier | Mark | Meaning |
|---|---|---|
| Information | ⓘ | Worth raising with your prescriber |
| Urgent | ⚠ (outline) | Worth contacting someone today |
| Emergency | ⚠ (filled, red) | Needs help straight away |

Logging a symptom reveals the more serious one it can progress to. Constipation surfaces "no
bowel movement with a swollen belly" and diarrhoea surfaces "dehydrated or passing little urine",
so the escalation is visible at the moment it is relevant rather than buried in a list.

The app **will not** suggest a dose, recommend a change, or tell you to skip or delay an
injection. The level screen says so too, because a number that moves invites action.

## Screenshots

<p align="center">
  <img src="docs/screenshots/01-summary.png" width="250" alt="Summary">
  <img src="docs/screenshots/02-shots.png" width="250" alt="Shots">
  <img src="docs/screenshots/03-calendar.png" width="250" alt="Calendar">
</p>
<p align="center"><sub>Summary · Shots · Calendar</sub></p>

<p align="center">
  <img src="docs/screenshots/04-results.png" width="250" alt="Results">
  <img src="docs/screenshots/05-settings.png" width="250" alt="Settings">
  <img src="docs/screenshots/06-levels.png" width="250" alt="Estimated levels">
</p>
<p align="center"><sub>Results · Settings · Estimated levels</sub></p>

<p align="center">
  <img src="docs/screenshots/07-levels-sources.png" width="250" alt="Model sources">
  <img src="docs/screenshots/08-day-edit.png" width="250" alt="Day entry">
  <img src="docs/screenshots/09-data.png" width="250" alt="Manage my data">
</p>
<p align="center"><sub>Model sources · Day entry · Manage my data</sub></p>

<p align="center">
  <img src="docs/screenshots/10-import.png" width="250" alt="Restore summary">
  <img src="docs/screenshots/11-sites.png" width="250" alt="Injection sites">
  <img src="docs/screenshots/12-medications.png" width="250" alt="Medications">
</p>
<p align="center"><sub>Restore summary · Injection sites · Medications</sub></p>

<p align="center">
  <img src="docs/screenshots/16-vials.png" width="250" alt="Vials">
  <img src="docs/screenshots/17-syringe.png" width="250" alt="Syringe units">
  <img src="docs/screenshots/13-report.png" width="250" alt="PDF report">
</p>
<p align="center"><sub>Vials · Syringe units · PDF report</sub></p>

<p align="center">
  <img src="docs/screenshots/14-summary-dark.png" width="250" alt="Summary, dark">
  <img src="docs/screenshots/15-calendar-dark.png" width="250" alt="Calendar, dark">
</p>
<p align="center"><sub>Summary, dark · Calendar, dark</sub></p>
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

One Gradle module, one activity, packages as boundaries: about 14,900 lines of Kotlin across 71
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
- **Dependency injection:** manual, in `AppContainer`, because roughly ten objects that never vary did
  not justify a compiler plugin
- **Health Connect:** optional, read-only

Full reasoning in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Testing

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease
```

313 unit tests across 29 files cover the PK maths against hand-checked golden values, database
migrations, backup and legacy-import round trips, unit conversions, scheduling, site rotation,
syringe arithmetic, the same-day dose check and the contrast floor applied to generated palettes.

Every tagged release also runs the full suite, verifies the APK signature against a pinned
certificate fingerprint, and asserts the permission invariants described above before
publishing anything.

## Documentation

| Document | What is in it |
|---|---|
| [`USER_GUIDE.md`](docs/USER_GUIDE.md) | How to use the app |
| [`PK_MODEL.md`](docs/PK_MODEL.md) | The level model, its parameters, citations and limits |
| [`ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Module boundaries and state flow |
| [`DEVELOPMENT.md`](docs/DEVELOPMENT.md) | Getting a build running |
| [`RELEASING.md`](docs/RELEASING.md) | Signing and the release workflow |
| [`QA.md`](docs/QA.md) | Manual test plan and screenshot capture |
| [`LEGACY_IMPORT.md`](docs/LEGACY_IMPORT.md) | Importing another tracker's export |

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

This app's value is a claim you can check for yourself: that your data never leaves your phone.
The GPL means anyone who redistributes a modified Jections has to publish their changes too, so
a fork that quietly adds tracking cannot stay closed. The claim survives the code being copied,
which is why the licence is copyleft rather than permissive.

You are free to use, study, modify and share it. If you distribute a modified version, it must
carry the same licence and its source must be available.
