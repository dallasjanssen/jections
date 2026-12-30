# Manual QA checklist

Automated coverage (`./gradlew testDebugUnitTest`) covers both PK models, the schema migration, unit
conversions, validators, site rotation, scheduling, analytics, CSV, the Room layer and the
backup round-trip. This list covers what those cannot: real UI, real files, real alarms.

Test on at least one Android 8–12 device and one Android 13+ device, and once with the system font
size at maximum and once in dark mode.

## Shots

- [ ] Log a shot: date, time, medication, preset dose, site, pain, notes. It appears in Shots and on the dashboard.
- [ ] The recommended site is pre-selected and follows the rotation order after each shot.
- [ ] Custom dose: enter a value not in the presets; it saves and shows in history.
- [ ] Dose validation: `0`, `-1`, `1001` and `abc` are each rejected with a clear message.
- [ ] Notes: the counter updates and input stops at 300 characters.
- [ ] A **taken** shot in the future is refused with an explanation.
- [ ] A **planned** shot in the future saves and shows a countdown on the dashboard.
- [ ] "Mark as taken" sets the time to now, on the dashboard and in the list.
- [ ] "Log again" pre-fills a new shot from an existing one.
- [ ] Editing a shot updates history and the levels chart.
- [ ] Deleting a shot asks for confirmation and removes it from charts.
- [ ] Tapping a disabled site explains why and offers to open site settings.

## Calendar and days

- [ ] Days with shots and entries show markers; today is outlined; month navigation works.
- [ ] Add weight, calories, protein, carbs, fibre, water, notes and two side effects with severities; reopen and verify.
- [ ] Add a weight for a date months in the past; it appears in the weight chart.
- [ ] Clearing every field removes the day's marker.
- [ ] A future day shows the explanatory note and does not break the weight chart.

## Levels

- [ ] With no shots, the empty state offers to log one.
- [ ] After one shot, current and peak values are plausible and the peak time matches the medication.
- [ ] The model name shown matches the medication: "Population pharmacokinetic model" for tirzepatide and semaglutide, "Estimated from label values" for the others.
- [ ] With a weight recorded, the levels screen names that weight; with none, it invites one and names the reference weight.
- [ ] Recording a noticeably different weight changes the tirzepatide or semaglutide curve, and leaves a retatrutide or Glemway curve unchanged.
- [ ] Glemway appears in the medication list with doses 0.25, 0.5, 1, 1.7 and 2.4, and on an install that already had medications it appears once after the update and is not re-added after being deleted.
- [ ] Period selector (1M/3M/6M/all) redraws correctly.
- [ ] A planned shot appears as a dashed projection beyond "now".
- [ ] With two medication types logged, the type chips switch the chart.
- [ ] Source citation shows and the link opens a browser.
- [ ] Tap and drag on the chart shows the value at that point.

## Results

- [ ] Weight, levels, calories, side-effect and maintenance charts render; hidden ones disappear.
- [ ] Metrics match hand calculation for a small data set.
- [ ] Dose and site tables scroll horizontally and show "-" where data is missing.
- [ ] Sparse data shows "not enough data yet" rather than a broken chart.
- [ ] Maintenance appears only once configured and with weigh-ins after its start date.

## Settings

- [ ] Hiding every medication is refused with a message; the last visible one cannot be deleted.
- [ ] Deleting a medication used by shots warns, then leaves history intact.
- [ ] Adding a duplicate dose strength is refused.
- [ ] Site names: 1 character, 51 characters, `Thigh (left)` and a duplicate are each refused with the right message.
- [ ] Reordering sites and side effects persists across a restart.
- [ ] Switching lb → kg → stones changes displays only; stored values are unchanged.
- [ ] Theme, accent and Material You apply immediately; dark mode is legible throughout.
- [ ] Dashboard sections reorder and hide as configured.

## Reminders

- [ ] Enabling asks for notification permission on Android 13+.
- [ ] "Next reminder" shows the expected time for the chosen lead time.
- [ ] Custom title and message appear in the preview and in the delivered notification.
- [ ] Set a shot due a few minutes ahead with a short lead; the notification arrives and opens the shot form.
- [ ] Reboot the device; the reminder is still scheduled.
- [ ] Change the system timezone; the schedule recalculates.
- [ ] With exact alarms denied, the explanatory note appears and the reminder still fires.

## Widgets

- [ ] Both widgets (Next shot and Estimated level) can be added and resized.
- [ ] Next Shot shows more as it grows: dose and site at medium size, then the level chart, weight and "Change date" when large.
- [ ] Next Shot shows upcoming, shot-day and past-due states correctly.
- [ ] "Mark as taken" on the widget updates the app and the widget.
- [ ] The Next Shot widget's configuration screen sets the chart's medication and period.
- [ ] Widgets refresh after logging a shot and read correctly on light and dark wallpapers.

## Data

