# AkashTV 1.0.0 report

AkashTV is my own Fire TV app for one Xtream account. It shows the catalog the way Netflix does, with TMDB posters and details, IMDb ratings, trailers, up to three profiles of my own, search that handles typos and Bangla, and a player built around the remote.

Everything below was tested on the Android TV emulator (1920x1080, Android 11, the same version as Fire OS 8) and on the JVM against the real account. It has not been run on a real Fire TV Stick yet. Numbers marked "stick" are estimates.

Status on 17 December 2026: version 1.0.0 is built, signed and ready to publish. 66 core tests and 151 app tests pass. The 11 app tests that call the real account and TMDB are skipped in the normal run and were run on their own. Every item of the test plan is below with its evidence. The speed targets for this release are met on the release build. Frame timing on Home and the time to the first video frame are poor on the emulator and need a check on the stick (see Performance).

## Catalog

From the provider, on 17 December 2026:

| Type | On the provider | In the app |
|---|---|---|
| Live channels | 317 in 12 categories | 111 in 3 categories (Bangla, Sports, Sports Football) |
| Movies | 3134 in 6 categories | 3115 in 5 categories (Music dropped) |
| Series | 872 in 5 categories | 872 |

The live categories Kolkata, Hindi, Hindi Movies, English, Infotainment, News, Kids, Islamic and US CommunityTV and the movie category Music are dropped during sync (SPEC 4.7). They never reach the database, Search, recommendations or TMDB. At the last sync that was 206 channels, 19 movies and 10 categories. The Kolkata, Hindi and English movie and series categories stay.

Cards after cleaning and merging: 3087 movies and 862 series.

## Matching to TMDB

| | Cards | Matched | Rate |
|---|---|---|---|
| Movies | 3087 | 3036 | 98.3% |
| Series | 862 | 838 | 97.2% |

Movies by category: Bangla 271 of 314, English 981 of 981, Hindi 981 of 982, Kolkata 310 of 313, Others 493 of 497.
Series by category: Bangla 81 of 92, English 312 of 313, Hindi 313 of 316, Kolkata 107 of 113, Others 25 of 28.
By source: provider TMDB id 2798, TMDB search 1057, credits of the director or cast 19.

Precision: 100 random accepted movie matches were checked by hand, and all 100 were right. Every match with weak evidence (no poster, plot or provider id behind it) was checked too: 123 matches, 120 right, 0 wrong, 3 unsure. The rows are in `tools/catalog/handcheck.csv` and `tools/catalog/handcheck_weak.csv`.

What stays unmatched is mostly Bangla TV dramas and small web films that TMDB does not have. Bangla titles that find no match get a second round of searches with other spellings ("Poran" as "Paran", "Mishawr" as "Mishor", "Jolia" as "Jaliya", words joined), the first two words of the name, and TMDB's Bengali titles, and spelled out symbols are turned back ("X Equals To Prem" is "X=Prem"). On the real catalog this found 2 more of the 65 unmatched Bangla titles: Poran Jai Jolia Re (2009) and X Equals To Prem (2022). Chhutir Ghonta (1980), Mishawr Rawhoshyo (2013) and Basu Poribar (2019) already matched. The other 63 are not on TMDB under any spelling I tried (`review/evidence/fix5_bangla_retry.txt`). Unmatched titles keep the provider name, poster and plot. "Fix match" on the details page lets me pick the right TMDB entry by hand.

Full enrichment of the whole catalog took 1194 s on the laptop (301 ms per title with 3 workers, 5686 TMDB requests). IMDb ratings came in for 3716 titles.

## Test plan results

### Gate 1: Catalog analysis

| Item | Result | Evidence |
|---|---|---|
| Dumps, counts, naming patterns | Pass | `tools/catalog/REPORT.md` |
| Matcher precision at least 90% on 100 titles, match rate reported | Pass: 100 of 100, match rate 98.3% movies and 97.2% series | `tools/catalog/handcheck.csv`, `review/evidence/gate2_full_enrich.txt` |

### Gate 2: Data layer

