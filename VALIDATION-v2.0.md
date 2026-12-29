# SilentSignal 2.0 validation

## Completed

- The supplied project was version 1.5 (version code 8); this update is 2.0 (code 9).
- Free and Pro debug APKs assembled successfully in a separate validation copy using cached
  AGP 9.3.0, Gradle 9.5.0, Kotlin 2.4.10, Compose BOM 2026.09.00,
  Android SDK 37.1, target SDK 36, and JDK 21. The Pro generated BuildConfig contained
  PRO_ENABLED = true. The default free configuration uses false.
- The delivered source preserves the input project's original Gradle wrapper, AGP,
  Kotlin/AndroidX versions, compile/target SDK, and package identity. Those precise
  dependencies were unavailable in this offline validation environment.
- A standalone JVM harness against the compiled application classes passed 26 checks:
  free/Pro capacity, calendar recurrence, automatic arming and preservation of notes,
  snooze limits/disabled/unlimited policies, timer independence and paused countdowns,
  widget alarm and snooze selection, alarm countdown and chronometer formatting,
  and original vibration patterns/waveform duration.
- Added SavedSignalTest.kt and LegacyMigrationTest.kt. The first covers policy,
  recurrence, timers and widget selection; the second covers existing-alarm and
  singleton-timer migration using isolated test preferences.

## Not verified on hardware

No emulator or physical phone was available. The Android instrumentation migration
test, actual alarm delivery while locked/asleep, notification handling, widget refreshes,
vibration, and in-place signed installation need to be tested on the user's phone
using the device regression checklist in README.md. Do not rely on an alarm until
you have tested Android's delivery permissions and the physical vibration.

The Pro flag is a build edition, not a purchase or secure paid entitlement integration.
There is no connection to a Play Console product or billing account in the supplied project.
