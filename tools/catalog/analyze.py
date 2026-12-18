"""Write tools/catalog/REPORT.md from the dumps in data/raw.

The catalog part comes from the raw dumps. The Matching part reads the match
results in tools/catalog/out and the hand check in handcheck.csv. Nothing
here prints or writes a URL or a credential.
"""
import collections
import csv
import gzip
import json
import re
import sys
import xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import cleaner  # noqa: E402
import matcher  # noqa: E402
from cleaner import clean, normalize_text, parse_episode  # noqa: E402

ROOT = HERE.parents[1]
RAW = ROOT / "data" / "raw"
OUT = HERE / "out"
REPORT = HERE / "REPORT.md"

# SPEC 4.7: provider categories the app never shows.
HIDDEN = {
    "Live": {"Kolkata", "Hindi", "Hindi Movies", "English", "Infotainment", "News", "Kids",
             "Islamic", "US CommunityTV"},
    "Movies": set(matcher.HIDDEN_VOD_CATEGORIES),
    "Series": set(),
}
KEPT_LIVE = ("Bangla", "Sports", "Sports Football")


def load(name):
    return json.loads((RAW / f"{name}.json").read_text(encoding="utf-8"))


def host(url):
    m = re.match(r"https?://([^/:]+)", url or "")
    return m.group(1) if m else "(none)"


def table(header, rows):
    lines = ["| " + " | ".join(header) + " |", "|" + "|".join("---" for _ in header) + "|"]
    for r in rows:
        lines.append("| " + " | ".join(str(c).replace("|", "/") for c in r) + " |")
    return "\n".join(lines)


def pct(a, b):
    return f"{100.0 * a / b:.1f}%" if b else "n/a"


# ---------------------------------------------------------------------------
# Catalog sections
# ---------------------------------------------------------------------------


def section_counts(d):
    out = ["## 1. Counts", ""]
    rows = [
        ["Live channels", len(d["live"]), len(d["live_cats"])],
        ["Movies (VOD)", len(d["vod"]), len(d["vod_cats"])],
        ["Series", len(d["series"]), len(d["series_cats"])],
        ["get_vod_info sample", len(d["vi"]), ""],
        ["get_series_info sample", len(d["si"]), ""],
        ["Episodes in the series sample", d["n_episodes"], ""],
    ]
    out.append(table(["Type", "Items", "Categories"], rows))
    multi = sum(1 for x in d["vod"] + d["series"] + d["live"] if len(x.get("category_ids") or []) > 1)
    out += ["", f"Every item sits in exactly one category ({multi} items list more than one category id)."]
    added = [int(v["added"]) for v in d["vod"] if str(v.get("added") or "").isdigit()]
    first = datetime.fromtimestamp(min(added), timezone.utc).date()
    last = datetime.fromtimestamp(max(added), timezone.utc).date()
    out += [f"Movie `added` timestamps run from {first} to {last}, so Recently Added can use them directly.", ""]
    shown = []
    for label, cats, items in (("Live", d["live_cats"], d["live"]), ("Movies", d["vod_cats"], d["vod"]),
                               ("Series", d["series_cats"], d["series"])):
        hid = {c["category_id"] for c in cats if c["category_name"] in HIDDEN[label]}
        shown.append(sum(1 for x in items if x.get("category_id") not in hid))
    out += [f"After the hidden categories of SPEC 4.7 are dropped, the app keeps {shown[0]} live channels, "
            f"{shown[1]} movies and {shown[2]} series.", ""]
    return out


def section_categories(d):
    out = ["## 2. Categories", ""]
    for label, cats, items in (("Live", d["live_cats"], d["live"]), ("Movies", d["vod_cats"], d["vod"]),
                               ("Series", d["series_cats"], d["series"])):
        cnt = collections.Counter(x.get("category_id") for x in items)
        rows = [[c["category_id"], c["category_name"], cnt.get(c["category_id"], 0),
                 "hidden" if c["category_name"] in HIDDEN[label] else "yes"] for c in cats]
        out += [f"### {label}", "", table(["id", "Name", "Items", "Shown"], rows), ""]
    out += [
        "Category names are plain words with no prefixes or country codes. The movie and series",
        "categories double as a language hint: Bangla and Kolkata mean Bengali, Hindi means Hindi,",
        "English means English. Others mixes South Indian, Korean, Thai and dubbed titles. Music",
        "holds concerts and award shows.",
        "",
        "SPEC 4.7 hides the live categories " + ", ".join(sorted(HIDDEN["Live"])) + " and the movie",
        "category Music. They never enter the app. Live keeps only " + ", ".join(KEPT_LIVE) + ".",
        "Movie and series Kolkata, Hindi and English stay.",
        "",
    ]
    return out


