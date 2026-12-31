# SilentSignal
Vibration-first alarms and timers by PGDevHouse.

## Version 2.6.4 — Do Not Disturb warning

The main screen warns when Do Not Disturb could block alerts and links to its settings.

## Version 2.6.1 — Alarm vibration for Pro note reminders

Note reminders use your alarm **Vibration pattern**, **Pulse length** and **Maximum alert duration** (1–300 seconds). The app reads these settings when the reminder arrives. Existing reminders pick up the change automatically.

- Tap **Stop vibration** to silence the phone and keep the reminder. Open the notification to read the note, choose **Remind me again** or **Mark done**. Swiping away a dismissible notification also stops its vibration. Unfinished reminders stay in **Notes → Reminders**.
- Reminders due together share a vibration and each gets a private notification. An active alarm or timer takes priority. Reminder vibration never starts emergency audio or automatic snoozing.
- To test, choose a distinctive pattern and a 10-second maximum. Set a reminder two minutes ahead and lock the phone. Check the duration, then repeat and tap **Stop vibration** before it ends. Confirm the note remains and can be rescheduled. Try a timer during the reminder and verify that opening the note leaves the timer alert running.

## Version 2.6.0 — Note reminders in Pro

Tap **Remind me** while reading an alarm, timer, dismissed alert, quick note or History entry. Choose the date and time, then tap **Set reminder**. In an alarm or timer editor, choose **Use this time** and save the item. Discarding the draft also discards the proposed time.

- The notification vibrates by default and keeps the note text private. Tap it to read the saved version, then choose **Remind me again** or **Mark done**. Closing the reader or swiping the notification leaves the reminder under **Notes → Reminders**.
- Each saved version has one reminder. Setting another time replaces the previous one for that version. Editing a note or deleting an alarm moves the old version and its reminder to History. Permanently deleting a saved copy cancels its reminder. Marking a reminder done keeps the note.
- Reminders are independent of countdown notifications, alarm slots, widgets, alarms, snoozes and emergency audio. Free keeps its existing notes and History features. Build Pro with `bash ./gradlew -PsilentSignalPro=true :app:testDebugUnitTest :app:assembleDebug`.
- Allow **Alarms & reminders**, app notifications and the **Note reminders** channel. If access is blocked, return to the app after restoring it. The app checks for overdue reminders on reopening and after a restart. Android power limits or notification settings can delay or silence delivery. The date and time are converted to a fixed instant when saved. Traveling to another time zone changes the displayed local time.

### Device checks for 2.6.0

1. Use a Pro test device. Set a reminder two minutes ahead, change the alarm note, turn off the alarm and lock the phone. Verify a private notification opens the original text. Reschedule it twice, then mark it done and verify both note versions remain.
2. Schedule a timer note and an archived note for the same minute. Verify separate notifications and confirm the running timer is unchanged. Swipe one away and open **Notes → Reminders**. Check **Change reminder**, **Cancel reminder** and permanent deletion of one history copy.
3. Try a past time, discard a new draft, reboot before delivery and test a blocked notification channel. Restore access and reopen the app. Check for one notification for each overdue reminder. Verify that the Free edition hides reminders and still supports ordinary notes, History and three saved slots.

## Version 2.5.0 — Emergency audio and saved notes

**Vibration first. Sound when you need it.**

- Turn on **Emergency audio** to add a repeating beep after 1–10 snoozes. Both manual and automatic snoozes count. The first alert stays vibration-only. Sound is off by default.
- Set a default under **Settings → Snooze & emergency audio**, or edit an individual alarm or timer to override it. For a hands-free backup, turn on auto-snooze and allow at least as many snoozes as the sound threshold. Use the two-second test to check Android alarm volume.
- Open **Notes** to search current notes, or tap **+ Note** to save a thought without an alarm. Saved text stays available after dismissal. Earlier versions and notes from removed alarms appear in **History**. Restore a version to its original item or copy its text.
- Countdown timers use Android alarm-clock scheduling for screen-off delivery.

Free includes three alarm and timer slots combined. Quick notes use no slots. Android 7.0 or newer is required. Install over the existing signed Free edition to keep its data.

Do Not Disturb, alarm volume and audio routing may limit sound. Test on your own device with the screen locked before relying on a wake-up. The backup is triggered by snoozes and depends on Android delivering the alert.

### Testing this update

