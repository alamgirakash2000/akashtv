# AkashTV: Product and Technical Spec

AkashTV is a Netflix-style player for Fire TV (Fire OS 8, Android 11 base) that runs on top of one Xtream Codes IPTV account. Target device: Fire TV Stick 4K Plus on a 75-inch 4K TV with a soundbar. Everything runs on the stick. No home server, no paid service.

The bar for every screen: it should feel like the Netflix TV app. Fast, smooth, big readable type, nothing ugly, nothing that needs a mouse or keyboard.

---

## 1. Data sources

### 1.1 Xtream Codes API (the catalog)
Credentials come from `secrets/akashtv.env` during development and from the in-app login screen on the stick. Never hardcode them, never log them, never write a stream URL with credentials into any file that git tracks.

Endpoints (all under `{server}/player_api.php?username=..&password=..`):
- `action=get_live_categories`, `get_live_streams`
- `action=get_vod_categories`, `get_vod_streams`, `get_vod_info&vod_id=`
- `action=get_series_categories`, `get_series`, `get_series_info&series_id=`
- `action=get_short_epg&stream_id=` and full guide at `{server}/xmltv.php?username=..&password=..`

Stream URLs: `{server}/live/{u}/{p}/{id}.{ts|m3u8}`, `{server}/movie/{u}/{p}/{id}.{ext}`, `{server}/series/{u}/{p}/{id}.{ext}`.

Catalogs can be large. Parse JSON as a stream and insert into Room in batches. First sync shows a branded progress screen; later syncs run in the background (WorkManager, every 12 hours and on app start if older than 12 hours). Diff on sync so "Recently Added" is real (use `added` timestamps from the API, and fall back to first-seen time).

The provider usually allows one connection at a time. Never open two streams at once (stop the hover trailer before playback, stop playback before switching channel).

The same staleness check runs every time the app comes back to the front (lifecycle ON_START), at most once every 5 minutes. Home is drawn from the saved database first. The background refresh starts after Home has drawn, and the search index and TMDB matching wait until 10 seconds after Home is visible.

Provider changes: a title is deleted only when it has no stream left and no profile has history, progress, My List, a like or a dislike for it. Otherwise it is marked unavailable: hidden from rows, Search and recommendations, and shown in My List as "Not available right now". When a later sync brings back the same group key or TMDB id, it returns to the same card with its history, resume point and My List entry.

### 1.2 TMDB (metadata, art, trailers, similar titles)
Free API key in `secrets/akashtv.env` (`TMDB_API_KEY`, v3 key or v4 read token, support both). Injected into `BuildConfig` at build time.

One call per title with `append_to_response=credits,videos,images,external_ids,recommendations,similar,keywords,alternative_titles,release_dates` (for TV: `content_ratings` instead of `release_dates`, plus season calls when needed). Use `include_image_language=en,bn,hi,null` so transparent title logos are found.

Enrichment runs on the stick in a priority queue: what is on screen first, then Continue Watching, then Recently Added, then everything else in the background. Respect TMDB rate limits (stay well under 40 requests per second). Cache everything in Room; images through Coil disk cache.

### 1.3 IMDb ratings
Use IMDb's free non-commercial dataset `https://datasets.imdbws.com/title.ratings.tsv.gz`. The app downloads it once a week on the stick, streams through it, and keeps only rows whose `tconst` is in the library (IMDb ids come from TMDB `external_ids`). Show "IMDb 7.8" with the vote count in the details page. If no IMDb id, show the TMDB score labeled as TMDB.