def section_movie_names(d):
    vod = d["vod"]
    out = ["## 3. Movie names", ""]
    full = sum(1 for v in vod if v["name"] == f'{v["title"]} ({v["year"]})')
    same = sum(1 for v in vod if v["name"] == v["title"])
    no_year = [v["name"] for v in vod if not re.search(r"[\(\[](?:19|20)\d{2}[\)\]]", v["name"])]
    with_tail = [v["name"] for v in vod if re.search(r"[\(\[](?:19|20)\d{2}[\)\]]\s*\S", v["name"])]
    rows = [
        ["name == title + \" (year)\", provider title and year fields filled", full, "Kahaani (2012)"],
        ["name == title, year field empty (the year is still inside the name)", same, "Holiday (2014)"],
        ["year in brackets with text after it", len(with_tail), "Ustad Hotel (2012) Hindi Dubbed Full Movie"],
        ["no bracket year at all", len(no_year), "Password 2019, Prohelika"],
    ]
    out += [table(["Pattern", "Count", "Example"], rows), ""]
    out += ["The provider `title` and `year` fields are only filled for about half of the movies.",
            "The name itself is the reliable source, so the cleaner works on the name.", ""]

    tails = collections.Counter()
    for v in vod:
        m = re.search(r"[\(\[](?:19|20)\d{2}[\)\]](.*)$", v["name"])
        if m and m.group(1).strip():
            tails[m.group(1).strip()] += 1
    out += ["Text found after the year (all of it):", ""]
    out += [table(["Text after the year", "Count"], tails.most_common())]
    brackets = collections.Counter()
    for v in vod:
        for b in re.findall(r"[\(\[]([^\)\]]*)[\)\]]", v["name"]):
            if not re.fullmatch(r"(?:19|20)\d{2}", b.strip()):
                brackets[b] += 1
    out += ["", "Bracket text that is not a year:", ""]
    out += [table(["Bracket text", "Count"], brackets.most_common())]

    cl = [clean(v["name"]) for v in vod]
    langs = collections.Counter(c.lang for c in cl if c.lang)
    out += ["", "What the cleaner reads from the movie names:", ""]
    rows = [
        ["audio language tag", sum(1 for c in cl if c.lang), ", ".join(f"{k} {v}" for k, v in langs.most_common())],
        ["dubbed", sum(1 for c in cl if c.dubbed), "Rekka (2016) Tamil Bengali Dubbed"],
        ["quality tag", sum(1 for c in cl if c.quality), ", ".join(f"{k} {v}" for k, v in collections.Counter(c.quality for c in cl if c.quality).items())],
        ["part number", sum(1 for c in cl if c.part), "Ponniyin Selvan: Part II (2023) Hindi"],
        ["second name (alt)", sum(1 for c in cl if c.alt), "Main Insaaf Karoonga (Nippu) Hindi Dubbed"],
        ["season marker", sum(1 for c in cl if c.season), ""],
    ]
    out += [table(["Field", "Movies", "Values or example"], rows), ""]

    odd = collections.Counter()
    for v in vod + d["series"]:
        for ch in v["name"]:
            if ord(ch) > 127:
                odd["Bengali script" if "\u0980" <= ch <= "\u09ff" else f"U+{ord(ch):04X}"] += 1
    out += [
        "Special characters in names (movies and series):",
        "",
        table(["Character", "Count"], odd.most_common()),
        "",
        "There is no U+FFFD replacement character in the raw JSON. Plots and names carry real",
        "Unicode punctuation (en dash, em dash, curly quotes). A replacement character only shows",
        "up when the text is printed to a Windows console in code page 1252, so the app must read",
        "the JSON as UTF-8. The cleaner still repairs U+FFFD in case another provider sends it.",
        "",
        "Bengali script is almost absent. One name carries both forms: "
        "`Punorjonmo 3 | <Bengali script> (2022)`. Romanized Bangla is the norm, for example",
        "`Kagojer Bou (2025)`, `Kacher Manush Dure Thuiya (2024)`.",
        "",
        "Other things seen: dotted names (`HIT.The.First.Case.2022`, `Ghosts.of.the.Abyss`), a",
        "doubled year (`Peyarar Subash (2024) (2024)`), double spaces, a bare year at the end",
        "(`Password 2019`, `Chok 2021`), platform words (`Chorki`, `Bongo`, `Binge`, `NF`), Bangla TV",
        "drama words (`Eid Natok Teleflim`) and an adult tag (`18+`).",
        "",
    ]
    return out


def section_series_names(d):
    ser = d["series"]
    out = ["## 4. Series names", ""]
    with_year = sum(1 for s in ser if re.search(r"\((?:19|20)\d{2}\)", s["name"]))
    bare = [s["name"] for s in ser if re.search(r"\s(?:19|20)\d{2}$", s["name"])]
    marks = [s["name"] for s in ser if re.search(r"[\(\[](?!(?:19|20)\d{2}[\)\]])", s["name"]) or re.search(r"(?i)-S\d", s["name"])]
    out += [
        f"{with_year} of {len(ser)} series names carry a bracket year. {len(bare)} end in a bare year "
        f"(for example `{bare[0] if bare else ''}`). The rest are plain titles.",
        "",
        "Series names with bracket text or season marks (all of them):",
        "",
    ]
    rows = []
    for n in marks:
        c = clean(n)
        rows.append([n, c.title, c.year, c.lang, c.season])
    out += [table(["Raw name", "Clean title", "Year", "Lang", "Season"], rows), ""]
    out += [
        "Season notes such as `[S2 added]` or `(s1-s2)` describe the whole show and do not set a",
        "season. `(s02)` and `-S2` mark an entry that holds one season. `Yakamoz S-245` is a real",
        "title and is left alone.",
        "",
    ]
    return out


