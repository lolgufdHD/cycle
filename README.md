# Luteal

A menstrual cycle tracker for Android, built around one rule: what you recorded
and what the app calculated are never presented as the same thing.

Recorded observations are labelled as recorded. Predictions are labelled as
estimates, shown as a range rather than a confident date, and the app says what
the range was derived from. Luteal makes no diagnosis.

The app is in English. It works entirely offline by default, with optional
end-to-end encrypted sync and partner sharing (Duo).

## Features

### Getting started

Onboarding asks how the app will be used, then two optional questions:

- **Role:** personal tracking, or Duo partner (following someone who shares
  with you). The role can be changed later in Settings.
- **Areas of focus:** PMS, PMDD, endometriosis, PCOS, perimenopause, thyroid.
  Timing-related contexts (PCOS, perimenopause, thyroid) widen the estimate
  range; the others only adapt the symptom list. Neither is a diagnosis.
- **Age range:** used only to adjust how wide estimates are.

### Today

- **Countdown ring.** Day 1 is the start of the last period; the ring counts
  down to the next one and is tinted with what will probably happen on each
  day (period, follicular, around ovulation, luteal), with a legend. Logged
  flow is drawn on the ring.
  - The ring length comes from your own recorded cycles. Until one cycle is
    complete, a typical 28-day cycle is used and labelled as such.
  - With pill tracking on, the ring is one pack long (active + pause days),
    counts down to the next pill break and says when the withdrawal bleed is
    likely.
  - A late period is reported as "N days later than expected" instead of the
    ring wrapping around.
- **Today's observations** with a shortcut to edit them, a **Log period start**
  button, and, with pill tracking on, a card to mark today's pill as taken.
- **Tip of the day** for the likely phase, filtered by your focus areas and
  recent symptoms; a sourced cycle fact when the phase cannot be determined.
- **Next period:** the estimated range, what it is based on, and a way to add
  past cycle starts. On the pill this shows the next pill break instead.
- **Your cycles at a glance** once two cycles are recorded.
- **Period starts from logged flow.** Logging light, medium or heavy flow at
  least 14 days after the last start begins a new cycle automatically.
  Spotting never starts a cycle.

### Logging a day

- Flow (none, spotting, light, medium, heavy), pain, mood and energy (1–5).
- Symptoms in three groups (pain, body and digestion, mood and energy), adapted
  to your focus areas, including urinary tract infection, and private notes.
- Biomarkers: basal body temperature (°C or °F) with disturbances, cervical
  fluid, and LH and hCG test results.

### Journal

The Journal is a calendar.

- Months scroll vertically from your earliest record to a year ahead; the month
  toolbar and weekday row stay pinned, and a picker jumps to any month.
- A bar under each day marks period days, darker for heavier flow. Future
  periods are outlined as estimates. Pill days carry a pill icon.
- On the pill, the expected bleed is the pause of each pack, not a window
  derived from past cycles.
- Tapping a day shows what was recorded and lets you edit it, mark the pill,
  or move or delete a cycle start.
- **Medical consultation report:** a summary of cycles, flow, pain and symptoms
  for the last 3, 6 or 12 cycles or all history, as printable PDF or HTML, with
  or without private notes.

### Duo (optional, needs sync)

A tracker can pair with a partner and choose, field by field, what the partner
may see. Pairing uses a link that carries the encryption key, so the server
never has it. Everything is composed and encrypted on the tracker's device; a
field that is not granted is never sent.

What can be shared:

- Cycle day, estimated next period, mood and energy.
- Pill pack status, with an optional partner-side pill reminder and a
  "pill taken" alert.
- **Cycle countdown:** the same ring as on Today. The partner's device keeps
  the day count moving between updates and rolls a pill pack forward on its own.
- **Shared journal:** flow, estimate, mood/energy and pill days for the last 3,
  6 or 12 months, shown read-only in the partner's Journal calendar.

Private notes, symptoms, pain and biomarkers are never shared.

**Updates.** The tracker's device publishes right after every relevant change
(a pill marked, an entry saved, a cycle edited, sharing changed). While the
partner's app is open, it picks changes up within seconds; in the background
it checks every 15 minutes. See
[docs/architecture/DUO_REALTIME.md](docs/architecture/DUO_REALTIME.md),
including the server endpoint that would make updates instant.

### Partner role

Choosing "Duo partner" in Settings tailors the app to following someone else:

- The Today tab is hidden; the app opens on Duo or the Journal.
- The Journal shows only the partner's shared calendar, or a pointer to Duo
  until something is shared.
- The Duo tab puts the shared cycle ring first, followed by phase guidance for
  supporting your partner and an explainer of the cycle phases.

### Reminders

All reminders are scheduled on the device.

- Daily observation reminder, skipped if today is already logged.
- Alert 1–3 days before the estimated period window, and a prompt when a cycle
  runs past it. With pill tracking on, the alert comes before the next pill
  break instead, and the late-cycle prompt is off.
- Pill reminder on active pack days. Pack schedules: 21/7, 24/4, 28 continuous
  or custom.
