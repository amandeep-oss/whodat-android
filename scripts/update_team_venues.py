#!/usr/bin/env python3
from __future__ import annotations

import json
import re
import time
import unicodedata
from codecs import decode
from dataclasses import dataclass, field
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from html.parser import HTMLParser
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import unquote, urlencode, urlsplit
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
TEAM_DATA = ROOT / "app/src/main/java/ca/amandeep/playernumber/data"
WIKIPEDIA = "https://en.wikipedia.org"

USER_AGENT = "PlayerNumberVenueUpdater/1.0 (https://github.com/amandeep-oss/whodat-android)"
REQUEST_DELAY_SEC = 1.0
HTTP_RETRY_MAX = 3
HTTP_RETRY_BACKOFF_SEC = 5.0
HTTP_TIMEOUT_SEC = 15
COORDINATE_BATCH_SIZE = 50


@dataclass(frozen=True)
class LeagueSource:
    file: Path
    article: str
    section: str


LEAGUES = {
    "NBA": LeagueSource(TEAM_DATA / "NbaTeams.kt", "List_of_NBA_arenas", "Current_arenas"),
    "NHL": LeagueSource(TEAM_DATA / "NhlTeams.kt", "List_of_National_Hockey_League_arenas", "Current_arenas"),
    "NFL": LeagueSource(TEAM_DATA / "NflTeams.kt", "List_of_current_NFL_stadiums", "Current"),
    "MLB": LeagueSource(TEAM_DATA / "MlbTeams.kt", "List_of_current_Major_League_Baseball_stadiums", "Stadiums"),
    "MLS": LeagueSource(TEAM_DATA / "MlsTeams.kt", "List_of_Major_League_Soccer_stadiums", "Current_stadiums"),
}

# Keys are the venue article titles linked from the league tables.
VENUE_COORD_OVERRIDES: dict[str, tuple[float, float]] = {}

# Keys are the bundled team names, values are the names used in Wikipedia's league tables.
TEAM_ALIASES = {
    "LAFC": "Los Angeles FC",
    "Vancouver Whitecaps": "Vancouver Whitecaps FC",
}


@dataclass(frozen=True)
class TeamEntry:
    name: str
    abbreviation: str


@dataclass(frozen=True)
class VenueInfo:
    name: str
    lat: float
    long: float


@dataclass(frozen=True)
class WikipediaVenue:
    name: str
    article: str


class VenueLookupError(Exception):
    pass


class HttpClient:
    def __init__(self) -> None:
        self._last_request_at = float("-inf")
        self._rate_limited = False

    def fetch(self, path: str) -> str:
        if self._rate_limited:
            raise VenueLookupError("Wikipedia skipped after repeated HTTP 429 responses")

        request = Request(f"{WIKIPEDIA}{path}", headers={"User-Agent": USER_AGENT})
        for attempt in range(HTTP_RETRY_MAX + 1):
            delay = REQUEST_DELAY_SEC - (time.monotonic() - self._last_request_at)
            if delay > 0:
                time.sleep(delay)
            self._last_request_at = time.monotonic()
            try:
                with urlopen(request, timeout=HTTP_TIMEOUT_SEC) as response:
                    return response.read().decode("utf-8")
            except HTTPError as error:
                if error.code not in (429, 503) or attempt == HTTP_RETRY_MAX:
                    self._rate_limited = error.code == 429
                    raise
                delay = max(
                    HTTP_RETRY_BACKOFF_SEC * (attempt + 1),
                    retry_after_seconds(error.headers.get("Retry-After", "")),
                )
                print(f"Wikipedia returned HTTP {error.code}. Retrying in {delay:g} seconds.", flush=True)
                time.sleep(delay)
        raise AssertionError("HTTP retry loop ended without a response")


def retry_after_seconds(value: str) -> float:
    if value.isdecimal():
        return float(value)
    try:
        retry_at = parsedate_to_datetime(value)
    except ValueError:
        return 0
    if retry_at.tzinfo is None:
        retry_at = retry_at.replace(tzinfo=timezone.utc)
    return (retry_at - datetime.now(timezone.utc)).total_seconds()


