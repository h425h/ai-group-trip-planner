# TripDump destination and photo library

The shipped catalog contains **32 countries, 65 cities and 130 named attractions**. Every city has two attraction suggestions and bilingual English/Chinese search aliases. The 195 city/attraction image placements use 192 distinct real photographs. Three placements intentionally share the same photograph when a city's lead photograph depicts its featured landmark.

## Sources and selection

`src/main/resources/static/data/destinations.json` is the application asset. `scripts/destination_seeds.py` contains the human-curated places, original short descriptions and Chinese aliases. `scripts/build_destination_library.py` resolves named Wikipedia articles, geographic coordinates, photo files and exact attribution metadata through the official Wikimedia APIs.

The selection covers Australia, New Zealand, East and Southeast Asia, India, the Middle East, Europe, North and South America, and Africa. It is an editorial discovery collection rather than a ranking based on visitor statistics. Countries and cities can still be entered manually in the application.

Photographs are linked to their named article. Ten automatic lead selections were explicitly replaced because they were flags, logos, maps, satellite imagery or an unhelpful detail image. Replacements were selected from the relevant article's actual image list. PNGs retained for Amsterdam and Nice are photographic images. No generated photographs, keyword-based random image services or arbitrary generic scenery are used.

The image record preserves the original file URL, file description page, photographer attribution, exact reported license, license URL, filename and source article. Of the 192 unique files, 184 are on Wikimedia Commons and eight are hosted on English Wikipedia. A photographer's license is recorded as reported by the file metadata; it is not replaced by Wikipedia's article-text license. English Wikipedia files can carry additional jurisdiction-specific architectural restrictions on their linked file pages, so the metadata is not a claim that every possible commercial use is cleared worldwide.

Relevant source documentation:

- [MediaWiki PageImages API](https://www.mediawiki.org/wiki/API:Pageimages)
- [CommonsMetadata: imageinfo attribution fields](https://www.mediawiki.org/wiki/Extension:CommonsMetadata)
- [Wikimedia's per-file license guidance](https://attribution.wikimedia.org/attribution-signals/license.html)
- [Wikimedia Commons machine-readable data](https://commons.wikimedia.org/wiki/Commons:Machine-readable_data)

Coordinates come from the named article's coordinates, with Wikidata P625 fallbacks for [Itsukushima Shrine](https://www.wikidata.org/wiki/Q191763) and [Promenade des Anglais](https://www.wikidata.org/wiki/Q1849491). Every place includes a `coordinateSourceUrl`. Coordinates identify a place rather than a guaranteed accessible entrance. Nearby day trips such as Borobudur, the Giza pyramids and Chichén Itzá are explicitly described as excursions.

## Verification

All **192 unique photo URLs returned HTTP 200 and an `image/` Content-Type** during generation. The exact UTC timestamp, per-URL status and MIME type are retained in `docs/destination-photo-verification.json`. Catalog fields, country references, unique city IDs, coordinate ranges, numeric suggested durations and required attribution fields were also validated. This is URL availability and source-identity verification; it is not a claim that each of 192 photographs underwent a separate manual visual review.

Images are hosted remotely and can change or become unavailable after verification. The catalog requires no API key at runtime. Its short descriptions are original editorial copy; duration values are suggested planning blocks, not verified opening hours, bookings, accessibility guarantees or travel-time estimates. Longer excursions have larger planning blocks, and should be reviewed by the traveller before use.

To rebuild, from the project directory run:

```sh
python3 scripts/build_destination_library.py
```

Use `--refresh` to bypass the temporary public-metadata cache under `/tmp/tripdump-destination-metadata-cache`. The build publishes only after all required photo attribution and coordinates are present and all image URL checks pass. It uses a maximum of six simultaneous read-only image HEAD requests and never sends application or user credentials.
