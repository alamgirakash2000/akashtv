"""TMDB matching for provider movies and series.

For a movie the order is:
  a. If the provider gave a TMDB id (get_vod_info), fetch /movie/{id} and
     check it with the same score as any other candidate, plus a prior.
  b. Otherwise search /search/movie with the clean title and year, then
     without the year, then with the second name (alt or o_name).
  c. When the best candidates are close, fetch their details to add
     alternative titles and runtime, and score again.
Series use /search/tv and /tv/{id} the same way. Series have no provider id.

The score is plain arithmetic (see score_candidate) so the Kotlin matcher can
copy it. Every TMDB response is cached under data/tmdb_cache, so a second run
makes no requests.

Command line:
    python matcher.py sample        500 movies and 60 series, tuning sample
    python matcher.py all           every movie and every series
    python matcher.py one "<name>"  match one movie name (no category)
"""
import csv
import hashlib
import json
import math
import random
import re
import sys
import threading
import time
import unicodedata
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from pathlib import Path

import requests
from dotenv import dotenv_values
from rapidfuzz.distance import Indel

sys.path.insert(0, str(Path(__file__).resolve().parent))
from cleaner import Clean, clean  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / "data" / "raw"
CACHE = ROOT / "data" / "tmdb_cache"
RUNS = ROOT / "data" / "match_runs"
OUT = Path(__file__).resolve().parent / "out"

# ---------------------------------------------------------------------------
# Weights and threshold. All scores add up, the confidence is the sum clamped
# to 0..1.
# ---------------------------------------------------------------------------
W_TITLE = 0.60            # times title similarity 0..1
YEAR_EXACT = 0.20         # year term is YEAR_EXACT - YEAR_STEP * |dy|, never below YEAR_FLOOR
YEAR_STEP = 0.08
YEAR_FLOOR = -0.30
YEAR_UNKNOWN = -0.05      # one side has no year, so the year cannot back the match
LANG_BONUS = {"bn": 0.10, "hi": 0.08, "en": 0.05}     # original language matches the category
LANG_PENALTY = {"bn": 0.15, "hi": 0.08, "en": 0.05}   # original language does not match
RUNTIME_CLOSE = 0.05      # |runtime difference| <= 10 minutes
RUNTIME_FAR = -0.10       # |runtime difference| > 30 minutes
POSTER_BONUS = 0.40       # provider poster file name == candidate poster_path
PLOT_STRONG = 0.20        # plot word overlap >= 0.5
PLOT_WEAK = 0.10          # plot word overlap >= 0.3
PROVIDER_ID_PRIOR = 0.15  # candidate id == provider tmdb_id
PEOPLE_MATCH = 0.15       # a provider cast or director name is in the candidate credits
PEOPLE_MISMATCH = -0.15   # both sides list 2+ people and no name is shared
PEOPLE_NAME_SIM = 0.85    # two person names count as the same at this similarity
POPULARITY_MAX = 0.03     # times min(1, log10(1 + vote_count) / 3)
SUBTITLE_FACTOR = 0.90    # title before ":" or " - " matching counts 90 percent
ACCEPT = 0.70             # accept when confidence >= ACCEPT
WEAK_TITLE = 0.80         # below this title similarity, accept only with poster, plot or provider id support
STRONG = 0.90             # stop searching when a candidate reaches this
REFINE_FLOOR = 0.45       # fetch details for top candidates scoring at least this
REFINE_MARGIN = 0.10      # also fetch details when the top two are this close
PEOPLE_MIN_SIM = 0.60     # credits fallback keeps titles at least this similar (or with the same poster)
UNIQUE_BONUS = 0.05       # best title similarity >= 0.95 and no other candidate >= 0.90
FIRST_WORD_MIN = 4        # last fallback searches the first word when it has at least this many letters

IMAGE_LANGS = "en,bn,hi,ta,te,ml,kn,ko,null"   # poster languages fetched with details

# SPEC 4.7: hidden provider categories never enter the app, so they are not matched.
HIDDEN_VOD_CATEGORIES = {"Music"}

CATEGORY_LANG = {"Bangla": "bn", "Kolkata": "bn", "Hindi": "hi", "English": "en"}

# ---------------------------------------------------------------------------
# TMDB client with cache and rate limit
# ---------------------------------------------------------------------------


