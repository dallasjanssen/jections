# Architecture

One Gradle module (`:app`), one activity, packages as boundaries. There is no multi-module split:
the app is a few thousand lines of Kotlin with no build-time problem to solve, and modules would buy
indirection rather than clarity.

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
validators, site rotation, next-shot scheduling and the results analytics. It imports no Android
classes, so its tests are plain JVM tests.

`domain/pk` carries two model structures behind one `DoseCurve` interface (a two-compartment
population PK model and a one-compartment Bateman fallback), so `LevelEngine`, the charts, the PDF
and the widgets are all indifferent to which a medication uses. See `PK_MODEL.md`.

## Dependency injection

Manual, in [`AppContainer`](../app/src/main/java/app/jections/AppContainer.kt): one instance per
process, created by `JectionsApp`, reached from a `Context` via the `container` extension. Hilt would
add a compiler plugin and generated code to construct about ten objects that never vary. ViewModels
get the container through a `viewModelFactory` initializer.

## State

`AppContainer.data` combines ten flows (shots, types, medications, dosages, sites, side-effect
definitions, day records, day side effects, settings and reminder settings) into a single
[`TrackerData`](../app/src/main/java/app/jections/core/TrackerData.kt) snapshot. Screens observe that
one value.

Derived values (`taken`, `weights`, `engine`, `chartableTypeIds`, lookup maps) are `by lazy` on the
snapshot, so each is computed at most once per emission and shared by every screen that reads it.
`MainViewModel` holds the snapshot with `stateIn(WhileSubscribed(5_000))`, so a rotation or a short
trip to another screen does not re-query.

Form screens own their state instead: `ShotEditViewModel` and `MedicationEditViewModel` hold a
`StateFlow<…Form>` with the in-progress edit and its validation errors. A form must survive
invalid intermediate states, which a snapshot of the database cannot represent.

## Storage

**Room** (`data/db/`) is the source of truth. Version 8; `exportSchema = true` writes JSON schemas to
`app/schemas/`, and `MigrationTest` reads them from the unit-test resource path to rebuild a real
database at any past version and have Room perform the upgrade. Version 2 added the population PK
columns; 3 carbohydrate and fibre; 4 fat; 5 and 6 the urgent and emergency side-effect tiers; 7 the
emergency flag; 8 the `vial` table and the shot's link to it. There is deliberately no
`fallbackToDestructiveMigration`: losing a user's health history to a schema change is not
acceptable, so every future version must ship a `Migration`. Migration DDL is copied verbatim from
the exported schema JSON, because Room validates the upgraded file against it on open and a
mismatch down to a declared column type leaves the database unopenable.

Design points:

- **Snapshots on shots.** `ShotEntity` stores `medicationName`, `typeId`, `dosageStrengthMg`,
  `dosageColorHex` and `siteName` alongside nullable foreign keys. Deleting a medication or site sets
  the key to null (`ON DELETE SET NULL`) and history reads identically afterwards. This is why the
  app can offer a real delete rather than a soft "archived" flag.
- **Vials carry the concentration, not medications.** Compounded medication is supplied as a vial
  whose strength changes between refills, so a figure stored against the medication would be one
  refill away from being silently wrong, and wrong here is a dosing error, not a stale label.
  `ShotEntity` snapshots `concentrationMgPerMl` for the same reason it snapshots the dose: correcting
  a vial later must not restate how much every past shot drew from it.
- **Remaining volume is derived, never stored.** `domain/Vials.kt` recomputes it from the shots
  assigned to a vial every time it is asked. A stored counter would need decrementing on save,
  crediting on delete and adjusting on every dose edit; the first of those missed would leave the
  figure wrong for good. Derived, deleting a shot restores the volume with no bookkeeping at all.
  Only taken shots consume, since a plan is a forecast, not a draw.
- **Day records keyed by local date** (ISO `yyyy-MM-dd`), because "my weight on Tuesday" is a
  calendar fact, not an instant. Shots keep a UTC instant plus the zone they were logged in, because
  "how long ago was that injection" is an elapsed-time fact.
- **Units stored once**: kilograms, inches, millilitres, milligrams, kcal, grams. Conversion happens
  only in `ui/Format.kt` and the input components, so switching units can never alter stored data.
- **Unique indices** prevent duplicate dose strengths per medication and duplicate site and
  side-effect names (case-insensitive via `COLLATE NOCASE`).
- **Transactions** wrap seeding, medication saves, day saves and imports.

**DataStore** holds preferences as a single JSON blob (`UserSettings`, `ReminderSettings`) with
`ignoreUnknownKeys`, so adding a field needs no migration and a backup can carry settings verbatim.

## Charts