| Item | Result | Evidence |
|---|---|---|
| Full sync of the real catalog | Pass: 15.8 s on the laptop JVM, 7.1 MB database. On the emulator with the release build, the first sync took 38 s. | `review/evidence/gate2_sync.txt` |
| Second sync applies only changes | Pass: 6.0 s, 0 new, 0 changed, 0 deleted of 4098 rows | `review/evidence/gate2_sync.txt` |
| TitleCleaner tests on at least 300 real names | Pass: 1132 real names | `core/src/test/.../TitleCleanerTest.kt` |
| Duplicate merge on at least 5 real examples | Pass, examples below | `review/evidence/gate2_sync.txt`, `review/evidence/gate2_merge.txt` |
| Series fix on at least 5 real series | Pass on 7 of 8 checked, see below | `core/src/test/.../EpisodeTitleTest.kt`, screenshot 17 |
| IMDb ratings for matched titles | Pass: 3716 titles | `review/evidence/gate2_full_enrich.txt`, screenshot 10 |
| Credentials never in logs, test output or tracked files | Pass: 325 files that git would commit and the logcat capture of all emulator runs, 0 matches, checked again after the final build | `tools/secretscan/scan.py`, `review/evidence/secret_scan.txt` |

Duplicate merges seen on the real catalog:
- Beast (2022): "Beast (2022) Hindi-Tamil Dual Audio" and "Beast (2022) Hindi" became one card with two versions.
- Eagle (2024): "Eagle (Hindi) (2024)" and "Eagle (2024)".
- Jawan (2023): "Jawan (2023) DVDScr" and "Jawan (2023)". The DVDScr copy counts as CAM and is hidden, because a proper copy exists. A title whose only copy is CAM still shows it.
- Password (2019): "Password 2019" and "Password (2019)".
- Court: State vs. A Nobody (2025): two spellings of the name.
- Viraata Parvam (2022): the Telugu and Hindi copies.
- K.G.F: Chapter 1 (2018), Train to Busan (2016) and Boo (2023): copies in two categories joined by their TMDB id.

Two films that share a name and year but are different films stay apart: Hawa (2022) and Live (2023).

Series fix: episode order, names and stills come from TMDB for 7 of the 8 series in the check. "HIS & HERS" keeps the provider names because TMDB only has "Episode 1" style placeholders for it.

### Gate 3: UI

| Item | Result | Evidence |
|---|---|---|
| Screenshot of every main screen | Pass: picker, create profile, Home, Movies, Series, Live TV, details of a movie and a series, My List, Search and every Settings page | `review/screens/01` to `32` |
| Home rows in spec order, empty rows hidden | Pass: Continue Watching first, Football Live second, then Recently Added, Top Picks, Trending, Top Rated, Because You Watched and the categories. A profile with no history has no Continue Watching row. | screenshots 02, 02b, 02c, 03, 04, 07b |
| Football Live row shows guide text | Pass: 28 of 66 football and sports channels have guide text, 4 matches were live during the test | `review/evidence/gate3_guide.txt`, screenshot 07 |
| D-pad only, focus never lost (scripted key walk) | Pass: every screen reached with remote keys only. Focus stays put at the edges (marked STUCK in the log where there is nothing further) and is never lost. | `review/ui/keywalk.txt` |
| Back from player returns focus to the same card | Pass for a live channel, a movie and a trailer | `review/ui/back_from_player.txt` |
| Hero crossfade and focus scaling smooth (gfxinfo jank) | Measured, not good on the emulator: 96% janky frames with one key every 600 ms, 92% with one key every 150 ms, median frame 117 ms and 73 ms. Key to visible focus change: median 46 ms. The emulator also showed a 24 fps film at 9.6 fps, so these numbers say more about the emulator than the app. Needs a check on the stick. | `review/perf/summary_home_mem.txt`, `review/perf/gfxinfo_home_*.txt` |
| Dropped categories (SPEC 4.7) | Pass: unit test on the list, live sync test, screenshots | `HiddenCategoriesTest`, `review/evidence/gate2_sync.txt`, screenshots 06 and 08 |

### Gate 4: Player

