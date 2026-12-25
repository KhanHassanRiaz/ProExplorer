package com.accessiblemap.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** User preferences, saved on the phone. Compose-observable so screens update at once. */
object Settings {
    private lateinit var prefs: SharedPreferences

    var speechRate by mutableFloatStateOf(1.1f); private set
    /** Give directions as clock positions using the phone's compass (else north/east...). */
    var useCompass by mutableStateOf(true); private set
    /** While exploring the map, also say how far the touched thing is from you. */
    var sayDistance by mutableStateOf(false); private set
    /** Speak with an Urdu voice and prefer Urdu place names. */
    var urdu by mutableStateOf(false); private set

    /** Live map: speak what comes on screen as the map moves. */
    var autoSpeak by mutableStateOf(false); private set
    /** Live map: show Google Maps and take places from Google (needs [googleKey]). */
    var googleMaps by mutableStateOf(false); private set
    var googleKey by mutableStateOf(""); private set

    /** Latest Overture Maps release seen, so places show at once next time. */
    var overtureRelease by mutableStateOf(""); private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        speechRate = prefs.getFloat("rate", 1.1f)
        useCompass = prefs.getBoolean("compass", true)
        sayDistance = prefs.getBoolean("distance", false)
        urdu = prefs.getBoolean("urdu", false)
        autoSpeak = prefs.getBoolean("autoSpeak", false)
        googleMaps = prefs.getBoolean("googleMaps", false)
        googleKey = prefs.getString("googleKey", "") ?: ""
        overtureRelease = prefs.getString("overtureRelease", "") ?: ""
    }

    fun updateSpeechRate(v: Float) { speechRate = v.coerceIn(0.5f, 2.5f); prefs.edit().putFloat("rate", speechRate).apply() }
    fun updateUseCompass(v: Boolean) { useCompass = v; prefs.edit().putBoolean("compass", v).apply() }
    fun updateSayDistance(v: Boolean) { sayDistance = v; prefs.edit().putBoolean("distance", v).apply() }
    fun updateUrdu(v: Boolean) { urdu = v; prefs.edit().putBoolean("urdu", v).apply() }
    fun updateOvertureRelease(v: String) { overtureRelease = v; prefs.edit().putString("overtureRelease", v).apply() }
    fun updateAutoSpeak(v: Boolean) { autoSpeak = v; prefs.edit().putBoolean("autoSpeak", v).apply() }
    fun updateGoogleMaps(v: Boolean) { googleMaps = v; prefs.edit().putBoolean("googleMaps", v).apply() }
    fun updateGoogleKey(v: String) {
        googleKey = v.trim()
        prefs.edit().putString("googleKey", googleKey).apply()
        if (googleKey.isEmpty()) updateGoogleMaps(false)
    }
}