class Tmdb:
    BASE = "https://api.themoviedb.org/3"

    def __init__(self, rate=15.0, offline=False):
        env = dotenv_values(ROOT / "secrets" / "akashtv.env")
        key = (env.get("TMDB_API_KEY") or "").strip()
        self.session = requests.Session()
        adapter = requests.adapters.HTTPAdapter(pool_maxsize=16)
        self.session.mount("https://", adapter)
        self.auth_params = {}
        if key.startswith("eyJ"):
            self.session.headers["Authorization"] = "Bearer " + key
        else:
            self.auth_params = {"api_key": key}
        self.session.headers["Accept"] = "application/json"
        self.interval = 1.0 / rate
        self.next_slot = 0.0
        self.lock = threading.Lock()
        self.offline = offline
        self.requests = 0
        self.cache_hits = 0

    def _cache_path(self, path, params):
        key = path + "?" + "&".join(f"{k}={params[k]}" for k in sorted(params))
        digest = hashlib.sha1(key.encode("utf-8")).hexdigest()[:20]
        seg = path.strip("/").split("/")
        folder = seg[0] if len(seg) < 2 or seg[1].isdigit() else seg[0] + "_" + seg[1]
        return CACHE / folder / (digest + ".json")

    def _wait_slot(self):
        with self.lock:
            now = time.monotonic()
            slot = max(now, self.next_slot)
            self.next_slot = slot + self.interval
        delay = slot - time.monotonic()
        if delay > 0:
            time.sleep(delay)

    def get(self, path, **params):
        params = {k: v for k, v in params.items() if v not in (None, "")}
        cp = self._cache_path(path, params)
        if cp.exists():
            self.cache_hits += 1
            data = json.loads(cp.read_text(encoding="utf-8"))
            return None if data.get("_status") == 404 else data
        if self.offline:
            return None
        for attempt in range(5):
            self._wait_slot()
            try:
                r = self.session.get(self.BASE + path, params={**params, **self.auth_params}, timeout=20)
                self.requests += 1
            except requests.RequestException as e:
                print(f"  tmdb {path} failed: {type(e).__name__}")
                time.sleep(1 + attempt * 2)
                continue
            if r.status_code == 200:
                cp.parent.mkdir(parents=True, exist_ok=True)
                cp.write_text(r.text, encoding="utf-8")
                return r.json()
            if r.status_code == 404:
                cp.parent.mkdir(parents=True, exist_ok=True)
                cp.write_text('{"_status": 404}', encoding="utf-8")
                return None
            if r.status_code == 429:
                time.sleep(float(r.headers.get("Retry-After", "2")) + 0.5)
                continue
            print(f"  tmdb {path} status {r.status_code}")
            time.sleep(1 + attempt * 2)
        return None


# ---------------------------------------------------------------------------
# Text helpers. All of them are simple enough to copy to Kotlin.
# ---------------------------------------------------------------------------
RE_NON_ALNUM = re.compile(r"[^0-9a-z\u0980-\u09ff\u0900-\u097f\u0b80-\u0bff\u0c00-\u0c7f\u0d00-\u0d7f\uac00-\ud7af\u3040-\u30ff\u4e00-\u9fff]+")
RE_APOS = re.compile(r"['\u2019`]")
RE_SUBTITLE_SPLIT = re.compile(r"\s*(?::|\s-\s|\s\u2013\s|\s\u2014\s)\s*")
RE_WORD = re.compile(r"[a-z0-9]+")


def norm(s):
    """Lowercase, strip accents and punctuation, keep letters and digits."""
    s = unicodedata.normalize("NFKD", s or "")
    s = "".join(c for c in s if not unicodedata.combining(c))
    s = s.lower().replace("&", " and ")
    s = RE_APOS.sub("", s)
    s = RE_NON_ALNUM.sub(" ", s)
    return " ".join(s.split())


def ratio(a, b):
    """2 * LCS / (len a + len b), the normalized Indel similarity."""
    if not a and not b:
        return 1.0
    return Indel.normalized_similarity(a, b)