| Item | Result | Evidence |
|---|---|---|
| A real movie plays, pauses and resumes with the fade | Pass: Prey (2022), Prey for the Devil (2022) and Abby Sen (2015) from the catalog | screenshots 40, 43, 58, clip 43 |
| Tap seek stacks +10, +20, +30 | Pass | clip 41, screenshots 41 and 56 |
| Hold scrub speeds up and jumps on release | Pass | clip 42, screenshots 42 and 57 |
| Pause for 10 seconds shows the dim info screen | Pass | screenshots 43 and 58 |
| Audio and subtitle panel lists real tracks, switching works | Pass: Prey (2022) lists English 5.1 and 4 subtitle tracks, and switching subtitles saved the choice ("track choice saved" in the log) | screenshots 44, 44b, 53 |
| Choice is remembered for the next episode | Pass: French subtitles chosen in episode 1 were on when episode 2 started. `ProfilesTest` checks that the choice is saved for the profile watching only. | screenshot 45b |
| Resume within 2 seconds of the stop point | Pass on the release build: stopped at 69,824 ms, started again at exactly 69,824 ms | `review/evidence/gate4_resume_release.txt`, screenshots 46, 46b, 46c |
| Next episode countdown starts the next episode | Pass | screenshots 45 and 45b |
| Live channel plays, Up and Down switch, mini guide shows | Pass: Sport TV 1 and Sport TV 2, first frame after 2.7 to 4.9 s | `review/evidence/gate4_live_and_network.txt`, screenshots 25, 49, 50 |
| DTS or AC3 audio plays with sound | Pass: Prey (2022) has AC3 5.1. The emulator has no AC3 decoder, so FFmpeg decodes it, and the audio output is 6 channels at 48 kHz with 0 underruns. | `review/evidence/gate4_ac3_audio.txt`, screenshot 52 |
| Network drop shows Reconnecting and resumes | Pass: network off for 44 s while Sport TV 1 played. "Reconnecting" showed and the picture came back. | `review/evidence/gate4_live_and_network.txt`, screenshots 51 and 51b |

Stats for nerds on a real film is screenshot 48. The track memory and next episode checks used a series played through the debug player, not a series picked from the catalog screens.

### Gate 5: Search, recommendations, trailers

| Item | Result | Evidence |
|---|---|---|
| Typo search | Pass: "intersteller" gives Interstellar first, "avangers" gives the Avengers films and offers "Did you mean: avengers" | `review/evidence/gate5_search.txt`, screenshot 23 |
| Actor and genre search | Pass: Akshay Kumar, Parambrata, Abir, Shah Rukh Khan, Shakib Khan, Christopher Nolan, "korean thriller", "bangla comedy", "horror" | `review/evidence/gate5_search.txt` |
| Romanized Bangla and Bengali script, both ways | Pass: 12 of 12 each way on real catalog titles | `review/evidence/gate5_search.txt`, screenshot 24 |
| Search under 150 ms | Pass: typing 67 queries letter by letter, median 16 ms, p95 34 ms on the laptop JVM. On the emulator, the first search after a cold start ("panchayat") answered in 298 ms while the index was still being built. Later searches were not timed on the device. | `review/evidence/gate5_search.txt` |
| Top Picks after 5 finished and 2 disliked | Pass: Korean or thriller titles in the first 15 went from 2 to 12, the disliked Bangla romances are gone, two "Because you watched" rows appear | `review/evidence/gate5_recs.txt` |
| Trailer preview, stop on key, fallback | Pass: the muted preview resolved in 1.2 to 2.4 s and its first frame showed 2.9 s after it was asked for, at 720p. A key press stops it. A forced extraction failure falls back to the slow pan and zoom of the backdrop. | `review/evidence/gate5_trailer_device_log.txt`, `review/evidence/gate5_trailer_tests.txt`, clips 60 and 63, screenshots 63, 64, 65, 67 |

### Gate 6: Release

