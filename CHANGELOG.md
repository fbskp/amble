# Changelog

## Android: frozen

Development of the Android app is paused at version 1.2 (December 2026). Only the iOS app gets new features for now.
Everything added to iOS after that point goes into the list below, so it can be brought over later if wanted.

### Missing on Android

- **Choosable app icon** with the companion on it (iOS: Settings > App icon). Android would need one launcher
  `activity-alias` per icon.
- **Journeys:** a fourth tab with a card per trail (Harzer Hexen-Stieg, Malerweg, Alta Via 1), each with a map of the route. While a
  journey is on, the walk screen shows its landscape instead of the belt, and every station
  reached gives a postcard. Android ignores `journeys` in progress files and does not keep it, so journeys do not
  survive the way through Android and back to a new iPhone.
  The ten places of the Harzer Hexen-Stieg are drawn after their real models (St. Aegidien in Osterode, the Brocken
  railway, the Rübeland caves, the Bode gorge at Thale with its cable car, and more), with depth, haze, seasons and a
  cast shadow under the companion. The other two trails still show simple stand-ins.

- **Outdoor walks:** walking and hiking workouts that the Watch or other apps saved to Apple Health can count like
  pad walks, from a chosen date. Android has no such setting; it imports them from a progress file as ordinary walks.

- **Weekly goals count active days** (days with at least one walk, 1 to 7) instead of walks, and so do the awards
  Three-Toed, Regular Visitor, Tree Dweller and Old Growth. Android still counts walks. The progress file keeps the field name `goalWalks`, so each app reads the number in its own sense.

Progress files stay compatible: Android skips achievements and companions it does not know.

## Next (iOS)

- The page of a journey is divided into three parts: Route, Postcards and Ahead.
- Outdoor walks: walking and hiking workouts that your Apple Watch or another app saved to Apple Health can count like
  walks on the pad, from a date you choose (Settings > Outdoor walks, off by default).
- Changed: the weekly goal counts active days instead of walks, so several short walks on one day no longer fill it. The same
  goes for Three-Toed (3 days in one week), Regular Visitor, Tree Dweller and Old Growth (10, 50 and 100 days). Streaks are worked out again under the new rule; awards already earned stay.
- Fixed: the read-outs on the walk screen (steps, distance, time, energy) were drawn smaller than intended on every iPhone, not only on small ones.

## 1.2

### iOS and Android

- The daily reminder no longer arrives while a walk is in progress.
- Speed changes with + and - are sent once the taps stop, so the pad beeps once instead of at every 0.1 step.

### iOS

- Every tab has the settings gear at the top left.
- Pictures, buttons and cards on all tabs end on the same line as the tab bar. On small iPhones the four read-outs share one row.
- The app icon can be changed; each companion you have earned comes with its own icon.
- Journeys, on a tab of their own: start the Harzer Hexen-Stieg (more trails follow), see it on a map, and the belt on the walk screen gives way to its landscape,
  also for walks timed by hand.
  Each station gives a postcard. Only walks made while the journey is on count.

### Android

- Fixed: the goal rings, in the app and in the widget, were drawn so faintly that they had hardly any colour.
- Fixed: an empty grey bar under "Health Connect" in Settings once access was allowed.
- Fixed: "Disconnect automatically" did not let go of the pad when Android had started the app without a screen
  (reminder, widget, reboot), or when the pad stopped sending data. Not yet tried with a real pad.
