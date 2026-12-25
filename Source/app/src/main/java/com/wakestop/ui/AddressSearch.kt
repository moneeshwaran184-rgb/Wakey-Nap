package com.wakestop.ui

import android.content.Context
import android.location.Geocoder
import com.wakestop.util.India
import com.wakestop.util.DistanceUtils
import java.util.Locale
import kotlin.math.abs

/** Android's address service runs on a dedicated worker, separate from the offline index. */
class AddressSearch(private val context: Context) {
    private val cache = linkedMapOf<Triple<String, Int, Int>, List<SearchSuggestion>>()

    @Suppress("DEPRECATION")
    fun find(query: String, lat: Double, lon: Double): List<SearchSuggestion> {
        if (!Geocoder.isPresent()) return emptyList()
        val key = Triple(query.lowercase(), (lat * 10).toInt(), (lon * 10).toInt())
        cache[key]?.let { return it }
        val geocoder = Geocoder(context, Locale("en", "IN"))
        val india = India.get(context)
        fun lookup(s: Double, w: Double, n: Double, e: Double) =
            geocoder.getFromLocationName(query, 10, s, w, n, e).orEmpty().mapNotNull { a ->
                if (!a.hasLatitude() || !a.hasLongitude() || !india.contains(a.latitude, a.longitude)) return@mapNotNull null
                val parts = a.getAddressLine(0).orEmpty().split(',').map { it.trim() }
                    .filter { it.isNotBlank() && it != "India" }
                val title = listOfNotNull(a.featureName, a.thoroughfare, parts.firstOrNull(), a.locality)
                    .firstOrNull { it.isNotBlank() && !it.all(Char::isDigit) && !it.contains('+') } ?: return@mapNotNull null
                val detail = (listOfNotNull(a.thoroughfare, a.subLocality, a.locality, a.adminArea) + parts)
                    .filter { !it.equals(title, true) }.distinct().take(4).joinToString(", ")
                SearchSuggestion(title, detail, a.latitude, a.longitude)
            }
        val local = if (lat in 6.0..38.0 && lon in 68.0..98.0)
            lookup(lat - .45, lon - .45, lat + .45, lon + .45) else emptyList()
        val results = local.ifEmpty { lookup(6.0, 68.0, 38.0, 98.0) }
            .sortedBy { DistanceUtils.calculateDistanceMeters(lat, lon, it.latitude, it.longitude) }
        if (results.isNotEmpty()) {
            if (cache.size >= 25) cache.remove(cache.keys.first())
            cache[key] = results
        }
        return results
    }
}

fun mergePlaces(query: String, local: List<SearchSuggestion>, online: List<SearchSuggestion>): List<SearchSuggestion> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    fun score(p: SearchSuggestion): Int {
        val title = p.title.lowercase()
        return when {
            title == query.lowercase() -> 0
            title.startsWith(query.lowercase()) -> 1
            words.all { it in title } -> 2
            else -> 3
        }
    }
    val merged = mutableListOf<SearchSuggestion>()
    for (p in (online + local).sortedBy(::score)) {
        if (merged.none { it.title.equals(p.title, true) && abs(it.latitude-p.latitude)<.001 && abs(it.longitude-p.longitude)<.001 })
            merged.add(p)
        if (merged.size == 8) break
    }
    return merged
}
