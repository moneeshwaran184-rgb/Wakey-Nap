# Wakey Nap

Choose a destination in India, set a straight-line wake radius from 100 m to 3 km and tap Start trip. Tracking starts immediately once prerequisites are met. Check the tracking notification. Backup geofencing and full-screen alerts are used automatically when permitted. Settings includes appearance, sound and Android permissions.

An accurate, recent position at or inside the radius can trigger the alarm. Both live tracking and backup geofence fixes use this rule. Requested sampling is once per second close to arrival, four seconds on approach and thirty seconds farther away. Android may delay updates. GPS gaps, tunnels, approximate location, battery restrictions or fast travel across a small zone can delay or prevent detection. Test the tone first and allow extra distance on trains.

The bundled India outline is derived from Natural Earth 1:10m Admin 0 Countries (public domain). Generalization affects coastlines, small islands and border areas. It is used for destination validation only. Source [Natural Earth vector data](https://github.com/nvkelso/natural-earth-vector/blob/master/geojson/ne_10m_admin_0_countries.geojson).

Map data © OpenStreetMap contributors. Review [tile usage](https://operations.osmfoundation.org/policies/tiles/) and [search restrictions](https://operations.osmfoundation.org/policies/nominatim/) before distribution. Shared public services have capacity limits. Use suitable hosted services for larger deployments.

## Build on Windows

1. Install/open Android Studio with Java 17 or newer supported by Gradle 8.11.1. Select its embedded JDK in Gradle settings.
2. Open this folder as a project. Install Android SDK Platform 36 and Build Tools 35.0.0 through SDK Manager. Let Android Studio generate local.properties with your SDK path.
3. Run BUILD-WINDOWS.cmd, or use the terminal:

```bat
gradlew.bat testDebugUnitTest lintRelease assembleQa bundleRelease
```

On macOS/Linux, run the same tasks with `./gradlew`.

Successful output:
- `app/build/outputs/apk/qa/app-qa.apk`: minified, resource-shrunk, non-debuggable QA build, signed with the local development key. Uses `com.wakestop.qa` so it installs beside the old app.
- `app/build/outputs/bundle/release/app-release.aab`: release bundle requiring your own signing setup.

For production, use Android Studio > Build > Generate Signed App Bundle / APK. Keep keys and passwords private. A new signing key cannot update an existing installation signed with a different key. Never publish the QA build. No signing secrets have been added to the project.

Build configuration: Android Gradle Plugin 8.10.1, Gradle 8.11.1, Kotlin 2.1.20, compile/target API 36, minimum API 26. The original project forced a developer-specific Windows JDK path; that setting has been removed.

## Use

- Type a destination and press the keyboard Search button, select a result, or tap the map.
- Choose the radius. This is straight-line distance, not railway/road route distance. For fast trains, allow several kilometres if possible; a small radius gives little preparation time.
- Long-press Home/Office/College to save the selected destination. Unset favorites no longer point at fabricated locations.
- Preview the alarm and check the phone's ALARM volume and DND settings. The app does not override system volume or guarantee a DND bypass.
- Choose custom audio through the system document picker. Long-press the tone name to reset to the system alarm.
- Start a trip and check the foreground notification for GPS status. All-time location enables backup geofencing; live foreground tracking can work without it once started from the visible app.
- The arrival alarm plays from the service. Dismiss ends the trip. Snooze re-rings after one minute, regardless of subsequent distance, while the service remains operational.
- Reopen the app after a reboot or force-stop to resume the stored trip. This version does not automatically restart at boot.

## Validation and release status

See `docs/CHANGES.md`, `docs/VALIDATION.md`, and `docs/DEVICE-TESTS.md`.

The original `web-preview/` is retained as a legacy UI simulator. It was not updated and is not evidence of Android alarm reliability.

## Offline place suggestions

Indian place names and coordinates from [GeoNames](https://www.geonames.org/), [India extract](https://download.geonames.org/export/dump/IN.zip), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Selected populated places, administrative areas, landmarks and transport features were grouped by ASCII prefix with district and state labels. Prefix matches are ranked locally by map distance. Pressing Search separately submits the query to OpenStreetMap Nominatim.

After three characters and a pause, Android Geocoder may send the search text and a map-area bounding box to the device geocoding provider for nearby shops, landmarks and streets. Availability and coverage depend on the device and network. Offline matches remain available.

The separate osm asset directory contains a derived [OpenStreetMap](https://www.openstreetmap.org/copyright) database, © OpenStreetMap contributors, under [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Source [Geofabrik Southern Zone](https://download.geofabrik.de/asia/india/southern-zone.html), December 2026. The compressed tab-separated files contain name, description, latitude and longitude. Ways use a representative point, so check the pin for long roads and large venues. Offline coverage is partial. Displayed suggestions use straight-line distances from the map center.