1. Update over an existing installation. Check alarm labels, scheduled times, notes, widget and vibration pattern. Verify emergency audio is off. Existing per-item snooze overrides keep their own settings.
2. Set a short countdown with a per-item override. Choose an automatic delay of 15 seconds, a 1-minute snooze, limit 1 and sound after 1. Lock the phone. Expect vibration on the first alert, then vibration and beeps on the next alert about 75 seconds later. Dismiss and check that sound stops. Start fresh and check it is silent again.
3. Check a manual snooze, a mix of manual and automatic snoozes, cancellation, reboot while snoozing, closely spaced alerts and a recurring alarm. The next regular occurrence starts over. With auto-snooze off, unattended alarms never advance to audio. With a low limit, check the warning and the button to raise it.
4. Save a multiline note, dismiss the alert, then edit the note twice. Check Notes → Current and History, copy and restore an earlier version, and confirm that the schedule and active snooze were preserved. Remove the alarm and confirm that History still has its text. Save a quick note, fully close the app and reopen it. Delete only one archived copy and verify the other versions remain.
5. Run the Android instrumentation tests on an isolated test device with no personal alarms. Free and personal Pro have the same package ID and different signing keys. Use separate devices for testing.

Notes stay in app data and follow the existing Android backup policy. Saving an edit or removing an alarm archives the previous nonblank text. History is retained until you explicitly delete its copies. Notes that were already erased before this upgrade cannot be recovered.


## Version 2.4 — Live notification countdowns

- Each enabled alarm, running timer, and pending snooze has its own silent
  notification with a live countdown, its name and its scheduled time.
- The countdown is shown in both the compact and expanded notification. Tap the
  notification to open that item's notes, as before. Expanding the notification
  displays a note hint; note contents stay private.
- Android SystemUI runs each countdown locally without polling, additional services,
  or periodic notification updates. Regular alarms use wall-clock deadlines; timers
  and snoozes use their saved elapsed-time deadlines. Scheduling changes, time
  changes and restores refresh the displayed deadline using the existing notification
  reconciliation.
- Turning off an alarm, pausing/resetting a timer, or cancelling its last snooze
  removes its countdown. Recurring alarms roll to their next scheduled occurrence
  when the current alarm fires. One-time notes and Pro behavior are unchanged.

### Device checks for 2.4

1. Enable two named alarms and start a timer. Open the notification shade; confirm
   each has its own name, due time and visibly ticking countdown in the compact
   and expanded views. Try both light and dark system themes.
2. Leave the app, lock/unlock the phone, and reopen the notification shade. Confirm
   countdowns remain current; tapping any notification opens the correct notes.
3. Pause/resume/reset the timer, disable/re-enable an alarm, snooze and cancel a
   snooze, and allow a recurring alarm to fire. Verify the correct countdowns
   disappear or refresh while other notifications remain intact.
4. Change clock/time zone and reboot; confirm timer/snooze duration and regular
   alarm deadlines follow the existing restore policy. Check large system text size.

## Version 2.3 — One-time-use alarm notes

- After dismissing an alarm or timer, **Copy** places the displayed note on the
  Android clipboard; **Delete** asks for confirmation, clears that note and closes
  its dismissal view. **Done** closes a note without deleting it.
- Delete clears only the matching note, not the alarm or timer. Scheduling, recurring
  days, duration, snooze settings and custom order remain unchanged. On the next use
  the notes field is blank unless a new note was added.
- The standalone note viewer (including "View notes" after an early disable) also
  has Copy and Delete. The note revision prevents an old dismissal from deleting
  a newer note, even if the same text was entered again.
- If several alarms finish, their notes are shown independently. Deleting one does
  not delete other alarms' notes. Matching archived and queued snapshots are cleared.

### Device checks for 2.3

1. Set a one-time alarm with multiline notes, dismiss it, tap Copy and paste into a
   text editor. Verify the full note is copied; Delete and confirm, then re-enable
   the same alarm and verify its notes field is blank.
2. Repeat with a recurring alarm and timer. The next scheduled alarm time, weekday
   selection, timer duration and snooze settings must remain unchanged.
3. Choose Done instead of Delete and verify notes are retained. Cancel the Delete
   confirmation and verify notes are retained.
4. Turn off a future alarm and choose View notes. Copy and Delete should work
   without rearming the alarm. Check notes notifications and Home refresh.
5. Dismiss two simultaneous alarms with different notes, delete one and check that
   the other note is preserved. Rotate with a note open and check its actions.
6. Edit a recurring alarm's note after an earlier occurrence was archived; deleting
   the earlier note must not clear the replacement note. Check lock-screen privacy.

## Version 2.2 — Notes first

