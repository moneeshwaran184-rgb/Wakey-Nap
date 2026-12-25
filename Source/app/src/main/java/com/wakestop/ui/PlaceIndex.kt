package com.wakestop.ui

import com.wakestop.util.DistanceUtils
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Worker-thread only. Keep just the current two-letter bucket in memory. */
class PlaceIndex(private val open: (String) -> InputStream) {
    private var bucket = ""
    private data class Entry(val name: String, val line: String, val osm: Boolean)
    private var rows = emptyList<Entry>()
    private val punctuation = Regex("[^a-z0-9]")
    fun find(text: String, lat: Double, lon: Double, valid: (Double, Double) -> Boolean): List<SearchSuggestion> {
        val prefix = text.lowercase().replace(punctuation, "")
        val key = prefix.take(2)
        if (key.length < 2) return emptyList()
        if (key != bucket) {
            rows = listOf("places", "osm").flatMap { source ->
                val stream = try { open("$source/$key.bin") } catch (_: java.io.FileNotFoundException) { null }
                if (stream == null) emptyList() else GZIPInputStream(stream).bufferedReader().useLines { lines ->
                    lines.map { Entry(it.substringBefore('\t').lowercase().replace(punctuation, ""), it, source == "osm") }.toList()
                }
            }
            bucket = key
        }
        return rows.asSequence().filter { it.name.startsWith(prefix) }.map {
            val fields = it.line.split('	')
            val place = SearchSuggestion(fields[0], fields[1].replace("State of ", ""), fields[2].toDouble(), fields[3].toDouble())
            val distance = DistanceUtils.calculateDistanceMeters(lat, lon, place.latitude, place.longitude)
            val result = if (it.osm) place.copy(subtitle = "${DistanceUtils.formatDistance(distance)} · ${place.subtitle}") else place
            Triple(result, distance, it.osm)
        }.sortedBy { if (!it.third && it.second < 15000) it.second * .1 else it.second }
            .distinctBy { if (it.third && it.first.subtitle.contains("· Road")) it.first.title else Triple(it.first.title, it.first.latitude, it.first.longitude) }
            .map { it.first }
            .filter { valid(it.latitude, it.longitude) }.take(8).toList()
    }
}