- Notification text is concealed by default; it can be descriptive or custom.

### Home-screen widgets

- **Luteal · My cycle:** recorded cycle day and estimated range; with pill
  tracking on, the next pill break (or the day of the current one).
- **Luteal · Duo:** only what is shared in your Duo.

Both start concealed and have a privacy control. See
[docs/product/HOME_SCREEN_WIDGETS.md](docs/product/HOME_SCREEN_WIDGETS.md).

### Settings

- Role (personal tracking or Duo partner) and the screen the app opens on.
- Focus areas, age range, temperature unit.
- App lock with PIN and biometrics, auto-lock timeout, and masking in recent
  apps (blocks screenshots).
- Export and import a JSON backup (merge or replace), and erase all local data.
- **Import from Clue:** reads Clue's data export (the password-protected ZIP,
  or its `measurements.json`). Periods, spotting, pain, urinary tract
  infections, pill days and the pill schedule are imported; cycle starts are
  derived from the flow. A preview shows what will change and what has no
  matching field, and lets you choose whether Luteal's or Clue's data wins on
  days that have both. The password is used only to open the file. Account
  details in the export (e-mail, devices, advertising IDs) are never read.
- Sync: online mode, recovery code, and the server address (official or
  self-hosted).

## Privacy

- Tracking data lives in a local Room database. Nothing leaves the device until
  sync is explicitly enabled - `SyncMode` defaults to `OFFLINE_LOCAL`.
- Android cloud backup is disabled for the app's data (`allowBackup=false`).
- Home-screen widgets start concealed and never show private notes or detailed
  observations. Revealing a widget sends its visible content to the launcher,
  which may retain previews or screenshots outside Luteal's control.
- No advertising, no analytics, no Google Play Services, no Firebase.
- Crash reporting is ACRA with a consent dialog: nothing is sent unless the user
  reads it and chooses to send. Tracking data is not included.
- When sync is on, records are encrypted on this device before upload. New
  accounts create their recovery code on the device and never send it, so the
  server operator cannot read the data. Older accounts, whose code the server
  issued, can upgrade to this in Settings. See
  [docs/architecture/E2EE_DESIGN.md](docs/architecture/E2EE_DESIGN.md).

## Building

Requires JDK 21 and the Android SDK (compileSdk 37, minSdk 26).

```sh
./gradlew assembleDebug          # debug build
./gradlew testDebugUnitTest      # unit tests
./gradlew assembleRelease        # release build
```

The debug build is labelled "Luteal Dev" but keeps the application ID
`fr.luteal.app`, so it installs next to the side-by-side release APKs from
GitHub, not next to a regular `fr.luteal.app` install. A plain clone builds with no other checkout present: the
folicular API contract is vendored under [`contract/`](contract/README.md).

Release signing reads `keystore.properties` at the repository root - copy
`keystore.properties.example` and fill it in. Without that file the release
build is left unsigned rather than falling back to the debug key.

### Side-by-side build

`-Pluteal.sideBySide=true` builds with the application ID
`fr.luteal.app.custom` and the launcher label "Luteal Custom", so it installs
next to the regular `fr.luteal.app` instead of replacing it. Default builds,
including F-Droid's, are unaffected.

```sh
./gradlew assembleRelease -Pluteal.sideBySide=true
```

### Releases

Pushing a tag `v<versionName>` runs `.github/workflows/release.yml`, which
checks the store metadata, builds a signed side-by-side APK and attaches it to
a GitHub release. There is no separate CI build on pushes, so run the unit
tests locally before tagging. Then:

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`. The tag must
   match `versionName` exactly (`v2.1.4` for `"2.1.4"`).
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, at most
   500 bytes.

```sh
git tag v2.1.4
git push origin v2.1.4
```

The workflow needs the secrets `RELEASE_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
`KEY_ALIAS` and `KEY_PASSWORD`.

## Layout

| Path | Contents |
| --- | --- |
| `app/src/main/java/fr/luteal/app` | Screens, navigation, view models, widgets, notifications, DI wiring |
| `app/src/main/java/fr/luteal/core` | Domain model, Room storage, sync, crypto, reports |
| `contract/` | Vendored folicular OpenAPI spec and conformance fixtures |
| `docs/architecture` | Sync boundary, E2EE design, backend integration, Duo updates |
| `docs/product` | Feature research, roadmap, and widget behavior |
| `docs/research` | Cycle research notes and source register |
| `fastlane/` | F-Droid listing metadata |
| `scripts/` | Release checks for strings and store metadata |

## Backend

Sync and Duo talk to [folicular](https://github.com/JoeriKaiser/folicular), a Go
service. It is optional: the app is fully usable without it. The server address
defaults to the official Luteal service (`BuildConfig.SYNC_BASE_URL`) and can be
pointed to any self-hosted folicular instance in Settings.

## Licence

GNU General Public License v3.0 or later. See [LICENSE](LICENSE).

Luteal is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version. It is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
PARTICULAR PURPOSE. See the GNU General Public License for more details.