- The top of Home features the nearest scheduled alarm or timer with notes (or a saved
  note if no active item has one). Every saved item has a direct **Notes** preview or
  **Add notes** button. The full-screen notes reader/editor saves notes independently
  without arming, cancelling, or rescheduling the item.
- When creating or editing an alarm or timer, the notes field is now the first field.
- When you turn off a future scheduled alarm with notes, it switches off immediately
  and asks **View notes** or **Not now**. Resetting a running timer or cancelling a
  standalone snooze with notes also offers this prompt. Reading notes never rearms it.
- Every enabled alarm, running timer, or pending snooze gets its own low-importance,
  silent notification with the scheduled time. Tap that notification to open the
  matching item's notes, or add notes if empty. Note contents are not included in the
  notification itself. Notifications use their own tag and channel, separate from
  actual full-screen vibration alerts. On an unlocked Android device the system may
  allow ongoing notifications to be dismissed; they refresh on resume or schedule changes.
- Settings > **Scheduled notes notifications** toggles these passive notifications
  independently of real alarm alerts. Android notification and exact-alarm permissions
  must be allowed. The notes screen itself works even when notifications are disabled.
- The existing post-dismiss notes screen, snooze rules, widgets, custom Home order,
  application ID and Pro flag are unchanged.

### Device checks for 2.2

1. Tap Add notes from an enabled alarm on Home. Save a multiline note; verify the time
   and enabled state are unchanged. Confirm the note preview appears at the top of Home.
2. Enable two alarms (one without notes); expand the notification shade. Verify both
   silent notifications show the right name/time, tap each, and check that the matching
   notes page opens without dismissing or rescheduling the alarm.
3. Disable a future alarm with notes; choose View notes, and then Not now on another
   alarm. Both should remain disabled and their scheduled notifications should disappear.
4. Trigger one-time/recurring alarms and timers, snooze/cancel snooze, edit/delete them
   and reboot. Confirm the matching scheduled notification updates or disappears
   independently of the active vibration alert and post-dismiss notes screen.
5. Turn off Scheduled notes notifications in Settings and confirm actual alarm alerts
   continue working. Re-enable the setting; scheduled notifications return.
6. On a locked device, verify tapping the note notification requires unlocking before
   note text is visible. Verify existing notes, saved order and Pro slots after upgrade.

## Version 2.1 — Custom home order and recurring days

- Drag the six-dot grip on any alarm or timer up or down. The card follows your finger,
  the highlighted insertion line marks its destination, and the list scrolls near the
  screen edges. Release to save the order. TalkBack also offers Move up / Move down.
- Custom order is stored separately from alarm data. Editing, enabling/disabling, firing
  and snoozing alarms or timers do not change the order or reschedule them. Existing
  items retain their v2.0 ID order until rearranged. New/duplicated items appear at the end.
- Recurring days are arranged Monday–Friday on one row and Saturday–Sunday on the next.
  Existing recurrence bit masks, selected days and alarm schedules remain compatible.
- Free/Pro behavior and the app ID are unchanged. Keep `silentSignalPro=true` in your
  local gradle.properties for Pro or build with `-PsilentSignalPro=true`.

### Device checks for 2.1

1. Create several alarms and timers with different lengths/content. Drag the first to
   last and the last to first using its grip, then drag across multiple cards near the edge.
2. Confirm normal card scrolling, editing, switches, timer controls and alarm delivery
   still work. Abort a drag (e.g. receive an alarm); verify the last saved order survives.
3. Close and reopen the app; edit, snooze, trigger, duplicate and delete items.
   Confirm custom order persists, and a newly created item appears at the bottom.
4. Edit an existing recurring alarm; verify the selected days are preserved and the
   five weekdays fit on one row. Toggle Saturday/Sunday, save, reopen and verify.
5. Install the Pro build over 2.0 using the same signing key; confirm unlimited slots,
   saved data, and both next-alarm widgets remain intact.

## Version 2.0 — Saved alarms & timers, notes, auto-snooze

- Home lists all saved, named items (alarms and countdown timers), with live countdowns,
  edit, duplicate, delete and timer start/pause/resume/reset controls.
- Free permits three saved items total; Pro permits unlimited. Both editions include all
  other functionality. Existing over-limit items are retained and remain editable/usable;
  new slots cannot be created until the free count is below three.
- Alarms may be one-time, every day, or recurring on selected weekdays. Saving an alarm
  enables it; saving a timer prepares it for Start.
- Each item has optional notes. Dismiss (including the notification Dismiss action)
  stops the alert and displays its notes until Done. Notes are not shown on snooze and
  require the device to be unlocked if the phone is locked.
