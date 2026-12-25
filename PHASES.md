# ProExplorer — Build Phases

An Android map for blind and low-vision people. Every street, shop, river, country
and ocean can be **read aloud by touch** (TalkBack or the app's own voice), and the
map itself is drawn in **high-contrast, sharp colours** for people with some vision.

## Data sources (all open, all real)

| What | Source | How fresh |
|------|--------|-----------|
| Live street map (roads, shops, hotels, parks, buildings) | OpenStreetMap vector tiles from **OpenFreeMap** (no API key) | Rebuilt from OSM about every week |
| Search places / cities | OpenStreetMap **Nominatim** | Live |
| "What is around me" lists, city areas | OpenStreetMap **Overpass API** | Live (minutes old) |
| World, continents, countries, rivers, mountains, deserts, oceans | **Natural Earth** (public domain), bundled offline | Stable geography |
| Touch sounds (earcons) | **Navia** (appricodes/navia, Apache-2.0) | — |

## Phases

### Phase 1 — Foundation ✅
- Kotlin + Jetpack Compose project, MapLibre map engine.
- Home: **Live Map** and **Explore the World**.
- Explore the World: **Cities**, **Countries**, **Continents**, **World**.
- High-contrast theme (black background, yellow/white/cyan, large text, big buttons).
- Speech engine (TextToSpeech) + earcon sound player.

### Phase 2 — Live Map ✅
- High-contrast OSM style: thick bright roads, bright water/park colours, coloured place dots by category, large haloed labels.
- **Touch exploration**: slide a finger over the map → hear the street, shop, hotel, park under it (works with TalkBack on: hover events; Android 13+: touch pass-through).
- Big buttons: move N/S/E/W, zoom in/out, "Where am I", my location.
- Search any place or city (Nominatim).
- **Nearby list**: every named street and place around the map centre, sorted by distance with clock direction ("Cafe X, 40 metres, 2 o'clock").

### Phase 3 — World data pipeline ✅
- Python script `tools/build_world_data.py` downloads Natural Earth, simplifies it, and precomputes:
  country neighbours (shared borders), coastlines/oceans each country touches,
  which cities, rivers, mountains and deserts are in each country, continent connections.

### Phase 4 — World & Continents ✅
- World map: every country coloured by continent, oceans, seas, major rivers, deserts, mountain ranges, all labelled.
- Continents: pick a continent → its countries, who borders whom, mountain ranges, deserts, rivers, oceans, and how it connects to other continents.

### Phase 5 — Countries ✅
- Alphabetical list + search. Open a country → its cities, mountains, rivers, deserts, neighbours, all touch-readable and in a list.

### Phase 6 — Cities ✅
- Alphabetical list + search of world cities. Open a city → live OSM map of it plus a list of its major areas (suburbs, neighbourhoods) and landmarks fetched live.

> Status (2026-11-27): phases 1–6 are built and the APK compiles. They have not been tested on a phone yet.

### Phase 7 — Guidance and settings ✅ (built 2026-11-28, not yet tested on a phone)
- Tap any place in Search, Nearby or Areas to get three choices: **Walking directions**, **Aim at it**, **Show on map**.
- **Aim**: repeats the distance and direction as they change ("Cafe X, 40 metres, 2 o'clock"), and says when you arrive.
- **Walking directions** use OSRM on OpenStreetMap paths (FOSSGIS server, foot profile). They warn "In 40 metres, turn left onto ...",
  say "Now, turn left", find a new route if you leave this one, and say when you arrive. The route is drawn as a thick magenta line.
  Buttons: Repeat, Steps (the whole route as a list), Stop.
- **Clock directions** come from the phone's compass ("2 o'clock" = slightly to the right). They can be switched to north/east/south/west.
- **Settings**: speech speed, clock directions, "say distance from me while exploring", and an Urdu voice with Urdu place names.
- The screen stays on while guidance runs.

### Phase 7b — Two modes: Live map + Understand the map ✅ (2026-11-28, checked with phone screenshots)
- Every city, country, continent and the world: choose **Understand the map** (simple, wide, almost fixed) or **Live map** (real OSM).
- City: main roads, rivers, parks, areas, famous places from Wikipedia. Country: spread-out main cities, own rivers/regions.
- Continent: flags, oceans each its own blue with size facts, straits, plains, join points. World: continents only, Antarctica snow white, Equator, join points.

### Phase 8 — Next (planned)
- Guidance that keeps running with the screen off (a foreground service).
- Download a city for offline use (MapLibre offline regions).
- Full Urdu menus and spoken messages.
- Aim at the point under your finger. Choose between several routes.
