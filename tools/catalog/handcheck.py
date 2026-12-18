"""Hand check of accepted movie matches.

    python handcheck.py pick      picks 100 accepted movies from the full run,
                                  outside the tuning sample, writes
                                  handcheck.csv (keeps verdicts already there)
                                  and prints both sides for reading
    python handcheck.py weak      lists every accepted movie with no poster,
                                  plot or provider id behind it (the hard
                                  cases) into handcheck_weak.csv, keeping
                                  verdicts already there
    python handcheck.py score     prints the precision from both files

A verdict is "correct" when the TMDB title is the film the provider name,
category, year and plot describe, and "wrong" otherwise.
"""
import csv
import json
import hashlib
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from matcher import RUNS, OUT, Matcher, Tmdb  # noqa: E402

CSV_PATH = HERE / "handcheck.csv"
WEAK_PATH = HERE / "handcheck_weak.csv"
COLUMNS = ["stream_id", "provider_name", "category", "tmdb_id", "tmdb_title", "tmdb_year",
           "source", "confidence", "verdict", "note"]
N = 100
SEED = 20261217


def read_existing(path=CSV_PATH):
    if not path.exists():
        return {}
    with open(path, encoding="utf-8") as f:
        return {(r["stream_id"], r["tmdb_id"]): r for r in csv.DictReader(f)}


def pick():
    rows = [json.loads(line) for line in open(RUNS / "all_movies.jsonl", encoding="utf-8")]
    with open(OUT / "sample_movies.csv", encoding="utf-8") as f:
        tuning = {r["id"] for r in csv.DictReader(f)}
    pool = [r for r in rows if r["accepted"] and r["id"] not in tuning]
    # A stable pick: order by a hash of the stream id, so a rerun of the
    # matcher keeps the same titles in the check.
    pool.sort(key=lambda r: hashlib.sha1(f"{SEED}:{r['id']}".encode()).hexdigest())
    chosen = pool[:N]
    chosen.sort(key=lambda r: (r["category"], r["name"]))
    vod = {str(v["stream_id"]): v for v in json.loads((HERE.parents[1] / "data" / "raw" / "vod_streams.json").read_text(encoding="utf-8"))}
    old = read_existing()
    m = Matcher(Tmdb())
    out = []
    for r in chosen:
        top = r["candidates"][0]
        d = m.details("movie", r["tmdb_id"]) or {}
        prev = old.get((r["id"], str(r["tmdb_id"])), {})
        out.append({
            "stream_id": r["id"], "provider_name": r["name"], "category": r["category"],
            "tmdb_id": r["tmdb_id"], "tmdb_title": top["title"], "tmdb_year": top["year"],
            "source": r["source"], "confidence": r["confidence"],
            "verdict": prev.get("verdict", ""), "note": prev.get("note", ""),
        })
        v = vod.get(r["id"], {})
        print(f"[{r['id']}] {r['name']} | {r['category']} | provider year {v.get('year') or r['year']} | conf {r['confidence']} | {r['source']}")
        print(f"   provider plot: {(v.get('plot') or '')[:260]}")
        print(f"   tmdb {r['tmdb_id']}: {top['title']} | {top['original_title']} | {top['year']} | {top['lang']}")
        print(f"   tmdb overview: {(d.get('overview') or '')[:260]}")
        print(f"   parts: {top['parts']}")
    with open(CSV_PATH, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=COLUMNS)
        w.writeheader()
        w.writerows(out)


def weak():
    rows = [json.loads(line) for line in open(RUNS / "all_movies.jsonl", encoding="utf-8")]
    old = read_existing(WEAK_PATH)
    out = []
    for r in rows:
        if not r["accepted"]:
            continue
        top = r["candidates"][0]
        p = top["parts"]
        if p["poster"] or p["plot"] or p["provider_id"]:
            continue
        prev = old.get((r["id"], str(r["tmdb_id"])), {})
        out.append({
            "stream_id": r["id"], "provider_name": r["name"], "category": r["category"],
            "tmdb_id": r["tmdb_id"], "tmdb_title": top["title"], "tmdb_year": top["year"],
            "source": r["source"], "confidence": r["confidence"],
            "verdict": prev.get("verdict", ""), "note": prev.get("note", ""),
        })
    with open(WEAK_PATH, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=COLUMNS)
        w.writeheader()
        w.writerows(out)
    print(f"{len(out)} weak matches written")


def score():
    for path in (CSV_PATH, WEAK_PATH):
        rows = list(read_existing(path).values())
        ok = sum(1 for r in rows if r["verdict"] == "correct")
        wrong = sum(1 for r in rows if r["verdict"] == "wrong")
        unsure = len(rows) - ok - wrong
        print(f"{path.name}: {len(rows)} checked, {ok} correct, {wrong} wrong, {unsure} unsure, "
              f"precision {ok / max(1, len(rows)):.1%}")


if __name__ == "__main__":
    {"pick": pick, "weak": weak, "score": score}[sys.argv[1] if len(sys.argv) > 1 else "score"]()
