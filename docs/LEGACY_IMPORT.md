# Importing from another tracker

Jections reads day-keyed JSON exports produced by other GLP-1 tracker apps — files with a
`.shotsyjson` extension, and anything else of the same shape. It **reads** this format and never
writes it: exports are always in Jections's own format.

The schema below was established by inspecting a real export of a user's own data. No code, asset,
string or catalog data from another app was used; every name in an imported file is *mapped onto*
Jections's existing catalog rather than copied into it.

Implementation: [`data/legacy/`](../app/src/main/java/app/jections/data/legacy/).
Tests: `app/src/test/java/app/jections/data/LegacyImportTest.kt`.

## Using it

**Settings → Manage my data → Restore from a backup**, then pick the file. There is no separate
button: the importer decides from the file's content whether it is a Jections backup or a foreign
export, so the user cannot pick the wrong one. Merge and Replace behave as they do for a native
backup.

Android does not know the `.shotsyjson` extension, so the picker shows it under "all files". Some
file managers may need the file copied out of another app's private storage first.

## The format

```jsonc
{
  "exportDate": 1798079665,                    // unix seconds
  "_shotsyExportTimeZone": "America/Chicago",  // IANA zone the day boundaries use
  "schedules": [],                             // not read; no equivalent in Jections
  "days": [
    { "1736920800": {                          // unix seconds at local midnight
        "_shotsyLocalDate": "2025-01-15",      // authoritative calendar date
        "shots": [ … ],
        "Weight":   { "date": "2025-01-15T06:00:00Z", "value": 138.856, "unit": "kg" },
        "Calories": { "date": "…", "value": 10907688, "unit": "J" },
        "Protein":  { "date": "…", "value": 0.102,    "unit": "kg" },
        "weight": 306.125, "calories": 2607, "protein": 102,
        "Carbs": 276.32, "Fiber": 15.2, "Exercise": 16,
        "sideEffects": { "Belching": 3 }
    } }
  ]
}
```

`days` is an array of single-entry objects rather than one object, so the same date can in principle
appear twice; the importer handles each entry independently.

### Shots

| Field | Type | Mapped to |
|---|---|---|
| `medicationName` | string | Matched to a medication, else a type, else Custom |
| `dosageStrength` | number, mg | `dosageStrengthMg`, rounded to 3 dp |
| `dosageColor` | `#RRGGBB`, optional | `dosageColorHex` if valid, else the palette |
| `injectionSite` | string | Matched to a site, else a new one is created |
| `painLevel` | int | `painLevel`, clamped 0–10 |
| `taken` | bool | `wasTaken` |
| `timestamp` | unix seconds | `occurredAtEpochMs` (a true instant, not a local time) |
| `notes` | string | `notes`, truncated at 300 characters |
| `deliveryMethod` | string | Not read; Jections records injections only |

### Measurements: the capitalised form is the one that is trusted

Each metric can appear twice — a capitalised key carrying SI units with an explicit `unit` string,
and sometimes a lowercase twin carrying the same figure in whatever units the user had on display.

**Only the capitalised SI form is read.** The display form states no unit, and a bare `306.1` could
be pounds or kilograms; guessing would silently corrupt a weight history. In every export examined
the SI form is present whenever the display form is, so nothing is lost. A day that carries only the
lowercase form, or whose unit this app does not recognise, has that measure skipped and reported
in the import summary under a name like "Weight (unit not recognised)".

This counting was documented before it existed. Until it was added, such a measure was dropped in
silence, so a file using an unfamiliar unit could lose every weight in it and still report a clean
import.

Conversions, all exact:

| Source | Unit seen | Jections stores |
|---|---|---|
| `Weight` | `kg` (also `g`, `lb`) | kg |
| `Calories` | `J` (also `kJ`, `kcal`) | kcal — `J / 4184` |
| `Protein` | `kg` (also `g`, `oz`) | g — `kg × 1000` |
| `Water` | `L`, `mL`, `fl_oz` | mL |
| `Carbs` | none stated | g — see below |
| `Fiber` | none stated | g — see below |

An unrecognised or absent unit is refused rather than assumed.

### Side effects

`sideEffects` is a map of name to severity. The source scale is **1–10**, the same as Jections's
(confirmed by the user whose export this was built against), so severities transfer directly with no
conversion. Values are clamped to 1–10 defensively.