def title_sim(a_raw, b_raw):
    """Similarity of two titles in 0..1."""
    a, b = norm(a_raw), norm(b_raw)
    if not a or not b:
        return 0.0
    best = max(ratio(a, b), ratio(" ".join(sorted(a.split())), " ".join(sorted(b.split()))))
    a_main = norm(RE_SUBTITLE_SPLIT.split(a_raw.strip(), maxsplit=1)[0])
    b_main = norm(RE_SUBTITLE_SPLIT.split(b_raw.strip(), maxsplit=1)[0])
    if (a_main != a or b_main != b) and a_main and b_main:
        pairs = [(a_main, b), (a, b_main), (a_main, b_main)]
        sub = max(ratio(x, y) for x, y in pairs if len(x.split()) >= 2 or len(y.split()) >= 2 or x == y)
        best = max(best, SUBTITLE_FACTOR * sub)
    return best


def name_sim(a, b):
    """Similarity of two person names in 0..1, word order ignored."""
    a, b = norm(a), norm(b)
    if not a or not b:
        return 0.0
    return max(ratio(a, b), ratio(" ".join(sorted(a.split())), " ".join(sorted(b.split()))))


def plot_overlap(a, b):
    """Share of the smaller word set (words of 4+ letters) found in the other."""
    wa = {w for w in RE_WORD.findall(norm(a)) if len(w) >= 4}
    wb = {w for w in RE_WORD.findall(norm(b)) if len(w) >= 4}
    if len(wa) < 5 or len(wb) < 5:
        return 0.0
    return len(wa & wb) / min(len(wa), len(wb))


def poster_file(url):
    """File name of a TMDB poster URL, or empty for other hosts."""
    if not url or "image.tmdb.org" not in url:
        return ""
    return "/" + url.rsplit("/", 1)[-1]


def year_of(date):
    return date[:4] if date and len(date) >= 4 and date[:4].isdigit() else ""


# ---------------------------------------------------------------------------
# Items and candidates
# ---------------------------------------------------------------------------


@dataclass
class Item:
    kind: str                 # "movie" or "tv"
    id: str
    name: str
    category: str
    c: Clean
    year: str = ""
    names: list = field(default_factory=list)   # titles to compare and search with
    plot: str = ""
    runtime: int = 0
    poster: str = ""
    provider_tmdb: int = 0
    people: list = field(default_factory=list)  # director first, then the first two cast names
    credits: list = field(default_factory=list)  # up to 2 directors and 4 cast names, to compare with TMDB credits

    @property
    def expected_lang(self):
        # A name with an audio tag or "dubbed" says the audio differs from
        # the original, so the category tells nothing about the original.
        if self.c.lang or self.c.dubbed:
            return ""
        return CATEGORY_LANG.get(self.category, "")


def cand_from(kind, d):
    if kind == "movie":
        title, orig, date = d.get("title") or "", d.get("original_title") or "", d.get("release_date") or ""
    else:
        title, orig, date = d.get("name") or "", d.get("original_name") or "", d.get("first_air_date") or ""
    cand = {
        "id": d["id"], "title": title, "original_title": orig, "year": year_of(date),
        "lang": d.get("original_language") or "", "poster": d.get("poster_path") or "",
        "overview": d.get("overview") or "", "votes": d.get("vote_count") or 0,
        "runtime": 0, "alt_titles": None, "posters": [], "people": None,
    }
    if "runtime" in d or "episode_run_time" in d:
        cand.update(details_fields(kind, d))
    return cand


def details_fields(kind, d):
    if kind == "movie":
        runtime = d.get("runtime") or 0
        alts = (d.get("alternative_titles") or {}).get("titles") or []
    else:
        ert = d.get("episode_run_time") or []
        runtime = ert[0] if ert else 0
        alts = (d.get("alternative_titles") or {}).get("results") or []
    posters = [p.get("file_path") for p in ((d.get("images") or {}).get("posters") or []) if p.get("file_path")]
    credits = d.get("credits") or {}
    people = [c.get("name") or "" for c in (credits.get("cast") or [])[:15]]
    people += [c.get("name") or "" for c in (credits.get("crew") or []) if c.get("job") == "Director"]
    people += [c.get("name") or "" for c in (d.get("created_by") or [])]
    people = [x for x in people if x]
    return {"runtime": runtime, "alt_titles": [a.get("title") or "" for a in alts if a.get("title")],
            "posters": posters, "people": people if "credits" in d else None}