- [ ] Export a backup; the file is valid JSON with `format` and `schemaVersion`.
- [ ] Delete all data, restore with **Replace**: shots, days, custom sites and settings all return.
- [ ] Restore the same file again with **Merge**: counts show everything skipped, nothing duplicated.
- [ ] Import a text file, an empty file and an unrelated JSON file: each gives its own clear message.
- [ ] Restore an export from another tracker (a `.shotsyjson` file): shots, weights and nutrition appear, and the summary lists anything created and anything not imported.
- [ ] Restore that same foreign export a second time: everything shows as already there and nothing duplicates.
- [ ] Enter a weight manually for a date the foreign export also covers, then import: the typed value survives.
- [ ] The daily CSV has carbs_g and fiber_g columns and they line up with the header.
- [ ] CSV exports open in a spreadsheet with correct columns; a note starting with `=` is not a formula.
- [ ] PDF report: pick a range, toggle sections, add a name and notes, share. The PDF is paginated, charts render, the footer and disclaimer are present, and the name is not stored anywhere.
- [ ] All Records: filter each type, multi-select, delete, and confirm the charts update.
- [ ] Delete all data asks twice-over and leaves a usable seeded catalog.

## Health Connect

- [ ] Without Health Connect installed, the screen explains and offers the store link.
- [ ] Grant partial permission (weight only): import succeeds and fills only weight.
- [ ] Deny permission: the screen says so and the rest of the app is unaffected.
- [ ] A manually entered value is not overwritten by an import.
- [ ] Auto-import toggle survives a restart and respects the six-hour interval.

## Robustness

- [ ] Airplane mode throughout: every feature behaves identically.
- [ ] Force-stop and reopen mid-edit: no data loss or crash.
- [ ] Rotate on every screen; state is preserved.
- [ ] Maximum font size: no clipped labels on the dashboard, levels, results or settings.
- [ ] TalkBack: the dashboard, shot form, calendar and charts are all navigable and announce sensibly.
- [ ] `aapt2 dump permissions` on the release APK shows no `INTERNET`.


## Regressions found by running the app (keep these checks)

Three defects got through unit tests and lint because none of them is reachable from a JVM test.
They are listed here as explicit manual checks.

### 1. Settings navigated to every sub-screen at once

`SettingsRow` declared `onClick` *before* a `trailing: @Composable () -> Unit` slot, so every
`SettingsRow(...) { nav.go(...) }` handed its lambda to `trailing`, which Compose then **invoked
during composition**. Opening Settings pushed all twelve sub-screens onto the back stack.

Because each tab switch also saves the popped entry's state, the back stack grew without bound and
`onSaveInstanceState` passed the 1 MB Binder limit: the app then died with
`TransactionTooLargeException` the moment it was backgrounded, including when the file picker
opened, which is why restoring a backup appeared to "do nothing".

- [ ] Open Settings. It shows the settings list, not a sub-screen.
- [ ] Tap a row. It opens that row's screen, and Back returns straight to Settings.
- [ ] Switch between all five tabs ten times, press Home, then reopen. No crash.
- [ ] After any amount of navigation, `adb logcat -b crash` has no `TransactionTooLargeException`.

**If a new @Composable slot is added to `SettingsRow`, it must go above `onClick`.**

### 2. Opening and saving a day destroyed values over 999

The day editor seeded its fields with the display formatter, which groups thousands ("1,368"), and
`parseDecimal` reads a comma as a decimal point. Opening a day with 1,368 kcal and saving it without
touching anything stored 1.368.

### 3. Whole numbers lost their trailing zeros

The same seeding used a helper that trimmed trailing zeros unconditionally, so 100 g of protein was
written into the field as "1" and saved back as 1 g.

- [ ] Record a day with 1,368 kcal, 100 g protein, 2,000 ml water.
- [ ] Reopen it: the fields read 1368, 100 and the water in your unit, not 1.368 or 1.
- [ ] Press Save without editing anything, reopen, and confirm every value is unchanged.

`Validators.plainNumber` formats numbers for editable fields and `Validators.parseDecimal` reads
them back; `ValidatorsTest` asserts the round trip. **Never seed a text field with `Format.number`.**

### 4. Long screen titles were cut off

`ScreenScaffold` used a large top app bar, whose 28sp title could not fit "Wednesday, December 23,
2026" on one line: it showed as "Wednesday, December 23, 20…". It now uses a medium top app bar,
whose 24sp title fits on one line in a shorter header.

- [ ] Open a day entry. The full date is visible, on one line, at the top.
- [ ] Scroll down. The bar collapses to a single row with the icons clear of the title.
- [ ] Check a long medication name on the medication editor; it should fit or ellipsise cleanly.

## Capturing screenshots

```sh
# A Pixel 6 AVD; any API 26+ image works.
avdmanager create avd -n jections_test -k "system-images;android-34;google_apis;arm64-v8a" -d pixel_6
emulator -avd jections_test -no-window -no-snapshot -gpu swiftshader_indirect &
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
```

Seed synthetic data rather than importing anyone's real export, then
`adb -s emulator-5554 exec-out screencap -p > docs/screenshots/NN-name.png`.

Turn the status bar's notification icons off first, or they end up in the
documentation. A location pin borrowed from whatever else is running looks, on
an app whose whole claim is that it never asks for location, exactly like the
thing being denied:

```sh
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
# ... capture ...
adb shell am broadcast -a com.android.systemui.demo -e command exit
```

One UI honours the notification command but ignores the clock and battery
overrides, so expect the real time and charge to show. The emulator honours all
of them, which is one reason the published set comes from there.

Capture the whole set on one device in one pass. Every published screenshot is
1080x2400 and the README renders them all at a single width, so a file from a
different device is visible as an odd one out even when nothing about its
content is wrong. Check for accidental duplicates before committing: a swipe
on a screen that has already bottomed out captures the same pixels twice, and
four such pairs reached the repository once:

```sh
for f in docs/screenshots/*.png; do md5 -q "$f"; done | sort | uniq -d
```
