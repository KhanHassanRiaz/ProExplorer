# ProExplorer: what it is for

## Today: exploring

ProExplorer is first a map to **explore**. A visually impaired person slides a finger and finds
out what is around them, and how the world is laid out: streets, shops, banks, rivers, cities,
countries. The developer, who is visually impaired, uses it for exactly this and wants it to
keep that feeling of exploring.

Every new feature should be judged by this first: does it let someone understand more of a place
by listening and touching?

## Later: getting there

The same map will later be used for:

- directions and turn-by-turn walking,
- choosing and following routes,
- measuring distances.

Some of this exists already (walking directions, aim at a place, distance from you).

## Principles

1. **As rich as possible.** More named streets, shops and landmarks is always better.
2. **Free and open data first.** OpenStreetMap for roads and shapes, Overture Maps for shops and
   businesses, Natural Earth for the world. No key or payment needed to use the app.
3. **Google is optional.** Only with the user's own key. A free demo key gives Google search and
   address, not Google's map.
4. **Never state a guess as a fact.** A blind user cannot check it by looking. Anything worked out
   by the app is spoken as "probably".
5. **Short, clear speech.** Say what it is and where it is.

## Known gap: streets without names

Measured on 2026-12-25 around three points in Lahore (600 m each, OpenStreetMap roads from
tertiary up to living street, by length without a name): Gulberg 28%, Samanabad 48%,
Iqbal Town 70%. Nearly all are residential lanes.

What does **not** close the gap:

- **Overture roads.** In the Iqbal Town and Samanabad tiles checked, every road segment comes
  from OpenStreetMap.
- **Guessing from shop addresses.** Only 1 to 3 unnamed streets per area had any numbered-street
  address beside them, and none had two that agreed.

Done:

- An unnamed street is described by the named road it leads off and a place beside it
  ("street without a name, off Ferozepur Road, near Al Fatah").

Still to do:

- let users name a street themselves and keep it on the phone,
- send those names to OpenStreetMap, so everyone gets them (the live map is rebuilt from
  OpenStreetMap about weekly).
