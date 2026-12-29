# SilentSignal 2.1 validation

- Pro debug APK assembled successfully in the available offline validation copy:
  AGP 9.3.0, Gradle 9.5.0, Kotlin 2.4.10, SDK 37.1, target SDK 36, JDK 21.
  The shipped patch retains the v2.0 project's original dependency/SDK configuration,
  package identity, and Gradle Pro flag; it increments versionCode to 10.
- 17 standalone ordering/weekday checks passed, covering movement in either direction,
  drag thresholds for differently sized cards, missing/deleted/new IDs, preservation
  of custom order across record changes, the two weekday rows, and Calendar bit mapping.
- All 26 prior standalone regression checks passed for scheduling, the Free/Pro limit,
  snooze policy, timers, widgets and vibration waveforms.
- Added standard AlarmOrderTest and isolated Android AlarmOrderPersistenceTest.
  The instrumentation test verifies display reordering does not change stored
  alarm deadlines, repeat masks, or timer elapsed deadlines.
- No physical Android phone or emulator is available here; the actual drag gesture,
  edge auto-scroll, accessibility actions, layout on narrow devices, and isolated
  on-device persistence test still require testing. The README includes a checklist.
- The exact original Gradle dependency versions remain unavailable in the build cache.
