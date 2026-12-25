package com.accessiblemap.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Overture Maps places (shops, banks, restaurants...): free open data, far more of them in
 * Pakistan than OpenStreetMap has. Read straight from Overture's public tile file, no server
 * and no key. A new release comes monthly and old ones are deleted after about two months,
 * so the app asks which one is the latest.
 */
object Overture {
    /** Entries Overture is less sure of than this are left out (many are stale or duplicates). */
    const val MIN_CONFIDENCE = 0.7

    fun tiles(release: String) = "pmtiles://https://tiles.overturemaps.org/$release/places.pmtiles"

    suspend fun latestRelease(): String = withContext(Dispatchers.IO) {
        val c = URL("https://stac.overturemaps.org/catalog.json").openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "AccessibleMap/0.1 (Android; accessibility map for blind users)")
        c.connectTimeout = 12000
        c.readTimeout = 20000
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("Server error ${c.responseCode}")
            val latest = JSONObject(c.inputStream.bufferedReader().readText()).getString("latest")
            // it goes into the map style: accept only the shape of a release name
            require(Regex("""\d{4}-\d{2}-\d{2}\.\d+""").matches(latest)) { "Unexpected release name" }
            latest
        } finally { c.disconnect() }
    }

    private val WORDS = mapOf(
        "bank_or_credit_union" to "bank",
        "fashion_and_apparel_store" to "clothing shop",
        "personal_or_beauty_service" to "salon",
        "event_or_party_service" to "event service",
        "casual_eatery" to "eatery",
        "place_of_learning" to "school",
        "college_university" to "college",
        "attorney_or_law_firm" to "law office",
        "hardware_home_and_garden_store" to "hardware shop",
        "food_and_beverage_store" to "food shop",
    )

    /** A short spoken word for an Overture category. */
    fun kindWord(category: String?): String =
        if (category.isNullOrBlank()) "place"
        else WORDS[category] ?: category.replace("_store", "_shop").replace('_', ' ')
}
