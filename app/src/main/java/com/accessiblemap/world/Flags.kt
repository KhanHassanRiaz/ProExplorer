package com.accessiblemap.world

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Country flags for the continent map. Small PNGs from flagcdn.com (free flag images),
 * downloaded once and then kept on the phone, so later visits work offline.
 */
object Flags {
    // Natural Earth codes that are not ISO codes
    private val SPECIAL = mapOf("KOS" to "xk", "SDS" to "ss", "PSX" to "ps", "SAH" to "eh", "ROU" to "ro", "COD" to "cd")

    private val iso3to2: Map<String, String> by lazy {
        Locale.getISOCountries().mapNotNull { c ->
            try { Locale("", c).isO3Country.uppercase() to c.lowercase() } catch (e: Exception) { null }
        }.toMap()
    }

    fun iso2(id: String): String? = SPECIAL[id] ?: iso3to2[id]

    private fun fetch(code: String, file: File): Bitmap? {
        if (!file.exists()) {
            val c = URL("https://flagcdn.com/w80/$code.png").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "AccessibleMap/0.1 (Android)")
            c.connectTimeout = 10000; c.readTimeout = 15000
            try {
                if (c.responseCode !in 200..299) return null
                val bytes = c.inputStream.readBytes()
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            } finally { c.disconnect() }
        }
        return BitmapFactory.decodeFile(file.path)
    }

    /** Flags for the given country ids, as country name -> picture. Missing ones are skipped. */
    suspend fun load(context: Context, ids: List<String>): Map<String, Bitmap> = coroutineScope {
        val dir = File(context.filesDir, "flags")
        ids.map { id ->
            async(Dispatchers.IO) {
                val code = iso2(id) ?: return@async null
                val bmp = try { fetch(code, File(dir, "$code.png")) } catch (e: Exception) { null } ?: return@async null
                val name = WorldData.countries[id]?.name ?: return@async null
                name to bmp
            }
        }.awaitAll().filterNotNull().toMap()
    }
}