- Settings > Automatic snooze: enable, after 15–300 seconds, snooze for 1–30 minutes,
  and a maximum of 0–10 automatic snoozes (0 = unlimited). The snooze interval is also
  used by the alert screen's manual Snooze button. Each item's editor can override defaults.
  While auto-snooze is eligible, its timeout determines vibration duration; otherwise
  the ordinary maximum vibration duration applies. Auto-snooze defaults to off.
- Snoozes are separately scheduled, so the next ordinary recurring alarm is preserved.
  A new normal occurrence supersedes an outstanding snooze for that same alarm.
- Existing alarm IDs, settings, widgets and APK application ID are kept. A configured
  v1.5 singleton timer automatically becomes one saved timer with its previous state.
- Both existing widgets display the next clock alarm (including a snoozed clock alarm)
  and open Home. Countdown timers have live countdowns in the app.

## Open and run

1. Back up your existing project or commit local edits. Extract this ZIP. Copy the
   source over the existing project while preserving .git, local.properties and signing files.
2. Open the project in Android Studio and sync using the existing project toolchain.
3. Select the device and Run. Install over the old app using the same signing key to keep data.
4. Allow exact alarms, notifications and full-screen alarm alerts when prompted.
5. Test locked/unlocked alarms, reminders, timers and snoozes before relying on them.

## Free and Pro builds

The default build is Free. Pro is a compile-time edition flag, not a billing integration.
To generate an unlimited-slot test build, use `./gradlew :app:assembleDebug -PsilentSignalPro=true`.
Use `./gradlew :app:assembleDebug` for Free. Both use the same app ID; the same signing key is
necessary for an in-place upgrade. To publish/store-monetize Pro, connect authenticated
purchase entitlement (e.g. Google Play Billing) before release. This update does not charge
users or offer a nonfunctional purchase button.

Android exact-alarm, notification, full-screen intent, system vibration, battery and
Do Not Disturb policies can affect alerts. Device force-stop, denied permission and
manufacturer restrictions can prevent delivery. A powered-off phone cannot vibrate.
After ordinary reboot and unlock, future schedules are restored; elapsed timers whose
deadline passed while powered off alert on restore. Missed one-time alarms are disabled;
recurring clock alarms resume at their next occurrence.

## Device regression checklist

- Install over 1.5 with existing alarms and a running or paused timer; confirm all migrate.
- Add a one-time alarm, a recurring alarm on selected weekdays, and a timer in Free.
  Confirm a fourth item and duplication are blocked, but edit/delete still work.
- Start two saved timers in Pro, pause one, leave the app, and check independent delivery.
- Enter multiline notes, trigger an alert, dismiss from its full-screen UI and from notification;
  check notes, Done, lock-screen privacy, and that manual/auto snooze does not show notes.
- Set auto-snooze after 15 seconds, for 1 minute, max 2; confirm its countdown and repeated
  delivery; verify disabling/resetting/deleting cancels snoozes. Test unlimited separately.
- Verify global versus per-item snooze policy; check widgets and countdowns as alarms change.
- Test the vibration pattern previews and adjusted pulse length; reboot and verify scheduling.
- Install the Pro build using the same key and verify unlimited slots; return to Free and verify
  all prior items remain usable with new additions blocked above the limit.

## Historical release notes

## Version 1.1 — Next alarm home-screen widget
- Long-press an empty area of the Android home screen, choose Widgets, find SilentSignal, and add **Next alarm**.
- Designed for one launcher column by two launcher rows. Launchers on older Android versions may allocate different physical sizes.
- Shows the next enabled, upcoming alarm time and weekday, using the phone's 12/24-hour preference.
- Displays "No alarm" if you have no upcoming active alarms, or "Allow alarms" if exact alarm permission is unavailable.
- Tapping the widget opens the Alarms screen, even when the app was last open on Timer or Settings.
- Refreshes whenever an alarm is changed or fires, after reboot and schedule changes, and during periodic widget updates.
- Timer settings and all existing 1.0 functionality are unchanged.

## Version 1.1.1 — Duplicate launcher resource fix

The original Android Studio template used `ic_launcher.webp` and `ic_launcher_round.webp`.
Versions 1.0 and 1.1 used PNG fallbacks instead. Copying the new project over the existing project
could leave both extensions in each density folder, causing Android resource merging to fail.

This release uses the original WebP filenames, with the custom midnight-blue/teal logo retained.

**Recommended:** Extract this archive into a new empty location and open the extracted
SilentSignal folder in Android Studio. Do not merge it over a previous extraction.

