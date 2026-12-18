"""Checks that no account value from secrets/akashtv.env appears in files that git would track,
or in a saved logcat capture given as an argument. Prints only file names and which key
matched, never a value.
"""
import fnmatch
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KEYS = ["XTREAM_USERNAME", "XTREAM_PASSWORD", "XTREAM_SERVER", "TMDB_API_KEY"]
SKIP_DIRS = {".git", ".gradle", ".kotlin", ".idea", "build", "secrets", "data", "release", "captures", "__pycache__"}
SKIP_FILES = ["local.properties", "*.jks", "*.keystore", "*.apk", "*.aab", "*.pyc"]


def read_secrets():
    values = {}
    for line in (ROOT / "secrets" / "akashtv.env").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        k, v = k.strip(), v.strip().strip('"').strip("'")
        if k in KEYS and v:
            values[k] = v
    # The server is checked by host name, with and without the scheme.
    if "XTREAM_SERVER" in values:
        host = values["XTREAM_SERVER"].split("://")[-1].split("/")[0].split(":")[0]
        values["XTREAM_SERVER"] = host
    # Very short values would match by chance.
    return {k: v for k, v in values.items() if len(v) >= 5}


def tracked_files():
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
        for name in filenames:
            if any(fnmatch.fnmatch(name, p) for p in SKIP_FILES):
                continue
            yield Path(dirpath) / name


def scan(path, values):
    try:
        data = path.read_bytes()
    except OSError:
        return []
    hits = []
    for k, v in values.items():
        if v.encode("utf-8") in data or v.lower().encode("utf-8") in data.lower():
            hits.append(k)
    return hits


def main():
    values = read_secrets()
    files = list(tracked_files()) + [Path(p) for p in sys.argv[1:]]
    found = 0
    for f in files:
        hits = scan(f, values)
        if hits:
            found += 1
            print(f"FOUND {', '.join(hits)} in {f.relative_to(ROOT) if f.is_relative_to(ROOT) else f}")
    print(f"checked {len(files)} files for {len(values)} account values: {found} with a match")
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main()
