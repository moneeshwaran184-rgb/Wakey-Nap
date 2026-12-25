package com.wakestop.data

import android.content.Context
import android.provider.Settings
import com.wakestop.util.TripPolicy
import org.json.JSONObject
import java.util.UUID

/** Active state is separate from saved places and is deliberately excluded from backup. */
class TripStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("wakestop_trip", Context.MODE_PRIVATE)
    val id: String? get() = prefs.getString("id", null)
    var ringing: Boolean
        get() = prefs.getBoolean("ringing", false)
        set(value) { prefs.edit().putBoolean("ringing", value).commit() }
    private val bootCount get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    var snoozeUntil: Long
        get() = if (prefs.getInt("boot", -1) == bootCount) prefs.getLong("snooze_until", 0L) else 0L
        set(value) { prefs.edit().putLong("snooze_until", value).putInt("boot", bootCount).commit() }
    fun target(): DestinationTarget? = runCatching {
        val j = JSONObject(prefs.getString("target", null) ?: return null)
        DestinationTarget(j.getString("name"), j.getDouble("lat"), j.getDouble("lon"),
            j.getDouble("radius"), j.optString("sound").takeIf { it.isNotEmpty() }, j.getString("soundName")).takeIf { TripPolicy.validTarget(it.latitude, it.longitude, it.radiusMeters) }
    }.getOrNull()
    fun start(t: DestinationTarget) {
        val j = JSONObject().put("name", t.name).put("lat", t.latitude).put("lon", t.longitude)
            .put("radius", t.radiusMeters).put("sound", t.soundUri ?: "").put("soundName", t.soundName)
        check(prefs.edit().clear().putString("id", UUID.randomUUID().toString())
            .putString("target", j.toString()).putInt("boot", bootCount).commit()) { "Could not save trip" }
    }
    fun clear() { prefs.edit().clear().commit() }
}
