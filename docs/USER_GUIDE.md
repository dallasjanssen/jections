# Using Jections

## First run

Setup takes under a minute and every step is skippable. You will be asked to confirm that level
estimates are not medical advice; everything else — medication, dose, shot frequency, units, height,
goal and reminders — can be set later in Settings. There is no account and nothing to pay for.

Already have a backup from another phone? Skip setup, then **Settings → Manage my data → Restore
from a backup**.

## Logging shots

Tap **Log shot** on the dashboard. Pick the medication and dose, check the date and time, and
choose an injection site — the next site in your rotation is already selected. Pain and notes are
optional.

To record a dose that isn't listed, tap **Custom** and type the amount in mg. To keep it for next
time, add it under **Settings → Medications**.

**Planning ahead:** switch the form to *Planned* (or use **Plan a shot**) and pick a future time.
Planned shots show a countdown on the dashboard and on the Next shot widget, with a one-tap **Mark
as taken** button that records the actual time.

**Repeating a shot:** open any shot and use the copy button in the top bar to start a new one with
the same details.

**If a dose is already recorded today:** every way of logging a shot — the button on the dashboard,
**Mark as taken**, **Log again**, and the widget — first says what is already on today's record and
asks before adding a second dose. The widget has no room for a question, so it opens the app
instead of recording anything.

This is a note, not a rule: two doses in one day can be right. A split dose, a correction being
re-entered, a missed week being caught up. The app states what it knows and leaves the decision to
you. The dashboard's **Today** card says the same thing without being asked — whether a shot has
been given today, and at what time.

## Vials and syringe units

If your medication comes in a vial rather than a pen, your prescription is in milligrams and your
syringe is marked in units. Two things here bridge that.

**Settings → Syringe units** converts one into the other. Enter the strength — either the mg/ml from
the label, or the vial's contents and the water you added, which the app divides for you — then the
dose, and it tells you the units and the millilitres to draw. It assumes a U‑100 insulin syringe,
which is what insulin syringes sold for human use are; the figure says so, and it is worth checking
against your own barrel. Nothing is saved, so it works for any vial, including one you have not set
up in the app.

It assumes a U‑100 insulin syringe and says so beside the figure. Do not use a U‑40 or veterinary
syringe: its marks are 2.5 times wider, so the same number drawn on one delivers 2.5 times the dose.
If your barrel is not marked 100 units, go by the millilitres instead.

It will tell you when a figure is worth a second look: a draw that will not fit a 1 ml syringe, one
too small to measure accurately, or a strength outside the range these vials come in. If you have a
vial saved and type a strength unlike it, it asks which is right — entering a vial's total
milligrams where its concentration belongs is the easiest mistake to make here and the hardest to
notice, because the arithmetic is valid either way.

If you keep vials at more than one strength, it names them all and says which one the answer is
for. It cannot tell which vial you are holding, and a strength you genuinely keep passes every
check it can make — so instead of a warning it declines to present one strength as though it were
the only one.

No barrel is marked for a part‑unit, so when a dose does not divide evenly it tells you what the
nearest mark actually delivers — "draw 36 units, that is 2.52 mg, 0.8% over" — and leaves the choice
to you. It only asks you to check with your prescriber when rounding would move the dose by more
than 5%. It never changes the number itself: it is your dose, and only your prescriber can change
that.

**Settings → Vials** records a vial once. Give it its strength, how much liquid is in it and the
date you opened it. A name is optional — leave it blank and the vial is called after its strength
and the day it was opened, which is more use a month later than "Vial 4". You can set a discard date — compounded vials carry a beyond-use date
counted from the first time the stopper is pierced, and 28 days is common, but your pharmacy sets
yours. The options stop at 30 days on purpose. A longer date on a label is almost always the
unopened, refrigerated one, and it does not survive the first puncture.

After that, the shot form gains a **Drawn from** row. Pick the vial and it shows exactly what to
draw for the dose you chose, and warns you if the vial does not have enough left or is past its
discard date. If the dose is a bigger jump from your last one than a usual titration step, it says
so — it compares your record with itself and holds no view on what dose you should be on.

The vial appears on each shot in your list afterwards, so you can see which vial a dose came from
without opening it.

How much is left is worked out from the shots you log against the vial — it is not a counter the app
keeps separately. Correct a dose, or delete a shot, and the remaining volume corrects itself. If the
shots assigned to a vial come to more than it held, it says so and by how much: that figure is what
tells you whether it is a rounding artefact or a shot on the wrong vial.

## Daily tracking