def acceptable(score, parts):
    """A candidate is accepted at ACCEPT or more, and a weak title needs a
    poster, plot or provider id behind it."""
    if score < ACCEPT:
        return False
    if parts["sim"] < WEAK_TITLE and not (parts["poster"] or parts["plot"] or parts["provider_id"]):
        return False
    return True


def score_candidate(item, cand):
    """Return (score, parts). Plain sums, see the constants at the top."""
    parts = {}
    cand_names = [cand["title"], cand["original_title"]] + (cand["alt_titles"] or [])
    best = 0.0
    for p in item.names:
        for q in cand_names:
            if p and q:
                best = max(best, title_sim(p, q))
    parts["title"] = round(W_TITLE * best, 3)
    parts["sim"] = round(best, 3)

    if item.year and cand["year"]:
        dy = abs(int(item.year) - int(cand["year"]))
        parts["year"] = round(max(YEAR_FLOOR, YEAR_EXACT - YEAR_STEP * dy), 3)
    else:
        parts["year"] = YEAR_UNKNOWN

    exp = item.expected_lang
    if exp and cand["lang"]:
        parts["lang"] = LANG_BONUS[exp] if cand["lang"] == exp else -LANG_PENALTY[exp]
    else:
        parts["lang"] = 0.0

    if item.runtime and cand["runtime"]:
        d = abs(item.runtime - cand["runtime"])
        parts["runtime"] = RUNTIME_CLOSE if d <= 10 else (RUNTIME_FAR if d > 30 else 0.0)
    else:
        parts["runtime"] = 0.0

    parts["poster"] = POSTER_BONUS if item.poster and (cand["poster"] == item.poster or item.poster in cand["posters"]) else 0.0

    ov = plot_overlap(item.plot, cand["overview"]) if item.plot and cand["overview"] else 0.0
    parts["plot"] = PLOT_STRONG if ov >= 0.5 else (PLOT_WEAK if ov >= 0.3 else 0.0)

    parts["provider_id"] = PROVIDER_ID_PRIOR if item.provider_tmdb and cand["id"] == item.provider_tmdb else 0.0

    parts["people"] = 0.0
    if item.credits and cand["people"]:
        if any(name_sim(a, b) >= PEOPLE_NAME_SIM for a in item.credits for b in cand["people"]):
            parts["people"] = PEOPLE_MATCH
        elif len(item.credits) >= 2 and len(cand["people"]) >= 2:
            parts["people"] = PEOPLE_MISMATCH
    parts["popularity"] = round(POPULARITY_MAX * min(1.0, math.log10(1 + cand["votes"]) / 3), 3)

    total = sum(v for k, v in parts.items() if k != "sim")
    return total, parts


# ---------------------------------------------------------------------------
# Matching
# ---------------------------------------------------------------------------