def section_episodes(d):
    out = ["## 5. Episode titles (series sample)", ""]
    kinds = collections.Counter()
    examples = collections.defaultdict(list)
    for t in d["episodes"]:
        tail = t.split(" - ")[-1] if " - " in t else ""
        if re.search(r" - S\d+E\d+ - \S", t):
            k = "Show - S01E03 - Episode 3" if re.fullmatch(r"(?i)episode \d+", tail.strip()) else "Show - S01E03 - Title"
        elif re.search(r"S\d+E\d+ -\s*$", t):
            k = "Show - S01E03 - (empty title)"
        elif re.search(r"S\d+E\d+$", t):
            k = "Show - S22E01 (no title)"
        elif re.search(r"(?i)S\d+", t):
            k = "Show - S01 Full (one file per season or batch)"
        else:
            k = "no marker"
        kinds[k] += 1
        if len(examples[k]) < 3 and t not in examples[k]:
            examples[k].append(t)
    rows = [[k, v, "; ".join(f"`{e}`" for e in examples[k])] for k, v in kinds.most_common()]
    out += [table(["Pattern", "Episodes", "Examples"], rows), ""]
    seasons = collections.Counter()
    eps_tmdb = 0
    eps_total = 0
    season_ids = 0
    season_total = 0
    prefix_diff = 0
    ser_by_id = {str(s["series_id"]): s for s in d["series"]}
    big_season = set()
    for sid, s in d["si"].items():
        e = s.get("episodes") or {}
        if isinstance(e, dict):
            seasons[len(e)] += 1
            for sk, lst in e.items():
                if sk.isdigit() and int(sk) > 15:
                    big_season.add(ser_by_id.get(sid, {}).get("name", sid))
                for x in lst:
                    eps_total += 1
                    if (x.get("info") or {}).get("tmdb_id"):
                        eps_tmdb += 1
            first = next(iter(e.values()))[0]["title"] if e else ""
            if first and parse_episode(first)[0] != clean(ser_by_id.get(sid, {}).get("name", "")).title:
                prefix_diff += 1
        for ss in s.get("seasons") or []:
            season_total += 1
            season_ids += 1 if ss.get("id") else 0
    out += [
        "- Seasons per series in the sample: " + ", ".join(f"{k} season{'s' if k > 1 else ''}: {v}" for k, v in sorted(seasons.items())) + ".",
        f"- Episodes come as a dict keyed by the season number as a string. {eps_tmdb} of {eps_total} episodes carry a TMDB episode id.",
        f"- {season_ids} of {season_total} season entries carry a TMDB season id and a TMDB poster. There is no series level TMDB id.",
        f"- Season numbers like 22 or 23 (a year, not a season) appear in: {', '.join(sorted(big_season)) or 'none'}.",
        f"- After cleaning, the show part of the first episode title differs from the clean series name in {prefix_diff} of {len(d['si'])} series (mostly spelling or a bare year).",
        "- Placeholder titles (`Episode 3`) and empty titles are common for Indian shows. TMDB season data should fill them.",
        "",
    ]
    return out


def section_tmdb(d):
    vod, ser = d["vod"], d["series"]
    out = ["## 6. TMDB ids and posters", ""]
    vi_ids = sum(1 for v in d["vi"].values() if (v.get("info") or {}).get("tmdb_id"))
    vod_hosts = collections.Counter(host(v.get("stream_icon")) for v in vod)
    ser_hosts = collections.Counter(host(s.get("cover")) for s in ser)
    rows = [
        ["get_vod_streams", "no TMDB field at all", ""],
        ["get_vod_info (sample)", f"info.tmdb_id on {vi_ids} of {len(d['vi'])}", pct(vi_ids, len(d["vi"]))],
        ["get_series / get_series_info", "no series id, season ids and episode ids only", ""],
        ["movie posters on image.tmdb.org", f"{vod_hosts['image.tmdb.org']} of {len(vod)}", pct(vod_hosts["image.tmdb.org"], len(vod))],
        ["series covers on image.tmdb.org", f"{ser_hosts['image.tmdb.org']} of {len(ser)}", pct(ser_hosts["image.tmdb.org"], len(ser))],
    ]
    out += [table(["Source", "TMDB link", "Share"], rows), ""]
    out += [
        "A TMDB poster file name in the provider poster URL equals the TMDB `poster_path` of the",
        "title (or one of its other posters), which makes it a very strong match signal. Provider",
        "plots are usually the TMDB English overview word for word, which is the second strong",
        "signal. Other poster hosts: " + ", ".join(f"{h} {n}" for h, n in vod_hosts.most_common() if h != "image.tmdb.org") + ".",
        "",
    ]
    return out


def norm_channel(name):
    s = (name or "").lower()
    s = re.sub(r"\.(uk|us|in|au|ie|za|pt|pk|bd|my)$", "", s)
    s = re.sub(r"\(.*?\)|\[.*?\]", " ", s)
    s = s.replace("&", " and ")
    s = re.sub(r"\b(hd|fhd|uhd|4k|sd|tv|channel)\b", " ", s)
    s = re.sub(r"\bsports\b", "sport", s)
    s = re.sub(r"[^a-z0-9]+", "", s)
    return s