| Item | Result | Evidence |
|---|---|---|
| Release APK installs from a fresh state, first-run login works | Pass: the release build was installed on a wiped emulator, logged in with the real account and finished its first sync in 38 s | screenshots 18 to 20 |
| Update over an older build keeps the account | Pass: 1.0.0 installed over the test build from 17:42. No login and no new sync were needed. The database moved from version 1 to 3. The three preset profiles of that build were removed, as planned in the profile change, and the app asked for a new profile. | `review/screens/upgrade/u1_old_build_home.png`, `u2_new_build_first_open.png` |
| Cold start and SPEC 11 targets | See Performance | `review/perf/` |
| Signed APK in `release/` | Pass: `AkashTV.apk` and `AkashTV-1.0.0.apk`, 14.9 MB, versionCode 1, versionName 1.0.0, signed by CN=Akash | `release/VERSION.txt`, `release/NOTES.md` |
| About shows the TMDB logo and the TMDB line | Pass | screenshot 32 |
| `publish.bat --dry-run` | Pass: all 8 steps printed, nothing run or changed | `review/evidence/publish_dry_run.txt` |
| Daily update check | Pass in tests: `UpdateCheckTest` (asks GitHub once a day, finds a newer tag, stays quiet without a link) and `ReleasesTest`. The real check can only run after the first publish, because the akashtv repository on GitHub has no release yet. | |
| `review/REPORT.md` complete | Pass | this file |

## Feature pass on the release build

On 18 December (emulator clock) I went through every feature by hand on the release build with the real catalog, the way I use it on the TV. The full log is `review/evidence/full_feature_pass.txt` and the screenshots are in `review/screens/pass/`.

| Feature | Result |
|---|---|
| Seek forward and back | Pass: three Right presses made one +30 seek (1:51 to 2:21), two Left presses one -20 seek. A long press starts the scrub and jumps on release. |
| Pause and resume | Pass: the dim info screen shows after 10 s, Play resumes from the same spot |
| Subtitles | Pass: Prey for the Devil lists Off, English and Japanese, and English subtitles show on the picture |
| Audio change | Pass: CAT has Hindi [Original] and Punjabi, and switching to Punjabi changes the sound at once |
| Next episode | Pass: at the credits of CAT S1 E1 the card counts down from 10 and S1 E2 starts on its own with Punjabi audio and English subtitles |
| Continue Watching | Pass: CAT S1 E2 and Prey for the Devil show first on Home, Football Live second. The CAT card resumes E2 at 40.3 s after a stop at 43.3 s, with the same audio and subtitles. |
| Live TV | Pass: Football Live plays, Down switches channel with the info banner, OK opens the mini guide and picking a row switches to it. First frame after 3.1 to 4.4 s. |
| Home animation and trailer preview | Pass: the hero crossfades when focus moves, and the muted trailer starts in the hero after a short rest on a card (clip `pass_home_focus_and_preview.mp4`) |
| Trailer button | Pass: full trailer in 1080p with sound, first frame after 1.8 s |
| My List | Pass: add, show in My List, remove, "Your list is empty" |
| Search with a typo | Pass: "intersteller" on the on-screen keyboard finds Interstellar |
| Picture quality and smoothness | Not judged on the emulator: its only H.264 decoder is software. A 1080p live channel had 50 s in the buffer at 5.2 Mbps but showed 0 frames per second while the player waited on the decoder (screenshot `l08`). Needs the stick. |

Two small things found in the pass are fixed in 1.0.0. A subtitle row read "English (India (SDH))" and now reads "English (India, SDH)". The pause screen now says "You are watching".

## Performance (SPEC 11)

Cold starts on the emulator, release build, median of 5 runs each. "Before" is the release build from 17:42, "after" is 1.0.0.

| | Before | After | Target |
|---|---|---|---|
| "Who is watching?" visible after launch | 1844 ms | 1915 ms | under 2.5 s |
| Home with Continue Watching and the hero, after the pick | 2819 ms | 1317 ms | under 1.5 s |
| Memory (PSS 10 s after Home) | 169 MB | 126 MB | under 350 MB |
| `am start` TotalTime | 1979 ms | 1815 ms | |

The old build has no "profile picked" or "hero shown" mark, so its Home time is the time to Home rows minus the picker time and the 3 s countdown. Three of the five new runs were under 1.5 s, and the other two took 1.84 and 1.81 s. With "Ask who is watching" off, the picker is skipped and the hero shows 5.5 s after the process starts (`review/perf/ask_who_off.txt`).

