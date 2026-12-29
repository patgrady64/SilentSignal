# SilentSignal 2.3 validation

- Pro debug APK built successfully in the offline Android validation copy (AGP
  9.3.0, Gradle 9.5.0, Kotlin 2.4.10, SDK 37.1, target SDK 36, JDK 21).
  Delivered source retains the original project toolchain and application ID;
  version 2.3 uses versionCode 12.
- Executed 80 standalone logic checks against the compiled Android app classes:
  26 scheduling, slots, snooze, timer, widget and vibration; 17 custom-order and
  weekday; 37 note-policy checks (including 13 new deletion/revision checks).
- Added JUnit cases for recurring and timer state preservation, legacy notes,
  per-alarm identity, queued snapshot identity, and edits after deletion.
- No physical phone or emulator was available. Clipboard, confirmation, activity
  recreation, status-bar notifications and actual vibration delivery still need
  the device checks in README.md. The original precise Gradle dependency versions
  were not available in the offline validation toolchain.
