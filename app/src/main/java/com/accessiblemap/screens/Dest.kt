package com.accessiblemap.screens

/** App screens (simple back stack). */
sealed class Dest(val needsWorld: Boolean = false) {
    data object Home : Dest()
    data object Explore : Dest()
    data object Live : Dest()
    data object World : Dest(true)
    data object Continents : Dest(true)
    data class Continent(val name: String) : Dest(true)
    data object Countries : Dest(true)
    data class Country(val id: String) : Dest(true)
    data object Cities : Dest(true)
    data object Settings : Dest()
    data object Privacy : Dest()
    data class CityMap(val name: String, val lat: Double, val lon: Double, val pop: Long) : Dest(true)
    /** A place opened in one of the two ways: live street map, or the simple "understand" map. */
    data class Mode(val target: Dest, val live: Boolean) : Dest(true)
}
