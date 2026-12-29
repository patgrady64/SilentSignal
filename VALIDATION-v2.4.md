# SilentSignal 2.4 validation

- Pro debug APK built successfully in the offline Android validation copy (AGP
  9.3.0, Gradle 9.5.0, Kotlin 2.4.10, SDK 37.1, target SDK 36, JDK 21).
  Delivered source retains the original project toolchain and application ID;
  version 2.4 uses versionCode 13.
- 101 standalone logic checks passed against compiled Android app classes:
  80 prior checks and 21 new independent notification countdown checks, covering
  alarms, timers, recurring occurrences, snoozes, clock shifts, overdue triggers,
  paused/disabled items, legacy deadlines and note edits/deletion.
- Added ScheduledCountdownTest.kt with corresponding JUnit regression tests.
- Native RemoteViews Chronometer in collapsed and expanded views, no new
  permissions, services, or periodic notification jobs. Note tap routing, privacy,
  notification IDs and conditional cancellation are unchanged.
- No physical phone/emulator was available. Actual shade layout, live ticking,
  notification display on different Android versions and OEMs, screen-reader
  behavior, and real alarm delivery require the README device checks. Original
  exact Gradle dependency versions were unavailable in the offline toolchain.