The **Calendar** tab shows your month. Tap any day — past, present or future — then **Add entry** to
record weight, calories, protein, carbs, fibre, water, notes and side effects. Each side effect has a severity
from 1 to 10. Nothing is required; an empty day is simply an empty day.

For today's weight there is a shortcut on the dashboard.

## Estimated levels

The **Estimated level** card and the levels screen show how much medication the model thinks is in
your body. Each shot is treated as an amount that absorbs, peaks, and then clears, with overlapping
shots added together. The solid line is based on shots you have taken; the dashed line projects
forward and includes any planned shots.

Two kinds of model are used, and the screen tells you which applies to your medication:

- **Tirzepatide and semaglutide** use published population pharmacokinetic models — built by fitting
  measured blood concentrations from thousands of trial participants. These also take your body
  weight into account, so recording a weight makes the estimate more specific to you.
- **Glemway** is estimated from its label. The pen holds semaglutide and cagrilintide in equal amounts and
  the label gives them almost the same profile, so one curve stands for both.
- **Everything else** is estimated from the medication label's stated time to peak, half-life and
  bioavailability. That is a reasonable approximation but less precise.

These numbers are a model, not a measurement, and the paper or label behind each medication is cited
on the screen with a link. Never change a dose because of them.

You may notice the amount peaks a day or two *after* a shot rather than at the "time to peak" on the
label. That is expected: the label figure is when the concentration in your blood peaks, while the
total amount in your body keeps rising for a while afterwards as the medication spreads into tissue.

**If the number looks too high**, the usual cause is a shot logged twice. Go to **Settings → Manage
my data → All records**, filter by Shots, and delete the duplicate.

## Progress

The **Results** tab has two views. *Charts* shows weight, levels, calories, side-effect severity and
maintenance over 1, 3 or 6 months or all time. *Data* breaks your results down by dose and by
injection site, including average weekly change and average side-effect severity per site.

Set a height and goal weight under **Settings → Height and goals** to see BMI, remaining-to-goal and
a progress bar. When you stop losing and start holding a weight, set a maintenance start date there
too and Results will show how often you stay in your chosen range.

## Injection sites

**Settings → Injection sites** lists 15 built-in sites. Switch off any you don't use, drag the order
to match your own rotation, and add your own with the **Add site** button. Choose how the next site
is picked:

- **In order** — the site after the one you used last, skipping anything switched off.
- **Longest unused** — whichever enabled site has gone unused the longest.

## Reminders

**Settings → Shot reminder** turns on a single notification before a shot is due. Choose how far
ahead, and write your own title and message if you like. This is the only notification the app ever
sends. If Android asks, allow notifications; on some phones you may also want to allow exact alarms
so the reminder arrives on time.

## Widgets

Long-press your home screen, choose **Widgets**, and find Jections:

- **Next shot** shows more as you make it bigger. Small: the countdown and date. Medium: the
  dose, injection site and **Mark as taken** for a planned shot. Large: your estimated level chart,
  weight and its change this week, plus **Log shot** and **Change date**. Long-press it to choose
  the chart's medication and period (where your launcher supports that).
- **Estimated level** shows the current number with a small chart.

To keep your weight off the home screen, turn off **Settings → Widgets → Show weight on widgets**.

**Changing the date:** going to be away on shot day? Tap **Change date** on the Summary screen or
the large widget and pick the day you will take it. The reminder moves with it.

## Your data

Everything lives on this device. The app has no internet permission, so it cannot send your data
anywhere, and uninstalling it deletes everything.

- **Export a full backup** — one JSON file with every shot, entry and setting. Do this before
  changing phone. The screen says how long it has been since the last one, because nothing else
  can: there is no cloud copy, and a backup you did not make does not exist.
- **Restore from a backup** — *Merge* keeps what you have and adds what's missing; *Replace* clears
  this device and restores the file exactly. **Exports from other GLP-1 trackers work here too**,
  including `.shotsyjson` files — Jections works out which kind of file it is and matches the
  medications and injection sites to yours. Anything it had to create, and anything it had no place
  to store, is listed when the restore finishes, along with the span of dates the file covered — so
  you can see your own history came back and not some other file's.
- **CSV exports** — shots and daily metrics, for spreadsheets.
- **PDF report** — pick a date range and sections, optionally add your name and a note, then share or
  print it for an appointment.
- **All records** — the raw list of everything stored, for cleaning up duplicates.

## Health Connect

If you already track calories, protein, water or weight in another app that writes to Health
Connect, **Settings → Health Connect** can import it so you don't type it twice. It is read-only and
stays on your phone. Anything you typed yourself is never overwritten.
