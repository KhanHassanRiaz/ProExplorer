package com.accessiblemap.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accessiblemap.audio.Voice
import com.accessiblemap.ui.HC
import com.accessiblemap.ui.Screen
import com.accessiblemap.ui.SectionHeading

@Composable
fun PrivacyPolicyScreen() {
    LaunchedEffect(Unit) { Voice.speak("Privacy policy. ProExplorer uses location and online map services as described on this screen.") }
    Screen("Privacy policy") {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text("ProExplorer · Updated December 16, 2026", color = HC.Cyan, fontSize = 15.sp)
            PolicySection("Information used on your device",
                "If you allow location access, ProExplorer uses your current device location while the live map is open to show your position, describe nearby places, and support place search and walking directions. You can deny or revoke this permission in Android settings. Search and world exploration remain available without it. Your preferences, including speech speed, direction style and Urdu voice choice, are stored on your device.")
            PolicySection("Requests to online services",
                "When you use online map features, your device connects directly to map and information providers. A request may include the map area or coordinates you are viewing, your search text, coordinates for an address lookup, or a route's start and destination. Providers also receive connection information such as your IP address and request metadata.")
            PolicySection("Providers",
                "OpenFreeMap supplies live map tiles. Overture Maps Foundation supplies shop and business places for the area on screen. OpenStreetMap Nominatim and Overpass and Photon provide place search, addresses and nearby map features. The FOSSGIS OSRM service calculates walking routes. Wikipedia provides information about notable city places, and FlagCDN may supply country flag images. These services are operated by their respective providers, not by ProExplorer. Their own privacy policies and terms apply to requests they receive.")
            PolicySection("Google Maps (only if you turn it on)",
                "If you add your own Google API key and turn Google Maps on, the live map also sends the area you are viewing, your search text and coordinates for address lookups to Google Maps Platform, together with your key. Google's terms and privacy policy apply, and Google may charge your Google account. The key is stored only on your device.")
            PolicySection("Speech and accessibility",
                "Spoken output uses the Android text-to-speech service installed on your device. Its data handling depends on your device and selected voice provider. ProExplorer does not operate a speech server.")
            PolicySection("Retention and choices",
                "ProExplorer has no sign-in, advertising or analytics, and does not operate a server that stores your location, searches or routes. Online providers may process or retain requests under their own policies. You can use offline world geography without sending a map request. Revoking location permission stops location access by the app.")
            PolicySection("Children and contact",
                "ProExplorer is a general-purpose accessibility map and is not designed to collect personal information from children. For privacy questions, contact the developer using the support email shown on the Google Play listing.")
        }
    }
}

@Composable
private fun PolicySection(title: String, body: String) {
    SectionHeading(title)
    Text(body, color = HC.Fg, fontSize = 16.sp, lineHeight = 23.sp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
}