def normalize(text: str) -> str:
    folded = unicodedata.normalize("NFKD", text.casefold())
    return "".join(char for char in folded if char.isascii() and char.isalnum())


def decode_kotlin_string(value: str) -> str:
    return decode(value.encode("ascii", errors="backslashreplace"), "unicode_escape")


def escape_kotlin_string(value: str) -> str:
    escaped = []
    for char in value:
        if char in ('\\', '"', '$'):
            escaped.append("\\" + char)
        elif 32 <= ord(char) < 127:
            escaped.append(char)
        else:
            utf16 = char.encode("utf-16-be")
            for index in range(0, len(utf16), 2):
                code_unit = int.from_bytes(utf16[index : index + 2], "big")
                escaped.append(f"\\u{code_unit:04X}")
    return "".join(escaped)


@dataclass
class TableCell:
    text: list[str] = field(default_factory=list)
    links: list[tuple[str, str]] = field(default_factory=list)
    colspan: int = 1


def wikipedia_article(href: str) -> str | None:
    url = urlsplit(href)
    if url.fragment or url.query or url.netloc not in ("", "en.wikipedia.org"):
        return None
    if url.path.startswith("/wiki/"):
        path = url.path.removeprefix("/wiki/")
    elif url.path.startswith("./"):
        path = url.path.removeprefix("./")
    else:
        return None
    title = unquote(path).replace("_", " ")
    return title if title and ":" not in title else None


class CurrentVenueTables(HTMLParser):
    def __init__(self, section: str) -> None:
        super().__init__()
        self.section = section
        self.tables: list[list[list[TableCell]]] = []
        self._in_section = False
        self._table_depth = 0
        self._table: list[list[TableCell]] | None = None
        self._row: list[TableCell] | None = None
        self._cell: TableCell | None = None
        self._link: tuple[str, list[str]] | None = None

    def handle_starttag(self, tag: str, attributes: list[tuple[str, str | None]]) -> None:
        attrs = dict(attributes)
        if tag in ("h1", "h2", "h3", "h4", "h5", "h6") and self._table_depth == 0:
            self._in_section = attrs.get("id") == self.section
        if tag == "span" and attrs.get("id") == self.section:
            self._in_section = True
        if not self._in_section:
            return
        if tag == "table":
            self._table_depth += 1
            classes = (attrs.get("class") or "").split()
            if self._table_depth == 1 and "wikitable" in classes:
                self._table = []
        if self._table_depth != 1 or self._table is None:
            return

        if tag == "tr":
            self._row = []
        elif tag in ("td", "th") and self._row is not None:
            span = attrs.get("colspan") or "1"
            self._cell = TableCell(colspan=int(span) if span.isdecimal() else 1)
        elif tag == "a" and self._cell is not None:
            title = wikipedia_article(attrs.get("href") or "")
            if title:
                self._link = (title, [])

    def handle_data(self, text: str) -> None:
        if self._table_depth == 1 and self._cell is not None:
            self._cell.text.append(text)
            if self._link is not None:
                self._link[1].append(text)

    def handle_endtag(self, tag: str) -> None:
        if self._table_depth == 1 and self._table is not None:
            if tag == "a" and self._link is not None and self._cell is not None:
                article, text = self._link
                self._cell.links.append((article, " ".join("".join(text).split())))
                self._link = None
            elif tag in ("td", "th") and self._cell is not None and self._row is not None:
                self._row.extend([self._cell] * self._cell.colspan)
                self._cell = None
            elif tag == "tr" and self._row is not None:
                self._table.append(self._row)
                self._row = None
            elif tag == "table":
                self.tables.append(self._table)
                self._table = None
        if tag == "table" and self._table_depth > 0:
            self._table_depth -= 1


