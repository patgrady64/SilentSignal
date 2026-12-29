# SilentSignal 2.2 validation

- Pro debug APK built successfully in the available offline validation copy (AGP
  9.3.0, Gradle 9.5.0, Kotlin 2.4.10, SDK 37.1, target SDK 36, JDK 21).
  The original project toolchain, package ID and Pro flag are retained; version 2.2
  uses versionCode 11.
- 24 standalone note-policy checks passed: active versus disabled notification
  eligibility, separate IDs, ordinary and snoozed due times, timer states,
  early-disable prompts, featured note selection, and notes-only edits preserving all
  schedule fields. All 43 prior standalone scheduling, reorder, weekday, slot-limit,
  timer, widget, snooze and vibration checks passed as well (67 total).
- Added AlarmNotePolicyTest.kt covering notification scheduling selection, early
  prompts, featured notes and preserving alarm/timer state when editing notes.
- No Android emulator or physical phone was available, so notification delivery,
  lock-screen visibility, tap routing, keyboard behavior, and real alarm/snooze
  interactions require the device checklist in README.md. The original precise
  Gradle dependency versions were unavailable in the cached toolchain.
