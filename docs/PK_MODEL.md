# The estimated-level model

Tidemark shows "estimated level in mg": a model of how much injected medication is still in the
body. This document states exactly what is computed, where the numbers come from, and where the
model stops being trustworthy.

Implementation: [`domain/pk/PkModel.kt`](../app/src/main/java/app/tidemark/domain/pk/PkModel.kt).
Tests with hand-checkable golden values: `app/src/test/java/app/tidemark/domain/PkModelTest.kt`.

## The equation

Each shot is modelled as a one-compartment system with first-order absorption and first-order
elimination — the Bateman function. For a dose `D` injected at `t = 0`, the amount in the body is

```
A(t) = D · F · ka/(ka − ke) · (e^(−ke·t) − e^(−ka·t))        t ≥ 0
A(t) = 0                                                     t < 0
```

- `F` — absolute bioavailability, the fraction of the subcutaneous dose that reaches circulation.
- `ke` — elimination rate constant, `ln 2 / t½`, from the published terminal half-life.
- `ka` — absorption rate constant, fitted (never published directly) so the curve peaks at the
  published median time to maximum concentration.

### Fitting ka

The Bateman function peaks where its derivative is zero:

```
tmax = ln(ka / ke) / (ka − ke)
```

The right-hand side decreases monotonically in `ka`, from `1/ke` as `ka → ke⁺` toward 0 as
`ka → ∞`. `BatemanCurve.solveKa` therefore solves it by 200-step bisection on `ln ka`, which
converges to machine precision. A solution exists only when `tmax < 1/ke`; if a user configures a
custom type whose tmax exceeds that, the target is clamped to `0.95/ke` and the curve peaks slightly
early. None of the built-in types comes close to that limit. `BatemanCurve.fittedTmaxHours` reports
the tmax actually produced, and the test suite asserts it equals the published value within 0.01 h
for every built-in type.

Worked example — tirzepatide: `ke = ln 2 / 120 h = 0.005776 /h`; fitting `tmax = 24 h` gives
`ka = 0.13801 /h`; the peak amount per mg injected is `0.6964 mg`, so a 10 mg dose peaks at about
**6.96 mg** a day after injection (8 mg absorbed in total, about 13 % of it already eliminated).

### Multiple shots

Contributions are summed — first-order kinetics are linear, so superposition is exact. This handles
repeated doses, split doses given minutes apart, and dose changes with no special cases. A split
dose of 4 mg + 6 mg at the same instant gives exactly the same curve as one 10 mg dose, which the
tests assert.

### Normalisation

The model is **not** normalised to a fraction of peak or of AUC. Values are an estimated *amount in
the body*, in milligrams, on the same scale as the dose. That makes "4.2 mg" directly comparable
with the dose injected, which is what users want to see, but it is explicitly not a plasma
concentration: concentration would require a volume of distribution, which varies with body size and
is not useful to show.

### Steady state

For a dose every `τ` hours, the trough just before dose *n* approaches

```
Σ A(k·τ)  for k = 1…∞
```

With weekly 10 mg tirzepatide this converges to 5.09 mg, about 1.61× the first week's trough — the
accumulation the labels describe. The test suite checks both the converged value and that
consecutive troughs differ by under 1 % after a year.

## Built-in parameters

| Type | F | tmax (h) | t½ (h) | Source |
|---|---|---|---|---|
| Tirzepatide | 0.80 | 24 | 120 | FDA prescribing information, Mounjaro, §12.3 ("tmax 8 to 72 hours", "bioavailability 80 %", "half-life approximately 5 days"); FDA Clinical Pharmacology Review, NDA 215866 |
| Semaglutide | 0.89 | 48 | 168 | FDA prescribing information, Ozempic, §12.3 ("maximum concentration … 1 to 3 days", "bioavailability 89 %", "half-life approximately 1 week") |
| Retatrutide | 0.80 | 24 | 144 | Jastreboff AM et al., *NEJM* 2023;389:514–526 (half-life ≈ 6 days); absorption and bioavailability assumed as tirzepatide |
| Liraglutide | 0.55 | 11 | 13 | FDA prescribing information, Victoza, §12.3 ("maximum concentrations … 8–12 hours", "bioavailability approximately 55 %", "half-life approximately 13 hours") |
| Dulaglutide | 0.65 | 48 | 120 | FDA prescribing information, Trulicity, §12.3 ("24 to 72 hours, median 48", "bioavailability 65 %" at 0.75 mg, "half-life approximately 5 days") |
| Custom | 1.00 | 24 | 120 | User-defined |

Where a label gives a range, the midpoint or stated median is used: tirzepatide's 8–72 h becomes
24 h (the clinical pharmacology review's modal value), semaglutide's 1–3 days becomes 48 h,
liraglutide's 8–12 h becomes 11 h, dulaglutide uses the stated median of 48 h.

Two deliberate simplifications:

- **Dulaglutide bioavailability** is dose-dependent on the label: 65 % at 0.75 mg and 47 % at
  1.5 mg. Tidemark uses one value, 65 %, so levels at higher doses are overestimated by up to
  about a third. A dose-dependent `F` would need a second parameter per dose and would still be
  interpolation between two published points.
- **Retatrutide** is not an approved medicine. Only its half-life is published; absorption and
  bioavailability are assumed from tirzepatide because the molecules share the albumin-binding
  protraction strategy. Its curve is the least reliable of the six and the app says so.

Every type stores its own citation (`publicationTitle`, `publicationUrl`) and these are shown on the
Estimated levels screen, on the About screen and in the PDF report. Built-in parameters are
refreshed from `Catalog` on every launch, so a corrected value ships with an app update and applies
to past shots immediately; the user-editable Custom type is seeded once and never overwritten.

## Performance

Doses contribute nothing measurable forever. `BatemanCurve.cutoffHours` is the point at which one
dose contributes under 10⁻⁵ of its size (`ln(1/1e-5) / min(ke, ka)`), and older doses are skipped.
`LevelEngine.sample` sorts events once and advances a sliding window, so cost is linear in
(samples + doses) rather than their product. Two years of weekly doses sampled hourly — 17,473
points over 104 doses — is asserted to complete in under 200 ms; on this machine it runs in
single-digit milliseconds. Charts request at most ~480 samples for the visible window regardless of
range, never finer than 15 minutes.

## Edge cases

| Case | Behaviour |
|---|---|
| Before the first dose, and at the instant of injection | Exactly 0 |
| Planned (future) shots | Excluded from the "actual" series; included in the dashed projection only |
| Doses of different types | Charted one type at a time; the engine can sum them but mg of different molecules are not comparable |
| Split doses | Summed; identical to one combined dose at the same instant |
| Unknown or deleted medication type | Contributes 0 rather than crashing; imported shots with an unknown type fall back to Custom |
| Timezones and DST | Shots store a UTC instant plus the zone they were logged in; elapsed time is computed from instants, so travel and DST never distort a curve |
| Doses older than the cutoff | Skipped; error below 0.001 % |
| Deleted medication | Shots keep a snapshot of name, type, dose and colour, so history and past estimates are unchanged |

## What this model does not do

- It is a population average. Real absorption varies between people and between injections; obesity,
  injection depth, site and lipohypertrophy all matter and none is modelled.
- It assumes every logged shot was fully delivered.
- It cannot represent a changing half-life (renal impairment, for instance).
- Multi-drug regimens are shown separately, never as a combined "total GLP-1 level", because no such
  common unit exists.
- It must never be used to decide a dose. The UI labels every value an estimate, carries the
  disclaimer on the levels screen, the dashboard, settings and the report, and the FAQ explains in
  plain language what the number means.