If merging manually into the previous project, copy the fixed resources first, then delete
only the obsolete `ic_launcher.png` and `ic_launcher_round.png` files from each
`app/src/main/res/mipmap-mdpi`, `mipmap-hdpi`, `mipmap-xhdpi`, `mipmap-xxhdpi`, and
`mipmap-xxxhdpi` directory. Keep their WebP counterparts. Keep both adaptive icon XML files
in `mipmap-anydpi-v26`. Sync and rebuild.

The alarms, timer, vibration patterns and one-column-by-two-row next alarm widget are unchanged.

## Version 1.2 — Two widget designs and 10 vibration patterns

- The original vertical 1×2 Next alarm widget is retained.
- A new horizontal 2×1 Next alarm widget is also available in the widget picker.
- Both display the earliest enabled upcoming alarm, respect 12/24-hour preferences, and open Alarms when tapped.
- Settings now offers ten patterns: Pulse, Short bursts, Long buzz, Double tap, Triple tap, Heartbeat, Rapid pulses, Wave, SOS, and Continuous.
- Each pattern has a Test button that plays a finite preview; selecting the radio button saves the chosen pattern for alarms and timers.
- The previous PNG/WebP conflict fix and correct AndroidX ContextCompat import are included.
- Extract to a new folder or ensure the old conflicting PNG launcher icons have been removed before merging.

## Version 1.3 — Adjustable vibration length and polished widgets

- Settings includes an adjustable pulse length (25%–300% of normal). The motor-on portions change; gaps stay unchanged.
- Set the maximum alert duration to any whole number between 1 and 300 seconds. Defaults preserve the earlier behavior: 100% pulse length and 300 seconds.
- Test full duration plays the selected pattern with both settings. Preview one cycle and the individual Test buttons are also available.
- During a test, a persistent stop control and seconds remaining are displayed above the bottom navigation. Tests stop when leaving Settings or backgrounding the app. A real scheduled alert takes priority over a test.
- The alert motor uses a finite waveform capped at the chosen duration, plus service cleanup. Continuous mode runs steadily for that duration.
- The existing 1×2 widget has explicitly centered text and balanced spacing. The 2×1 widget has the time and AM/PM grouped together, with its metadata aligned left.
- Both prior build fixes remain included.

## Version 1.4 — Full-screen alarm dismiss screen

- User-scheduled alarm and timer alerts use Android's full-screen alarm notification facility.
- The dedicated SilentSignal alert screen can turn the display on and appear over the lock screen without unlocking the phone. It shows the alert name, time, remaining seconds, and a large DISMISS button.
- Android may present a heads-up notification instead, especially while the phone is unlocked. The notification can dismiss the alert directly or open the dedicated screen.
- If SilentSignal is already open, a modal Dismiss dialog appears over the current tab.
- On Android 14 or newer, grant full-screen intent access through the in-app "Allow alarm pop-ups" prompt if needed.
- The "Alarm pop-ups" notification channel starts with high importance, no sound, and no channel vibration. Do not assign sound to this channel; custom vibration is driven directly by the app.
- All existing adjustable duration controls, vibration patterns, widgets and resource/import fixes are preserved.
- Test both an alarm with the app closed and a locked-screen short timer on the actual phone. The launch behavior is controlled by Android and the device's notification settings.

## Version 1.4.1 — Automatically enable saved alarms

- Saving a new or edited alarm immediately turns it on and schedules its next occurrence.
- Editing an alarm that was previously disabled re-enables it on save. You can still manually switch it off afterward.
- The editor shows **Save & turn on**. If exact alarm or notification permission is missing, grant it directly from the editor; it will not silently save a disabled alarm.
- Existing alarms still turn off after a one-time alert, and repeating alarms continue to reschedule as before.

## Version 1.5 — Live alarm countdowns

- Every enabled alarm in the Alarms tab displays its remaining time as HH:MM:SS, updating once per second.
- Both the existing 1×2 and 2×1 widgets retain the scheduled alarm time and weekday and now show the countdown to the next enabled alarm.
- The widget countdown is a native launcher-side Android Chronometer, so it updates while visible without running an app service or sending per-second update broadcasts.
- The countdown disappears when there is no upcoming enabled alarm or exact alarm permission is not available. It automatically follows the next alarm after an alarm is edited, turned off, deleted, or triggered.
- The compact widget layouts retain centered vertical labels and left-aligned horizontal metadata.
- Earlier full-screen alerts, auto-enabling alarms, adjustable vibration lengths and build fixes are included.