class Matcher:
    def __init__(self, tmdb):
        self.tmdb = tmdb

    def details(self, kind, tmdb_id):
        return self.tmdb.get(f"/{kind}/{tmdb_id}", append_to_response="alternative_titles,images,credits",
                             include_image_language=IMAGE_LANGS, language="en-US")

    def search(self, kind, query, year):
        if kind == "movie":
            d = self.tmdb.get("/search/movie", query=query, year=year, include_adult="false", language="en-US")
        else:
            d = self.tmdb.get("/search/tv", query=query, first_air_date_year=year, include_adult="false", language="en-US")
        return (d or {}).get("results") or []

    def match(self, item):
        pool = {}

        def add(cand):
            s, parts = score_candidate(item, cand)
            old = pool.get(cand["id"])
            if old is None or (cand["alt_titles"] is not None and old[0]["alt_titles"] is None) or s > old[1]:
                pool[cand["id"]] = (cand, s, parts)

        def best():
            if not pool:
                return None
            return max(pool.values(), key=lambda x: x[1])

        tried = []
        source = ""
        searched = set()
        # a. provider id
        if item.provider_tmdb and item.kind == "movie":
            d = self.details("movie", item.provider_tmdb)
            tried.append("id")
            if d:
                add(cand_from("movie", d))
                b = best()
                if b and acceptable(b[1], b[2]):
                    return self._result(item, pool, "provider_id", tried)

        # b. searches
        queries = []
        if item.year:
            queries.append((item.names[0], item.year))
        queries.append((item.names[0], None))
        for extra in item.names[1:]:
            if item.year:
                queries.append((extra, item.year))
            queries.append((extra, None))
        seen = set()
        for q, y in queries:
            if not q or (q.lower(), y) in seen:
                continue
            seen.add((q.lower(), y))
            tried.append("q" + ("y" if y else ""))
            for r in self.search(item.kind, q, y):
                searched.add(r["id"])
                add(cand_from(item.kind, r))
            b = best()
            if b and b[1] >= STRONG:
                break

        # c. details for the close calls: alternative titles, runtime and
        # every poster of the candidate
        def refine():
            top = sorted(pool.values(), key=lambda x: -x[1])[:3]
            close_tie = len(top) > 1 and top[0][1] - top[1][1] < REFINE_MARGIN
            if top and (top[0][1] < STRONG or close_tie):
                for cand, s, _ in top:
                    if s >= REFINE_FLOOR and cand["alt_titles"] is None:
                        d = self.details(item.kind, cand["id"])
                        if d:
                            add(cand_from(item.kind, d))
                tried.append("details")
        refine()
        # d. nothing good yet: look through the credits of the director and
        # the lead cast. A provider poster on TMDB means the title is there.
        b = best()
        if (not b or not acceptable(b[1], b[2])) and item.people:
            tried.append("people")
            for person in item.people:
                for cand in self.credits(item.kind, person):
                    sim = max((title_sim(p, q) for p in item.names for q in (cand["title"], cand["original_title"]) if p and q), default=0.0)
                    if (item.poster and cand["poster"] == item.poster) or sim >= PEOPLE_MIN_SIM:
                        add(cand)
                b = best()
                if b and acceptable(b[1], b[2]):
                    break
        # e. last try: the first word of the title with the year. Only a
        # poster, plot or year can lift these candidates over the line.
        b = best()
        words = item.names[0].split()
        if (not b or not acceptable(b[1], b[2])) and len(words) >= 2 and len(words[0]) >= FIRST_WORD_MIN:
            tried.append("first_word")
            for r in self.search(item.kind, words[0], item.year or None):
                searched.add(r["id"])
                add(cand_from(item.kind, r))
        if "people" in tried or "first_word" in tried:
            refine()

        # f. a title only one candidate has is less likely to be a mix up
        close = [c for c in pool.values() if c[2]["sim"] >= 0.90]
        if len(close) == 1 and close[0][2]["sim"] >= 0.95:
            cand, sc, parts = close[0]
            parts = dict(parts, unique=UNIQUE_BONUS)
            pool[cand["id"]] = (cand, sc + UNIQUE_BONUS, parts)

        ok = sorted((x for x in pool.values() if acceptable(x[1], x[2])), key=lambda x: -x[1])
        if ok:
            top_id = ok[0][0]["id"]
            if item.provider_tmdb and top_id == item.provider_tmdb:
                source = "provider_id"
            else:
                source = "search" if top_id in searched else "people"
        return self._result(item, pool, source, tried)

    def credits(self, kind, person):
        r = self.tmdb.get("/search/person", query=person, include_adult="false", language="en-US")
        res = (r or {}).get("results") or []
        if not res:
            return []
        c = self.tmdb.get(f"/person/{res[0]['id']}/{'movie' if kind == 'movie' else 'tv'}_credits", language="en-US")
        out, seen = [], set()
        for d in ((c or {}).get("cast") or []) + ((c or {}).get("crew") or []):
            if d.get("id") in seen:
                continue
            seen.add(d.get("id"))
            out.append(cand_from(kind, d))
        return out

    def _result(self, item, pool, source, tried):
        ranked = sorted(pool.values(), key=lambda x: -x[1])
        # The best acceptable candidate goes first, even when a weak title
        # scored a little higher.
        ok = [x for x in ranked if acceptable(x[1], x[2])]
        if ok and ok[0] is not ranked[0]:
            ranked.remove(ok[0])
            ranked.insert(0, ok[0])
        top = ranked[0] if ranked else None
        conf = max(0.0, min(1.0, top[1])) if top else 0.0
        accepted = bool(top) and acceptable(top[1], top[2])
        if accepted and not source:
            source = "provider_id" if item.provider_tmdb and top[0]["id"] == item.provider_tmdb else "search"
        return {
            "kind": item.kind, "id": item.id, "name": item.name, "category": item.category,
            "title": item.c.title, "year": item.year, "lang": item.c.lang, "dubbed": item.c.dubbed,
            "provider_tmdb": item.provider_tmdb, "has_poster": bool(item.poster),
            "accepted": accepted, "source": source if accepted else "",
            "confidence": round(conf, 3),
            "tmdb_id": top[0]["id"] if accepted else 0,
            "best_id": top[0]["id"] if top else 0,
            "tried": tried,
            "candidates": [
                {"id": c["id"], "title": c["title"], "original_title": c["original_title"], "year": c["year"],
                 "lang": c["lang"], "score": round(s, 3), "parts": p}
                for c, s, p in ranked[:5]
            ],
        }


