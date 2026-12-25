package com.wakestop.data

import java.io.Serializable

data class DestinationTarget(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    var radiusMeters: Double = 600.0,
    var soundUri: String? = null,
    var soundName: String = "System alarm (offline fallback)"
) : Serializable

data class SavedPlace(
    val id: String,
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val iconType: String
) : Serializable

data class TripStatus(
    val isRunning: Boolean,
    val destinationName: String,
    val distanceRemainingMeters: Double,
    val radiusMeters: Double,
    val etaMinutes: Int,
    val isAlarmFired: Boolean
)
