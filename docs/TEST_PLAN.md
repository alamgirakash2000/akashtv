# AkashTV: Test Plan

Every item needs evidence: a passing test, a screenshot, a clip, or a measured number in `review/REPORT.md`. Test against the real account, not mocks, wherever the network allows. Keep live playback tests short (under 1 minute each) because the account allows few connections.

## Gate 1: Catalog analysis
- [ ] Dumps saved, counts reported, naming patterns documented with real examples.
- [ ] Matcher precision on 100 hand-checked titles is at least 90 percent, and the match rate (share of VOD titles matched) is reported.

## Gate 2: Data layer
- [ ] Full sync of the real catalog finishes, with time and database size reported.
- [ ] Second sync only applies changes and finishes much faster.
- [ ] TitleCleaner unit tests pass on at least 300 real names.
- [ ] Duplicate merge works on at least 5 real examples (listed in the report).
- [ ] Series fix works on at least 5 real series (order, titles, stills).
- [ ] IMDb ratings appear for matched titles.
- [ ] Credentials never appear in logs, test output or tracked files (grep the repo and the logcat capture).

## Gate 3: UI
- [ ] Profile picker, Home, Movies, Series, Live TV, Details (movie and series), My List, Search, Settings each have a screenshot.
- [ ] Home rows appear in the spec order, empty rows hidden.
- [ ] Football Live row shows guide text ("Live now: ...") for at least some channels.
- [ ] Every screen works with D-pad only; focus never gets lost or stuck (scripted key walk through every screen).
- [ ] Back from player returns focus to the same card.
- [ ] Hero crossfade and focus scaling are smooth (frame timing captured with `dumpsys gfxinfo`, report jank percentage).
- [ ] Dropped categories (SPEC 4.7): a unit test checks the list by type and name (live Kolkata, Hindi, Hindi Movies, English, Infotainment, News, Kids, Islamic, US CommunityTV and movie Music are dropped, while movie and series Kolkata, Hindi and English are kept). A sync test on the real account checks that no item or category from a dropped category is in the database, that items stored from them earlier are deleted on the next sync, that the TMDB queue never sees them, and that Search for a known dropped channel or Music title returns nothing. Screenshots show the Live TV page with only Bangla, Sports and Sports Football, and the Movies page without Music while Kolkata, Hindi and English stay.

## Gate 4: Player
- [ ] A real movie plays, pauses and resumes with the fade.
- [ ] Tap seek shows the animation and stacks +10, +20, +30 (clip).
- [ ] Hold scrub accelerates and jumps on release (clip).
- [ ] Pause for 10 seconds shows the dim info screen (screenshot).
- [ ] Audio and subtitle panel lists real tracks and switching works on a title with several tracks.
- [ ] Choice is remembered for the next episode of the same series.
- [ ] Resume: stop at a point, reopen, "Resume from ..." starts within 2 seconds of that point.
- [ ] Next episode countdown appears and starts the next episode.
- [ ] Live channel plays; Up and Down switch channels; mini guide shows.
- [ ] A file with DTS or AC3 audio plays with sound (if one exists in the catalog; otherwise note it).
- [ ] Network drop test (toggle emulator network) shows "Reconnecting" and resumes.

## Gate 5: Search, recommendations, trailers
- [ ] Typo search finds the right title ("intersteller" finds Interstellar, "avangers" finds Avengers).
- [ ] Actor search and genre search work.
- [ ] Romanized Bangla finds Bengali-script titles and the reverse, on at least 3 real examples from the catalog.
- [ ] Search answers in under 150 ms (measured).
- [ ] After marking 5 titles finished and 2 disliked, Top Picks changes in a sensible way (before and after lists in the report).
- [ ] Trailer preview plays muted on the hero after the delay, stops on key press, and the fallback works when extraction fails (force a failure in a test).

## Gate 6: Release
- [ ] Release APK installs cleanly on the emulator from a fresh state, first-run login works with the real account.
- [ ] Cold start and other targets from SPEC section 11 measured and reported.
- [ ] Signed APK is in `release/` and installs on a fresh emulator.
- [ ] Settings > About shows the TMDB logo and the line "This product uses the TMDB API but is not endorsed or certified by TMDB."
- [ ] `review/REPORT.md` complete.