### 1.4 Trailers
TMDB `videos` gives YouTube keys (prefer official Trailer, then Teaser, prefer the title's original language, then English). Resolve a direct stream with NewPipeExtractor and play it in a second, muted ExoPlayer instance (video only, 720p max). If extraction fails, fall back to a slow pan and zoom on the backdrop. Cache resolved URLs for a short time only. The full "Watch Trailer" button plays with sound, full screen.

---

## 2. Auto-fix of titles, duplicates and episodes

Goal: every card shows a clean title, the right poster and the right info, without manual work.

1. **Title cleaning.** First run `tools/` analysis on the real catalog dump (Python, conda env `akashtv`) and derive rules from what the provider actually does: language prefixes (`EN |`, `BN -`, `[HINDI]`), quality tags (`4K`, `FHD`, `HEVC`, `1080p`), years in brackets, release-group junk, country codes, "Dubbed", season or episode markers in series names. Write the rules into one Kotlin `TitleCleaner` with unit tests built from real names (names only, never URLs).
2. **Matching.** Use the provider's own `tmdb` id if it gives one and it validates. Otherwise search TMDB with the cleaned title plus year, also try the original title and the alternative title list. Score with fuzzy title similarity, year distance, language and runtime. Accept above a threshold, keep a confidence value, and store the top 5 candidates.
3. **Bangla titles.** Many will be in Bengali script or romanized Bangla. Add Bengali to Latin transliteration for matching and search. Small Bangla titles that TMDB does not know keep the provider name, cover and plot, cleaned up.
4. **Duplicates.** The same movie in several categories or qualities becomes one card. The details page gets a "Version" picker (4K, FHD, HD, dubbed audio) and remembers the last choice.
5. **Series.** Use `get_series_info` for seasons and episodes, then line them up with TMDB season data: fix order, fill missing episode titles, stills and plots, detect "Season 1" names inside series titles, merge split series.
6. **Manual override.** Details page menu has "Fix match": shows the stored candidates plus a TMDB search, and saves the choice. A user fix always wins over automatic matching and survives re-sync.

---

## 3. Profiles

No preset profiles and no preset names. On first run, after login, the app asks Akash to create a profile: type a name with the on-screen keyboard and pick an avatar color. That is the first profile.

- At most **3 profiles**, at least 1.
- "Who is watching?" shows the existing profiles plus an **Add profile** tile while there are fewer than 3. It defaults to the last used profile after 3 seconds.
- Settings > Profiles: add (up to 3), rename, change color, delete (with a confirm step; the last profile cannot be deleted, and deleting removes that profile's history, My List and preferences).
- Each profile has its own watch history, Continue Watching, My List, likes and dislikes, recommendations, audio and subtitle preferences, and Home row settings.
- No special shared "Together" profile logic. Remove any seeded profiles or Together code from earlier builds.
- Settings > Profiles has **Ask who is watching**, on by default. When it is off, the app opens straight into the last profile.

---

## 4. Screens

### 4.1 Global layout and motion
- Dark theme, Netflix-like. Accent color comes from the branding files when they exist.
- Left sidebar: Search, Home, Live TV, Movies, Series, My List, Settings, and the profile avatar at the bottom. Collapsed to icons while browsing rows. Expands with labels when focus moves left, with a 200 ms slide and fade.
- Focus: cards scale to about 1.08 with a soft shadow and a white focus border. Rows scroll smoothly and keep the focused card in a fixed left position like Netflix.
- Remember scroll and focus position for every screen. Back from the player lands exactly on the card that was played.
- Target 60 fps on the stick. Avoid live blur. Use pre-darkened gradients over backdrops.

### 4.2 Home (Netflix TV layout)
Top area (about 55% of the screen) shows the focused title: backdrop with gradient, transparent logo (or styled title text if no logo), IMDb rating, year, runtime or seasons, genres, a two-line intro and top 3 cast. Changes with a 300 ms crossfade, debounced so fast scrolling stays smooth. After about 2.5 seconds on one title, the muted trailer fades in behind the info. Any key press stops it.

**What Home opens on.** If the profile has anything in Continue Watching, Home opens with focus on the most recently watched item, and the top area features it: backdrop, logo, "Resume S2 E5" or "Resume", time left, and a progress bar. OK resumes right away. If the profile has no history yet, Home opens on the first Top Picks title. Home never opens on a TV channel.

Rows, in this order:
1. **Continue Watching** with progress bars, and for series "S2 E5". Most recent first.
2. **Football Live.** Only channels that regularly show club football from the Premier League, Champions League, Europa League, La Liga, Bundesliga, Serie A or Ligue 1 (and their domestic cups). A channel qualifies when its guide over the last and next 7 days lists matches from those competitions, or when it is a known club football channel without a guide (for example LIVE MATCH 1 and 2, Premier League, La Liga TV, Serie A, Ligue 1, Sky PremierLeague, Sky Sports Football, Sky MainEvent, TNT Sport 1 to 4, beIN SPORTS, Premier Sports, DAZN, Star Sports Select 1 and 2, Sport TV 1 to 4, Super Sports). Cricket, F1, motor sport, wrestling, NFL and general Indian, Pakistani and Bangladeshi sports channels (for example Star Sports 1 Hindi, Star Sports Tamil, Sony Six, Sony Ten 1, Ten Cricket, DD Sports, Willow, TSports, A Sports, PTV Sports, Geo Super, Sky Sports Cricket, Sky Sports F1, WWE Network, NFL Network) never appear in this row. Every channel still stays in its Live TV category.
   Order changes through the day: channels showing a live match from those competitions first (Champions League and Premier League before the others), then channels with such a match starting within the next 3 hours, then the rest. Each card shows "Live now: Team A vs Team B" with a progress bar, or "Next: ... at 8:00 PM".
   Guide matching: the provider's own `epg_channel_id` values are unreliable (many channels share ids like `IONPlus`, `FS1`, `ts78`, `ts246`). Do not trust an id that several unrelated channels share or whose guide channel name does not fit the channel name. Match those channels to the public guide feeds by cleaned channel name instead. Two different channels must never show the same guide unless they really simulcast.
3. **Recently Added Movies.**
4. **Recently Added Series.**
5. **Top Picks for You** (section 6).
6. **Trending This Week** (TMDB weekly trending that exists in the library).
7. **Top Rated on IMDb** (library titles with enough votes).
8. **Because You Watched X** (one or two rows).
9. **Bangla**, **Hindi**, **English** rows and other large provider categories.

Empty rows are hidden. Row order and visibility can be changed in Settings.

### 4.3 Movies and Series pages
Category list on the left (the provider categories, cleaned up), grid of posters on the right, sort by Recently Added, IMDb rating, Year, A to Z, and quick filters (Unwatched, 4K, Language, Genre).

### 4.4 Live TV
Category list, channel list with "now and next" from the guide, small preview of the focused channel after a short delay (only if no other stream is open). Full screen live: Up and Down change channel, OK shows the mini guide, Back returns. Remember last channel.

### 4.5 Details page
Large backdrop, logo, IMDb and TMDB ratings, year, runtime, age rating, genres, audio languages if known, version picker, intro, director, cast row with photos (selecting a person shows their titles in the library).

Buttons: **Play** or **Resume 1:02:33**, **Start Over**, **Watch Trailer**, **My List**, **Like / Dislike**, and a menu with **Fix match** and **Mark as watched**.

Series: season tabs, episode list with stills, titles, plots, runtime and progress bars. Opens on the next unwatched episode. Spoiler-free option hides plots and stills of unwatched episodes.

Bottom: **More Like This** (TMDB recommendations and similar, filtered to the library).

### 4.6 Search
- Large on-screen keyboard (A to Z, 0 to 9, space, delete) plus voice-free typing from the Fire TV phone app keyboard, which Fire OS forwards to text fields.
- Results update while typing, with suggestions under the box.
- Typo tolerant (trigram and edit distance), matches original titles, alternative titles, Bengali script and romanized Bangla, actors, directors, genres and keywords ("shakib khan", "korean thriller").
- "Did you mean ..." when the top score is weak.
- Ranking mixes text match, popularity and the profile's taste.
- Build the index in Room FTS plus an in-memory trigram index. It must answer in under 150 ms on the stick.

---

### 4.7 Hidden categories (Akash's choice, permanent)
These provider categories are dropped completely. Skip them during sync, so their items never enter the database. They never appear anywhere in the app: not on Home, not on the Live TV, Movies or Series pages, not in Search, not in recommendations, Trending, Top Rated or "Because You Watched". Do not spend TMDB calls on them. If items from them are already stored, delete them on the next sync.

- Live TV: `Kolkata`, `Hindi`, `Hindi Movies`, `English`, `Infotainment`, `News`, `Kids`, `Islamic`, `US CommunityTV`
- Movies: `Music`

Match by category type plus name. The movie and series categories called Kolkata, Hindi and English stay fully visible. Visible live categories are only `Bangla`, `Sports` and `Sports Football`. Keep the hidden list in one config place, and if the provider adds new categories later, show them as normal.

## 5. Player (the most important part)

Media3 ExoPlayer, hardware decoding, with the Media3 FFmpeg audio extension so DTS, TrueHD and other audio still plays. MKV, MP4, TS and HLS must all work. Live streams use the same player with a live UI.

### 5.1 Controls and animation
- **OK**: show or hide controls. Controls auto-hide after 4 seconds.
- **Play/Pause** (remote button and OK on the pause button): smooth pause. Video stops, a short audio fade-out (about 150 ms) and fade-in on resume. A large pause icon fades in and out.
- **Paused for 10 seconds**: Netflix-style dim screen with "You're watching", title, episode and intro text on the left. Any key returns.
- **Tap Left or Right** (also the remote's rewind and fast-forward buttons): seek 10 seconds. A circular arrow icon spins on that side with "10". Repeated taps within 800 ms stack: "+20", "+30", and the jump happens once at the end.
- **Hold Left or Right**: scrubbing mode. Speed rises step by step (2x, 4x, 8x, 16x, 32x, 64x) while held. The timeline grows taller, a time bubble shows the target time and the change ("+12:30"). Release jumps there. Back cancels.
- **Up**: info bar with title, episode, "Ends at 11:42 PM", and the clock.
- **Down**: audio and subtitle panel (section 5.2).
- **Menu button**: playback speed, sleep timer (15, 30, 60, 90 minutes, end of episode), night mode, stats for nerds, report a problem with this title.
- Timeline: played part, buffered part, current time, remaining time.

### 5.2 Audio and subtitles
- Side panel sliding in from the right. Two columns: Audio and Subtitles, Netflix style.
- Lists every track with language names written out ("Bangla", "English 5.1", "Hindi").
- Subtitles: Off, every embedded track, and external `.srt` or `.vtt` if the provider gives them.
- Remember the choice per series and per profile, and a default per profile (for example original audio, English subtitles only when the audio is not English or Bangla).
- Subtitle style in Settings: size, color, background, position. Use Noto Sans Bengali so Bangla text renders correctly.
- Night mode: dynamic range compression with Android `DynamicsProcessing` so dialogue stays clear at low volume.
- Pass AC3 and E-AC3 through to the soundbar when the device reports support. Otherwise decode.

### 5.3 Resume and episodes
- Save position every 5 seconds, on pause, and on exit.
- Progress is stored by title, and for series by series title plus season and episode number, never by the provider's stream id. A re-uploaded episode with a new id still resumes at the right spot.
- When a new episode is added after the previous last episode was finished, Continue Watching shows it with a "New episode" label.
- Opening a started title shows **Resume from 1:02:33** (default) or **Start from beginning**.
- After a short interruption (less than 1 minute), resume exactly. After several days, resume 10 seconds earlier.
- Over 92 percent watched counts as finished and leaves Continue Watching (series move on to the next episode).
- Next Episode card in the last 30 seconds or at the credits, with a 10-second countdown. Can be turned off.
- Auto-retry on network drops with a small "Reconnecting" message, then resume at the same spot.

### 5.4 Stats for nerds
Resolution, frame rate, video codec, audio codec and channels, bitrate, buffer length, dropped frames, decoder name.

---

## 6. Recommendations (on device)

- Build a taste profile per profile from finished titles (strong), likes (strong), started then abandoned early (negative), dislikes (strong negative). Features: genres, TMDB keywords, top cast, director, original language, decade, runtime band.
- Candidate set: the whole library. Score = content similarity to the taste profile + links from TMDB recommendations of watched titles + IMDb rating (with vote count) + freshness, minus already watched. Add diversity so one genre does not fill the row.
- Cold start: Trending This Week and Top Rated on IMDb from the library, with Bangla titles mixed in.
- "Because You Watched X" uses TMDB recommendations of X that exist in the library.
- Recompute in the background after each finished title. Must not slow the UI.

---

## 7. Settings
Profiles, playback defaults (audio language, subtitle language, subtitle style, autoplay next episode, skip-preview trailers on or off), home row order, refresh catalog now, clear caches, account (server, username, password) with a test button, about (version and update check).

## 8. Updates and attribution
- In-app update check reads one value, `UPDATE_URL`, from `secrets/akashtv.env` at build time. If it is empty, the update check is hidden. When set (later, by Akash), the app checks that link for a newer version, downloads the APK and opens the system installer (needs `REQUEST_INSTALL_PACKAGES`; the user grants "install unknown apps" to AkashTV once).
- Once a day, and from the "Check for update" button in Settings > About, the app asks `https://api.github.com/repos/<user>/AkashTV/releases/latest` (user taken from `UPDATE_URL`) and compares the tag with its own version. A newer one shows "Update available" on Home and an Install button in Settings > About. The APK is downloaded only when Install is pressed. Releases are made with `publish.bat` as described in `docs/RELEASE.md`.
- Settings > About shows the TMDB logo and the line "This product uses the TMDB API but is not endorsed or certified by TMDB." IMDb ratings are labeled "IMDb".

## 9. Branding
If files exist in `branding/` (see `branding/README.md`), use them for the launcher icon, the Fire TV banner, the splash and the top-left logo. If not, build a clean placeholder: "AKASH" in white and "TV" in the accent color, bold rounded sans. Swap in the real files when they appear.

---

## 10. Tech stack
- Kotlin, Jetpack Compose with `androidx.tv` (tv-material, focus handling), latest stable versions that support minSdk 28.
- Media3 ExoPlayer plus `decoder-ffmpeg` audio (build or use a prebuilt AAR, whichever is reliable on Windows).
- Room (with FTS4), DataStore, WorkManager, Coil, OkHttp, kotlinx.serialization or Moshi with streaming parsing, Hilt or a small manual DI.
- NewPipeExtractor for trailer streams.
- minSdk 28, targetSdk 34, `android.software.leanback` not required, `android.hardware.touchscreen` not required, leanback launcher intent and banner present so the app shows on the Fire TV home.
- Release build signed with a keystore stored in `secrets/` (not in git). R8 on, with rules tested.

## 11. Performance targets (on the emulator, and noted as estimates for the stick)
| Action | Target |
|---|---|
| Cold start to Home (cached catalog) | under 3 s |
| Remote key to visible focus change | under 100 ms |
| Open details page | under 500 ms |
| Start VOD playback | under 2.5 s on a normal connection |
| Seek after release | under 1 s |
| Search results while typing | under 150 ms |
| Memory | stays under about 350 MB |
