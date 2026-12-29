# Halal Finder

Android app that checks a product's halal status by barcode.

- Scan a barcode with the camera or enter it manually
- Looked up against the Open Food Facts halal database (halalopenfoodfacts.org, with world.openfoodfacts.org fallback)
- Result: HALAL / HARAM / DOUBTFUL / NOT FOUND, with findings, product details and ingredients
- Recent checks history
- In-app update via `version.json` in this repo

**Note:** this is an ingredient-based screening, not an official halal certification.

## Download

Grab `HalalFinder.apk` from the repo root (raw URL): https://github.com/ZenithStellar/halal-finder/raw/main/HalalFinder.apk

## Build

```
gradle assembleDebug
```
