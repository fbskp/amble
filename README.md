<p align="center">
  <img src="docs/icon.png" alt="Amble app icon" width="128">
</p>

# Amble

A calm iPhone companion for Bluetooth walking pads. Amble connects to a pad over the standard Bluetooth
fitness machine profile (FTMS), shows your walk live, controls the belt, and saves each walk to Apple Health,
which the pad vendor's own app did not do.

**[Get Amble on the App Store](https://apps.apple.com/app/id6831060912)** (iPhone, iOS 18 or later), free.
New versions are tested first in the [public beta on TestFlight](https://testflight.apple.com/join/FdvrnEd4).

<p align="center">
  <img src="docs/screenshots/walk.png" alt="Walking screen with the sloth on the belt, showing speed, steps, distance, time and energy" width="190">
  <img src="docs/screenshots/goals.png" alt="Goals screen with weekly progress rings, a streak and a chart of minutes per week" width="190">
  <img src="docs/screenshots/walk-detail.png" alt="A past walk with its speed curve, time, distance, steps and energy" width="190">
  <img src="docs/screenshots/awards.png" alt="Awards screen with companions and sloth-themed achievements" width="190">
</p>

Amble is a personal project. It is **not affiliated with** Sportstech, FITHOME or the pad's "WalkMate" brand.

> **Safety.** Amble controls a physical machine. It has only been verified with the Sportstech WalkMate; other pads
> may behave unexpectedly, for example by changing the speed on its own. Stay close, keep the belt clear when you
> start, and know how to stop the pad without the app (remote or power switch). Use it at your own risk.

## Features

- Live speed, distance, time and energy; steps are estimated (the pad reports none), see below
- Start, stop, pause and resume; speed in 0.1 km/h steps, quick speeds by tapping the speed
- Device picker that remembers the last pad and reconnects by itself, also in the background
- Optional automatic disconnect for a pad used by several iPhones: Amble lets go of an idle pad in the background so another phone can connect
- Each walk is saved to Apple Health as an indoor walking workout (distance, energy, estimated steps, pauses);
  walks wait in a queue while the phone is locked and are saved on unlock
- Live Activity on the lock screen and in the Dynamic Island, showing speed, distance and time
- Walk history with each walk's numbers and a speed curve (saved to Health minute by minute)
- Optionally, outdoor walks from Apple Health (Apple Watch or other apps) count too, from a date you choose
- Weekly goals (active days and minutes), progress rings, streaks, a lifetime distance counter, and 25 sloth-themed achievements,
  all computed from the walks in Health, so there is no separate database
- An animated sloth that sleeps, wakes up and walks at the pace of the belt; a snail, tortoise, koala, capybara and penguin
  join as you walk further, and the companion sometimes says something in a speech bubble
- Share a finished walk as a picture with its numbers, or as plain text
- Optional daily reminder, scheduled on the phone only (no server, no account)
- Step length from Apple Health, from your height, or entered by hand
- Metric or imperial units (km/h or mph), by region or set by hand; the pad itself stays in km/h
- Home screen widget (small and medium) with this week's progress
- Demo mode with a simulated pad; demo walks are not saved

## Android

**Android development is paused** at version 1.2; new features go to the iPhone app only. What Android is missing is
listed in [CHANGELOG.md](CHANGELOG.md).

`Android/` holds a native Android port (Kotlin, Jetpack Compose, Material 3) that behaves like the iPhone app:
same pad control, step estimate, goals, achievements and companions, in English and German. Differences that
follow from the platform: walks are kept in the app itself and written to Health Connect when allowed (Android has
no Apple Health to read them back from), and the Live Activity is an ongoing notification with a pause button plus
a home screen widget with the weekly rings.

Build it with JDK 17 and the Android SDK (platform 36):

```bash
cd Android
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # the Kotlin ports of the AmbleCore tests
```

Demo mode (in the pad picker) works on the emulator; Bluetooth needs a real phone. The English text is the key of
every string: `Android/tools/gen_strings.py` generates the Android string resources from the iOS String Catalog.

## Moving progress between phones

Settings > Your data (in both apps) exports your walks, achievements, companions, goals, step length and units as
one JSON file and imports such a file again, from either platform. Import only adds: walks are matched by their
start time to the second, so importing twice, or a file that overlaps what the phone already has, changes nothing.
Outdoor walks are marked `isOutdoor` in the file; the iPhone app does not import them, because they stay in Apple Health
under whoever recorded them.
Imported achievements are not celebrated. "Export walks as CSV" writes one line per walk for a spreadsheet; it cannot
be imported.

The file (`"format": "amble-export"`, `"version": 1`) holds `settings`, `achievements` (id to ISO 8601 date),
`companions` and `walks`. Walks carry distance in metres, energy in kcal, steps, optional `pauses` and per-minute
`segments`. All dates are ISO 8601 in UTC with milliseconds. A step length that came from Apple Health is exported as
`strideCm` and imported as a manual step length.

## Languages

English and German. Texts live in String Catalogs (`Amble/Amble/Localizable.xcstrings`,
`Amble/AmbleWidgets/Localizable.xcstrings`, and `Amble/Amble/InfoPlist.xcstrings` for the permission prompts).
Open a catalog in Xcode to add or edit a language; new strings in the code appear there after a build.
Achievement names are in `Amble/Amble/AchievementText.swift`. The compatibility report that the app copies is
always English, so reports are easy to read for everyone.

## Requirements

- A Mac with Xcode 27 or later and [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`)
- An iPhone running iOS 18 or later. Bluetooth does not work in the simulator; demo mode (in the pad picker) does.
- An Apple ID for signing. A free one works, but apps signed with it stop launching after 7 days; press ⌘R in
  Xcode again to renew. Sharing the app with others needs a paid Apple Developer account (TestFlight).
- A walking pad that supports FTMS (see below)

## Build and run

1. Edit `Amble/project.yml`: set `DEVELOPMENT_TEAM` to your team ID and change the bundle identifiers
   (`org.biskup.amble` and `org.biskup.amble.widgets`) to ones you own. Also change the App Group
   `group.org.biskup.amble`, which appears twice in `Amble/project.yml` and once in `Amble/Shared/GoalsSnapshot.swift`;
   an App Group belongs to one team, so signing fails otherwise.
2. Generate the Xcode project (it is not checked in):

   ```bash
   cd Amble
   xcodegen generate
   open Amble.xcodeproj
   ```

3. Select your iPhone and press ⌘R. On first run, enable Developer Mode on the phone and trust your developer
   profile (Settings > General > VPN & Device Management).

After adding or removing source files, run `xcodegen generate` again.

## Tests

The protocol and the goal/achievement rules live in a Swift package that runs on the Mac:

```bash
cd AmbleCore
swift test
```

The protocol tests use byte captures from a real pad.

## Repository layout

| Path | What it is |
|---|---|
| `Amble/` | The iOS app (SwiftUI) and its Live Activity widget extension, generated from `project.yml` |
| `Amble/Amble/` | App sources: `PadConnection` (Bluetooth and belt control), `HealthQueue` and `HealthWriter` (saving walks), `WalkActivityController` (Live Activity), views, stores |
| `Amble/AmbleWidgets/` | Live Activity (lock screen and Dynamic Island) |
| `Amble/Shared/` | Code used by both: theme, sloth artwork, Live Activity state |
| `AmbleCore/` | Pure Swift package: FTMS parsing and commands, step estimate, walk recording (`WalkRecorder`), weekly progress, achievements, with tests |
| `Android/` | The Android app (Compose), with `core/` (Kotlin ports of `AmbleCore`), `data/`, `ble/`, `service/`, `ui/`, `widget/` |
| `tools/probe/` | Mac command-line tool used to reverse-engineer the pad |

## How steps are estimated

The pad reports no steps, and walking is not one fixed stride: the slower you walk, the shorter and the more frequent
your steps are. `StepModel` in `AmbleCore` uses the usual linear relation between walking speed and cadence
(about +13 steps per minute for each extra km/h, an average from gait studies) and anchors it to your step length at a
normal pace (4.7 km/h), from Apple Health, your height or your own entry. `StepCounter` adds up steps whenever the
pad's distance grows, using the speed at that moment, so speed changes during a walk are followed. For a 1.73 m adult
the model gives about 74 steps per minute at 2 km/h and about 100 at 4 km/h. Counts stay approximate.

## How Amble talks to the pad

The pad exposes the standard FTMS service (`0x1826`), so no vendor protocol is needed:

| Characteristic | Use |
|---|---|
| `2ACD` Treadmill Data | about 2 notifications per second: speed (0.01 km/h), total distance (m), energy, elapsed time |
| `2AD9` Control Point | write: request control `00`, start / resume `07`, stop `08 01`, pause `08 02`, set speed `02 <u16 LE, 0.01 km/h>`; replies as indications `80 <opcode> 01` |
| `2AD3` Training Status | `01` idle, `0e` starting (about 3.5 s countdown), `0d` running, `0f` stopping |
| `2ADA` Machine Status | `04` started, `02 01` stopped, `02 02` paused |
| `2AD4` Supported Speed Range | 1.0 to 6.0 km/h in 0.1 steps |

Things that are not obvious, all verified on the pad:

- The pad does not announce its state on connect, so Amble reads the training status once when it connects.
- A pause also reports "idle". It is told apart from a stop by the machine status (`02 02`).
- The pad's counters persist between sessions, so Amble measures every walk from its own baseline.
- The pad takes one Bluetooth connection at a time: close the vendor app (and Amble) before using another tool.

### Other pads

Any pad with FTMS Treadmill Data and a control point should work in principle. The pad does not have to
advertise the service; Amble checks after connecting and refuses devices without it. To find out what a pad
supports, use the probe tool below. Quirks such as a vendor "unlock" step before commands are accepted
exist on some pads; this one needs none.

Amble has been verified with one pad model. See [COMPATIBILITY.md](COMPATIBILITY.md) for the list and for how
to report yours (Settings > Pad compatibility > Copy report). Without a pad, the pad picker offers a demo mode
with a simulated pad; demo walks are not saved to Health.

## The Mac probe tool

`tools/probe` scans, connects, dumps every service, and logs notifications. Build and run it:

```bash
cd tools/probe
swiftc -O probe.swift -o probe -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker Info.plist
./probe scan 15                       # list nearby devices
./probe connect <name> 30             # read-only: dump services, log data for 30 s
./probe ctl <name> req start wait=8 pause wait=8 start wait=8 stop   # sends commands
```

`scan` and `connect` never write. **`ctl` sends commands to the pad and the belt will move**: keep it clear,
and Ctrl-C sends a stop. Your terminal asks for Bluetooth permission the first time.

## Design notes

- **Steps are estimated** as distance divided by step length, because the pad reports none. The step length
  comes from Health, your height (41% of it) or manual entry. It is shorter at slow belt speeds, so expect
  approximate numbers. A time-based calibration is on the backlog.
- **History comes from Health**, not from a private database. Amble reads back the workouts it wrote (and outdoor
  walking workouts from others, if you turn that on). Only the
  dates of earned achievements and the goals are stored on the phone.
- **Live Activities** cannot animate continuously and can only be started while the app is in the foreground;
  updates and the buttons work in the background.

## License

[MIT](LICENSE).

The route lines in [`Amble/Amble/Routes.json`](Amble/Amble/Routes.json) are the exception: they are simplified from
[OpenStreetMap](https://www.openstreetmap.org/copyright) data, © OpenStreetMap contributors, and are available under the
[Open Database License (ODbL)](https://opendatacommons.org/licenses/odbl/1-0/).

Privacy: Amble collects nothing and sends nothing; see [PRIVACY.md](PRIVACY.md) ([Deutsch](PRIVACY.de.md)).
