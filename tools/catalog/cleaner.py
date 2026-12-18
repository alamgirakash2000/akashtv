"""Title cleaner for provider names.

Takes a raw provider name such as "Ponniyin Selvan: Part I (2022) Hindi" and
returns the clean title, the year and the tags the provider put around it.

The rules are a fixed list of steps that run in order. Every pattern is a
plain regex that works the same way in Python and in Java or Kotlin, so the
Kotlin TitleCleaner can copy them one to one. Tag words are only read from
places where the provider puts tags: inside brackets and after the year. A
word like "English" in "English Vinglish (2012)" is part of the title and is
left alone.

Command line use:
    python cleaner.py "Some Name (2020) Hindi Dubbed"
    python cleaner.py --export <folder>     writes the names and expected rows
"""
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

# ---------------------------------------------------------------------------
# Step 1. Text clean up. Applied in this order.
# ---------------------------------------------------------------------------
RE_INVISIBLE = re.compile(r"[\ufeff\u200b\u200c\u200d]")      # BOM and zero width marks
RE_NBSP = re.compile(r"\u00a0")                                 # non breaking space
RE_LOST_DASH = re.compile(r" \ufffd ")                          # " ? " was a dash lost in encoding
RE_LOST_APOS = re.compile(r"(?<=[A-Za-z])\ufffd(?=[A-Za-z])")   # "I?ll" was an apostrophe
RE_LOST_OTHER = re.compile(r"\ufffd")                           # any other lost character
RE_DASHES = re.compile(r"[\u2010-\u2015\u2212]")               # en dash, em dash, minus
RE_SQUOTES = re.compile(r"[\u2018\u2019\u201a\u201b\u00b4`]")   # curly single quotes
RE_DQUOTES = re.compile(r"[\u201c\u201d\u201e]")               # curly double quotes
RE_INNER_UNDERSCORE = re.compile(r"(?<=[A-Za-z])_(?=[a-z])")      # "Mad_e" -> "Made"
RE_UNDERSCORE = re.compile(r"_")                                # "S01_Full" -> "S01 Full"
# Names written with dots instead of spaces: "HIT.The.First.Case.2022".
# Only when there is no space at all and at least one part has two letters,
# so "A.R.M" and "K.G.F" stay as they are.
RE_DOTTED_NAME = re.compile(r"^[A-Za-z0-9']+(?:\.[A-Za-z0-9']+){2,}$")
RE_DOTTED_WORD = re.compile(r"[A-Za-z]{2,}")
# A dot joining two words, the second one capitalised: "Rong.Beronger.Korhi S01".
# "Biye.com" stays.
RE_WORD_DOT_WORD = re.compile(r"(?<=[A-Za-z]{2})\.(?=[A-Z][A-Za-z])")
RE_SPACES = re.compile(r"\s+")
RE_SPACE_COLON = re.compile(r"\s+:")                            # "Devara : Part 1"

# ---------------------------------------------------------------------------
# Step 2. A second name after "|". Bengali script goes to alt.
# ---------------------------------------------------------------------------
RE_PIPE = re.compile(r"\s+\|\s+")
RE_BENGALI = re.compile(r"[\u0980-\u09ff]")

# ---------------------------------------------------------------------------
# Step 3. Year in brackets. The first one wins, the rest of the name after
# it is the tag area.
# ---------------------------------------------------------------------------
RE_BRACKET_YEAR = re.compile(r"[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]")

# ---------------------------------------------------------------------------
# Step 4. Other bracket groups inside the title part.
# ---------------------------------------------------------------------------
RE_BRACKET_GROUP = re.compile(r"[\(\[]([^\(\)\[\]]*)[\)\]]")

