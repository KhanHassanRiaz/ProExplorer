package com.accessiblemap.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import com.accessiblemap.net.Google
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accessiblemap.audio.Voice
import com.accessiblemap.sensors.Compass
import com.accessiblemap.settings.Settings
import com.accessiblemap.ui.BigButton
import com.accessiblemap.ui.ButtonRow
import com.accessiblemap.ui.HC
import com.accessiblemap.ui.Screen
import com.accessiblemap.ui.SectionHeading

@Composable
fun SettingsScreen(onPrivacy: () -> Unit) {
    LaunchedEffect(Unit) { Voice.speak("Settings") }
    var note by remember { mutableStateOf("") }
    Screen("Settings") {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeading("Speech speed: ${"%.1f".format(Settings.speechRate)}")
            ButtonRow(
                "Slower" to {
                    Settings.updateSpeechRate(Settings.speechRate - 0.1f)
                    Voice.speechRate = Settings.speechRate
                    Voice.speak("Speed ${"%.1f".format(Settings.speechRate)}")
                },
                "Faster" to {
                    Settings.updateSpeechRate(Settings.speechRate + 0.1f)
                    Voice.speechRate = Settings.speechRate
                    Voice.speak("Speed ${"%.1f".format(Settings.speechRate)}")
                },
            )

            SectionHeading("Directions")
            val compassNote = if (Compass.available) "" else " (this phone has no compass sensor)"
            BigButton(
                if (Settings.useCompass) "Clock directions: on" else "Clock directions: off",
                Modifier.fillMaxWidth(), color = HC.Cyan, big = false,
                subtitle = "On: \"2 o'clock\" from where the phone points. Off: north, east, south, west.$compassNote"
            ) {
                Settings.updateUseCompass(!Settings.useCompass)
                Voice.speak(if (Settings.useCompass) "Clock directions on. Hold the phone flat, pointing ahead." else "Clock directions off. Using north, east, south and west.")
            }
            BigButton(
                if (Settings.sayDistance) "Distance while exploring: on" else "Distance while exploring: off",
                Modifier.fillMaxWidth(), color = HC.Cyan, big = false,
                subtitle = "Also say how far the touched place is from you"
            ) {
                Settings.updateSayDistance(!Settings.sayDistance)
                Voice.speak(if (Settings.sayDistance) "Distance on" else "Distance off")
            }

            SectionHeading("Language")
            BigButton(
                if (Settings.urdu) "Urdu voice and names: on" else "Urdu voice and names: off",
                Modifier.fillMaxWidth(), color = HC.Green, big = false,
                subtitle = "Uses an Urdu text-to-speech voice and Urdu place names where OpenStreetMap has them"
            ) {
                val want = !Settings.urdu
                if (want && !Voice.setUrdu(true)) {
                    Voice.speak("No Urdu voice is installed. Install Google speech services Urdu voice in phone settings, then try again.")
                } else {
                    Settings.updateUrdu(want)
                    Voice.setUrdu(want)
                    Voice.speak(if (want) "اردو آواز آن" else "Urdu off")
                }
            }
            Text(
                "Note: menus and spoken messages are still in English. Place names on the live map switch to Urdu.",
                color = HC.Fg, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp)
            )

            SectionHeading("Google Maps")
            var key by remember { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            fun say(s: String) { note = s; Voice.speak(s) }
            Text(
                (if (Settings.googleKey.isEmpty()) "No API key saved."
                else "API key saved, ending in ${Settings.googleKey.takeLast(4)}.") +
                    " For Google's map the key needs Map Tiles API and billing. A free demo key gives Google search and address only. Google may charge a billed account.",
                color = HC.Fg, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp)
            )
            OutlinedTextField(
                value = key, onValueChange = { key = it }, singleLine = true,
                label = { Text("Paste Google API key here") },
                textStyle = TextStyle(fontSize = 18.sp, color = HC.Fg),
                modifier = Modifier.fillMaxWidth()
            )
            ButtonRow(
                "Save key" to {
                    if (key.isBlank()) say("Paste the key in the box first.")
                    else {
                        Settings.updateGoogleKey(key)
                        key = ""
                        say("Key saved. Checking it.")
                        scope.launch {
                            try {
                                Google.tileUrl(Settings.googleKey, Settings.urdu)
                                say("The key works for the Google map. You can turn Google Maps on.")
                            } catch (e: Exception) {
                                try {
                                    Google.search(Settings.googleKey, "Lahore", null, null, Settings.urdu)
                                    say("The key works for Google search, but not for Google's map picture. " +
                                        "With a demo key you get Google search and address on the open map.")
                                } catch (e2: Exception) { say("Google did not accept the key: ${e2.message ?: "no internet"}") }
                            }
                        }
                    }
                },
                "Remove key" to {
                    Settings.updateGoogleKey("")
                    say("Key removed. Using the open map.")
                },
            )
            BigButton(
                if (Settings.googleMaps) "Google Maps on live map: on" else "Google Maps on live map: off",
                Modifier.fillMaxWidth(), color = HC.Yellow, big = false,
                subtitle = "On: Google's map and places if the key allows, plus Google search and address. Off: open map only. Walking directions always use the open map."
            ) {
                if (Settings.googleKey.isEmpty()) say("First paste your Google API key and press Save key.")
                else {
                    Settings.updateGoogleMaps(!Settings.googleMaps)
                    say(if (Settings.googleMaps) "Google Maps on" else "Google Maps off")
                }
            }
            if (note.isNotEmpty()) Text(note, color = HC.Cyan, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp))

            SectionHeading("Privacy")
            BigButton("Privacy policy", Modifier.fillMaxWidth(), color = HC.Fg, big = false,
                subtitle = "What information the app uses and where it goes") {
                // The app's policy is available in an accessible, scrollable screen.
                onPrivacy()
            }
            val context = LocalContext.current
            val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            Text("ProExplorer version $version", color = HC.Fg, fontSize = 15.sp,
                modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}