def parse_league_table(html: str, section: str) -> dict[str, set[WikipediaVenue]]:
    parser = CurrentVenueTables(section)
    parser.feed(html)
    parser.close()
    for table in parser.tables:
        for index, row in enumerate(table):
            headers = [normalize("".join(cell.text)) for cell in row]
            team_columns = [column for column, value in enumerate(headers) if value in ("team", "teams")]
            venue_columns = [column for column, value in enumerate(headers) if value in ("name", "arena", "stadium")]
            if len(team_columns) != 1 or len(venue_columns) != 1 or "location" not in headers:
                continue

            team_column, venue_column = team_columns[0], venue_columns[0]
            venues: dict[str, set[WikipediaVenue]] = {}
            for entry in table[index + 1:]:
                if len(entry) != len(row):
                    continue
                candidates = {
                    WikipediaVenue(name=name, article=article)
                    for article, name in entry[venue_column].links
                    if name
                }
                if not candidates:
                    continue
                for team_article, team_label in entry[team_column].links:
                    for team_name in (team_article, team_label):
                        if team_name:
                            venues.setdefault(normalize(team_name), set()).update(candidates)
            if venues:
                return venues
    raise VenueLookupError(f"current venues table {section!r} was not found or had no usable rows")


def fetch_coordinates(client: HttpClient, articles: list[str]) -> dict[str, tuple[float, float]]:
    params = urlencode({
        "action": "query",
        "prop": "coordinates",
        "titles": "|".join(articles),
        "redirects": "1",
        "format": "json",
        "formatversion": "2",
        "coprimary": "primary",
        "colimit": COORDINATE_BATCH_SIZE,
    })
    payload = json.loads(client.fetch(f"/w/api.php?{params}"))
    query = payload.get("query") if isinstance(payload, dict) else None
    if not isinstance(query, dict) or not isinstance(query.get("pages"), list):
        raise VenueLookupError("Wikipedia did not return a coordinates result")

    aliases = {}
    for key in ("normalized", "redirects"):
        mappings = query.get(key, [])
        if not isinstance(mappings, list):
            raise VenueLookupError(f"Wikipedia returned invalid {key} titles")
        for item in mappings:
            if isinstance(item, dict) and isinstance(item.get("from"), str) and isinstance(item.get("to"), str):
                aliases[item["from"]] = item["to"]
    positions: dict[str, tuple[float, float]] = {}
    for page in query["pages"]:
        if not isinstance(page, dict) or not isinstance(page.get("title"), str):
            continue
        coords = page.get("coordinates")
        if not isinstance(coords, list) or len(coords) != 1:
            continue
        point = coords[0]
        if not isinstance(point, dict) or point.get("globe") != "earth":
            continue
        lat, lon = point.get("lat"), point.get("lon")
        if type(lat) in (int, float) and type(lon) in (int, float) and -90 <= lat <= 90 and -180 <= lon <= 180:
            positions[page["title"]] = (lat, lon)

    matched = {}
    for article in articles:
        title = article
        seen = set()
        while title in aliases and title not in seen:
            seen.add(title)
            title = aliases[title]
        if title in positions:
            matched[article] = positions[title]
    return matched


def parse_team_entries(path: Path) -> list[TeamEntry]:
    entries: list[TeamEntry] = []
    in_team = False
    current_name: str | None = None
    current_abbr: str | None = None
    for line in path.read_text().splitlines():
        if "Team(" in line:
            in_team = True
            current_name = None
            current_abbr = None
            continue
        if not in_team:
            continue
        name_match = re.search(r"\bname\s*=\s*\"([^\"]+)\"", line)
        if name_match and current_name is None:
            current_name = decode_kotlin_string(name_match.group(1))
        abbr_match = re.search(r"\babbreviation\s*=\s*\"([^\"]+)\"", line)
        if abbr_match:
            current_abbr = abbr_match.group(1)
        if "roster =" in line:
            if current_name and current_abbr:
                entries.append(TeamEntry(name=current_name, abbreviation=current_abbr))
            in_team = False
    return entries


def build_venue_lines(indent: str, info: VenueInfo) -> list[str]:
    name = escape_kotlin_string(info.name)
    lat = f"{info.lat:.6f}"
    long = f"{info.long:.6f}"
    inner = indent + "    "
    inner2 = indent + "        "
    inner3 = indent + "            "
    inner4 = indent + "                "
    return [
        f"{indent}venue =",
        f"{inner}TeamVenue(",
        f"{inner2}name = \"{name}\",",
        f"{inner2}location =",
        f"{inner3}VenueLocation(",
        f"{inner4}lat = {lat},",
        f"{inner4}long = {long},",
        f"{inner3}),",
        f"{inner}),",
    ]


