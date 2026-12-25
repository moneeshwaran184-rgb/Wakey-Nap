# Required physical-device checks before release

Run the minified QA APK on Android 8/10, 11/12, 13, 14, and 15/16 where available, including at least one Samsung or other manufacturer with aggressive battery controls. Record device, OS, settings, start/end times, expected behavior, actual behavior and logs. Use a passenger/operator who remains awake; do not depend on an unvalidated alarm to get off a real journey.

1. Set a nearby destination, start outside its radius, lock the screen and cross the boundary. Expect ongoing sound and vibration and a full-screen or heads-up notification depending on permissions/device state.
2. Cross the boundary with the app visible, hidden and removed from recents. Trigger geofence and live GPS nearly together. Expect one ringing session.
3. Rotate, press Back, turn the screen off, and reopen the alarm Activity. Audio must continue until explicit dismiss/snooze/cancel.
4. Snooze; remain inside the radius, leave the radius and lose GPS in separate trials. No immediate retrigger; ring again after about 60 seconds. Test process recreation during snooze.
5. Dismiss or cancel, then deliver a late old-trip geofence callback. No new alarm. Start a new trip and repeat an old-trip callback.
6. Simulate ordinary system process death, not force-stop. Confirm trip and ringing/snooze recovery. Separately force-stop and reboot; document that the user must reopen the app to resume.
7. Start with precise location denied, approximate-only, notifications denied, notifications/channel disabled, GPS disabled, zero alarm volume, full-screen access denied, or all-time location denied. Verify clear prompts and the permitted live-only fallback.
8. Revoke location or notifications mid-trip. Verify no crash, truthful visible status when possible, and no false claim that the alarm is armed.
9. Feed stale, poor-accuracy and equator/date-line positions. Check no stale/poor GPS arrival triggers and correct distance math.
10. Run several hours with the screen off under Doze and manufacturer battery restrictions. Check alarm timing, GPS gaps and battery drain. Compare original and corrected builds under identical routes/settings.
11. Select custom audio, restart the process, revoke/delete its file, and check system/bundled fallback. Test headset, Bluetooth and DND routes; do not promise outputs that have not been verified.
12. Explicit search, rapid editing during a request, no internet, no results, clearing search, Activity rotation and leaving the app during search. Confirm stale results do not overwrite the current query.
13. Check system bars/cutouts, keyboard, large fonts, landscape and compact displays on API 35/36.
14. Test the release-minified QA variant, not only debug: confirm map rendering, file picker, serialized destination transfer and all alarm behaviors survive shrinking.
15. Confirm release signing, privacy disclosure, Play foreground-service/full-screen/background-location declarations and location policy review. Replace or contract the public search endpoint before traffic exceeds its service policy.