# ---------------------------------------------------------------------------
# Tag words. Used only on bracket contents and on the tail after the year.
# Each entry is (regex for one token or token pair, kind, value).
# Tokens are matched at the start of the remaining tag text, longest first.
# ---------------------------------------------------------------------------
TAG_SEP = re.compile(r"^[\s\+\-/&,\.\|\(\)\[\]]+")
TAG_WORD = re.compile(r"^[^\s\+\-/&,\.\|\(\)\[\]]+")
TAG_TOKENS = [
    # dual and multi audio
    (r"dual\s*\.?\s*audio", "multi", ""),
    (r"multi\s*\.?\s*(?:audio|language|lang)", "multi", ""),
    (r"multiaudio", "multi", ""),
    # dubbed
    (r"dub(?:bed|bing|b)?", "dub", ""),
    # two languages glued together
    (r"hinen|hineng", "lang", "hi+en"),
    # languages, long names first
    (r"bangla|bengali|bangali|bengla", "lang", "bn"),
    (r"hindi", "lang", "hi"),
    (r"english", "lang", "en"),
    (r"tamil", "lang", "ta"),
    (r"telugu", "lang", "te"),
    (r"malayalam", "lang", "ml"),
    (r"kannada", "lang", "kn"),
    (r"marathi", "lang", "mr"),
    (r"punjabi", "lang", "pa"),
    (r"gujarati", "lang", "gu"),
    (r"urdu", "lang", "ur"),
    (r"korean", "lang", "ko"),
    (r"japanese", "lang", "ja"),
    (r"chinese|mandarin", "lang", "zh"),
    (r"turkish", "lang", "tr"),
    (r"spanish", "lang", "es"),
    (r"french", "lang", "fr"),
    (r"arabic", "lang", "ar"),
    (r"thai", "lang", "th"),
    (r"indonesian", "lang", "id"),
    # short language codes, only safe inside tags
    (r"hin|hn|hi", "lang", "hi"),
    (r"eng|en", "lang", "en"),
    (r"ban|bn|bng", "lang", "bn"),
    (r"tam|ta", "lang", "ta"),
    (r"tel|te", "lang", "te"),
    (r"mal|ml", "lang", "ml"),
    (r"kan|kn", "lang", "kn"),
    (r"kor|kr|ko", "lang", "ko"),
    (r"jap|jp", "lang", "ja"),
    # quality
    (r"2160p|4k|uhd", "quality", "4K"),
    (r"1080p|fhd|full\s*hd", "quality", "FHD"),
    (r"720p|hd", "quality", "HD"),
    (r"480p|360p|sd", "quality", "SD"),
    (r"dvdscr|hdcam|camrip|hdts|cam|scr", "quality", "CAM"),
    (r"hdrip|web\s*-?\s*dl|webrip|web\s*-?\s*rip|bluray|blu\s*-?\s*ray|brrip|bdrip|dvdrip|hdtv|rip", "junk", ""),
    (r"hevc|x264|x265|h\.?264|h\.?265|10\s*bit|hdr|aac|ac3|dd5\.?1|5\.1", "junk", ""),
    # seasons. "s1-s2" and "s2 added" are notes about the whole show and
    # do not set the season. "(s02)" and "-S2" mark a one season entry.
    (r"s\s*0*(\d{1,2})\s+(?:added|updated)", "season_note", ""),
    (r"s\s*0*(\d{1,2})\s*-\s*s?\s*0*(\d{1,2})", "season_range", ""),
    (r"season\s*0*(\d{1,2})\s*-\s*0*(\d{1,2})", "season_range", ""),
    (r"s\s*0*(\d{1,2})\s*e\s*0*(\d{1,4})", "season", ""),
    (r"s\s*0*(\d{1,2})", "season", ""),
    (r"season\s*0*(\d{1,2})", "season", ""),
    (r"e\s*0*(\d{1,4})", "junk", ""),
    # words the provider adds that are not part of the title
    (r"full\s*movie|full|complete|updated|added|new|to", "junk", ""),
    (r"web\s*series|series|shorts|natok|telefilm|teleflim|teleflims|eid", "junk", ""),
    (r"bongo|binge|chorki|hoichoi|zee5|iscreen|netflix|nf|hotstar|sonyliv|amazon|prime|jiocinema|addatimes|klikk|toffee", "platform", ""),
    (r"reloaded|extended|uncut|unrated|remastered|directors\s*cut|official|org|original|hq", "junk", ""),
    (r"18\+|\+18|a", "junk", ""),
]
TAG_TOKEN_RES = [(re.compile(r"(?i)^(?:" + p + r")(?![A-Za-z0-9])"), kind, value) for p, kind, value in TAG_TOKENS]