# ---------------------------------------------------------------------------
# Loading provider items
# ---------------------------------------------------------------------------


def load_json(name):
    return json.loads((RAW / f"{name}.json").read_text(encoding="utf-8"))


def to_int(v):
    try:
        return int(float(v))
    except (TypeError, ValueError):
        return 0


def people_of(director, cast, n_dir=1, n_cast=2):
    out = []
    for group, n in ((director, n_dir), (cast, n_cast)):
        names = [x.strip() for x in (group or "").split(",") if x.strip()]
        for x in names[:n]:
            if x not in out:
                out.append(x)
    return out


def build_names(c, extra):
    names = [c.title]
    for n in [c.alt] + extra:
        if n and norm(n) and norm(n) != norm(c.title) and n not in names:
            names.append(n)
    return names


def load_movies():
    cats = {c["category_id"]: c["category_name"] for c in load_json("vod_categories")}
    info = load_json("vod_info_sample")
    items = []
    for v in load_json("vod_streams"):
        if cats.get(v["category_id"], "") in HIDDEN_VOD_CATEGORIES:
            continue
        c = clean(v["name"])
        vi = (info.get(str(v["stream_id"])) or {}).get("info") or {}
        year = c.year or (str(v.get("year") or "") if str(v.get("year") or "").isdigit() else "") or year_of(v.get("release_date") or "")
        extra = []
        o_name = vi.get("o_name") or ""
        if o_name:
            oc = clean(o_name)
            extra.append(oc.title)
        runtime = to_int(v.get("episode_run_time"))
        if not runtime and vi.get("duration_secs"):
            runtime = to_int(vi["duration_secs"]) // 60
        items.append(Item(
            kind="movie", id=str(v["stream_id"]), name=v["name"], category=cats.get(v["category_id"], ""),
            c=c, year=year, names=build_names(c, extra), plot=v.get("plot") or "",
            runtime=runtime, poster=poster_file(v.get("stream_icon")),
            provider_tmdb=to_int(vi.get("tmdb_id")),
            people=people_of(v.get("director"), v.get("cast")),
            credits=people_of(v.get("director"), v.get("cast"), 2, 4),
        ))
    return items


def load_series():
    cats = {c["category_id"]: c["category_name"] for c in load_json("series_categories")}
    items = []
    for s in load_json("series"):
        c = clean(s["name"])
        year = c.year or year_of(s.get("release_date") or s.get("releaseDate") or "")
        items.append(Item(
            kind="tv", id=str(s["series_id"]), name=s["name"], category=cats.get(s["category_id"], ""),
            c=c, year=year, names=build_names(c, []), plot=s.get("plot") or "",
            runtime=to_int(s.get("episode_run_time")), poster=poster_file(s.get("cover")),
            people=people_of(s.get("director"), s.get("cast")),
            credits=people_of(s.get("director"), s.get("cast"), 2, 4),
        ))
    return items