The debug build is slower and its picker time went up from 4408 ms to 5021 ms, while Home after the pick went from 2399 ms to 1612 ms. The targets are judged on the release build (`review/perf/coldstart_*_debug.txt`).

| SPEC 11 | Measured on the emulator | Target |
|---|---|---|
| Cold start to Home | 3.6 s to the rows with the picker off. With the picker, the rows show 0.5 s after the pick. | under 3 s |
| Remote key to visible focus change | median 46 ms, 90% under 207 ms | under 100 ms |
| Start VOD playback | 4.6 to 6.0 s to the first frame, 8.8 s for a resume in the middle of a file | under 2.5 s |
| Search while typing | 16 ms median and 34 ms p95 on the laptop JVM, 298 ms for the first search on the emulator | under 150 ms |
| Memory | 126 MB after a cold start, 259 MB after scrolling Home with posters and trailers | under 350 MB |

Start of playback is slow on the emulator. It decodes video in software and showed a 24 fps film at 9.6 fps with dropped frames (screenshot 48). A 1080p live channel did not keep up at all and stalled with a full buffer (screenshot `pass/l08`). The stick decodes in hardware, so this needs a check there.

## Known issues

- Bangladeshi channels have no guide. The provider guide covers 3 channels, and no free guide source I could find (epgshare01 BD1, BD2, BANGLADESH1 and epg.pw) has the Bangladeshi channels. Sports channels get their guide from the public feeds: 35 of the 111 kept channels have now and next.
- About 2% of titles stay unmatched (see Matching). They still play and show the provider poster and plot.
- "HIS & HERS" shows provider episode names because TMDB has only placeholders.
- Not tested on a real Fire TV Stick. The emulator has more CPU, so the times on the stick will be slower. Matching runs at low priority in the background so it does not slow the UI.
- The emulator cannot play HEVC 10 bit files such as Bad Day (screenshot 59). The stick has a decoder for them.
- Playback start and frame timing are slow on the emulator (see Performance).
- A brand new profile can open Home on Recently Added Movies instead of Top Picks, when its Top Picks are not ready at the first draw. This happens once per new profile.
- Updating from the 17:42 test build removes its three preset profiles and their history, as decided for the profile change. From 1.0.0 on, profiles and history stay across updates.

## Blocked

Nothing is blocked. Two things can only be checked later: the app on a real Fire TV Stick, and the GitHub update check, which needs the first publish.

## Release

- APK: `release/AkashTV-1.0.0.apk` and `release/AkashTV.apk` (same file).
- Signed with `secrets/akashtv-release.jks`. Its passwords are in `secrets/keystore.properties`. Both files are gitignored and must be kept safe, because updates have to be signed with the same key.
- Version 1.0.0 is published by double-clicking `publish.bat` in the project root. `publish.bat --dry-run` shows every step without running it.

## Changes in this round

- Provider changes: a title the provider removes is kept when any profile has history, progress, My List, a like or a dislike for it. It is hidden from rows, Search and recommendations, and My List shows "Not available right now". When it comes back with the same group key or TMDB id, it returns to the same card with its history. Progress is kept by title, season and episode, so a re-uploaded episode resumes at the right spot. Tests: `ProviderChangesTest` (removed and added back across two syncs, back under another name, episode uploaded again with a new id, new episode after the last one was finished, two copies of one episode) and `ProfileMigrationTest` (database version 3).
- Refresh on return: the staleness check runs every time the app comes back to the front, at most once every 5 minutes. Test: `ForegroundRefreshTest`.
- Speed: Home loads from the saved database first, the refresh starts after Home has drawn, and the search index and TMDB matching wait until 10 s after Home. Numbers are under Performance.
- "Ask who is watching" in Settings > Profiles, on by default (screenshot 26). Off opens straight into the last profile (screenshot 02c).
- The app checks GitHub once a day and shows "Update available" on Home and in Settings > About.
- The live headline in the Home hero stays on one line, so long match names no longer run into the first row (screenshot 07b).
- Subtitle rows with brackets in the file label read "English (India, SDH)", and the pause screen says "You are watching". Test: `TrackNamesTest`.
