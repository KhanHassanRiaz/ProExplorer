package com.accessiblemap

import android.app.Application
import com.accessiblemap.audio.Voice
import org.maplibre.android.MapLibre

class AccessibleMapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.accessiblemap.settings.Settings.init(this)
        MapLibre.getInstance(this)
        Voice.init(this)
    }
}