def parse_xmltv_time(t):
    """XMLTV time like 20261216000000 +0000, returned in UTC."""
    dt = datetime.strptime(t[:14], "%Y%m%d%H%M%S")
    m = re.search(r"([+-])(\d{2})(\d{2})$", t.strip())
    off = timedelta(hours=int(m.group(2)), minutes=int(m.group(3))) if m else timedelta(0)
    if m and m.group(1) == "-":
        off = -off
    return (dt - off).replace(tzinfo=timezone.utc)


def section_live(d):
    live, cats = d["live"], {c["category_id"]: c["category_name"] for c in d["live_cats"]}
    sports = [x for x in live if cats.get(x["category_id"]) in ("Sports", "Sports Football")]
    out = ["## 7. Live channels, sports and football", ""]
    by_cat = collections.Counter(cats.get(x["category_id"]) for x in live)
    kept = [(c, by_cat.get(c, 0)) for c in KEPT_LIVE]
    hidden_n = sum(v for k, v in by_cat.items() if k in HIDDEN["Live"])
    out += [
        "Kept live categories (SPEC 4.7): " + ", ".join(f"{c} {n}" for c, n in kept)
        + f", {sum(n for _, n in kept)} channels in all. The other {hidden_n} channels sit in hidden categories.",
        "",
    ]
    ids = collections.Counter(x.get("epg_channel_id") for x in live if x.get("epg_channel_id"))
    shared = {k: v for k, v in ids.items() if v > 1}
    out += [
        f"{len(live)} channels, {sum(1 for x in live if x.get('epg_channel_id'))} with an `epg_channel_id`. "
        f"{len(sports)} channels sit in Sports ({sum(1 for x in sports if cats[x['category_id']] == 'Sports')}) "
        f"and Sports Football ({sum(1 for x in sports if cats[x['category_id']] == 'Sports Football')}). None has catch up (`tv_archive` is 0).",
        "",
        "Sports channel names are plain broadcaster names with a quality word (`Star Sports 1 HD`,",
        "`TNT Sport 2 HD`, `Sky PremierLeague`), backup copies (`TSports (bdix)`, `Star Sports FHD`)",
        "and event slots with no fixed broadcaster (`LIVE MATCH 1`, `Live Sports 2`, `Premier League (select 1)`).",
        "",
        "The `epg_channel_id` values are not reliable. Many are reused for unrelated channels: "
        + ", ".join(f"`{k}` on {v} channels" for k, v in sorted(shared.items(), key=lambda x: -x[1])[:8])
        + ". `IONPlus` is set on beIN SPORTS, Premier Sports 2, Sport TV 1, TSN Sports and WWE Network. The",
        "guide should be found by channel name, not by this id.",
        "",
        table(["Category", "Channel", "epg_channel_id"], [[cats[x["category_id"]], x["name"], x.get("epg_channel_id") or ""] for x in sports]),
        "",
    ]
    return out, sports


