# The estimated-level model

Jections shows "estimated level in mg": a model of how much injected medication is still in the
body. This document states exactly what is computed, where the numbers come from, and where the
model stops being trustworthy.

Implementation: [`domain/pk/PkModel.kt`](../app/src/main/java/app/jections/domain/pk/PkModel.kt).
Tests with hand-checkable golden values: `app/src/test/java/app/jections/domain/PkModelTest.kt`.

## Two models, by what has been published

| Model | Used for | Source of parameters |
|---|---|---|
| **Two-compartment population PK** | Tirzepatide, semaglutide | Published popPK analyses. Absorption rate *estimated* from measured concentrations |
| **One-compartment Bateman** | Glemway, retatrutide, liraglutide, dulaglutide, Custom | Label tmax, half-life and bioavailability. Absorption rate *inferred* |

The app says which model backs each medication on the Estimated levels screen, in plain language,
along with the citation. The two-compartment model is preferred wherever a population analysis
exists: its absorption rate is fitted to real concentration-time data rather than deduced, and its
clearance and volume scale with the user's body weight.

## The two-compartment model

Depot → central ⇄ peripheral, with elimination from the central compartment:

```
dAd/dt = −ka·Ad
dAc/dt =  ka·Ad − (k10 + k12)·Ac + k21·Ap
dAp/dt =  k12·Ac − k21·Ap
```

with `k10 = CL/Vc`, `k12 = Q/Vc`, `k21 = Q/Vp`. The amount in the body is `Ac + Ap`, which has a
closed form: a sum of three exponentials in `ka` and the hybrid rate constants λ1, λ2, the roots of

```
λ² − (k10 + k12 + k21)·λ + k10·k21 = 0
```

The implementation uses that closed form. It agrees with fourth-order Runge-Kutta integration of the
system above to twelve significant figures, which `closed form matches numerical integration of the
compartment system` asserts at six checkpoints per medication.

### Published parameters

