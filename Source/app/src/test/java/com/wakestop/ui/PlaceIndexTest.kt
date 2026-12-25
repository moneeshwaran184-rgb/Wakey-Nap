package com.wakestop.ui

import com.wakestop.util.India
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PlaceIndexTest {
    @Test fun chennaiPrefixes() {
        val index = PlaceIndex { File("src/main/assets/$it").inputStream() }
        val india = File("src/main/res/raw/india.txt").useLines { India(it) }
        val results = index.find("anna", 13.11, 80.24, india::contains)
        assertTrue(results.any { it.title == "Anna Nagar" && it.subtitle.contains("Chennai") })
        assertTrue(results.any { it.title == "Anna Nagar West" })
        assertTrue(index.find("ANNA NAGAR", 13.11, 80.24, india::contains).all { it.title.startsWith("Anna Nagar") })
        assertTrue(index.find("a", 13.11, 80.24, india::contains).isEmpty())
    }
    @Test fun preserveBranchesAndRankExactRoads() {
        val a = SearchSuggestion("Anna Salai", "Chennai", 13.05, 80.24)
        val b = SearchSuggestion("Anna Salai", "Other locality", 13.08, 80.25)
        val other = SearchSuggestion("Anna Salai Road Junction", "Chennai", 13.06, 80.25)
        assertEquals(listOf(a,b,other), mergePlaces("anna salai", listOf(other,a), listOf(a,b)))
    }
    @Test fun shopsLandmarksAndStreets() {
        val index = PlaceIndex { File("src/main/assets/$it").inputStream() }
        val india = File("src/main/res/raw/india.txt").useLines { India(it) }
        fun nearby(text: String) = index.find(text, 13.11, 80.24, india::contains)
        assertTrue(nearby("D-Mart").count { it.subtitle.contains("Supermarket, Chennai") } >= 2)
        assertTrue(nearby("Express Avenue").any { it.title.contains("Mall") })
        assertTrue(nearby("Anna Salai").any { it.subtitle.contains("Road") })
        assertTrue(nearby("Anna 1st Street").any { it.title.contains("Street") })
    }
}