def section_guides(d, sports):
    out = ["## 8. Guide data", ""]
    xml_path = RAW / "xmltv.xml"
    chans, progs = 0, collections.Counter()
    for ev, el in ET.iterparse(xml_path, events=("end",)):
        if el.tag == "channel":
            chans += 1
            el.clear()
        elif el.tag == "programme":
            progs[el.get("channel")] += 1
            el.clear()
    empty_short = sum(1 for v in d["short_epg"].values() if not (v or {}).get("epg_listings"))
    out += [
        f"- Provider XMLTV: {chans} channels, {sum(progs.values())} programmes, and only {len(progs)} channels "
        f"have programmes ({', '.join(f'`{k}` {v}' for k, v in progs.most_common())}). None of them is a sports channel.",
        f"- Provider `get_short_epg`: {empty_short} of {len(d['short_epg'])} sampled channels return an empty list.",
        "- So the provider guide is useless for Football Live. Free public XMLTV guides fill the gap.",
        "",
    ]
    cats = {c["category_id"]: c["category_name"] for c in d["live_cats"]}
    with_progs = [x for x in d["live"] if x.get("epg_channel_id") in progs]
    out += [
        "Only the kept live categories need a guide: " + ", ".join(
            f"{c} ({sum(1 for x in d['live'] if cats.get(x['category_id']) == c)} channels)" for c in KEPT_LIVE) + ".",
        f"Of the {len(progs)} provider guide ids with programmes, only "
        + ", ".join(f"`{x['epg_channel_id']}` is set on a channel, on `{x['name']}` ({cats.get(x['category_id'])})"
                    for x in with_progs) + ".",
        "The ids look like Channel i and NTV, but `Channel i HD` and `NTV Bangla` do not carry them.",
        "So even the Bangla guide has to be found by channel name.",
        "",
    ]
    files = sorted((RAW / "epg").glob("*.xml.gz"))
    index = {}
    rows = []
    ref = None
    for f in files:
        try:
            with gzip.open(f, "rb") as fh:
                n_ch = n_pr = 0
                for ev, el in ET.iterparse(fh, events=("end",)):
                    if el.tag == "channel":
                        n_ch += 1
                        cid = el.get("id")
                        names = [x.text for x in el.findall("display-name") if x.text] + [cid]
                        if "DUMMY" not in f.name:
                            for nm in names:
                                index.setdefault(norm_channel(nm), (f.name, cid))
                        el.clear()
                    elif el.tag == "programme":
                        n_pr += 1
                        el.clear()
            rows.append([f.name, n_ch, n_pr])
        except (OSError, ET.ParseError):
            rows.append([f.name, "not a guide (404 page)", ""])
        mt = datetime.fromtimestamp(f.stat().st_mtime, timezone.utc)
        ref = max(ref, mt) if ref else mt
    out += [table(["Public guide file", "Channels", "Programmes"], rows), ""]

    matched = {}
    for x in sports:
        k = norm_channel(x["name"])
        if k and k in index:
            matched[x["name"]] = index[k]
    want = collections.defaultdict(set)
    for name, (fname, cid) in matched.items():
        want[fname].add(cid)
    progs_by = collections.defaultdict(list)
    for fname, cids in want.items():
        with gzip.open(RAW / "epg" / fname, "rb") as fh:
            for ev, el in ET.iterparse(fh, events=("end",)):
                if el.tag == "programme" and el.get("channel") in cids:
                    t = el.find("title")
                    progs_by[(fname, el.get("channel"))].append(
                        (parse_xmltv_time(el.get("start")), parse_xmltv_time(el.get("stop")), (t.text if t is not None else "") or ""))
                if el.tag in ("programme", "channel"):
                    el.clear()
    out += [
        f"Matching the {len(sports)} sports channels to the public guides by display name (lowercase,",
        "no quality words, no brackets, `sports` read as `sport`, spaces removed) finds "
        f"{len(matched)} of them. Now and next at {ref:%Y-%m-%d %H:%M} UTC (when the guides were saved):",
        "",
    ]
    nn_rows = []
    football_words = re.compile(r"(?i)premier league|champions league|la ?liga|bundesliga|serie a|ligue 1|football|soccer| v | vs ")
    picked = sorted(matched.items(), key=lambda kv: (0 if any(football_words.search(p[2]) for p in progs_by[kv[1]]) else 1, kv[0]))
    for name, key in picked[:12]:
        lst = sorted(progs_by[key])
        now = next((p for p in lst if p[0] <= ref < p[1]), None)
        nxt = next((p for p in lst if p[0] > ref), None)
        nn_rows.append([name, f"{key[0]}: {key[1]}", now[2] if now else "", nxt[2] if nxt else ""])
    out += [table(["Provider channel", "Guide file: channel id", "Now", "Next"], nn_rows), ""]
    out += [
        "Event channels (`LIVE MATCH 1`, `Live Sports 1`) and Bangladeshi channels (`TSports`, `Nagorik TV`)",
        "have no public guide. The DUMMY_CHANNELS file only repeats the channel name and is left out.",
        "The app should match by name, cache the guides, and fall back to the",
        "channel name alone when nothing matches.",
        "",
    ]
    return out


def section_files(d):
    vod = d["vod"]
    out = ["## 9. Containers, codecs, subtitles", ""]
    ext = collections.Counter(v.get("container_extension") for v in vod)
    ep_ext = collections.Counter(x.get("container_extension") for s in d["si"].values()
                                 for lst in (s.get("episodes") or {}).values() for x in lst)
    vi = list(d["vi"].values())
    no_codec = sum(1 for v in vi if not v.get("video") and not v.get("audio")
                   and not (v.get("info") or {}).get("video") and not (v.get("info") or {}).get("audio"))
    br = sorted(int((v.get("info") or {}).get("bitrate") or 0) for v in vi)
    br = [b for b in br if b]
    sub_titles = sum(1 for v in vi if (v.get("info") or {}).get("subtitles"))
    sub_langs = collections.Counter(s.get("language") or "(none)" for v in vi for s in (v.get("info") or {}).get("subtitles") or [])
    ep_sub = collections.Counter(s.get("language") or "(none)" for s in d["si"].values()
                                 for lst in (s.get("episodes") or {}).values() for x in lst for s in x.get("subtitles") or [])
    out += [
        "- Movie containers: " + ", ".join(f"{k} {v}" for k, v in ext.most_common()) + ".",
        "- Episode containers (sample): " + ", ".join(f"{k} {v}" for k, v in ep_ext.most_common()) + ".",
        f"- `get_vod_info` has no codec data: `video` and `audio` are empty in {no_codec} of {len(vi)} answers. "
        "Codecs, channels and audio languages are only known once ExoPlayer opens the file.",
        f"- `bitrate` is given in kbit/s: median {br[len(br) // 2] if br else 0}, range {br[0] if br else 0} to {br[-1] if br else 0}. "
        "`duration_secs` is given too.",
        f"- {sub_titles} of {len(vi)} movies list subtitle tracks (`index`, `language`, `title`). They describe tracks inside the file, not external files.",
        "- Movie subtitle languages: " + ", ".join(f"{k} {v}" for k, v in sub_langs.most_common(15)) + ".",
        "- Episode subtitle languages: " + ", ".join(f"{k} {v}" for k, v in ep_sub.most_common(15)) + ".",
        "- No Bengali (`ben`) subtitle track was seen. Three letter ISO 639-2 codes are used (`eng`, `chi`, `ara`).",
        "",
    ]
    return out


