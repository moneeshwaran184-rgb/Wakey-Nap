package com.wakestop.util

/** Pure rules, exercised without GPS hardware by unit tests. */
object TripPolicy {
    const val SNOOZE_MS = 60_000L
    fun validTarget(lat: Double, lon: Double, radius: Double) =
        lat.isFinite() && lon.isFinite() && radius.isFinite() &&
            lat in -90.0..90.0 && lon in -180.0..180.0 && radius in 100.0..50_000.0

    fun reached(distance: Double, radius: Double) =
        distance.isFinite() && radius.isFinite() && distance >= 0 && radius > 0 && distance <= radius

    fun canTrigger(ringing: Boolean, snoozeUntil: Long, now: Long) =
        !ringing && (snoozeUntil == 0L || now >= snoozeUntil)

    fun usableFix(ageMillis: Long, accuracy: Float, radius: Double) =
        ageMillis in 0..30_000 && accuracy.isFinite() && accuracy >= 0 &&
            accuracy <= minOf(radius / 2.0, 200.0)

    // Conservative closing speed: a fast train can close 1.5 km in 30 seconds.
    fun intervalMillis(distance: Double, radius: Double, speed: Float): Long {
        val closingSpeed = maxOf(60.0, speed.toDouble().takeIf { it.isFinite() } ?: 60.0)
        if (distance - radius <= closingSpeed * 20) return 1_000L
        return if ((distance - radius) / closingSpeed > 180) 30_000L else 4_000L
    }
}