def update_team_file(path: Path, venue_by_abbr: dict[str, VenueInfo]) -> list[str]:
    original = path.read_text()
    output: list[str] = []
    in_team = False
    has_existing_venue = False
    skipping_venue = False
    current_abbr: str | None = None
    missing: list[str] = []

    for line in original.splitlines(keepends=True):
        if "Team(" in line:
            in_team = True
            has_existing_venue = False
            skipping_venue = False
            current_abbr = None
            output.append(line)
            continue

        if in_team:
            abbr_match = re.search(r"\babbreviation\s*=\s*\"([^\"]+)\"", line)
            if abbr_match:
                current_abbr = abbr_match.group(1)

            replacement = venue_by_abbr.get(current_abbr) if current_abbr else None
            if re.match(r"\s*venue\s*=", line):
                has_existing_venue = True
                skipping_venue = replacement is not None

            roster_match = re.match(r"(\s*)roster\s*=", line)
            if roster_match:
                if replacement is not None:
                    venue_lines = build_venue_lines(roster_match.group(1), replacement)
                    output.extend(f"{venue_line}\n" for venue_line in venue_lines)
                elif not has_existing_venue:
                    missing.append(current_abbr or "<unknown>")
                in_team = False
                skipping_venue = False

            if skipping_venue:
                continue

        output.append(line)

    updated = "".join(output)
    if updated != original:
        path.write_text(updated)
    return missing


def main() -> None:
    client = HttpClient()
    teams = {league: parse_team_entries(source.file) for league, source in LEAGUES.items()}
    matched: dict[str, dict[TeamEntry, WikipediaVenue]] = {league: {} for league in LEAGUES}
    unresolved: dict[str, list[str]] = {league: [] for league in LEAGUES}

    for league, source in LEAGUES.items():
        try:
            venues = parse_league_table(client.fetch(f"/wiki/{source.article}"), source.section)
        except (VenueLookupError, OSError, ValueError) as error:
            unresolved[league].append(f"Could not read {source.article}: {error}")
            continue

        for team in teams[league]:
            alias = TEAM_ALIASES.get(team.name, team.name)
            candidates = venues.get(normalize(team.name), set()) | venues.get(normalize(alias), set())
            if len(candidates) == 1:
                matched[league][team] = next(iter(candidates))
            else:
                reason = "no current venue match" if not candidates else "multiple current venue matches"
                unresolved[league].append(f"{team.name} ({team.abbreviation}) - {reason}")

    all_articles = {venue.article for matches in matched.values() for venue in matches.values()}
    articles = sorted(all_articles - VENUE_COORD_OVERRIDES.keys())
    coordinates = VENUE_COORD_OVERRIDES.copy()
    coordinate_errors: dict[str, str] = {}
    for offset in range(0, len(articles), COORDINATE_BATCH_SIZE):
        batch = articles[offset:offset + COORDINATE_BATCH_SIZE]
        try:
            coordinates.update(fetch_coordinates(client, batch))
        except (VenueLookupError, OSError, ValueError) as error:
            coordinate_errors.update(dict.fromkeys(batch, f"coordinate lookup failed: {error}"))

    for league, source in LEAGUES.items():
        venue_by_abbr: dict[str, VenueInfo] = {}
        for team, venue in matched[league].items():
            coords = coordinates.get(venue.article)
            if coords is None:
                reason = coordinate_errors.get(venue.article, "no primary coordinates")
                unresolved[league].append(f"{team.name} ({team.abbreviation}) - {venue.article}: {reason}")
            else:
                venue_by_abbr[team.abbreviation] = VenueInfo(venue.name, *coords)

        missing = update_team_file(source.file, venue_by_abbr)
        unresolved[league].extend(f"Missing venue data for abbreviation {abbr}" for abbr in missing)
        print(f"{league}: resolved {len(venue_by_abbr)} of {len(teams[league])} venues in {source.file.name}.")

    if any(unresolved.values()):
        print("\nUnresolved venues (existing entries were kept where available):")
        for league, items in unresolved.items():
            if items:
                print(f"{league}:")
                for item in items:
                    print(f" - {item}")
        raise SystemExit(1)

    print("\nAll teams updated successfully.")


if __name__ == "__main__":
    main()
