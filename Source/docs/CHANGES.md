# Changes from the supplied source

## Alarm reliability
- Moved looping audio and vibration out of AlarmActivity into AlarmOutput owned by the foreground tracking service. Activity rotation, Back, or background screen-launch restrictions no longer intentionally stop playback.
- Both geofencing and GPS now use the same service trigger and persisted ringing state. Each trip has a unique ID; stale geofence events for old trips are ignored.
- Replaced direct background activity launches with a high-importance full-screen alarm notification. Notification controls support dismiss and one-minute snooze.
- Replaced radius expansion with a monotonic one-minute snooze deadline. Re-rings even if the vehicle has left the arrival radius. A short, bounded wake lock covers snooze; service restarts restore its remaining deadline. A stored boot count prevents deadlines from a previous boot being mistaken for current uptime.
- Persisted destination, radius, selected audio and alarm state. START_STICKY restarts recover trip data; resource cleanup does not erase the trip. Explicit cancel clears state and unregisters the fence.
- System alarm fallback plus a locally generated 32 KB PCM tone. No internet required for alarm sound. Custom file access persists across process restarts.
- Removed forced maximum alarm volume and misleading DND/guaranteed-arrival claims. Checks zero alarm volume before starting.

## Location, battery and UI
- Removed the 10-hour tracking CPU wake lock. Playback uses MediaPlayer's playback wake lock; snooze uses a bounded lock of at most 65 seconds.
- Switches requested GPS interval between 30 seconds far from the boundary and 4 seconds near it. Uses a conservative speed assumption for train travel. Battery improvement is an implementation goal, not a measured claim.
- Rejects location fixes older than 30 seconds, future-dated fixes, and fixes whose accuracy is too poor for the selected radius. Weak/lost GPS is shown in the tracking notification.
- Handles asynchronous GPS/geofence registration failures. Geofence failure leaves live GPS active with a warning; GPS subscription failure ends the trip with a recovery notification.
- Stops the Activity's duplicate location subscription while paused or while a trip is active.
- Prevents accidental trips to the default map center; users must explicitly select a destination. Prevents changing the active trip by tapping or dragging its map pin.
- Restores active trip display and preserves an unstarted destination through Activity recreation. Removes the misleading fixed-speed route ETA.
- Default new-user radius is 1 km; existing saved radii remain honored.
- Removes fabricated Home/Office/College locations. Adds long-press saving with full coordinate precision.
- Adds system bar, cutout and keyboard insets for Android's modern edge-to-edge behavior.

## Permissions, search and size
- Corrects Android 11+ all-time location flow to app settings; location and notification checks run before starting.
- Checks location services, disabled notifications and Android 14+ full-screen access. All-time location is explained as a backup requirement rather than pretending that foreground screen-off tracking always requires it.
- Removes broad audio/storage and battery-exemption permissions. Custom audio uses the document picker; geofence receiver is non-exported.
- Restricts backups to saved places/preferences, excluding active trip state.
- Search now runs only on explicit submission. Adds local request throttling, session cache, stale-response rejection, connection cleanup and OpenStreetMap attribution. Public Nominatim still has application-wide usage limits: before a broad launch, provision an appropriate geocoder/provider or managed proxy. Per-device throttling alone cannot enforce an application-wide cap.
- Enables R8 optimization and resource shrinking for release and QA. Adds a separately installable, minified QA variant. Actual resulting APK size is not measured because the build could not run here.
- Updates compile/target SDK to 36 and supporting build tool versions. Removes the hard-coded local Windows Java path and adds a Windows build script.

# Deliberate limitations
No automatic reboot restart, no guarantee after force-stop, no route-aware distance/ETA, no offline address search or guaranteed offline maps, no DND bypass, no OEM battery-policy guarantee, and no battery or APK-size benchmark. GPS loss in tunnels can still prevent a timely arrival alert. The full-screen Activity remains subject to Android permissions and screen state; service audio is independent of its display.