def section_quirks(d):
    vod, ser = d["vod"], d["series"]
    rating_types = collections.Counter(type(v.get("rating")).__name__ for v in vod + ser)
    out = ["## 10. Data quirks the app must handle", ""]
    out += [
        "- Numbers come as strings or numbers: `rating` is " + ", ".join(f"{k} {v}" for k, v in rating_types.items())
        + " across movies and series. `year`, `episode_run_time` and `added` are strings.",
        "- Series carry both `release_date` and `releaseDate`. `backdrop_path` is a list of URLs.",
        "- `youtube_trailer` is a YouTube key, often empty or null.",
        "- `director` repeats names (`Shihab Shaheen, Imam Hossain Shameem, Shihab Shaheen`).",
        "- Episode `info.tmdb_id` is an episode id. TMDB has no lookup by episode id, so series need a search.",
        "- Plots use real Unicode quotes and dashes. Read everything as UTF-8.",
        f"- {sum(1 for v in vod if not (v.get('plot') or '').strip())} movies have no plot, "
        f"{sum(1 for v in vod if str(v.get('episode_run_time') or '0') in ('0', ''))} have no runtime.",
        "",
    ]
    return out


# ---------------------------------------------------------------------------
# Matching section
# ---------------------------------------------------------------------------


def read_csv(path):
    if not path.exists():
        return []
    with open(path, encoding="utf-8") as f:
        return list(csv.DictReader(f))


def rate_table(rows, key):
    by = collections.defaultdict(lambda: [0, 0])
    for r in rows:
        by[r[key]][0] += 1
        by[r[key]][1] += int(r["accepted"])
    out = [[k, n, ok, pct(ok, n)] for k, (n, ok) in by.items()]
    n = len(rows)
    ok = sum(int(r["accepted"]) for r in rows)
    out.append(["All", n, ok, pct(ok, n)])
    return out


