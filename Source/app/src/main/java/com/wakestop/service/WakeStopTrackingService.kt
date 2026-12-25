package com.wakestop.service

import android.annotation.SuppressLint
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.wakestop.R
import com.wakestop.data.DestinationTarget
import com.wakestop.data.TripStore
import com.wakestop.ui.AlarmActivity
import com.wakestop.ui.MainActivity
import com.wakestop.util.DistanceUtils
import com.wakestop.util.TripPolicy

class WakeStopTrackingService : Service() {
    companion object {
        const val CHANNEL_ID = "wakestop_tracking_channel"
        const val ALARM_CHANNEL = "wakestop_alarm_v2"
        const val NOTIFICATION_ID = 9901
        const val ACTION_START = "com.wakestop.ACTION_START"
        const val ACTION_STOP = "com.wakestop.ACTION_STOP"
        const val ACTION_SNOOZE = "com.wakestop.ACTION_SNOOZE"
        const val ACTION_GEOFENCE = "com.wakestop.ACTION_GEOFENCE"
        const val EXTRA_DESTINATION = "extra_destination"
        const val EXTRA_TRIP_ID = "trip_id"
        const val BROADCAST_LOCATION_UPDATE = "com.wakestop.LOCATION_UPDATE"
        const val EXTRA_DISTANCE = "extra_distance"
        const val EXTRA_ETA = "extra_eta"
        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        var isServiceRunning = false
            private set
    }
    private lateinit var store: TripStore
    private lateinit var fused: FusedLocationProviderClient
    private lateinit var geofences: GeofencingClient
    private lateinit var output: AlarmOutput
    private val handler = Handler(Looper.getMainLooper())
    private var callback: LocationCallback? = null
    private var interval = 0L
    private var lastFix = 0L
    private var tripStarted = 0L
    private var status = "Waiting for an accurate GPS fix"
    private var fenceStatus = ""
    private var backupPending = false
    private var backupReady = false
    private var retryAfter = 0L
    private var snoozeLock: PowerManager.WakeLock? = null
    private var requestGeneration = 0
    private val snoozeTask = Runnable { if (store.target() != null) ring() }
    private val watchdog = object : Runnable {
        override fun run() {
            if (!isServiceRunning) return
            if (SystemClock.elapsedRealtime() - maxOf(lastFix, tripStarted) > 60_000 && !store.ringing) {
                status = "GPS unavailable. Move near a window; arrival cannot be confirmed."
                refreshNotification()
            }
            if (store.snoozeUntil > 0 && SystemClock.elapsedRealtime() >= store.snoozeUntil) ring()
            if (!backupReady && !backupPending && SystemClock.elapsedRealtime() >= retryAfter &&
                (Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(this@WakeStopTrackingService,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)) {
                registerNativeGeofence()
            }
            handler.postDelayed(this, 15_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = TripStore(this)
        fused = LocationServices.getFusedLocationProviderClient(this)
        geofences = LocationServices.getGeofencingClient(this)
        output = AlarmOutput(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Journey tracking", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null); enableVibration(false)
        })
        manager.createNotificationChannel(NotificationChannel(ALARM_CHANNEL, "Arrival alarm", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Sound is played by the active alarm service until dismissed"
            setSound(null, null); enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cancelTrip(); return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) {
            val target = if (Build.VERSION.SDK_INT >= 33) intent.getSerializableExtra(EXTRA_DESTINATION, DestinationTarget::class.java)
            else { @Suppress("DEPRECATION") (intent.getSerializableExtra(EXTRA_DESTINATION) as? DestinationTarget) }
            if (target == null || !com.wakestop.util.India.get(this).contains(target.latitude, target.longitude) || !TripPolicy.validTarget(target.latitude, target.longitude, target.radiusMeters)) {
                stopSelf(); return START_NOT_STICKY
            }
            cleanupResources()
            runCatching { store.start(target) }.onFailure { stopSelf(); return START_NOT_STICKY }
        }
        // START_STICKY restarts have no intent. Restore the durable trip before requesting GPS.
        if (store.target() == null) { stopSelf(); return START_NOT_STICKY }
        try {
            val wasRunning = isServiceRunning
            isServiceRunning = true
            promote()
            if (!wasRunning || callback == null) {
                tripStarted = SystemClock.elapsedRealtime()
                startLocationUpdates(1_000L)
                registerNativeGeofence()
                handler.removeCallbacks(watchdog); handler.post(watchdog)
            }
            when (intent?.action) {
                ACTION_SNOOZE -> if (store.ringing) {
                    store.ringing = false
                    store.snoozeUntil = SystemClock.elapsedRealtime() + TripPolicy.SNOOZE_MS
                    output.stop()
                    scheduleSnooze()
                    status = "Snoozed for 1 minute. The alarm will ring again."
                    promote()
                }
                ACTION_GEOFENCE -> if (intent.getStringExtra(EXTRA_TRIP_ID) == store.id) {
                    // The backup event wakes tracking. Apply the same accuracy and radius checks as live fixes.
                    @Suppress("DEPRECATION")
                    val fix = intent.getParcelableExtra<Location>("entryFix")
                    if (fix != null) onLocation(fix)
                    if (!store.ringing) startLocationUpdates(1_000L)
                    if (store.snoozeUntil > 0) scheduleSnooze()
                }
                else -> if (store.ringing) output.start(store.target()?.soundUri)
                    else if (store.snoozeUntil > 0) scheduleSnooze()
            }
            if (store.ringing) output.start(store.target()?.soundUri)
        } catch (e: SecurityException) {
            failTrip("Location permission changed. Open Wakey Nap and restart your trip.")
            return START_NOT_STICKY
        } catch (e: IllegalStateException) {
            failTrip("Android blocked tracking. Open Wakey Nap and restart your trip.")
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun scheduleSnooze() {
        handler.removeCallbacks(snoozeTask)
        val remaining = (store.snoozeUntil - SystemClock.elapsedRealtime()).coerceIn(0, TripPolicy.SNOOZE_MS)
        if (snoozeLock?.isHeld == true) snoozeLock?.release()
        snoozeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Wakey Nap:Snooze").apply {
            acquire(remaining + 5_000)
        }
        handler.postDelayed(snoozeTask, remaining)
    }

    private fun ring() {
        if (!TripPolicy.canTrigger(store.ringing, store.snoozeUntil, SystemClock.elapsedRealtime())) return
        val target = store.target() ?: return
        store.ringing = true; store.snoozeUntil = 0
        handler.removeCallbacks(snoozeTask)
        if (snoozeLock?.isHeld == true) snoozeLock?.release()
        promote()
        output.start(target.soundUri)
        // No direct background startActivity: notification owns the full-screen presentation.
    }

    private fun promote() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                if (store.ringing) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            startForeground(NOTIFICATION_ID, notification, types)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun actionIntent(action: String, code: Int): PendingIntent = PendingIntent.getService(this, code,
        Intent(this, WakeStopTrackingService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun buildNotification(): Notification {
        val ringing = store.ringing
        val open = PendingIntent.getActivity(this, if (ringing) 2 else 0,
            Intent(this, if (ringing) AlarmActivity::class.java else MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, if (ringing) ALARM_CHANNEL else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(if (ringing) "Wake up: ${store.target()?.name}" else "Wakey Nap: ${store.target()?.name}")
            .setContentText(if (ringing) "Your arrival alarm is ringing. Dismiss or snooze for 1 minute." else "$status$fenceStatus")
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (ringing) "Time to get ready for your stop." else "$status$fenceStatus"))
            .setContentIntent(open).setOngoing(true)
            .setCategory(if (ringing) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_SERVICE)
            .setPriority(if (ringing) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_alarm, if (ringing) "Dismiss" else "Cancel trip", actionIntent(ACTION_STOP, 1))
        if (ringing) {
            if (Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
                builder.setFullScreenIntent(open, true)
            }
            builder.addAction(R.drawable.ic_alarm, "Snooze 1 min", actionIntent(ACTION_SNOOZE, 3))
        } else builder.setSilent(true).setOnlyAlertOnce(true)
        return builder.build()
    }

    @SuppressLint("MissingPermission") // Notifications are gated before starting; Android may later suppress revoked notifications.
    private fun refreshNotification() {
        if (isServiceRunning && !store.ringing) getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun geofenceIntent(): PendingIntent = PendingIntent.getBroadcast(this, 4001,
        Intent(this, GeofenceBroadcastReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)

    @SuppressLint("MissingPermission") // Registration checks background access; service promotion checks location access.
    private fun registerNativeGeofence() {
        val target = store.target() ?: return
        val id = store.id ?: return
        if (Build.VERSION.SDK_INT >= 29 && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            fenceStatus = " Live GPS only."
            refreshNotification(); return
        }
        backupPending = true
        retryAfter = SystemClock.elapsedRealtime() + 120_000L
        fenceStatus = " Setting up backup."
        val fence = Geofence.Builder().setRequestId(id)
            .setCircularRegion(target.latitude, target.longitude, target.radiusMeters.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE).setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build()
        val request = GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER).addGeofence(fence).build()
        try {
            // Serial removal prevents a delayed removal from deleting the newly registered trip.
            geofences.removeGeofences(geofenceIntent()).addOnCompleteListener {
                if (store.id != id || !isServiceRunning) return@addOnCompleteListener
                try {
                    geofences.addGeofences(request, geofenceIntent()).addOnFailureListener {
                        if (store.id == id) {
                            backupPending = false
                            fenceStatus = " Backup unavailable. Live GPS continues while we retry."
                            refreshNotification()
                        }
                    }.addOnSuccessListener {
                        if (store.id == id) {
                            backupPending = false
                            backupReady = true
                            fenceStatus = " Backup active."
                            refreshNotification()
                        }
                        else geofences.removeGeofences(listOf(id))
                    }
                } catch (_: SecurityException) {
                    backupPending = false; fenceStatus = " Live GPS only."; refreshNotification()
                }
            }
        } catch (_: SecurityException) {
            backupPending = false; fenceStatus = " Live GPS only."; refreshNotification()
        }
    }

    @SuppressLint("MissingPermission") // Called only after foreground promotion, with SecurityException recovery.
    private fun startLocationUpdates(millis: Long) {
        if (interval == millis && callback != null) return
        callback?.let { fused.removeLocationUpdates(it) }
        interval = millis
        val generation = ++requestGeneration
        val next = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (generation != requestGeneration || !isServiceRunning) return
                result.locations.forEach(::onLocation)
            }
        }
        callback = next
        fused.requestLocationUpdates(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, millis)
            .setMinUpdateIntervalMillis(millis / 2).setMaxUpdateDelayMillis(0).build(), next, Looper.getMainLooper())
            .addOnFailureListener {
                if (generation == requestGeneration && isServiceRunning) failTrip("GPS could not start. Open Wakey Nap, enable location and restart the trip.")
            }
    }

    private fun onLocation(location: Location) {
        val target = store.target() ?: return
        val age = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        if (!location.hasAccuracy() || !TripPolicy.usableFix(age, location.accuracy, target.radiusMeters)) {
            status = "GPS signal is weak. Waiting for an accurate position."
            refreshNotification(); return
        }
        lastFix = SystemClock.elapsedRealtime()
        val distance = DistanceUtils.calculateDistanceMeters(location.latitude, location.longitude, target.latitude, target.longitude)
        status = if (store.snoozeUntil > 0) "Snoozed; alarm will ring again in 1 minute."
            else "${DistanceUtils.formatDistance(distance)} straight-line distance. Wake radius: ${target.radiusMeters.toInt()} m."
        sendBroadcast(Intent(BROADCAST_LOCATION_UPDATE).setPackage(packageName)
            .putExtra(EXTRA_DISTANCE, distance).putExtra(EXTRA_ETA, DistanceUtils.estimateEtaMinutes(distance))
            .putExtra("accuracy", location.accuracy).putExtra(EXTRA_LATITUDE, location.latitude).putExtra(EXTRA_LONGITUDE, location.longitude))
        if (TripPolicy.reached(distance, target.radiusMeters)) ring()
        if (!store.ringing) refreshNotification()
        try { startLocationUpdates(TripPolicy.intervalMillis(distance, target.radiusMeters, location.speed)) }
        catch (_: SecurityException) { failTrip("Location permission was revoked. Restart your trip after granting it.") }
    }

    @SuppressLint("MissingPermission") // Best-effort recovery notification if access changes during a trip.
    private fun failTrip(message: String) {
        cancelTrip()
        val open = PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        getSystemService(NotificationManager::class.java).notify(9903, NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm).setContentTitle("Wakey Nap tracking stopped")
            .setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message)).setContentIntent(open).setAutoCancel(true).build())
    }
    private fun cancelTrip() {
        val oldId = store.id
        store.clear() // Late geofence deliveries are ignored immediately.
        if (oldId != null) geofences.removeGeofences(listOf(oldId))
        cleanupResources()
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    private fun cleanupResources() {
        isServiceRunning = false
        backupReady = false
        backupPending = false
        retryAfter = 0L
        fenceStatus = ""
        requestGeneration++
        callback?.let { fused.removeLocationUpdates(it) }; callback = null; interval = 0
        handler.removeCallbacksAndMessages(null)
        output.stop()
        if (snoozeLock?.isHeld == true) snoozeLock?.release()
    }
    override fun onDestroy() {
        // Resource cleanup must not erase the durable trip on a system restart.
        cleanupResources(); super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
