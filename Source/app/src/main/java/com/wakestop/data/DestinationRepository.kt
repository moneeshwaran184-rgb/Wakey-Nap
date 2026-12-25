package com.wakestop.data

import android.content.Context

class DestinationRepository(context: Context) {
    private val prefs = context.getSharedPreferences("wakestop_places", Context.MODE_PRIVATE)
    fun getSavedPlaces(): List<SavedPlace> = listOf("home", "office", "college").mapNotNull { id ->
        // No invented default coordinates: an unset favorite must be explicitly saved.
        if (!prefs.contains("${id}_lat")) null else {
            val lat = prefs.getString("${id}_lat_exact", null)?.toDoubleOrNull() ?: prefs.getFloat("${id}_lat", 0f).toDouble()
            val lon = prefs.getString("${id}_lon_exact", null)?.toDoubleOrNull() ?: prefs.getFloat("${id}_lon", 0f).toDouble()
            SavedPlace(id, prefs.getString("${id}_name", id) ?: id, "Saved destination", lat, lon, id)
        }
    }
    fun saveCustomPlace(id: String, name: String, lat: Double, lon: Double) {
        prefs.edit().putFloat("${id}_lat", lat.toFloat()).putFloat("${id}_lon", lon.toFloat())
            .putString("${id}_lat_exact", lat.toString()).putString("${id}_lon_exact", lon.toString())
            .putString("${id}_name", name).apply()
    }
    fun getLastRadius() = prefs.getFloat("last_radius", 1000f).toDouble()
    fun saveLastRadius(radius: Double) { prefs.edit().putFloat("last_radius", radius.toFloat()).apply() }
    fun getLastSoundName() = if (getLastSoundUri() == null) "System alarm (offline fallback)" else prefs.getString("last_sound_name", "Custom audio") ?: "Custom audio"
    fun getLastSoundUri(): String? = prefs.getString("last_sound_uri", null)
    fun saveLastSound(name: String, uri: String?) { prefs.edit().putString("last_sound_name", name).putString("last_sound_uri", uri).apply() }
}
