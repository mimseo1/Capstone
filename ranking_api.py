"""Read ranking data from the Capstone Spring Boot service."""

import json
from urllib.parse import urlencode
from urllib.request import urlopen


def _get_json(base_url, path, **params):
    url = f"{base_url.rstrip('/')}{path}"
    if params:
        url = f"{url}?{urlencode(params)}"
    with urlopen(url, timeout=5) as response:
        return json.load(response)


def fetch_seasons(base_url):
    return _get_json(base_url, "/api/seasons")


def fetch_rankings(base_url, season, name):
    records = []
    page = 0
    while True:
        result = _get_json(
            base_url, f"/api/seasons/{season}/rankings", name=name, page=page, size=100
        )
        for item in result["items"]:
            record = item["record"]
            stats = record["stats"]
            records.append({
                "연도": record["season"],
                "투수명": item["name"],
                "PAI": stats["pai"],
                "ERA*": stats["eraPlus"],
                "PAI_orig": stats["originalPai"],
                "FIP*": stats["fipPlus"],
                "K/9": stats["strikeoutsPerNine"],
                "BB/9": stats["walksPerNine"],
                "HR/9": stats["homeRunsPerNine"],
                "팀": ", ".join(record["teams"]),
                "선수 ID": item["pitcherId"],
            })
        if not result["hasNext"]:
            return records
        page += 1
