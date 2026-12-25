# Validation record, 24 September 2026

Completed:
- Inspected supplied Kotlin, Android resources, manifest, build configuration and unit tests.
- Parsed 16 Kotlin/Gradle Kotlin files with tree-sitter-kotlin: no syntax error nodes.
- Parsed 26 Android XML files successfully.
- Reviewed notification, service restart, duplicate trigger, stale callback, audio fallback and cancellation paths statically.
- Added seven regression test methods in TripPolicyTest covering duplicate-trigger suppression, snooze boundaries, stale/future fixes, poor accuracy, fast-train intervals, stationary-speed fallback and invalid coordinates/radii. Existing DistanceUtilsTest retained.

Not completed:
- Gradle compilation, Android lint, R8 shrink, JUnit execution, emulator tests, physical-device tests, battery measurement, APK size measurement and release signing.
- Initial `./gradlew testDebugUnitTest assembleRelease --no-daemon` stopped before compilation: `java.net.SocketException: Network is unreachable` while downloading Gradle 8.6.
- Android command-line tools, direct Gradle distribution and compiler download probes also timed out through this workspace's network route. No Android SDK/full JDK was preinstalled.
- Final configuration uses Gradle 8.11.1 and API 36; it must be built on a machine with Android Studio/SDK and dependency-download access.

Syntax parsing is not Kotlin type checking and is not proof that a build or app works. There is no corrected installable APK in this archive. Do not publish without a successful build and the physical-device checks.

# Primary references checked
- Android foreground service restrictions: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- Service types: https://developer.android.com/develop/background-work/services/fgs/service-types
- AGP 8.10 compatibility: https://developer.android.com/build/releases/agp-8-10-0-release-notes
- Current Play target API requirements: https://support.google.com/googleplay/android-developer/answer/11926878
- Nominatim policy: https://operations.osmfoundation.org/policies/nominatim/
