package com.wakestop.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.wakestop.data.TripStore

class GeofenceBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) { Log.w("Wakey Nap", "Geofence error: ${event.errorCode}"); return }
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val id = TripStore(context).id ?: return
        if (event.triggeringGeofences?.none { it.requestId == id } != false) return
        try {
            ContextCompat.startForegroundService(context, Intent(context, WakeStopTrackingService::class.java)
                .setAction(WakeStopTrackingService.ACTION_GEOFENCE)
                .putExtra("entryFix", event.triggeringLocation)
                .putExtra(WakeStopTrackingService.EXTRA_TRIP_ID, id))
        } catch (e: RuntimeException) {
            Log.e("Wakey Nap", "Android blocked geofence recovery", e)
        }
    }
}