def section_matching():
    out = ["## Matching", ""]
    out += [
        "Prototype in `cleaner.py` and `matcher.py`. Every TMDB answer is cached in `data/tmdb_cache`.",
        "",
        "### Cleaner rules, in order",
        "",
        "Python and Java regex syntax. Tag words are only read inside brackets and after the year,",
        "so a title word like `English` in `English Vinglish` is kept.",
        "",
        "```",
    ]
    for step, what, rx, repl in cleaner.RULES:
        out.append(f"{step:4} {what}")
        out.append(f"     {rx.pattern}" + (f"   ->  \"{repl}\"" if repl else ""))
    out += ["```", "", "Tag tokens, tried in this order at the start of the remaining tag text "
            f"(case ignored, each must end at a non letter or digit, separators `{cleaner.TAG_SEP.pattern}`):", "", "```"]
    for p, kind, value in cleaner.TAG_TOKENS:
        out.append(f"{kind:13} {value:6} {p}")
    out += [
        "```",
        "",
        "Result fields: title, year, lang (audio languages joined by `+`, the language next to `dubbed`",
        "wins, `mul` for multi audio with no names), dubbed, quality (best of 4K, FHD, HD, SD, CAM),",
        "season, part, alt (bracket text that is not a tag, or the Bengali script name).",
        "",
        "### Score",
        "",
        "For each candidate, all terms add up. Confidence is the sum clamped to 0..1.",
        "",
        "```",
        f"title      {matcher.W_TITLE} * sim",
        "           sim = best over provider names x (title, original_title, alternative titles) of",
        "                 max(ratio(a, b), ratio(sorted words a, sorted words b),",
        f"                     {matcher.SUBTITLE_FACTOR} * ratio of the parts before \":\" or \" - \" when one has 2+ words)",
        "           ratio = 2 * LCS / (len a + len b) on text that is lowercased, accent free,",
        "                   apostrophes removed, & -> and, other punctuation -> space",
        f"year       max({matcher.YEAR_FLOOR}, {matcher.YEAR_EXACT} - {matcher.YEAR_STEP} * |year difference|)",
        f"           {matcher.YEAR_UNKNOWN} when either side has no year",
        "lang       when the category gives a language and the name has no audio tag or dubbed flag:",
        "           " + ", ".join(f"{k} +{matcher.LANG_BONUS[k]} / -{matcher.LANG_PENALTY[k]}" for k in matcher.LANG_BONUS),
        "           (Bangla and Kolkata -> bn, Hindi -> hi, English -> en, Others -> none)",
        f"runtime    +{matcher.RUNTIME_CLOSE} if within 10 minutes, {matcher.RUNTIME_FAR} if more than 30 apart (details only)",
        f"poster     +{matcher.POSTER_BONUS} if the provider poster file is the candidate poster_path or one of its posters",
        f"plot       +{matcher.PLOT_STRONG} if word overlap >= 0.5, +{matcher.PLOT_WEAK} if >= 0.3",
        "           overlap = shared words of 4+ letters / size of the smaller set (both need 5+ words)",
        f"provider   +{matcher.PROVIDER_ID_PRIOR} if the candidate is the provider tmdb_id",
        f"people     +{matcher.PEOPLE_MATCH} if a provider director or cast name (first 2 directors, first 4 cast)",
        f"           is in the candidate credits (name ratio >= {matcher.PEOPLE_NAME_SIM}),",
        f"           {matcher.PEOPLE_MISMATCH} if both sides list 2+ people and none is shared (details only)",
        f"popularity {matcher.POPULARITY_MAX} * min(1, log10(1 + vote_count) / 3)",
        f"unique     +{matcher.UNIQUE_BONUS} for the one candidate with sim >= 0.95 when no other has sim >= 0.90",
        "```",
        "",
        "### Steps and threshold",
        "",
        "1. Provider tmdb_id: fetch `/movie/{id}` with alternative titles, posters (languages "
        f"`{matcher.IMAGE_LANGS}`) and credits.",
        "   Accept when the candidate passes the rule in step 6.",
        "2. Search with the clean title and year, then without the year, then each second name (alt, o_name).",
        f"   Stop early when a candidate reaches {matcher.STRONG}. The whole first page (20 results) is scored.",
        f"3. When the best is below {matcher.STRONG}, or the top two are less than {matcher.REFINE_MARGIN} apart, fetch details",
        f"   (alternative titles, runtime, all posters, credits) for the top 3 at {matcher.REFINE_FLOOR} or more and score them again.",
        "4. Still below the threshold: look through the credits of the director and the first two cast names",
        f"   and keep titles with the provider poster or a title similarity of {matcher.PEOPLE_MIN_SIM} or more.",
        "5. Still below: search the first word of the title (4+ letters) with the year, then step 3 again.",
        f"6. Accept the best candidate when its score is at least **{matcher.ACCEPT}** and, if its title similarity is",
        f"   below {matcher.WEAK_TITLE}, the poster, plot or provider id backs it. Keep the top 5 with their scores.",
        "   The `unique` bonus is added before this test.",
        "",
    ]

    hc = read_csv(HERE / "handcheck.csv")
    if hc:
        ok = sum(1 for r in hc if r["verdict"] == "correct")
        wrong = [r for r in hc if r["verdict"] == "wrong"]
        unsure = [r for r in hc if r["verdict"] not in ("correct", "wrong")]
        src = collections.Counter(r["source"] for r in hc)
        out += [
            "### Precision on the hand check",
            "",
            f"{len(hc)} accepted movie matches, drawn at random from the full run outside the tuning sample, checked by hand",
            "(name, category, year and plot against the TMDB title, original title, year and overview).",
            f"Sources in the check: {', '.join(f'{k} {v}' for k, v in src.most_common())}.",
            "",
            f"**{ok} correct, {len(wrong)} wrong" + (f", {len(unsure)} unsure" if unsure else "") +
            f": precision {pct(ok, len(hc))}.** The rows are in `handcheck.csv`.",
            "",
        ]
        if wrong:
            out += ["Wrong ones:", ""]
            out += [f"- `{r['provider_name']}` ({r['category']}) -> {r['tmdb_title']} ({r['tmdb_year']}): {r['note']}" for r in wrong]
            out.append("")

    weak = read_csv(HERE / "handcheck_weak.csv")
    if weak:
        ok = sum(1 for r in weak if r["verdict"] == "correct")
        wrong = [r for r in weak if r["verdict"] == "wrong"]
        unsure = [r for r in weak if r["verdict"] not in ("correct", "wrong")]
        out += [
            "### Weak evidence check",
            "",
            "The random check mostly sees easy matches. So every accepted movie with no poster, plot or",
            "provider id behind it (title, year, language and people only) was also checked by hand.",
            "A first pass found 4 wrong out of 128: `Sir (2023)` went to a Tamil film of 2024, `Ali (2025)` to a",
            "short film (the provider runtime 15 is a placeholder), `Khowab` to `Khowabnama` and `Tritiyo` to",
            "`Tritiyo Purush`. The people term, the close tie refine and the weak title rule came from these.",
            f"After them: **{len(weak)} weak matches, {ok} correct, {len(wrong)} wrong, {len(unsure)} unsure**. "
            "The rows are in `handcheck_weak.csv`.",
            "",
        ]
        if unsure or wrong:
            out += [f"- `{r['provider_name']}` -> {r['tmdb_title']} ({r['tmdb_year']}): {r['verdict']}, {r['note']}"
                    for r in wrong + unsure]
            out.append("")

    mv = read_csv(OUT / "all_movies.csv")
    sv = read_csv(OUT / "all_series.csv")
    sm = read_csv(OUT / "sample_movies.csv")
    ss = read_csv(OUT / "sample_series.csv")
    if mv:
        out += ["### Match rates", ""]
        out += [f"Tuning sample: {sum(int(r['accepted']) for r in sm)} of {len(sm)} movies and "
                f"{sum(int(r['accepted']) for r in ss)} of {len(ss)} series accepted.", ""]
        n_music = sum(1 for v in load("vod_streams") if v["category_id"] in
                      {c["category_id"] for c in load("vod_categories") if c["category_name"] in HIDDEN["Movies"]})
        out += [f"Movie rates are over the {len(mv)} movies in kept categories. The {n_music} Music titles are hidden",
                "by SPEC 4.7, so they are left out of the sample, the hand check and these rates.", ""]
        out += ["All movies by category:", "", table(["Category", "Titles", "Accepted", "Rate"], rate_table(mv, "category")), ""]
        src = collections.Counter(r["source"] or "not accepted" for r in mv)
        out += ["All movies by source:", "",
                table(["Source", "Movies", "Share"], [[k, v, pct(v, len(mv))] for k, v in src.most_common()]), ""]
        out += [
            "`provider_id` is only possible for the 200 movies in the `get_vod_info` sample, so most matches here",
            "come from search. The app gets the provider id from `get_vod_info` when a details page opens.",
            "",
        ]
        blind = read_csv(OUT / "blind_movies.csv")
        if blind:
            info = load("vod_info_sample")
            ref = {k: int((v.get("info") or {}).get("tmdb_id") or 0) for k, v in info.items()}
            acc = [r for r in blind if int(r["accepted"])]
            agree = sum(1 for r in acc if int(r["tmdb_id"] or 0) == ref.get(r["id"]))
            out += [f"Search check against the provider ids: the {len(blind)} movies with a provider tmdb_id were matched again",
                    f"with the id hidden. {len(acc)} were accepted and {agree} of them picked the same TMDB id.", ""]
        conf = sorted(float(r["confidence"]) for r in mv if int(r["accepted"]))
        if conf:
            low = sum(1 for c in conf if c < 0.8)
            out += [f"Confidence of accepted movies: {low} below 0.8, {len(conf) - low} at 0.8 or more.", ""]
    if sv:
        out += ["All series by category:", "", table(["Category", "Series", "Accepted", "Rate"], rate_table(sv, "category")), ""]
        src = collections.Counter(r["source"] or "not accepted" for r in sv)
        out += ["All series by source:", "",
                table(["Source", "Series", "Share"], [[k, v, pct(v, len(sv))] for k, v in src.most_common()]), "",
                "Series have no provider tmdb_id (the episode `tmdb_id` is an episode id), so every series match",
                "comes from search or the credits fallback.", ""]

    out += [
        "### Failures left",
        "",
        "- Titles TMDB does not have: Bangla TV dramas (`Eid Natok`) and small Bangla web films.",
        "  These keep the provider name, poster and plot.",
        "- Romanized Bangla spelled differently from TMDB (`Chhutir Ghonta`, `Kalo Projapoti`). TMDB search",
        "  is word based, so no candidate comes back. The credits fallback helps only when cast or director",
        "  is filled and the person search finds the right person.",
        "- Names with no year and a common title: the score stays under the threshold on purpose",
        "  (`Basu Poribar` would hit a 1952 film of the same Bengali name).",
        "- Very short or generic titles with no poster or plot support (`Juju`, `Chok`) stay unmatched.",
        "- When the provider attached another film's poster and plot, the poster and plot bonuses follow",
        "  the provider's choice. The language term is the only guard against that.",
        "- TMDB `original_language` is wrong on some Bangla entries (`en` or `hi`). The language term then",
        "  works against the right film. People or poster support usually wins it back, but not always.",
        "- Dubbed films matched on title and year only can land on a film of the same name from another",
        "  country (`Emperor (2022) Bengali Dubbed` went to a Russian film of that name, likely not the",
        "  dubbed one). The language term is off for dubbed names, so nothing guards these.",
        "- TMDB stubs with no release date lose the year term and fall under the threshold",
        "  (`Morichika` in the search check). Recall is given up here on purpose.",
        "",
    ]
    return out