One renderer, [`ui/chart/ChartRenderer.kt`](../app/src/main/java/app/jections/ui/chart/ChartRenderer.kt),
draws onto a plain `android.graphics.Canvas`. The same code therefore produces:

- in-app charts, through Compose's `drawIntoCanvas { it.nativeCanvas }`;
- PDF pages, through `PdfDocument`'s canvas;
- widget bitmaps, through `Canvas(Bitmap)`.

No charting library is used; the needs are one line type, an optional fill, a band, markers and a
"now" line, and a library would weigh more than the 200 lines it replaces while making the PDF and
widget cases awkward. `ChartSpec` describes what to draw, `ChartStyle` the colours and density, and
`layout()` is exposed separately so touch handling can map an x pixel back to a timestamp.

## Background work

The shot reminder uses **AlarmManager**, not WorkManager: WorkManager cannot fire at a precise
wall-clock time under Doze. Exact alarms are used when permitted, otherwise
`setAndAllowWhileIdle`, and the notification screen explains the difference. `RescheduleReceiver`
re-arms after boot, app update, timezone change and clock change.

`JectionsApp` watches shots, day records and settings, debounced by 750 ms, and on any change
reschedules the alarm and refreshes widgets, so an import of 200 shots causes one refresh, not 200.

## File formats

### JSON backup (`schemaVersion` 2)

`data/backup/BackupModels.kt` defines DTOs that are intentionally **not** the Room entities, so the
database can evolve without silently changing the file format. Units are the storage units; dates
are ISO local dates; timestamps are epoch milliseconds UTC.

```jsonc
{
  "format": "jections-backup",
  "schemaVersion": 2,
  "exportedAt": "2026-12-23T18:00:00Z",
  "appVersion": "1.0.0",
  "settings": { … }, "reminder": { … },
  "medicationTypes": [ … ], "medications": [ … ], "dosages": [ … ],
  "injectionSites": [ … ], "sideEffectDefinitions": [ … ],
  "vials": [ … ],
  "shots": [ … ],
  "days": [ { "date": "2026-01-02", "weightKg": 93.4, "sideEffects": [ … ] } ]
}
```

Fields added since shipping all carry defaults, so a version 1 file still restores here in full: a
file written before vials existed is missing nothing, and a shot restored from one has no vial and
no concentration rather than a fabricated zero.

The version was raised to 2 when vials were added, for the other direction. At version 1 a build
predating vials would have read a file containing them as its own format, ignored the array it did
not know, and reported a complete restore with every vial gone. It now refuses the file and names
the version. Refusing is more annoying, but nothing gets lost without you knowing.

Import has two modes. **Merge** keeps everything local and adds what is missing: medications, sites
and side effects match on name (case-insensitive); vials match on label + open date; shots match on
instant + medication + dose + taken-state; day fields fill only where the local value is empty. **Replace** wipes user data, then
restores exactly, including settings. Row ids are remapped on insert, never trusted from the file.
Invalid rows are skipped and counted (a single bad shot never aborts a restore), and the summary
dialog reports added / already-present / skipped per record type. The whole restore is one SQLite
transaction; settings are written only after it commits, since DataStore cannot join the transaction.

### CSV

Two files, RFC 4180 quoting, CRLF, UTF-8, values in storage units.

- `shots`: `id, occurred_at_utc, occurred_at_local, time_zone, status, medication, medication_type, dose_mg, injection_site, pain_0_10, notes`
- `daily`: `date, weight_kg, calories_kcal, protein_g, fat_g, carbs_g, fiber_g, water_ml, side_effects,
  notes` where side effects are `Name:severity` pairs joined with `"; "`.

Fields beginning `=`, `+`, `-` or `@` that are not numbers are prefixed with an apostrophe, so a note
cannot become a formula when the file is opened in a spreadsheet.

Export only. A lossless CSV import would need a second ad-hoc parser and a merge story for a format
that cannot represent the data faithfully; JSON already does that job.

### PDF

`report/PdfReport.kt` draws A4 pages with `PdfDocument`, paginating as content grows, and shares
through `FileProvider` from `cacheDir/reports`, the only directory the provider exposes. Name and
date of birth are rendered into the file and never stored.

## Accessibility and localisation

All user-visible text lives in `res/values/`. Charts carry a `contentDescription` summarising their
state and expose the inspected value as text above the plot, so the information is reachable without
reading the drawing. Interactive rows are at least 56 dp tall, switch rows carry `Role.Switch`,
calendar cells describe their date and markers, and the chart font scales with the user's font size
(capped at 1.4× so labels still fit). `ContentColumn` caps body width at 720 dp, which keeps tablets
and landscape readable.
