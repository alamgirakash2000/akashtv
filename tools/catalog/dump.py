"""Pull the full Xtream catalog into data/raw for offline analysis.

Credentials come from secrets/akashtv.env. They are never printed. Request
errors are reported by action name only, never by URL.
"""
import json
import random
import sys
import time
from pathlib import Path

import requests
from dotenv import dotenv_values

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / "data" / "raw"
RAW.mkdir(parents=True, exist_ok=True)

env = dotenv_values(ROOT / "secrets" / "akashtv.env")
SERVER = env["XTREAM_SERVER"].rstrip("/")
if not SERVER.startswith("http"):
    SERVER = "http://" + SERVER
AUTH = {"username": env["XTREAM_USERNAME"], "password": env["XTREAM_PASSWORD"]}

session = requests.Session()
session.headers["User-Agent"] = "AkashTV/1.0"


def api(action=None, **params):
    query = dict(AUTH)
    if action:
        query["action"] = action
    query.update(params)
    for attempt in range(4):
        try:
            r = session.get(f"{SERVER}/player_api.php", params=query, timeout=120)
            r.raise_for_status()
            return r.json()
        except Exception as e:  # noqa: BLE001
            print(f"  {action} failed (attempt {attempt + 1}): {type(e).__name__}")
            time.sleep(2 + attempt * 3)
    return None


def save(name, data):
    path = RAW / f"{name}.json"
    path.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    size = len(data) if isinstance(data, (list, dict)) else 0
    print(f"{name}: {size} items, {path.stat().st_size / 1e6:.1f} MB")


def main():
    t0 = time.time()
    account = api()
    save("account", account)
    for action in [
        "get_live_categories", "get_live_streams",
        "get_vod_categories", "get_vod_streams",
        "get_series_categories", "get_series",
    ]:
        t = time.time()
        data = api(action)
        save(action.replace("get_", ""), data)
        print(f"  took {time.time() - t:.1f} s")

    rng = random.Random(42)
    vods = json.loads((RAW / "vod_streams.json").read_text(encoding="utf-8")) or []
    series = json.loads((RAW / "series.json").read_text(encoding="utf-8")) or []
    n = int(sys.argv[1]) if len(sys.argv) > 1 else 200

    vod_info = {}
    for v in rng.sample(vods, min(n, len(vods))):
        info = api("get_vod_info", vod_id=v["stream_id"])
        if info:
            vod_info[str(v["stream_id"])] = info
    save("vod_info_sample", vod_info)

    series_info = {}
    for s in rng.sample(series, min(n, len(series))):
        info = api("get_series_info", series_id=s["series_id"])
        if info:
            series_info[str(s["series_id"])] = info
    save("series_info_sample", series_info)

    # Short EPG for channels that look like sports, plus a random set.
    lives = json.loads((RAW / "live_streams.json").read_text(encoding="utf-8")) or []
    cats = {c["category_id"]: c["category_name"] for c in json.loads((RAW / "live_categories.json").read_text(encoding="utf-8")) or []}
    sporty = [l for l in lives if any(k in (cats.get(l.get("category_id"), "") + " " + (l.get("name") or "")).lower()
                                       for k in ("sport", "football", "soccer", "premier", "bein", "espn", "sky sp", "laliga", "dazn"))]
    pick = sporty[:150] + rng.sample(lives, min(50, len(lives)))
    epg = {}
    for l in pick:
        data = api("get_short_epg", stream_id=l["stream_id"], limit=4)
        if data:
            epg[str(l["stream_id"])] = data
    save("short_epg_sample", epg)

    # Full XMLTV guide, streamed to disk.
    t = time.time()
    try:
        with session.get(f"{SERVER}/xmltv.php", params=AUTH, timeout=600, stream=True) as r:
            r.raise_for_status()
            with open(RAW / "xmltv.xml", "wb") as f:
                for chunk in r.iter_content(1 << 20):
                    f.write(chunk)
        print(f"xmltv: {(RAW / 'xmltv.xml').stat().st_size / 1e6:.1f} MB in {time.time() - t:.1f} s")
    except Exception as e:  # noqa: BLE001
        print(f"xmltv failed: {type(e).__name__}")
    print(f"total {time.time() - t0:.0f} s")


if __name__ == "__main__":
    main()
