<img src="images/play-store-rounded.webp" alt="Got Your Number app icon" width="256" height="256"/> &nbsp;&nbsp;
<a href="https://play.google.com/store/apps/details?id=ca.amandeep.playernumber.app"><img src="images/play_store_qr_code.webp" alt="Scan the QR code or click to open Got Your Number on Google Play" height="256"/></a>

# Got Your Number

You can see number 27 from your seat, but who’s wearing it? Pick the game and enter **27** to see who wears that number on either team.

[Download on Google Play](https://play.google.com/store/apps/details?id=ca.amandeep.playernumber.app) · [Privacy policy](https://public-content-hosting.amandeep.ca/apps/playernumber/privacy)

## Features

* Browse today’s MLB, MLS, NBA, NFL, and NHL games or pick two teams yourself.
* Find the closest game with Nearby Games. Approximate location is enough, and you can always pick a game without sharing your location.
* Look up a jersey number on both rosters at once.
* Use light or dark mode.

## Development

[![Build with Gradle](https://github.com/amandeep-oss/whodat-android/actions/workflows/gradle.yml/badge.svg)](https://github.com/amandeep-oss/whodat-android/actions/workflows/gradle.yml)

Got Your Number uses Kotlin, Jetpack Compose, Android ViewModels, and Kotlin Flow. It runs on Android 10 (API 29) and later.

With JDK 25 and Android SDK Platform 37.2 installed, build the debug APKs for both flavors from the repository root.

```sh
./gradlew assembleDebug --quiet --console=plain
```

Use `./gradlew :app:assembleFullRelease` to build only the regular release APK. The `assembleRelease` task builds both flavors.

The app fetches games and rosters from ESPN. Venue names and coordinates ship with the app. See [Updating team venues](docs/teamVenueUpdates.md) for how to refresh them from Wikipedia.

## README images

The [rounded app icon](images/play-store-rounded.webp) sits beside a Google Play badge. To regenerate the badge and [standalone QR code](images/play_store_qr_code_only.webp), install `qrencode`, `rsvg-convert`, ImageMagick, and `zbarimg`, then run the generator.

```sh
python3 scripts/generate_readme_images.py
```

The generator decodes both WebP files and a copy of the badge at its 256-pixel README height. It checks that all three point to this app’s Google Play listing.

## Screenshots

<a href="images/frames/output/jersey_number.webp?raw=true"><img src="images/frames/output/jersey_number.webp" alt="Jersey number lookup showing matches on both teams" width="45%"/></a>
<a href="images/frames/output/search_game.webp?raw=true"><img src="images/frames/output/search_game.webp" alt="Searching for a game by team" width="45%"/></a>

<a href="images/frames/output/geolocate.webp?raw=true"><img src="images/frames/output/geolocate.webp" alt="Nearby Games finding a matchup at the stadium" width="45%"/></a>
<a href="images/frames/output/night_and_day.webp?raw=true"><img src="images/frames/output/night_and_day.webp" alt="Light and dark views of the same matchup" width="45%"/></a>

To refresh the screenshots, start Docker and set `MARKETING_TOOLS_REPO_DIR` to your local checkout of [App Store Screenshot Tools](https://github.com/amandeepg/AppStoreMarketingScreenshotsTools). The script renders the Compose previews, applies the [frames and captions](images/frames/marketing_jobs.yaml), and exports the four WebPs above.

```sh
./scripts/generate_marketing_screenshots.sh --webp
```

## DeltaDrop phone preview

Build **Got Your Number Test** (`ca.amandeep.playernumber.app.phonepreview`) with

```sh
./gradlew :app:assemblePhonePreviewRelease --quiet --console=plain
```

The signed APK at `app/build/outputs/apk/phonePreview/release/app-phonePreview-release.apk` installs alongside the regular app with separate data. Use this variant for DeltaDrop.