# ---------------------------------------------------------------------------
# Step 6. Tags that are safe to find inside the title part too.
# ---------------------------------------------------------------------------
LANG_WORDS = r"bangla|bengali|hindi|english|tamil|telugu|malayalam|kannada|marathi|punjabi|urdu|korean"
RE_HEAD_LANG_DUB = re.compile(r"(?i)\s+(" + LANG_WORDS + r")\s*-?\s*dub(?:bed|bing)?\b.*$")
RE_HEAD_DUB = re.compile(r"(?i)\s+dub(?:bed|bing)?\s*$")
RE_HEAD_MULTI = re.compile(r"(?i)\s+(?:dual|multi)\s*\.?\s*audio\b")
RE_HEAD_QUALITY = re.compile(r"(?i)\s+(2160p|1080p|720p|480p|4k|uhd|fhd|hdrip|web-?dl|webrip|bluray|dvdscr|hdcam|hevc|x264|x265)(?![A-Za-z0-9])")
RE_HEAD_ADULT = re.compile(r"\s+18\+(?=\s|$)")
RE_HEAD_FULL_MOVIE = re.compile(r"(?i)\s+full\s+movie\b")
RE_HEAD_TRAIL_PLATFORM = re.compile(r"(?i)(?<=\S)\s+(nf|netflix|hoichoi|chorki|binge|bongo|zee5|iscreen|hotstar|sonyliv|full|complete)$")

# ---------------------------------------------------------------------------
# Step 7. Season markers in the title part. The marker and the rest after it
# are dropped. "Yakamoz S-245" is a real title and is not touched.
# ---------------------------------------------------------------------------
RE_HEAD_SXXEYY = re.compile(r"(?i)(?:^|[\s\-.])S(\d{1,2})\s?E(\d{1,4})(?![A-Za-z0-9]).*$")
RE_HEAD_SEASON = re.compile(r"(?i)(?:^|[\s\-.])(?:S|Season\s?)0*(\d{1,2})(?![A-Za-z0-9\-]).*$")

# ---------------------------------------------------------------------------
# Step 8. A bare year at the end when no bracket year was found.
# "Password 2019" gives year 2019. Kept in range so "Blade Runner 2099" stays.
# ---------------------------------------------------------------------------
RE_BARE_YEAR = re.compile(r"(?<=\S)[\s\-]+((?:19[3-9]|20[0-3])\d)$")
BARE_YEAR_MAX = 2030

# ---------------------------------------------------------------------------
# Step 9. Tidy the ends.
# ---------------------------------------------------------------------------
RE_EMPTY_BRACKETS = re.compile(r"[\(\[]\s*[\)\]]")
RE_TRIM_ENDS = re.compile(r"^[\s\-:|,/]+|[\s\-:|,/]+$")