**Tirzepatide:** Schneck K, Urva S. *Population pharmacokinetics of the GIP/GLP receptor agonist
tirzepatide.* CPT Pharmacometrics Syst Pharmacol. 2024;13(3):494–503.
[doi:10.1002/psp4.13099](https://doi.org/10.1002/psp4.13099). NONMEM 7.4.2, FOCE with interaction;
39,644 observations from 5,802 participants across 19 trials (phase 1 through SURPASS-5).

| Parameter | Estimate (95 % CI) |
|---|---|
| ka | 0.0373 /h (0.0289–0.0460) |
| CL | 0.0329 L/h per 70 kg (0.0313–0.0342) |
| Q | 0.126 L/h per 70 kg (0.101–0.144) |
| Vc | 2.47 L per 70 kg (2.05–2.92) |
| Vp | 3.98 L per 70 kg (3.56–4.21) |
| F | 0.8, fixed from i.v. data |
| Weight exponent, CL and Q | 0.8, fixed |
| Weight exponent, Vc and Vp | 1, fixed |

**Semaglutide:** Overgaard RV, Delff PH, Petri KCC, Anderson TW, Flint A, Ingwersen SH. *Population
Pharmacokinetics of Semaglutide for Type 2 Diabetes.* Diabetes Ther. 2019;10(2):649–662.
[doi:10.1007/s13300-019-0581-y](https://doi.org/10.1007/s13300-019-0581-y). Nine clinical
pharmacology trials with frequent sampling; all parameters estimated with RSE ≤ 11 %.

| Parameter | Estimate (95 % CI) |
|---|---|
| ka | 0.0253 /h (0.0236–0.0270) |
| CL | 0.0348 L/h per 85 kg (0.0327–0.0369) |
| Q | 0.304 L/h per 85 kg (0.249–0.359) |
| Vc | 3.59 L per 85 kg (3.28–3.90) |
| Vp | 4.10 L per 85 kg (3.78–4.42) |
| F | 0.847 (0.798–0.896) |
| Weight exponent, CL and Q | 1.01 (0.912–1.10) |
| Weight exponent, Vc and Vp | 0.923 (0.833–1.01) |

### Scaling to the individual

```
CL = CL_ref · (weight / reference)^0.8      (tirzepatide; 1.01 for semaglutide)
V  = V_ref  · (weight / reference)^1        (tirzepatide; 0.923 for semaglutide)
```

The user's most recent recorded weight is used. With no weight recorded, the reference weight is
used and the estimate describes the published typical individual; the levels screen says which.

Two deliberate simplifications of the published models:

- **Fat-free mass.** Schneck scales volume by `(FFM + 0.482 · FM) / 70` using Janmahasatian
  equations, which need sex and BMI. Jections uses a plain weight exponent of 1 instead, because
  asking for sex to refine a number the app already labels an estimate is a poor trade. The
  difference is small next to the model's own uncertainty.
- **Glycaemic status.** Overgaard estimates 12 % higher clearance in type 2 diabetes, and Jections
  uses the published T2D value. Someone without diabetes clears semaglutide about 11 % more slowly
  than shown. The medication note says so.
- **Product strength.** Overgaard found ka varies with the formulation's concentration (0.0346 /h at
  1 mg/mL, 0.0526 /h at 3 mg/mL). Jections uses the base estimate and ignores strength.

### What the published tmax actually refers to

Labels report tmax as the time of maximum **concentration**. That is not the time of maximum
**amount in the body**: the central compartment peaks while drug is still distributing into the
peripheral compartment, so body burden keeps rising afterwards. For tirzepatide 10 mg at 70 kg:

| | Time | Value |
|---|---|---|
| Peak concentration | 29.6 h | n/a |
| Peak amount in body | 62.0 h | 5.41 mg |

29.6 h sits inside the Mounjaro label's stated 8–72 h. For semaglutide the model puts peak
concentration at 73.5 h, marginally past the Ozempic label's "1 to 3 days". That is a real, small
disagreement between the two sources, noted here rather than smoothed over.

**This distinction was the reason for adopting these models.** Earlier versions of Jections fitted a
one-compartment curve so that the *amount* peaked at the published tmax, which conflated the two
quantities and produced a curve that was roughly twice too high in the first day and about half too
low two weeks out.

## The one-compartment model (fallback)

For a dose `D` at `t = 0`:

```
A(t) = D · F · ka/(ka − ke) · (e^(−ke·t) − e^(−ka·t))        t ≥ 0
```

`ke = ln 2 / t½`. `ka` is solved by 200-step bisection on `ln ka` so the curve peaks at the
published tmax, using `tmax = ln(ka/ke)/(ka − ke)`. That right-hand side decreases monotonically in
`ka`, so a solution exists only when `tmax < 1/ke`; longer targets are clamped to `0.95/ke`, which
never happens for the seeded types. `BatemanCurve.fittedTmaxHours` reports the tmax actually
produced, asserted equal to the published value within 0.01 h.

This model treats the published tmax as the time of peak amount, which is exact only for
one-compartment disposition. It is used where no population analysis has been published, and the
app labels it as the weaker estimate.

| Type | F | tmax (h) | t½ (h) | Source |
|---|---|---|---|---|
| Glemway | 0.85 | 48 | 168 | FDA prescribing information, Glemway (2026), §12.3 |
| Retatrutide | 0.80 | 24 | 144 | Jastreboff AM et al., *NEJM* 2023;389:514–526 (half-life ≈ 6 days); absorption and bioavailability assumed as tirzepatide |
| Liraglutide | 0.55 | 11 | 13 | FDA prescribing information, Victoza (rev. 2023), §12.3 |
| Dulaglutide | 0.65 | 48 | 120 | FDA prescribing information, Trulicity (rev. 2019), §12.3 |
| Custom | 1.00 | 24 | 120 | Generic once-weekly values |

Where a label gives a range, the stated median or midpoint is used: liraglutide's 8–12 h becomes
11 h, dulaglutide uses its stated median of 48 h.

Population PK analyses do exist for liraglutide and dulaglutide but were not adopted. Every
published liraglutide model **fixes** ka rather than estimating it, because sparse sampling cannot
identify it, and the fixed values disagree by a factor of 2.5 (0.0806 vs 0.202 /h); one uses
sequential zero- plus first-order absorption. For dulaglutide only secondary reports of the
parameter table were reachable. Neither would be an improvement on the label-derived curve.

**Glemway** holds two medicines in one pen, semaglutide and cagrilintide, in equal amounts (2.4 mg/2.4 mg
at the top dose). The label's §12.3 gives them almost the same profile, so the app draws one curve for the pair
rather than two:

| | Semaglutide | Cagrilintide |
|---|---|---|
| Time to peak | 1 to 3 days | 1 to 3 days |
| Half-life | about 1 week | about 1 week |
| Bioavailability | 89% | 82% |
| Apparent clearance | 0.039 L/h | 0.038 L/h |
| Apparent volume | 11.3 L | 11.5 L |

The curve uses the label's midpoints: 48 h to peak, a 168 h half-life, and 0.85 for bioavailability, between the
two stated values. The headline figure is a percentage of your usual level, so the exact bioavailability
cancels out of it. The label found no effect of body weight (54 to 246 kg) on either component, so the curve
does not scale with weight. No population analysis of the combination is public, which is why it uses this
simpler model. Because the two curves are this close, a separate one for cagrilintide would look the same; if
a later publication shows them diverging, that is the point to split them.

Retatrutide is the least reliable estimate in the app: it is not an approved medicine, only its
half-life is published, and absorption and bioavailability are assumed from tirzepatide on the
grounds that both use albumin-binding protraction. The app says so.

## Common behaviour

**Superposition.** Contributions are summed, which is exact for first-order kinetics. Repeated
doses, split doses and dose changes need no special handling; a 4 mg + 6 mg split at one instant
equals a single 10 mg dose exactly, which the tests assert for both model structures.

**Normalisation.** Values are an estimated *amount in the body* in milligrams, on the same scale as
the dose, not a plasma concentration. "4.2 mg of the 7.5 mg I injected" is interpretable; a
normalised fraction of peak is not.

One consequence of weight scaling is worth knowing: because volume scales faster than clearance
(exponent 1 vs 0.8), a heavier person retains a slightly *larger amount* for longer while their
blood *concentration* is lower. At 168 h a 110 kg person shows about 5.7 % more mg than a 70 kg
person for the same dose. Both facts are correct; they are different quantities.

**Steady state.** For weekly 10 mg tirzepatide the trough converges to the accumulation the label
describes. The tests pin the converged value and that consecutive troughs differ by under 1 % after
a year.

**Performance.** `cutoffHours` is the point at which one dose contributes under 10⁻⁵ of its size
(`ln(1/1e-5) / min(ka, λ2)`), and older doses are skipped. `LevelEngine.sample` sorts once and
advances a sliding window, so cost is linear in (samples + doses). Two years of weekly doses sampled
hourly (17,473 points over 104 doses) is asserted under 200 ms; it runs in single-digit
milliseconds. Charts request at most ~480 samples regardless of range.

## Edge cases

| Case | Behaviour |
|---|---|
| Before the first dose, and at the instant of injection | Exactly 0 |
| Planned (future) shots | Excluded from the "actual" series; included in the dashed projection only |
| Doses of different types | Charted one type at a time; mg of different molecules are not comparable |
| Split doses | Summed; identical to one combined dose at the same instant |
| Unknown or deleted medication type | Contributes 0 rather than crashing; imported shots with an unknown type fall back to Custom |
| A type marked two-compartment with incomplete parameters | Falls back to the Bateman model rather than failing |
| No recorded weight | Population models use their published reference weight |
| ka coinciding with a hybrid rate constant | Nudged by a relative 10⁻⁶ to avoid dividing by zero; far below any published precision |
| Timezones and DST | Shots store a UTC instant plus the zone they were logged in, so travel and DST never distort a curve |
| Deleted medication | Shots keep a snapshot of name, type, dose and colour, so history and past estimates are unchanged |

## What this model does not do

- It is a population average scaled by weight. Real absorption varies between people and between
  injections; injection depth, site and lipohypertrophy all matter and none is modelled.
- It assumes every logged shot was fully delivered.
- It cannot represent a changing half-life (renal impairment, for instance). Both popPK analyses
  tested renal and hepatic function as covariates and found no significant effect, which supports
  this for the populations studied.
- Multi-drug regimens are shown separately, never as a combined "total GLP-1 level", because no
  such common unit exists.
- It must never be used to decide a dose. The UI labels every value an estimate, carries the
  disclaimer on the levels screen, the dashboard, settings and the report, and the FAQ explains in
  plain language what the number means.
