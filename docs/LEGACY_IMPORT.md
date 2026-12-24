# Importing from another tracker

Tidemark reads day-keyed JSON exports produced by other GLP-1 tracker apps — files with a
`.shotsyjson` extension, and anything else of the same shape. It **reads** this format and never
writes it: exports are always in Tidemark's own format.

The schema below was established by inspecting a real export of a user's own data. No code, asset,
string or catalog data from another app was used; every name in an imported file is *mapped onto*
Tidemark's existing catalog rather than copied into it.

Implementation: [`data/legacy/`](../app/src/main/java/app/tidemark/data/legacy/).
Tests: `app/src/test/java/app/tidemark/data/LegacyImportTest.kt`.

## Using it

**Settings → Manage my data → Restore from a backup**, then pick the file. There is no separate
button: the importer decides from the file's content whether it is a Tidemark backup or a foreign
export, so the user cannot pick the wrong one. Merge and Replace behave as they do for a native
backup.

Android does not know the `.shotsyjson` extension, so the picker shows it under "all files". Some
file managers may need the file copied out of another app's private storage first.

## The format

```jsonc
{
  "exportDate": 1798079665,                    // unix seconds
  "_shotsyExportTimeZone": "America/Chicago",  // IANA zone the day boundaries use
  "schedules": [],                             // not read; no equivalent in Tidemark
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
| `deliveryMethod` | string | Not read; Tidemark records injections only |

### Measurements: the capitalised form is the one that is trusted

Each metric can appear twice — a capitalised key carrying SI units with an explicit `unit` string,
and sometimes a lowercase twin carrying the same figure in whatever units the user had on display.

**Only the capitalised SI form is read.** The display form states no unit, and a bare `306.1` could
be pounds or kilograms; guessing would silently corrupt a weight history. In every export examined
the SI form is present whenever the display form is, so nothing is lost. A day that carries only the
lowercase form has its weight skipped and counted.

Conversions, all exact:

| Source | Unit seen | Tidemark stores |
|---|---|---|
| `Weight` | `kg` (also `g`, `lb`) | kg |
| `Calories` | `J` (also `kJ`, `kcal`) | kcal — `J / 4184` |
| `Protein` | `kg` (also `g`, `oz`) | g — `kg × 1000` |
| `Water` | `L`, `mL`, `fl_oz` | mL |

An unrecognised or absent unit is refused rather than assumed.

### Side effects

`sideEffects` is a map of name to severity. The source scale is not stated anywhere in the file, so
values are clamped to Tidemark's 1–10 and otherwise passed through. **If the source used a 1–5
scale, imported severities will read low** — worth knowing before comparing them with severities
entered in Tidemark.

### Fields with nowhere to go

`Carbs`, `Fiber` and `Exercise` have no equivalent in Tidemark, which tracks calories, protein,
water and weight. They are counted and reported in the restore summary rather than dropped silently,
so the user knows what did not come across. `schedules` is likewise not read; Tidemark's shot
schedule is a single interval set in Settings.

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

That alias step is what lets `"Stomach - Upper Mid"` reach Tidemark's "Stomach upper middle".

What happens when nothing matches:

- **Medication** — if the name matches a *type* (e.g. "Semaglutide"), a medication of that name is
  created under it; otherwise one is created under the Custom type so the shot still charts.
- **Injection site** — created, if the name passes Tidemark's own validation.
- **Side effect** — created.
- **Dose strength** — added to that medication's presets, so an imported 2.5 mg becomes selectable
  for future shots. Compounded doses are routinely strengths no brand pen offers.

Everything created is listed in the restore summary.

## Guarantees

- **Idempotent.** A shot is identified by instant + medication + dose + taken state. Importing the
  same file twice adds nothing the second time.
- **Non-destructive in Merge mode.** A day's field is filled only when empty, so anything entered in
  Tidemark always wins over the imported copy. A side effect already recorded for that day is not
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
| Not imported | Carbs (225 days), Fiber (223), Exercise (218) |

Re-importing the same file changed nothing, and the result round-tripped through a Tidemark backup
without loss.

That file is personal health data and is **not** in the repository. The test that uses it reads
`app/src/test/resources/legacy-sample.json`, which is git-ignored, and skips when it is absent; the
committed fixture is a hand-written synthetic file carrying each quirk of the format.
