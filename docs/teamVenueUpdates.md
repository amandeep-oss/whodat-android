# Updating Team Venues

PlayerNumber bundles arena and stadium names and coordinates in its Kotlin team lists. When a team moves or a venue changes names, run the venue updater from the repository root.

```sh
python3 scripts/update_team_venues.py
```

The script reads the current venue tables for the [NBA](https://en.wikipedia.org/wiki/List_of_NBA_arenas#Current_arenas), [NHL](https://en.wikipedia.org/wiki/List_of_National_Hockey_League_arenas#Current_arenas), [NFL](https://en.wikipedia.org/wiki/List_of_current_NFL_stadiums#Current), [MLB](https://en.wikipedia.org/wiki/List_of_current_Major_League_Baseball_stadiums#Stadiums), and [MLS](https://en.wikipedia.org/wiki/List_of_Major_League_Soccer_stadiums#Current_stadiums). It fetches primary coordinates from the linked venue articles in batches. [MediaWiki coordinates API](https://www.mediawiki.org/wiki/Extension:GeoData#prop=coordinates)

The script writes resolved venue blocks and preserves existing blocks for missing or ambiguous matches, missing coordinates, and request failures. It processes all five leagues and exits with status 1 if any venues remain unresolved. Successful updates are saved even when a run has unresolved venues.

## Handling exceptions

- If the bundled team name differs from Wikipedia's, add the bundled name and Wikipedia name to `TEAM_ALIASES` in `scripts/update_team_venues.py`.
- If a linked venue article has missing or incorrect coordinates, add its article title and verified latitude and longitude to `VENUE_COORD_OVERRIDES`.
- For a new team, add its entry to the corresponding Kotlin team file before running the updater.

## Reviewing the refresh

Review the Git diff, especially venue moves, temporary homes, and large coordinate changes. Verify those changes against team or league sources. Then assemble the debug APKs.

```sh
./gradlew assembleDebug --quiet --console=plain
```
