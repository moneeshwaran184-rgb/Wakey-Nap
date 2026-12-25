package com.wakestop.util

import android.content.Context
import com.wakestop.R

// Natural Earth 1:10m Admin 0, public domain. Generalized coastline and borders.
class India(lines: Sequence<String>) {
    private val rings = lines.map { line -> line.split(" ").map(String::toDouble).toDoubleArray() }.toList()
    fun contains(lat: Double, lon: Double): Boolean {
        if (lat !in 6.0..38.0 || lon !in 68.0..98.0) return false
        var inside = false
        for (ring in rings) {
            for (i in 2 until ring.size step 2) {
                val y = ring[i+1]
                val prev = ring[i-1]
                if ((y > lat) != (prev > lat) &&
                    lon < ring[i] + (ring[i-2] - ring[i]) * (lat-y) / (prev-y)) inside = !inside
            }
        }
        return inside
    }
    companion object {
        @Volatile private var cache: India? = null
        fun get(context: Context): India = cache ?: synchronized(this) {
            cache ?: context.resources.openRawResource(R.raw.india).bufferedReader()
                .useLines { India(it) }.also { cache = it }
        }
    }
}