def main():
    d = {
        "live": load("live_streams"), "live_cats": load("live_categories"),
        "vod": load("vod_streams"), "vod_cats": load("vod_categories"),
        "series": load("series"), "series_cats": load("series_categories"),
        "vi": load("vod_info_sample"), "si": load("series_info_sample"),
        "short_epg": load("short_epg_sample"),
    }
    eps = []
    for sid in sorted(d["si"], key=int):
        e = d["si"][sid].get("episodes") or {}
        for sk in sorted(e, key=lambda x: int(x) if x.isdigit() else 0):
            eps += [x.get("title") or "" for x in e[sk]]
    d["episodes"] = eps
    d["n_episodes"] = len(eps)

    lines = ["# Catalog report", "",
             "Built from the catalog dump in `data/raw` (one Xtream account) by `analyze.py`. "
             "Names only, no URLs.", ""]
    lines += section_counts(d)
    lines += section_categories(d)
    lines += section_movie_names(d)
    lines += section_series_names(d)
    lines += section_episodes(d)
    lines += section_tmdb(d)
    live_lines, sports = section_live(d)
    lines += live_lines
    lines += section_guides(d, sports)
    lines += section_files(d)
    lines += section_quirks(d)
    lines += section_matching()
    text = "\n".join(lines).rstrip() + "\n"
    REPORT.write_text(text, encoding="utf-8")
    print(f"wrote {REPORT.name}: {len(text.splitlines())} lines")


if __name__ == "__main__":
    main()
