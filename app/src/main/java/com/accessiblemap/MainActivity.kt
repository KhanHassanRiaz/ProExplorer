package com.accessiblemap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.accessiblemap.audio.Voice
import com.accessiblemap.screens.CityListScreen
import com.accessiblemap.screens.ContinentListScreen
import com.accessiblemap.screens.CountryListScreen
import com.accessiblemap.screens.ChooseModeScreen
import com.accessiblemap.screens.Dest
import com.accessiblemap.screens.ModeScreen
import com.accessiblemap.screens.LiveMapScreen
import com.accessiblemap.ui.AccessibleTheme
import com.accessiblemap.ui.BigButton
import com.accessiblemap.ui.HC
import com.accessiblemap.ui.Screen
import com.accessiblemap.world.WorldData

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AccessibleTheme { App() } }
    }

    override fun onStop() {
        super.onStop()
        Voice.stop()
    }
}

@Composable
fun App() {
    val stack = remember { mutableStateListOf<Dest>(Dest.Home) }
    val nav: (Dest) -> Unit = { stack.add(it) }
    BackHandler(enabled = stack.size > 1) {
        Voice.stop()
        stack.removeAt(stack.lastIndex)
    }
    val context = LocalContext.current
    val dest = stack.last()
    if (dest.needsWorld) WorldData.load(context)
    key(stack.size, dest) {
        when (dest) {
            Dest.Home -> HomeScreen(nav)
            Dest.Explore -> ExploreHubScreen(nav)
            Dest.Live -> LiveMapScreen()
            Dest.World, is Dest.Continent, is Dest.Country, is Dest.CityMap -> ChooseModeScreen(dest, nav)
            is Dest.Mode -> ModeScreen(dest, nav)
            Dest.Continents -> ContinentListScreen(nav)
            Dest.Countries -> CountryListScreen(nav)
            Dest.Cities -> CityListScreen(nav)
            Dest.Settings -> com.accessiblemap.screens.SettingsScreen { nav(Dest.Privacy) }
            Dest.Privacy -> com.accessiblemap.screens.PrivacyPolicyScreen()
        }
    }
}

@Composable
private fun Menu(title: String, intro: String, content: @Composable () -> Unit) {
    LaunchedEffect(title) { Voice.speak(intro) }
    Screen(title) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) { content() }
    }
}

@Composable
fun HomeScreen(nav: (Dest) -> Unit) {
    Menu("ProExplorer", "ProExplorer. Two options: Live map, and Explore the world.") {
        Text("MAPS THAT SPEAK", color = HC.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp, modifier = Modifier.padding(top = 8.dp))
        Text("Explore with\nconfidence.", color = HC.Fg, fontSize = 34.sp, lineHeight = 39.sp,
            fontWeight = FontWeight.ExtraBold)
        Text("Touch the map. Hear streets, places and the world around you.",
            color = HC.Fg, fontSize = 17.sp, lineHeight = 23.sp)
        Spacer(Modifier.height(8.dp))
        BigButton("Live Map", Modifier.fillMaxWidth(), subtitle = "Nearby streets and places, read aloud by touch") { nav(Dest.Live) }
        BigButton("Explore the World", Modifier.fillMaxWidth(), color = HC.Cyan,
            subtitle = "Discover cities, countries and continents") { nav(Dest.Explore) }
        BigButton("Settings", Modifier.fillMaxWidth(), color = HC.Fg, big = false,
            subtitle = "Speech, directions and language") { nav(Dest.Settings) }
        Text(
            "Map data © OpenStreetMap contributors (live), Natural Earth (world). Sounds from Navia.",
            color = HC.Fg, fontSize = 14.sp
        )
    }
}

@Composable
fun ExploreHubScreen(nav: (Dest) -> Unit) {
    Menu("Explore the World", "Explore the world. Cities, Countries, Continents, or World.") {
        val m = Modifier.fillMaxWidth()
        Text("Choose a place to begin", color = HC.Fg, fontSize = 17.sp, modifier = Modifier.padding(bottom = 4.dp))
        BigButton("Cities", m, color = HC.Yellow, subtitle = "Search or pick a city: live map, or its main places") { nav(Dest.Cities) }
        BigButton("Countries", m, color = HC.Green, subtitle = "Cities, mountains, rivers, deserts, neighbours") { nav(Dest.Countries) }
        BigButton("Continents", m, color = HC.Orange, subtitle = "Countries, borders, ranges, oceans, connections") { nav(Dest.Continents) }
        BigButton("World", m, color = HC.Cyan, subtitle = "All continents, oceans, deserts and rivers") { nav(Dest.World) }
    }
}
