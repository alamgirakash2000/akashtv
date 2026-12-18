# AkashTV: Run Plan (one unattended run)

Work through the phases in order. Each phase ends with its gate from `docs/TEST_PLAN.md`. Do not ask Akash anything during the run. When a choice is needed, pick the option that best serves the spec, write it in `docs/DECISIONS.md` (date, choice, reason), and keep going. If something is truly blocked (for example a missing key), skip only what depends on it, write it in `review/REPORT.md` under "Blocked", and continue with the rest.

## Phase 0: Environment
1. Conda env `akashtv`: `python=3.11`, `openjdk=17`, and pip packages `requests rapidfuzz pandas python-dotenv`. Use this env for every Python and Java step. Never use venv.
2. Android SDK: reuse `%LOCALAPPDATA%\Android\Sdk` if it exists, otherwise install the command-line tools there (outside the project). Install platform 34, build-tools, platform-tools, emulator, and an Android TV system image on API 30 (x86_64), the same base as Fire OS 8.
3. Create AVD `AkashTV_1080p` (Android TV 1080p). Check acceleration with `emulator -accel-check`. If hardware acceleration is not available, do not stop: use JVM screenshot tests (Roborazzi) for every screen and Robolectric for logic, and say so in the report.
4. Gradle wrapper and project skeleton. Do not run any git or GitHub commands at all (no init, no commit, no push, no `gh`). Akash handles version control himself. Keep `.gitignore` correct so secrets, data, release, local.properties and keystores stay out when he pushes.

## Phase 1: Catalog analysis (Python, `tools/catalog/`)
1. Read `secrets/akashtv.env`. Pull all categories, live streams, VOD streams, series, and a sample of `get_vod_info` and `get_series_info` (about 200 each).
2. Save raw dumps to `data/raw/` (gitignored). Save a names-only sample to `app` test resources (no URLs, no credentials).
3. Write `tools/catalog/REPORT.md`: counts, category list, naming patterns with examples, how many items carry a TMDB id, how football channels are named, what the guide looks like, codecs and containers seen in `get_vod_info`.
4. Prototype the title cleaner and TMDB matcher in Python on a 500-title sample to tune thresholds. Record precision on a hand-checked sample of 100 (check title, year and poster against the provider name). Target: at least 90 percent correct on accepted matches. Port the final rules to Kotlin.

## Phase 2: Data layer (Kotlin)
Xtream client, streaming JSON parser, Room schema, sync worker with diffing, TitleCleaner, TMDB client, matcher with candidates, duplicate merging, series fixing, IMDb ratings import, enrichment priority queue, profiles and watch state. Unit tests for all of it.

## Phase 3: UI
Branding (real files or placeholder), profile picker, sidebar, Home with all rows and the hero area, Movies and Series pages, Live TV, details page, My List, Settings. Animations and focus behavior as in the spec.

## Phase 4: Player
ExoPlayer with FFmpeg audio, the full control set, seek tap stacking and hold scrubbing, pause screen, audio and subtitle panel with memory, resume logic, next episode, live mode, night mode, stats for nerds, reconnect.

## Phase 5: Search, recommendations, trailers
Search index and ranking, Top Picks, Because You Watched, Trending This Week, Top Rated on IMDb, trailer preview with fallback.

## Phase 6: Full test pass and release
1. Run every check in `docs/TEST_PLAN.md`. Fix and re-run until all pass or are documented as blocked.
2. Screenshots of every screen and state into `review/screens/` with clear names (`01_profile_picker.png`, `02_home_top.png`, ...). Also short screen recordings of the seek animation, the hold scrubbing, and the pause screen into `review/clips/` (mp4, under 20 s each).
3. Build the signed release APK to `release/AkashTV-<version>.apk` and a copy named `release/AkashTV.apk`. Back up the keystore path in the report.
4. Do not publish anything. Leave the APK in `release/`.
5. Write `review/REPORT.md`: what works, catalog numbers, match rate, performance numbers, known issues and blocked items.
