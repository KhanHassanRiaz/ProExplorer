# ProExplorer

An Android map for blind and low-vision people. Slide one finger over the map and hear
the street, shop, hotel, park, river, country or ocean under it. The map is drawn in
high-contrast colours. See [VISION.md](VISION.md) for what the app is for and [PHASES.md](PHASES.md) for the build plan.

## Install

```
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Play Store release

```
.\gradlew.bat bundleRelease
```

Runs the unit tests, gives the build the next number from `version.txt` (version `1.0.<number>`) and keeps a copy in `releases/`.
Commit `version.txt` after uploading. Needs `keystore.properties` and the upload key.

## How to use

**Home** has two big buttons, **Live Map** and **Explore the World**, plus **Settings** (speech speed, clock directions, distance while exploring, Urdu voice).

### Live Map
- **Slide one finger on the map** and it speaks what is under it: "Mall Road, main road", "Pearl Continental, hotel".
  A short sound plays first: a tick for places, a swish for roads, a beep for areas.
- Works with TalkBack on: TalkBack's normal one-finger exploring reads the map.
- **Two fingers** move the map (with TalkBack or TalkMan on). Without a screen reader, turn **Explore off** to move it with one finger.
- **Full screen** hides every button and shows only the map. Use **Exit full screen** (top right) or Back to return.
- **Zoom in / out**, **My place**, **What's here**: says at once, from the map on the phone, the road you are on (or the nearest named road and its distance and direction), the area, the 3 closest named places and the nearest landmark; then the full address from the internet.
- **Lock line**: hold a finger on a road, canal, river or railway line for 3 seconds (or touch it and press Lock line). It turns bright yellow; scrolling with two fingers in any direction (or Forward / Back) then moves only along it, round its bends, saying crossings and places on the left or right. Unlock frees the map.
- **New city announcement**: when you (or the map) move into another city, town or village, it says "You are now in X" / "Map is now in X".
- **Unnamed streets and canals**: touching a street or canal with no name says what it is near, for example "street without a name, off Ferozepur Road" or "canal, probably Lahore Canal". When your finger moves into a different neighbourhood, it says "Now in <area>" first.
- **Auto speak: on/off**: when the map moves, says what has newly come on screen, by side ("Left: Punjab Bank. Right: Street 5."). While locked on a line, left and right follow the direction you travel.
- **Google map: on/off**: needs your own API key (Settings), with Places API (New) and Geocoding API, plus Map Tiles API (billing) to draw Google's map. A free Maps Demo Key has no Map Tiles: then only search and address come from Google (100 requests a day each). With tiles it shows Google's map and takes places, search and address from Google. Touching and locking roads still use OpenStreetMap shapes (Google does not give road shapes), and walking directions stay on OSRM. Restrict the key by API, not by Android app, and set a daily quota.
- **Nearby list** (Live Map only, instant): every named place and street within 500 metres of the map centre, nearest first, read from the map already on the phone.
- **Search**: any place, street or city in the world.
- **Explore: on/off**: turn it off to pan and zoom with your fingers.
- **Tap a place** in any list to choose **Walking directions**, **Aim at it** or **Show on map**.
  - Aim: hear the distance and direction again and again as you walk.
  - Walking directions: turn-by-turn speech, a new route if you go off this one, and **Repeat / Steps / Stop** buttons.
- Directions are clock positions from where the phone points ("2 o'clock"). Switch to north/east in **Settings**.

### Explore the World
Every city, country, continent and the world opens with two choices:
- **Understand the map**: a simple, wide map that stays almost still (only a little zoom and movement), made to learn
  where things are. **Details list** gives the same facts as a list for the screen reader.
- **Live map**: the real OpenStreetMap map of that place (all cities, roads and towns; zoom in down to streets).

What "Understand the map" shows:
- **City**: only motorways, main roads, rivers, canals, lakes, parks, area names and famous places
  (from Wikipedia, needs internet), drawn extra wide. Famous places are big dots: orange history, green nature,
  blue travel, purple universities. The list has famous places, areas, main roads and rivers, each with its
  distance and direction from the centre.
- **Country** (offline): the country in yellow, neighbours grey; only its main cities as big dots spread over the
  country (red = capital), its rivers, deserts, mountain ranges, plateaus, plains and its highest peaks.
- **Continent** (offline): its countries in sharp colours with their **flags** (downloaded once, then kept),
  wide oceans each in its own blue (touch one to hear its size and which countries it touches), straits in light
  blue, plains in light green, deserts, ranges, rivers, and yellow dots where it joins other continents.
- **World** (offline): only the continents in bright colours (Antarctica snow white), five big blue oceans with
  their sizes, yellow dots where continents join (Panama, Suez, Bering, Gibraltar, Bosporus and more),
  the Equator, and the biggest deserts, ranges and rivers.

Country, continent and world maps start close up so every shape is big; move with two fingers, or tap **Whole map**.

Lists: **Cities** (A–Z, 3,100 cities, with online search), **Countries** (A–Z, 242), **Continents**, **World**.
My place and Nearby are only on the home Live Map.

## Colours
| Thing | Colour |
|---|---|
| Ground | black |
| Motorway / main / secondary road | orange / yellow / pale yellow, all with a black edge |
| Street | white / light grey |
| Footpath | cyan, dashed |
| Railway | magenta, dashed |
| Water | bright blue |
| Park | bright green |
| Food / hotel / shop / health / education | orange / cyan / magenta / red / purple dots |
| Continents (world map) | Asia yellow, Africa orange, Europe purple, North America green, South America red, Oceania pink, Antarctica snow white |
| Oceans | five different bright blues, white dashed lines between them |

## Data
- Extra shops, banks and restaurants: [Overture Maps](https://overturemaps.org) places (open data), read from Overture's public PMTiles file; entries with confidence below 0.7 are left out.
- Live: OpenStreetMap through OpenFreeMap vector tiles (rebuilt about weekly), Nominatim for search, map tiles for Nearby and city areas (Overpass only as a fallback), Wikipedia for famous places of a city, flagcdn.com for flags, and OSRM (routing.openstreetmap.de) for walking routes.
- World: Natural Earth (public domain). Rebuild it with `python -I tools/build_world_data.py <download_dir> app/src/main/assets/world` (needs shapely).
- Sounds: [Navia](https://github.com/appricodes/navia) (Apache-2.0).
- On the world maps, the text labels need the internet the first time they load. Speech and touch reading work offline.

## Dev notes
- `StyleDumpTest` writes the generated map styles to `app/build/styles/` so you can validate them (`gl-style-validate`).
