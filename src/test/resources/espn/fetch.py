#!/usr/bin/env python3
"""Saves a real ESPN response as a test fixture, cut down to the parts the app reads.

  fetch.py scoreboard football/nfl 20261225 nfl-scoreboard.json 401873141,401873142
  fetch.py summary football/nfl 401873141 nfl-summary.json
  fetch.py odds football/nfl 20261231 nfl-live-odds.json 401873156
  fetch.py plays football/nfl 401873156 nfl-live-plays.json 4,9,10
  fetch.py plays baseball/mlb 401816533 mlb-plays.json 2
  fetch.py scoreboard basketball/mens-college-basketball 20261231 cbb-scoreboard.json 401920583

The third argument is a day or a game id, the last one the games to keep. For plays, the last one
is the drives to keep in football, counted from 0, and the periods in the other sports. Values are left as ESPN sent them. Long lists
are shortened: three players per table, and two of the plays that didn't score. A saved live game can't be fetched
again once it ends, so give a new one its own file.
"""
import json
import pathlib
import sys
import urllib.request

BASE = "https://site.api.espn.com/apis/site/v2/sports"
SCORE_STRIP = "https://site.web.api.espn.com/apis/v2/scoreboard/header"
TEAM = {k: 1 for k in ("id", "displayName", "abbreviation", "location", "logo", "color", "alternateColor")}
STATUS = {"clock": 1, "displayClock": 1, "period": 1,
          "type": {k: 1 for k in ("id", "name", "state", "completed", "description", "detail", "shortDetail")}}
EVENT = {
    "id": 1, "name": 1, "date": 1, "season": 1, "week": 1, "links": {"href": 1},
    "competitions": {
        "id": 1, "startDate": 1, "venue": {"fullName": 1, "address": 1}, "notes": 1, "broadcast": 1, "status": STATUS,
        "odds": {"details": 1},
        "situation": {**{k: 1 for k in ("possession", "downDistanceText", "shortDownDistanceText", "possessionText",
                                        "homeTimeouts", "awayTimeouts", "balls", "strikes", "outs")},
                      "lastPlay": {"id": 1, "text": 1}},
        "competitors": {"id": 1, "homeAway": 1, "winner": 1, "score": 1, "records": 1, "curatedRank": 1, "team": TEAM}}}
ATHLETE = {**{k: 1 for k in ("id", "firstName", "lastName", "fullName", "displayName", "shortName")},
           "position": {"abbreviation": 1}}
PLAY = {"id": 1, "text": 1, "homeScore": 1, "awayScore": 1, "period": 1, "clock": 1, "atBatId": 1, "scoringPlay": 1,
        "scoringType": 1, "type": 1, "team": {"id": 1, "abbreviation": 1}}
LINES = {k: {"line": 1, "odds": 1} for k in ("open", "close", "current")}
ODDS = {"id": 1, "shortName": 1, "status": 1, "odds": {
    "details": 1, "pointSpread": {"home": LINES, "away": LINES}, "moneyline": {"home": LINES, "away": LINES},
    "total": {"over": LINES, "under": LINES}}}
STAT = {"name": 1, "displayValue": 1, "label": 1}
SUMMARY = {
    "header": {"id": 1, "competitions": {"status": STATUS}},
    "leaders": {"team": {"id": 1, "abbreviation": 1},
                "leaders": {"name": 1, "displayName": 1,
                            "leaders": {"displayValue": 1, "value": 1, "athlete": ATHLETE}}},
    "scoringPlays": PLAY, "plays": PLAY, "keyEvents": PLAY,
    "boxscore": {
        "teams": {"homeAway": 1, "team": {"id": 1, "abbreviation": 1}, "statistics": {**STAT, "stats": STAT}},
        "players": {"team": {"id": 1, "abbreviation": 1},
                    "statistics": {"name": 1, "type": 1, "labels": 1, "totals": 1,
                                   "athletes": {"athlete": ATHLETE, "stats": 1, "starter": 1, "batOrder": 1,
                                                "position": {"abbreviation": 1}}}}}}

PLAY_BY_PLAY = {k: 1 for k in ("id", "text", "homeScore", "awayScore", "period", "clock", "scoringPlay", "outs",
                               "summaryType")}
PLAY_BY_PLAY |= {"type": {"text": 1, "type": 1}, "team": {"id": 1, "displayName": 1},
                 "start": {"down": 1, "downDistanceText": 1, "possessionText": 1}}
DRIVE = {k: 1 for k in ("id", "description", "start", "end", "timeElapsed", "yards", "isScore", "offensivePlays",
                        "displayResult")} | {"team": {"id": 1, "abbreviation": 1}, "plays": PLAY_BY_PLAY}
PLAYS = {
    "header": {"id": 1, "competitions": {"status": STATUS, "competitors": {
        "homeAway": 1, "team": {"id": 1, "abbreviation": 1, "displayName": 1}}}},
    "drives": {"previous": DRIVE, "current": DRIVE}, "plays": PLAY_BY_PLAY, "keyEvents": PLAY_BY_PLAY,
    "commentary": {"sequence": 1, "time": 1, "text": 1, "play": PLAY_BY_PLAY}}


def keep(value, shape):
    if isinstance(value, list):
        return [keep(item, shape) for item in value]
    if shape == 1 or not isinstance(value, dict):
        return value
    return {key: keep(value[key], shape[key]) for key in value if key in shape}


def some_plays(plays):
    scoring = [play for play in plays if play.get("scoringPlay")]
    others = [play for play in plays if not play.get("scoringPlay")][:2]
    return others + scoring


def some_periods(plays, periods):
    """The plays of these periods, and the ones without a period that come between them."""
    kept, wanted = [], False
    for play in plays:
        period = play.get("play", play).get("period")
        wanted = period["number"] in periods if period else wanted
        if wanted:
            kept.append(play)
    return kept


def main():
    kind, league, what, name = sys.argv[1:5]
    query = f"scoreboard?limit=500&dates={what}" if kind == "scoreboard" else f"summary?event={what}"
    url = f"{BASE}/{league}/{query}"
    if kind == "odds":
        url = f"{SCORE_STRIP}?sport={league.replace('/', '&league=')}&dates={what}"
    if league == "basketball/mens-college-basketball" and kind in ("scoreboard", "odds"):
        url += "&groups=50"  # all of Division I
    with urllib.request.urlopen(url, timeout=30) as response:
        full = json.load(response)
    if kind == "scoreboard":
        ids = sys.argv[5].split(",")
        result = {"events": [keep(event, EVENT) for event in full["events"] if event["id"] in ids]}
        for event in result["events"]:
            event["links"] = event["links"][:1]
    elif kind == "odds":
        ids = sys.argv[5].split(",")
        events = full["sports"][0]["leagues"][0]["events"]
        result = {"sports": [{"leagues": [{"events": [keep(e, ODDS) for e in events if e["id"] in ids]}]}]}
    elif kind == "plays":
        result = keep(full, PLAYS)
        wanted = [int(number) for number in sys.argv[5].split(",")]
        for key in ("plays", "keyEvents", "commentary"):
            if key in result:
                result[key] = some_periods(result[key], wanted)
        if "drives" in result:
            result["drives"]["previous"] = [result["drives"]["previous"][index] for index in wanted]
    else:
        result = keep(full, SUMMARY)
        for key in ("plays", "keyEvents"):
            if key in result:
                result[key] = some_plays(result[key])
        for team in result.get("boxscore", {}).get("players", []):
            for table in team["statistics"]:
                table["athletes"] = table["athletes"][:3]
    pathlib.Path(__file__).with_name(name).write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n")


main()