# ---------------------------------------------------------------------------
# Step 10. Part number. The title keeps the words, only the number is read.
# ---------------------------------------------------------------------------
RE_PART = re.compile(r"(?i)\b(?:part|chapter|vol\.?|volume)\s*[:.\-]?\s*(\d{1,2}|i{1,3}|iv|v|vi{0,3}|ix|x|one|two|three|four|five|six)(?![A-Za-z0-9])")
PART_WORDS = {"i": 1, "ii": 2, "iii": 3, "iv": 4, "v": 5, "vi": 6, "vii": 7, "viii": 8, "ix": 9, "x": 10,
              "one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6}

# Episode titles: "Show - S01E03 - Title", "Show - S01 Full".
RE_EPISODE = re.compile(r"(?i)^(.*?)[\s\-]*\bS(\d{1,3})\s?E(\d{1,4})\b(?:\s*-\s*(.*))?$")
RE_SHOW_END = re.compile(r"[\s.\-]+$")
RE_PLACEHOLDER_EPISODE = re.compile(r"(?i)^(?:episode|ep\.?)\s*\d+$")


# The steps in order, for the report and for the Kotlin port.
RULES = [
    ("1a", "remove BOM and zero width marks", RE_INVISIBLE, ""),
    ("1b", "non breaking space to space", RE_NBSP, " "),
    ("1c", "lost dash between spaces to \" - \"", RE_LOST_DASH, " - "),
    ("1d", "lost character inside a word to an apostrophe", RE_LOST_APOS, "'"),
    ("1e", "drop any other lost character", RE_LOST_OTHER, ""),
    ("1f", "dashes and minus to \"-\"", RE_DASHES, "-"),
    ("1g", "curly single quotes to \"'\"", RE_SQUOTES, "'"),
    ("1h", "curly double quotes to '\"'", RE_DQUOTES, '"'),
    ("1i", "underscore inside a word is dropped", RE_INNER_UNDERSCORE, ""),
    ("1j", "other underscores to space", RE_UNDERSCORE, " "),
    ("1k", "collapse spaces and trim", RE_SPACES, " "),
    ("1l", "dotted name with no spaces: every dot to space (needs a 2 letter word)", RE_DOTTED_NAME, ""),
    ("1m", "dot joining two words, second one capitalised, to space", RE_WORD_DOT_WORD, " "),
    ("1n", "space before colon is dropped", RE_SPACE_COLON, ":"),
    ("2", "split on \" | \": a Bengali script part goes to alt, else the first part is kept", RE_PIPE, ""),
    ("3", "first bracket year is the year, text after it is the tag area", RE_BRACKET_YEAR, ""),
    ("4", "bracket group: all tag words -> tags, at the start -> unwrap, else -> alt", RE_BRACKET_GROUP, ""),
    ("5", "read tags from the tag area (token table below), then drop it", TAG_SEP, ""),
    ("6a", "\"<language> dub/dubbed\" in the title part, to the end", RE_HEAD_LANG_DUB, ""),
    ("6b", "trailing \"dubbed\"", RE_HEAD_DUB, ""),
    ("6c", "\"dual audio\" or \"multi audio\"", RE_HEAD_MULTI, " "),
    ("6d", "quality and codec words", RE_HEAD_QUALITY, " "),
    ("6e", "\"18+\"", RE_HEAD_ADULT, " "),
    ("6f", "\"full movie\"", RE_HEAD_FULL_MOVIE, " "),
    ("6g", "trailing platform or \"full\" word", RE_HEAD_TRAIL_PLATFORM, ""),
    ("7a", "SxxEyy marker and the rest (sets season)", RE_HEAD_SXXEYY, ""),
    ("7b", "Sxx or Season xx marker and the rest (sets season), then 6g again", RE_HEAD_SEASON, ""),
    ("8", "no year yet: bare year at the end, up to 2030", RE_BARE_YEAR, ""),
    ("9a", "empty brackets", RE_EMPTY_BRACKETS, " "),
    ("9b", "trim spaces, dashes, colons, pipes, commas and slashes at both ends", RE_TRIM_ENDS, ""),
    ("10", "part number from Part, Chapter, Vol (title keeps the words)", RE_PART, ""),
]


@dataclass
class Clean:
    raw: str
    title: str = ""
    year: str = ""
    lang: str = ""          # audio language codes joined by "+", "mul" for multi audio with no names
    dubbed: bool = False
    quality: str = ""       # 4K, FHD, HD, SD or CAM
    season: str = ""
    part: str = ""
    alt: str = ""           # second name found in the raw name (bracket text or Bengali script)
    langs: list = field(default_factory=list)
    dub_lang: str = ""
    multi: bool = False

    def as_row(self):
        return [self.raw, self.title, self.year, self.lang, "1" if self.dubbed else "0",
                self.season, self.part, self.quality, self.alt]


QUALITY_RANK = {"": 0, "CAM": 1, "SD": 2, "HD": 3, "FHD": 4, "4K": 5}


def normalize_text(s):
    s = RE_INVISIBLE.sub("", s)
    s = RE_NBSP.sub(" ", s)
    s = RE_LOST_DASH.sub(" - ", s)
    s = RE_LOST_APOS.sub("'", s)
    s = RE_LOST_OTHER.sub("", s)
    s = RE_DASHES.sub("-", s)
    s = RE_SQUOTES.sub("'", s)
    s = RE_DQUOTES.sub('"', s)
    s = RE_INNER_UNDERSCORE.sub("", s)
    s = RE_UNDERSCORE.sub(" ", s)
    s = RE_SPACES.sub(" ", s).strip()
    if RE_DOTTED_NAME.match(s) and RE_DOTTED_WORD.search(s):
        s = s.replace(".", " ")
    s = RE_WORD_DOT_WORD.sub(" ", s)
    s = RE_SPACE_COLON.sub(":", s)
    return s


def parse_tags(text, out):
    """Read tag tokens from text into out. Returns True when every word was a known tag."""
    rest = text
    all_known = True
    prev_kind = ""
    while True:
        rest = TAG_SEP.sub("", rest)
        if not rest:
            break
        for rx, kind, value in TAG_TOKEN_RES:
            m = rx.match(rest)
            if m:
                break
        else:
            # Unknown word: skip it.
            all_known = False
            m2 = TAG_WORD.match(rest)
            rest = rest[m2.end():] if m2 else rest[1:]
            prev_kind = ""
            continue
        if kind == "lang":
            for code in value.split("+"):
                if code not in out.langs:
                    out.langs.append(code)
        elif kind == "dub":
            out.dubbed = True
            if prev_kind == "lang" and out.langs:
                out.dub_lang = out.langs[-1]
        elif kind == "multi":
            out.multi = True
        elif kind == "quality":
            if QUALITY_RANK[value] > QUALITY_RANK[out.quality]:
                out.quality = value
        elif kind == "season":
            if not out.season:
                out.season = str(int(m.group(1)))
        prev_kind = kind
        rest = rest[m.end():]
    return all_known


def clean(raw):
    out = Clean(raw=raw)

    # Step 1
    s = normalize_text(raw)

    # Step 2
    parts = RE_PIPE.split(s)
    if len(parts) > 1:
        keep = [p for p in parts if not RE_BENGALI.search(p)]
        other = [p for p in parts if RE_BENGALI.search(p)]
        if not keep:
            keep, other = [parts[0]], parts[1:]
        elif not other:
            keep, other = [keep[0]], keep[1:]
        s = keep[0]
        out.alt = " ".join(other)
        # A year that sat after the second name still counts.
        if not RE_BRACKET_YEAR.search(s):
            m = RE_BRACKET_YEAR.search(out.alt)
            if m:
                s = s + " (" + m.group(1) + ")"
                out.alt = RE_SPACES.sub(" ", RE_BRACKET_YEAR.sub("", out.alt)).strip()

    # Step 3
    m = RE_BRACKET_YEAR.search(s)
    if m:
        out.year = m.group(1)
        head, tail = s[:m.start()], s[m.end():]
        tail = RE_BRACKET_YEAR.sub(" ", tail)
    else:
        head, tail = s, ""

    # Step 4
    while True:
        g = RE_BRACKET_GROUP.search(head)
        if g is None:
            break
        inner = g.group(1).strip()
        probe = Clean(raw="")
        if inner and parse_tags(inner, probe):
            parse_tags(inner, out)
            head = head[:g.start()] + " " + head[g.end():]
        elif g.start() == 0:
            head = inner + head[g.end():]
        else:
            if inner and not out.alt:
                out.alt = inner
            head = head[:g.start()] + " " + head[g.end():]
        head = RE_SPACES.sub(" ", head).strip()

    # Step 5
    if tail.strip():
        parse_tags(tail, out)

    # Step 6
    m = RE_HEAD_LANG_DUB.search(head)
    if m:
        parse_tags(head[m.start():], out)
        head = head[:m.start()]
    if RE_HEAD_DUB.search(head):
        out.dubbed = True
        head = RE_HEAD_DUB.sub("", head)
    if RE_HEAD_MULTI.search(head):
        out.multi = True
        head = RE_HEAD_MULTI.sub(" ", head)
    for q in RE_HEAD_QUALITY.findall(head):
        parse_tags(q, out)
    head = RE_HEAD_QUALITY.sub(" ", head)
    head = RE_HEAD_ADULT.sub(" ", head)
    head = RE_HEAD_FULL_MOVIE.sub(" ", head)
    head = RE_SPACES.sub(" ", head).strip()
    head = RE_HEAD_TRAIL_PLATFORM.sub("", head)

    # Step 7
    m = RE_HEAD_SXXEYY.search(head) or RE_HEAD_SEASON.search(head)
    if m and m.start() > 0:
        if not out.season:
            out.season = str(int(m.group(1)))
        head = head[:m.start()]
        head = RE_HEAD_TRAIL_PLATFORM.sub("", RE_TRIM_ENDS.sub("", head))

    # Step 8
    if not out.year:
        head = RE_TRIM_ENDS.sub("", head)
        m = RE_BARE_YEAR.search(head)
        if m and int(m.group(1)) <= BARE_YEAR_MAX:
            out.year = m.group(1)
            head = head[:m.start()]

    # Step 9
    head = RE_EMPTY_BRACKETS.sub(" ", head)
    head = RE_SPACES.sub(" ", head)
    head = RE_TRIM_ENDS.sub("", head)
    out.title = head if head else normalize_text(raw)

    # Step 10
    m = RE_PART.search(out.title)
    if m:
        v = m.group(1).lower()
        out.part = str(int(v)) if v.isdigit() else str(PART_WORDS.get(v, ""))

    # Language result
    if out.dub_lang:
        out.lang = out.dub_lang
    elif out.langs:
        out.lang = "+".join(out.langs)
    elif out.multi:
        out.lang = "mul"
    return out


def parse_episode(raw):
    """Split an episode title like "Show - S01E03 - Title".

    Returns (show, show_year, season, episode, episode_title). Placeholder
    titles like "Episode 3" give an empty episode title. Titles with no
    episode number, like "Show - S01 Full", go through clean().
    """
    s = normalize_text(raw)
    m = RE_EPISODE.match(s)
    if m:
        show = clean(RE_SHOW_END.sub("", m.group(1))) if m.group(1) else Clean(raw="")
        title = (m.group(4) or "").strip()
        if RE_PLACEHOLDER_EPISODE.match(title):
            title = ""
        return show.title, show.year, str(int(m.group(2))), str(int(m.group(3))), title
    show = clean(s)
    return show.title, show.year, show.season, "", ""


# ---------------------------------------------------------------------------
# Export of names-only test data for the Kotlin port
# ---------------------------------------------------------------------------
ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / "data" / "raw"


# Movie categories the app never shows (SPEC 4.7). Their names stay in
# vod_names.txt but not in the expected table.
HIDDEN_VOD_CATEGORIES = {"Music"}


def hidden_vod_names():
    vod = json.loads((RAW / "vod_streams.json").read_text(encoding="utf-8"))
    cats = json.loads((RAW / "vod_categories.json").read_text(encoding="utf-8"))
    hidden = {c["category_id"] for c in cats if c["category_name"] in HIDDEN_VOD_CATEGORIES}
    return {v["name"] for v in vod if v.get("category_id") in hidden}


def load_names():
    vod = json.loads((RAW / "vod_streams.json").read_text(encoding="utf-8"))
    ser = json.loads((RAW / "series.json").read_text(encoding="utf-8"))
    si = json.loads((RAW / "series_info_sample.json").read_text(encoding="utf-8"))
    vod_names = [v["name"] for v in vod]
    ser_names = [s["name"] for s in ser]
    eps = []
    for sid in sorted(si, key=int):
        e = si[sid].get("episodes")
        if not isinstance(e, dict):
            continue
        for season in sorted(e, key=lambda x: int(x) if x.isdigit() else 0):
            for x in e[season]:
                t = x.get("title") or ""
                if t:
                    eps.append(t)
    return vod_names, ser_names, eps


def tsv_cell(v):
    return str(v).replace("\t", " ").replace("\n", " ")


def export(folder):
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    vod_names, ser_names, eps = load_names()
    eps = eps[:1500]

    def write_lines(name, lines):
        (folder / name).write_text("\n".join(lines) + "\n", encoding="utf-8")

    write_lines("vod_names.txt", vod_names)
    write_lines("series_names.txt", ser_names)
    write_lines("episode_titles.txt", eps)

    # Expected rows: every name that hits a rule beyond the plain
    # "Title (Year)" form, then plain ones to fill, so the tests cover all
    # rules. Order is stable.
    rows, seen = [], set(hidden_vod_names())

    def add(name):
        if name in seen:
            return
        seen.add(name)
        rows.append(clean(name).as_row())

    plain = re.compile(r"^[^\(\)\[\]|]+ \((?:19|20)\d{2}\)$")
    for n in vod_names + ser_names:
        if not plain.match(n) or normalize_text(n) != n:
            add(n)
    for n in vod_names[::7] + ser_names[::5]:
        add(n)
    header = ["raw", "title", "year", "lang", "dubbed", "season", "part", "quality", "alt"]
    lines = ["\t".join(header)] + ["\t".join(tsv_cell(c) for c in r) for r in rows]
    (folder / "cleaner_expected.tsv").write_text("\n".join(lines) + "\n", encoding="utf-8")

    ep_rows = ["\t".join(["raw", "show", "show_year", "season", "episode", "episode_title"])]
    seen_ep = set()
    for t in eps:
        if t in seen_ep:
            continue
        seen_ep.add(t)
        ep_rows.append("\t".join(tsv_cell(c) for c in (t,) + parse_episode(t)))
    (folder / "episode_expected.tsv").write_text("\n".join(ep_rows) + "\n", encoding="utf-8")
    print(f"vod_names {len(vod_names)}, series_names {len(ser_names)}, episode_titles {len(eps)}, "
          f"cleaner_expected {len(rows)}, episode_expected {len(ep_rows) - 1}")


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "--export":
        export(sys.argv[2])
    else:
        for arg in sys.argv[1:]:
            print("\t".join(clean(arg).as_row()))