def tuning_sample(movies, series, seed=7):
    """500 movies stratified by category (every movie with get_vod_info data
    first, Music left out as a hidden category) and 60 series stratified by
    category."""
    rng = random.Random(seed)
    targets = {"Bangla": 88, "Kolkata": 88, "Hindi": 124, "English": 124, "Others": 76}
    picked = []
    for cat, n in targets.items():
        pool = [m for m in movies if m.category == cat]
        with_id = [m for m in pool if m.provider_tmdb]
        rest = [m for m in pool if not m.provider_tmdb]
        rng.shuffle(rest)
        take = with_id[:n] + rest[:max(0, n - len(with_id))]
        picked += take[:n]
    s_targets = {"Bangla": 12, "Kolkata": 12, "Hindi": 13, "English": 13, "Others": 10}
    s_picked = []
    for cat, n in s_targets.items():
        pool = [s for s in series if s.category == cat]
        rng.shuffle(pool)
        s_picked += pool[:n]
    return picked, s_picked


def run(items, matcher, workers=8):
    with ThreadPoolExecutor(workers) as ex:
        return list(ex.map(matcher.match, items))


def write_outputs(results, tag):
    RUNS.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    with open(RUNS / f"{tag}.jsonl", "w", encoding="utf-8") as f:
        for r in results:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    with open(OUT / f"{tag}.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["kind", "id", "name", "category", "clean_title", "year", "lang", "accepted", "source",
                    "confidence", "tmdb_id", "tmdb_title", "tmdb_year", "candidates"])
        for r in results:
            top = r["candidates"][0] if r["candidates"] else {}
            w.writerow([r["kind"], r["id"], r["name"], r["category"], r["title"], r["year"], r["lang"],
                        int(r["accepted"]), r["source"], r["confidence"], r["tmdb_id"] or "",
                        top.get("title", "") if r["accepted"] else "", top.get("year", "") if r["accepted"] else "",
                        " ".join(str(c["id"]) for c in r["candidates"])])


def summarize(results):
    from collections import Counter, defaultdict
    by_cat = defaultdict(Counter)
    by_src = Counter()
    for r in results:
        by_cat[r["category"]]["n"] += 1
        by_cat[r["category"]]["ok"] += int(r["accepted"])
        by_src[r["source"] or "none"] += 1
    n = len(results)
    ok = sum(int(r["accepted"]) for r in results)
    lines = [f"accepted {ok}/{n} = {ok / max(1, n):.1%}"]
    for cat, c in by_cat.items():
        lines.append(f"  {cat:10} {c['ok']}/{c['n']} = {c['ok'] / max(1, c['n']):.1%}")
    lines.append("  by source: " + ", ".join(f"{k} {v}" for k, v in by_src.most_common()))
    return "\n".join(lines)


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else "sample"
    tmdb = Tmdb(rate=15.0, offline="--offline" in sys.argv)
    m = Matcher(tmdb)
    t0 = time.time()
    if mode == "one":
        c = clean(sys.argv[2])
        it = Item(kind="movie", id="0", name=sys.argv[2], category="", c=c, year=c.year, names=build_names(c, []))
        print(json.dumps(m.match(it), ensure_ascii=False, indent=1))
        return
    movies, series = load_movies(), load_series()
    if mode == "blind":
        # Movies with a provider id, matched as if the id was missing. The
        # provider id is then the reference for the search path.
        mv = [m for m in movies if m.provider_tmdb]
        ref = {m.id: m.provider_tmdb for m in mv}
        for m_ in mv:
            m_.provider_tmdb = 0
        rm = run(mv, m)
        write_outputs(rm, "blind_movies")
        acc = [r for r in rm if r["accepted"]]
        agree = sum(1 for r in acc if r["tmdb_id"] == ref[r["id"]])
        print(f"blind: {len(acc)}/{len(rm)} accepted, {agree} agree with the provider id")
        for r in acc:
            if r["tmdb_id"] != ref[r["id"]]:
                print(f"  differs: {r['name']} -> {r['tmdb_id']} {r['candidates'][0]['title']} ({r['candidates'][0]['year']}), provider {ref[r['id']]}")
        return
    if mode == "sample":
        mv, sv = tuning_sample(movies, series)
        tag = "sample"
    else:
        mv, sv = movies, series
        tag = "all"
    rm = run(mv, m)
    rs = run(sv, m)
    write_outputs(rm, f"{tag}_movies")
    write_outputs(rs, f"{tag}_series")
    print("movies:", summarize(rm))
    print("series:", summarize(rs))
    print(f"tmdb requests {tmdb.requests}, cache hits {tmdb.cache_hits}, {time.time() - t0:.0f} s")


if __name__ == "__main__":
    main()