### Carbohydrate and fibre

`Carbs` and `Fiber` are plain numbers with no SI twin and no unit stated, so unlike the measures
above they cannot be read from a declared unit. Grams is the only reading consistent with the
calorie and protein figures recorded beside them and with their observed ranges (carbs 35–488,
median 200; fibre 1–60, median 13). They are imported as grams into `day_record.carbsG` and
`day_record.fiberG`.

This is a judgement, not a declared unit, and it is a weaker guarantee than the SI measures carry.
It is made because the alternative — discarding roughly 220 days of each — is worse, and because
grams is the only plausible reading. If a future export is found using different units, the values
would be wrong by a constant factor and visibly so.

### Fields with nowhere to go

`Exercise` is **not imported**. The file states no unit for it and the values (whole numbers 1–77,
median 8) are consistent with several readings; Jections has no exercise field to put them in. It is
counted and reported in the restore summary so the user is told rather than left to notice.

`schedules` is likewise not read; Jections's shot schedule is a single interval set in Settings.
`deliveryMethod` is ignored because Jections records injections only.

## Name matching

Names are compared as **sets of normalised tokens**, so punctuation and word order do not matter:
`"Stomach - Upper Left"`, `"upper left stomach"` and `"Stomach upper left"` all resolve to the same
site. A small alias table folds obvious synonyms before comparison:

```
mid, centre, center      → middle        l, lt → left
abdomen, belly, tummy    → stomach       r, rt → right
leg, quad                → thigh         glute, buttock → hip
diarrhoea                → diarrhea
```

That alias step is what lets `"Stomach - Upper Mid"` reach Jections's "Stomach upper middle".

What happens when nothing matches:

- **Medication** — if the name matches a *type* (e.g. "Semaglutide"), a medication of that name is
  created under it; otherwise one is created under the Custom type so the shot still charts.
- **Injection site** — created, if the name passes Jections's own validation.
- **Side effect** — created.
- **Dose strength** — added to that medication's presets, so an imported 2.5 mg becomes selectable
  for future shots. Compounded doses are routinely strengths no brand pen offers.

Everything created is listed in the restore summary.

## Guarantees

- **Idempotent.** A shot is identified by instant + medication + dose + taken state. Importing the
  same file twice adds nothing the second time.
- **Non-destructive in Merge mode.** A day's field is filled only when empty, so anything entered in
  Jections always wins over the imported copy. A side effect already recorded for that day is not
  duplicated.
- **Atomic.** The whole import is one SQLite transaction; a failure leaves nothing behind.
- **Row-level tolerance.** A shot with no timestamp, no medication or a negative dose is counted as
  skipped and the rest of the file still imports. A single bad row never aborts a migration.
- **Honest about shape mismatches.** A file that parses as JSON but has no `days` array is reported
  as the wrong format rather than appearing to succeed with nothing imported.

## Verified against a real export

A 279 KB export covering 2025-01-15 to 2026-12-18 was imported in full:

| | |
|---|---|
| Days in file | 510 |
| Shots | 100 imported, 0 failed, 0 skipped |
| Day records created | 478 (the other 32 days held only shots) |
| Weights / calories / protein | 426 / 389 / 388 — matching the file exactly |
| Medications created | none — "Semaglutide" and "Tirzepatide" matched seeded entries |
| Injection sites created | none — all six stomach zones matched seeded entries |
| Side effects created | none — "Belching" matched |
| Dose presets added | 6 — semaglutide 2.0, 2.5, 3.5, 5.0 mg; tirzepatide 4.5, 7.0 mg |
| Carbs / fibre | 225 / 223 days, all stored as grams |
| Not imported | Exercise (218 days), by choice — no unit stated and no field for it |

The test asserts this field by field: for weight, calories, protein, carbs, fibre and side effects
it counts the values the file holds and the values the database ends up with, and requires them to
be equal. Exercise is the only key allowed to appear in the unmapped report.

Re-importing the same file changed nothing, and the result round-tripped through a Jections backup
without loss.

That file is personal health data and is **not** in the repository. The test that uses it reads
`app/src/test/resources/legacy-sample.json`, which is git-ignored, and skips when it is absent; the
committed fixture is a hand-written synthetic file carrying each quirk of the format.
