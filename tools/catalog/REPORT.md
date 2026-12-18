# Catalog report

Built from the catalog dump in `data/raw` (one Xtream account) by `analyze.py`. Names only, no URLs.

## 1. Counts

| Type | Items | Categories |
|---|---|---|
| Live channels | 317 | 12 |
| Movies (VOD) | 3134 | 6 |
| Series | 872 | 5 |
| get_vod_info sample | 200 |  |
| get_series_info sample | 200 |  |
| Episodes in the series sample | 1602 |  |

Every item sits in exactly one category (0 items list more than one category id).
Movie `added` timestamps run from 2020-06-11 to 2026-12-15, so Recently Added can use them directly.

After the hidden categories of SPEC 4.7 are dropped, the app keeps 111 live channels, 3115 movies and 872 series.

## 2. Categories

### Live

| id | Name | Items | Shown |
|---|---|---|---|
| 1 | Bangla | 45 | yes |
| 4 | Kolkata | 27 | hidden |
| 3 | Sports | 30 | yes |
| 29 | Sports Football | 36 | yes |
| 5 | Hindi | 30 | hidden |
| 28 | Hindi Movies | 34 | hidden |
| 25 | Infotainment | 22 | hidden |
| 6 | English | 27 | hidden |
| 7 | Kids | 21 | hidden |
| 11 | News | 19 | hidden |
| 27 | Islamic | 13 | hidden |
| 9 | US CommunityTV | 13 | hidden |

### Movies

| id | Name | Items | Shown |
|---|---|---|---|
| 14 | Bangla | 317 | yes |
| 23 | Kolkata | 315 | yes |
| 17 | Hindi | 989 | yes |
| 18 | English | 986 | yes |
| 21 | Others | 508 | yes |
| 26 | Music | 19 | hidden |

### Series

| id | Name | Items | Shown |
|---|---|---|---|
| 16 | Bangla | 94 | yes |
| 24 | Kolkata | 115 | yes |
| 19 | Hindi | 318 | yes |
| 20 | English | 317 | yes |
| 22 | Others | 28 | yes |

Category names are plain words with no prefixes or country codes. The movie and series
categories double as a language hint: Bangla and Kolkata mean Bengali, Hindi means Hindi,
English means English. Others mixes South Indian, Korean, Thai and dubbed titles. Music
holds concerts and award shows.

SPEC 4.7 hides the live categories English, Hindi, Hindi Movies, Infotainment, Islamic, Kids, Kolkata, News, US CommunityTV and the movie
category Music. They never enter the app. Live keeps only Bangla, Sports, Sports Football.
Movie and series Kolkata, Hindi and English stay.

## 3. Movie names

| Pattern | Count | Example |
|---|---|---|
| name == title + " (year)", provider title and year fields filled | 1635 | Kahaani (2012) |
| name == title, year field empty (the year is still inside the name) | 1499 | Holiday (2014) |
| year in brackets with text after it | 142 | Ustad Hotel (2012) Hindi Dubbed Full Movie |
| no bracket year at all | 48 | Password 2019, Prohelika |

The provider `title` and `year` fields are only filled for about half of the movies.
The name itself is the reliable source, so the cleaner works on the name.

Text found after the year (all of it):

| Text after the year | Count |
|---|---|
| Hindi | 63 |
| Bengali Dubbed | 13 |
| Hindi Dubbed | 7 |
| Hindi Dub | 6 |
| Dual Audio | 6 |
| [Bengali Dubbed] | 3 |
| Eid Natok | 3 |
| Chorki | 2 |
| FHD | 2 |
| [Hin+En] | 2 |
| Hin Eng | 2 |
| Tamil Bengali Dubbed | 1 |
| Bangla Dubbed | 1 |
| Dual Audio Bengali-Hindi | 1 |
| bengali dubbed | 1 |
| Natok Teleflim | 1 |
| EID Natok Teleflim | 1 |
| Eid Natok Teleflim | 1 |
| Bengali Bongo | 1 |
| (2024) | 1 |
| Hindi dubbed | 1 |
| Hindi Dubbed Telugu | 1 |
| 720p HDRip Hindi Dubbed | 1 |
| Dual Audio [Hindi-Telugu] | 1 |
| [Hindi-Tamil] Dual Audio | 1 |
| Hindi Dubbed Full Movie | 1 |
| Hindi-Tamil Dual Audio | 1 |
| Telugu | 1 |
| hindi | 1 |
| Urdu | 1 |
| urdu | 1 |
| HD | 1 |
| Malayalam | 1 |
| Hindi Bangla | 1 |
| Dual.Audio | 1 |
| DVDScr | 1 |
| (2025) | 1 |
| 1080p | 1 |
| 18+ | 1 |
| Hin + Eng | 1 |
| Hindi En | 1 |
| Hindi Eng | 1 |
| MultiAudio | 1 |
| Multi Audio | 1 |

Bracket text that is not a year:

| Bracket text | Count |
|---|---|
| Hindi | 16 |
| Bengali Dubbed | 4 |
| Hindi En | 4 |
| Hin+En | 3 |
| dual audio | 2 |
| Bangla dub | 1 |
| Chacchari | 1 |
| Goutham Nanda | 1 |
| Nippu | 1 |
| Hindi-Telugu | 1 |
| Hindi-Tamil | 1 |
| IPL | 1 |
| hindi | 1 |
| Telugu | 1 |
| Tillu | 1 |
| Reloaded | 1 |
| Full | 1 |
| Dual Audio | 1 |
| Hin EN | 1 |
| HinEN | 1 |
| dualAudio | 1 |

What the cleaner reads from the movie names:

| Field | Movies | Values or example |
|---|---|---|
| audio language tag | 159 | hi 100, bn 22, hi+en 14, mul 13, hi+ta 2, te 2, ur 2, bn+hi 1, hi+te 1, ml 1, hi+bn 1 |
| dubbed | 40 | Rekka (2016) Tamil Bengali Dubbed |
| quality tag | 6 | HD 2, FHD 3, CAM 1 |
| part number | 37 | Ponniyin Selvan: Part II (2023) Hindi |
| second name (alt) | 6 | Main Insaaf Karoonga (Nippu) Hindi Dubbed |
| season marker | 0 |  |

Special characters in names (movies and series):

| Character | Count |
|---|---|
| Bengali script | 10 |
| U+2013 | 7 |
| U+0101 | 3 |
| U+00E0 | 2 |
| U+201C | 1 |
| U+201D | 1 |
| U+00B2 | 1 |
| U+00E9 | 1 |
| U+2019 | 1 |
| U+00FA | 1 |
| U+00E1 | 1 |
| U+00EA | 1 |
| U+014D | 1 |

There is no U+FFFD replacement character in the raw JSON. Plots and names carry real
Unicode punctuation (en dash, em dash, curly quotes). A replacement character only shows
up when the text is printed to a Windows console in code page 1252, so the app must read
the JSON as UTF-8. The cleaner still repairs U+FFFD in case another provider sends it.

Bengali script is almost absent. One name carries both forms: `Punorjonmo 3 | <Bengali script> (2022)`. Romanized Bangla is the norm, for example
`Kagojer Bou (2025)`, `Kacher Manush Dure Thuiya (2024)`.

Other things seen: dotted names (`HIT.The.First.Case.2022`, `Ghosts.of.the.Abyss`), a
doubled year (`Peyarar Subash (2024) (2024)`), double spaces, a bare year at the end
(`Password 2019`, `Chok 2021`), platform words (`Chorki`, `Bongo`, `Binge`, `NF`), Bangla TV
drama words (`Eid Natok Teleflim`) and an adult tag (`18+`).

## 4. Series names

468 of 872 series names carry a bracket year. 6 end in a bare year (for example `Doom 2022`). The rest are plain titles.

Series names with bracket text or season marks (all of them):

| Raw name | Clean title | Year | Lang | Season |
|---|---|---|---|---|
| Squid Game (Hn+En+Kr) (2021) | Squid Game | 2021 | hi+en+ko |  |
| Lojja (s02) (2025) | Lojja | 2025 |  | 2 |
| Myself Allen Swapan-S2 (2025) | Myself Allen Swapan | 2025 |  | 2 |
| Mithya (Zee5) | Mithya |  |  |  |
| Infinity (Web Series - Binge) | Infinity |  |  |  |
| Asur: Welcome to Your Dark Side [s2 Added] | Asur: Welcome to Your Dark Side |  |  |  |
| Saas, Bahu Aur Flamingo (Multi Language) | Saas, Bahu Aur Flamingo |  | mul |  |
| DOM (Multi Language) | DOM |  | mul |  |
| Star Wars: Young Jedi Adventures (Shorts) | Star Wars: Young Jedi Adventures |  |  |  |
| Mohanagar [S2 added] | Mohanagar |  |  |  |
| Aar Ya Paar (bangla-hindi) | Aar Ya Paar |  | bn+hi |  |
| Story of Things (Hindi) | Story of Things |  | hi |  |
| Karagar (s1-s2) | Karagar |  |  |  |
| Mahalaya: Singhabahini Trinayani (zee5) | Mahalaya: Singhabahini Trinayani |  |  |  |
| Yakamoz S-245 (TURKISH) | Yakamoz S-245 |  | tr |  |
| Dour 2022 (Hoichoi) | Dour | 2022 |  |  |
| Dial 100 (Zee5) | Dial 100 |  |  |  |
| Abhay (Zee5) | Abhay |  |  |  |
| Sultan Suleiman (Bangla Dubbing) | Sultan Suleiman |  | bn |  |
| Money Heist (Hindi+En) | Money Heist |  | hi+en |  |
| All of Us Are Dead (Hindi+En) | All of Us Are Dead |  | hi+en |  |
| Goblin (Bangla Dub) | Goblin |  | bn |  |

Season notes such as `[S2 added]` or `(s1-s2)` describe the whole show and do not set a
season. `(s02)` and `-S2` mark an entry that holds one season. `Yakamoz S-245` is a real
title and is left alone.

## 5. Episode titles (series sample)

| Pattern | Episodes | Examples |
|---|---|---|
| Show - S01E03 - Title | 1326 | `August 14 - S01E01 - Ondhokarer Din`; `Contract - S01E01 - The Rivalry`; `Contract - S01E02 - Black Ranju is Back` |
| Show - S01E03 - Episode 3 | 147 | `The Fame Game - S01E01 - Episode 1`; `The Fame Game - S01E02 - Episode 2`; `The Fame Game - S01E03 - Episode 3` |
| Show - S01E03 - (empty title) | 53 | `Ekattor 2020 Hoichoi  - S01E01 -`; `Ekattor 2020 Hoichoi  - S01E02 -`; `Ekattor 2020 Hoichoi  - S01E03 -` |
| Show - S01 Full (one file per season or batch) | 48 | `Bagh Bondi Shingho Bondi - s1`; `Isaac Liton 2022 S01 full`; `Story of Things (Hindi) - S01 Full` |
| Show - S22E01 (no title) | 24 | `Refugee - S22E01`; `Refugee - S22E02`; `Refugee - S22E03` |
| no marker | 4 | `Koshtoneer`; `Indubala 2019`; `Teerondaj 2022` |

- Seasons per series in the sample: 1 season: 168, 2 seasons: 24, 3 seasons: 5, 4 seasons: 1, 5 seasons: 1, 6 seasons: 1.
- Episodes come as a dict keyed by the season number as a string. 1507 of 1602 episodes carry a TMDB episode id.
- 277 of 277 season entries carry a TMDB season id and a TMDB poster. There is no series level TMDB id.
- Season numbers like 22 or 23 (a year, not a season) appear in: Bodhon, Feludar Goyendagiri, Jhansi, Refugee.
- After cleaning, the show part of the first episode title differs from the clean series name in 1 of 200 series (mostly spelling or a bare year).
- Placeholder titles (`Episode 3`) and empty titles are common for Indian shows. TMDB season data should fill them.

## 6. TMDB ids and posters

| Source | TMDB link | Share |
|---|---|---|
| get_vod_streams | no TMDB field at all |  |
| get_vod_info (sample) | info.tmdb_id on 181 of 200 | 90.5% |
| get_series / get_series_info | no series id, season ids and episode ids only |  |
| movie posters on image.tmdb.org | 2826 of 3134 | 90.2% |
| series covers on image.tmdb.org | 778 of 872 | 89.2% |

A TMDB poster file name in the provider poster URL equals the TMDB `poster_path` of the
title (or one of its other posters), which makes it a very strong match signal. Provider
plots are usually the TMDB English overview word for word, which is the second strong
signal. Other poster hosts: i.bdiptv.com 165, i.imgur.com 53, m.media-amazon.com 41, i.ibb.co 18, cdn.bongo-solutions.com 7, img.youtube.com 6, upload.wikimedia.org 3, www.themoviedb.org 2, i.ytimg.com 2, i.postimg.cc 1, cms.cinematic.mobi 1, jcwsw2vt33.gpcdn.net 1, dotmovies.guru 1, bmdb.com.bd 1, cdn.sanity.io 1, images-na.ssl-images-amazon.com 1, akamaividz2.zee5.com 1, thekolkatamail.com 1, imgurworld.com 1, cdn.platinumlist.net 1.

## 7. Live channels, sports and football

Kept live categories (SPEC 4.7): Bangla 45, Sports 30, Sports Football 36, 111 channels in all. The other 206 channels sit in hidden categories.

317 channels, 191 with an `epg_channel_id`. 66 channels sit in Sports (30) and Sports Football (36). None has catch up (`tv_archive` is 0).

Sports channel names are plain broadcaster names with a quality word (`Star Sports 1 HD`,
`TNT Sport 2 HD`, `Sky PremierLeague`), backup copies (`TSports (bdix)`, `Star Sports FHD`)
and event slots with no fixed broadcaster (`LIVE MATCH 1`, `Live Sports 2`, `Premier League (select 1)`).

The `epg_channel_id` values are not reliable. Many are reused for unrelated channels: `143` on 11 channels, `IONPlus` on 10 channels, `ts78` on 5 channels, `ts246` on 4 channels, `3e.ie` on 4 channels, `ts605` on 2 channels, `ts522` on 2 channels, `ts468` on 2 channels. `IONPlus` is set on beIN SPORTS, Premier Sports 2, Sport TV 1, TSN Sports and WWE Network. The
guide should be found by channel name, not by this id.

| Category | Channel | epg_channel_id |
|---|---|---|
| Sports | Live Sports 1 | ts78 |
| Sports | Live Sports 2 | ts246 |
| Sports | Live Sports 3 | ts235 |
| Sports | TSports |  |
| Sports | TSports (bdix) |  |
| Sports | Nagorik TV |  |
| Sports | Nagorik TV (bdix) |  |
| Sports | Sky Sports Cricket | SkySportsCricket.uk |
| Sports | A Sports HD |  |
| Sports | PTV Sports | PTV.Sports.pk |
| Sports | Star Sports 1 HD | ts78 |
| Sports | Star Sports FHD | ts78 |
| Sports | Star Sports 1 Hindi | ts24 |
| Sports | Star Sports 2 HD | ts235 |
| Sports | Star Sports 3 | SSC 1 4K |
| Sports | Star Sports Tamil | ts78 |
| Sports | Sony Six HD | ts35 |
| Sports | Sony Ten 1 HD | ts81 |
| Sports | Ten Sports |  |
| Sports | Willow Cricket | Willow Cricket |
| Sports | Willow Xtra | Willow Xtra (WILLX) [722] |
| Sports | SuperSports Cricket | 101.dstv_com |
| Sports | Fox Cricket AU | FS1 |
| Sports | Astro CricBuzz | AstroCricket.my |
| Sports | Ten Cricket | TENCRIC |
| Sports | DD Sports | 204 |
| Sports | Sky Sports F1 | SkySportsF1.uk |
| Sports | Moto Sports HD | SkySportsMix.uk |
| Sports | Geo Super |  |
| Sports | WWE Network | IONPlus |
| Sports Football | LIVE MATCH 1 | ts246 |
| Sports Football | LIVE MATCH 2 | CANALPL |
| Sports Football | Star Sports Select 1 HD | ts246 |
| Sports Football | Premier League (select 1) | ts246 |
| Sports Football | Star Sports Select 2 HD | ts463 |
| Sports Football | Premier League (Nz) | IONPlus |
| Sports Football | Super Sports | TS2 |
| Sports Football | Sky PremierLeague | SSPOPL |
| Sports Football | Sky MainEvent | SkySportsMainEvent.uk |
| Sports Football | Sony Ten 2 HD | ts462 |
| Sports Football | Sony Ten 3 HD | ts464 |
| Sports Football | Unite8 Sports 1 | 1322 |
| Sports Football | Unite8 Sports 2 | ts1033 |
| Sports Football | La Liga TV | M. LaLiga 1 HD |
| Sports Football | beIN SPORTS | IONPlus |
| Sports Football | Premier Sports 1 | SSC 2 4K |
| Sports Football | Premier Sports 2 | IONPlus |
| Sports Football | ESPN |  |
| Sports Football | Ligue 1 | FS1 |
| Sports Football | Serie A (Live) | SSH |
| Sports Football | RealMadrid TV | Real Madrid TV HD |
| Sports Football | TNT Sport 1 HD | BTSport1.uk |
| Sports Football | TNT Sport 2 HD | BTSport2.uk |
| Sports Football | TNT Sport 3 HD | BTSport3.uk |
| Sports Football | TNT Sport 4 HD | SH4 |
| Sports Football | Sky Sports Football | SkySportsFootball.uk |
| Sports Football | Fubo Sports US | MSH |
| Sports Football | Sport TV 1 | IONPlus |
| Sports Football | Sport TV 2 | PRMSPTV |
| Sports Football | Sport TV 3 | 3e.ie |
| Sports Football | Sport TV 4 | ts812 |
| Sports Football | Fox Sports 1 | FS1HD |
| Sports Football | Fox Sports 2 | FS2 |
| Sports Football | TSN Sports | IONPlus |
| Sports Football | DAZN | ts463 |
| Sports Football | NFL Network | MAXIMO |

## 8. Guide data

- Provider XMLTV: 165 channels, 1001 programmes, and only 3 channels have programmes (`CHANI` 504, `NTV1` 431, `BANGCH` 66). None of them is a sports channel.
- Provider `get_short_epg`: 105 of 105 sampled channels return an empty list.
- So the provider guide is useless for Football Live. Free public XMLTV guides fill the gap.

Only the kept live categories need a guide: Bangla (45 channels), Sports (30 channels), Sports Football (36 channels).
Of the 3 provider guide ids with programmes, only `BANGCH` is set on a channel, on `Somoy TV` (Bangla).
The ids look like Channel i and NTV, but `Channel i HD` and `NTV Bangla` do not carry them.
So even the Bangla guide has to be found by channel name.

| Public guide file | Channels | Programmes |
|---|---|---|
| epgpw_GB.xml.gz | 749 | 53033 |
| epgpw_IN.xml.gz | 527 | 20304 |
| epgshare_AU1.xml.gz | 345 | 55807 |
| epgshare_BEIN1.xml.gz | 80 | 4084 |
| epgshare_CA1.xml.gz | not a guide (404 page) |  |
| epgshare_DUMMY_CHANNELS.xml.gz | 166 | 15936 |
| epgshare_IE1.xml.gz | 175 | 17460 |
| epgshare_IN1.xml.gz | 946 | 99639 |
| epgshare_PK1.xml.gz | not a guide (404 page) |  |
| epgshare_PT1.xml.gz | 178 | 21774 |
| epgshare_SPORTS1.xml.gz | not a guide (404 page) |  |
| epgshare_UK1.xml.gz | 487 | 41113 |
| epgshare_US1.xml.gz | not a guide (404 page) |  |
| epgshare_ZA1.xml.gz | 145 | 14484 |

Matching the 66 sports channels to the public guides by display name (lowercase,
no quality words, no brackets, `sports` read as `sport`, spaces removed) finds 20 of them. Now and next at 2026-12-17 22:41 UTC (when the guides were saved):

| Provider channel | Guide file: channel id | Now | Next |
|---|---|---|---|
| ESPN | epgshare_AU1.xml.gz: ESPN.au | LIVE: Pardon The Interruption - Friday 18 December 2026 | College Football Live - Friday 18 December 2026 |
| Premier Sports 1 | epgpw_GB.xml.gz: 219100 | NHL: This is Hockey | Champions Cup |
| Premier Sports 2 | epgpw_GB.xml.gz: 219104 | LaLiga | EPCR Challenge Cup |
| Sky Sports Cricket | epgshare_IE1.xml.gz: Sky.Sports.Cricket.HD.ie | Test Cricket | Women's Big Bash |
| Sky Sports Football | epgpw_GB.xml.gz: 450289 | The World Football Show | EFL Cup Highlights |
| Sony Ten 1 HD | epgshare_IN1.xml.gz: Sony.Ten.1.HD.in | ACC Women's U19 Asia Cup | ACC Women's U19 Asia Cup |
| Sony Ten 2 HD | epgshare_IN1.xml.gz: Sony.Ten.2.HD.in | Indian Super League Soccer | UFC 321: Aspinall vs. Gane |
| Star Sports 1 HD | epgpw_IN.xml.gz: 576934 | Best Of WPL; Cricket Countdown | The Toughest Rivalry |
| Star Sports 1 Hindi | epgpw_IN.xml.gz: 576985 | Best Of WPL; Cricket Countdown | The Toughest Rivalry |
| Star Sports 2 HD | epgpw_IN.xml.gz: 577140 | Know Your Team - WPL 2027 | 2nd ODI: India v Sri Lanka; One-Day International Cricket |
| Star Sports 3 | epgpw_IN.xml.gz: 577296 | TATA IPL 2027 Player Auction Review | Best Of WPL; Cricket Countdown |
| Star Sports Select 1 HD | epgpw_IN.xml.gz: 577046 | Live - Men's FIH Pro League | Manchester City vs. Sunderland; Premier League Highlights |

Event channels (`LIVE MATCH 1`, `Live Sports 1`) and Bangladeshi channels (`TSports`, `Nagorik TV`)
have no public guide. The DUMMY_CHANNELS file only repeats the channel name and is left out.
The app should match by name, cache the guides, and fall back to the
channel name alone when nothing matches.

## 9. Containers, codecs, subtitles

- Movie containers: mkv 2497, mp4 635, avi 2.
- Episode containers (sample): mkv 1481, mp4 112, avi 9.
- `get_vod_info` has no codec data: `video` and `audio` are empty in 200 of 200 answers. Codecs, channels and audio languages are only known once ExoPlayer opens the file.
- `bitrate` is given in kbit/s: median 1258, range 446 to 4829. `duration_secs` is given too.
- 119 of 200 movies list subtitle tracks (`index`, `language`, `title`). They describe tracks inside the file, not external files.
- Movie subtitle languages: eng 160, spa 44, por 41, chi 41, (none) 33, fre 33, ger 24, ita 22, dut 22, tha 21, dan 20, pol 20, ara 19, cze 19, jpn 19.
- Episode subtitle languages: eng 1775, spa 696, chi 660, por 589, (none) 479, fre 459, ger 370, ita 329, jpn 298, kor 297, dut 286, tur 275, dan 270, tha 268, cze 266.
- No Bengali (`ben`) subtitle track was seen. Three letter ISO 639-2 codes are used (`eng`, `chi`, `ara`).

## 10. Data quirks the app must handle

- Numbers come as strings or numbers: `rating` is float 1853, int 1281, str 872 across movies and series. `year`, `episode_run_time` and `added` are strings.
- Series carry both `release_date` and `releaseDate`. `backdrop_path` is a list of URLs.
- `youtube_trailer` is a YouTube key, often empty or null.
- `director` repeats names (`Shihab Shaheen, Imam Hossain Shameem, Shihab Shaheen`).
- Episode `info.tmdb_id` is an episode id. TMDB has no lookup by episode id, so series need a search.
- Plots use real Unicode quotes and dashes. Read everything as UTF-8.
- 145 movies have no plot, 364 have no runtime.

## Matching

Prototype in `cleaner.py` and `matcher.py`. Every TMDB answer is cached in `data/tmdb_cache`.

### Cleaner rules, in order

Python and Java regex syntax. Tag words are only read inside brackets and after the year,
so a title word like `English` in `English Vinglish` is kept.

```
1a   remove BOM and zero width marks
     [\ufeff\u200b\u200c\u200d]
1b   non breaking space to space
     \u00a0   ->  " "
1c   lost dash between spaces to " - "
      \ufffd    ->  " - "
1d   lost character inside a word to an apostrophe
     (?<=[A-Za-z])\ufffd(?=[A-Za-z])   ->  "'"
1e   drop any other lost character
     \ufffd
1f   dashes and minus to "-"
     [\u2010-\u2015\u2212]   ->  "-"
1g   curly single quotes to "'"
     [\u2018\u2019\u201a\u201b\u00b4`]   ->  "'"
1h   curly double quotes to '"'
     [\u201c\u201d\u201e]   ->  """
1i   underscore inside a word is dropped
     (?<=[A-Za-z])_(?=[a-z])
1j   other underscores to space
     _   ->  " "
1k   collapse spaces and trim
     \s+   ->  " "
1l   dotted name with no spaces: every dot to space (needs a 2 letter word)
     ^[A-Za-z0-9']+(?:\.[A-Za-z0-9']+){2,}$
1m   dot joining two words, second one capitalised, to space
     (?<=[A-Za-z]{2})\.(?=[A-Z][A-Za-z])   ->  " "
1n   space before colon is dropped
     \s+:   ->  ":"
2    split on " | ": a Bengali script part goes to alt, else the first part is kept
     \s+\|\s+
3    first bracket year is the year, text after it is the tag area
     [\(\[]\s*((?:19|20)\d{2})\s*[\)\]]
4    bracket group: all tag words -> tags, at the start -> unwrap, else -> alt
     [\(\[]([^\(\)\[\]]*)[\)\]]
5    read tags from the tag area (token table below), then drop it
     ^[\s\+\-/&,\.\|\(\)\[\]]+
6a   "<language> dub/dubbed" in the title part, to the end
     (?i)\s+(bangla|bengali|hindi|english|tamil|telugu|malayalam|kannada|marathi|punjabi|urdu|korean)\s*-?\s*dub(?:bed|bing)?\b.*$
6b   trailing "dubbed"
     (?i)\s+dub(?:bed|bing)?\s*$
6c   "dual audio" or "multi audio"
     (?i)\s+(?:dual|multi)\s*\.?\s*audio\b   ->  " "
6d   quality and codec words
     (?i)\s+(2160p|1080p|720p|480p|4k|uhd|fhd|hdrip|web-?dl|webrip|bluray|dvdscr|hdcam|hevc|x264|x265)(?![A-Za-z0-9])   ->  " "
6e   "18+"
     \s+18\+(?=\s|$)   ->  " "
6f   "full movie"
     (?i)\s+full\s+movie\b   ->  " "
6g   trailing platform or "full" word
     (?i)(?<=\S)\s+(nf|netflix|hoichoi|chorki|binge|bongo|zee5|iscreen|hotstar|sonyliv|full|complete)$
7a   SxxEyy marker and the rest (sets season)
     (?i)(?:^|[\s\-.])S(\d{1,2})\s?E(\d{1,4})(?![A-Za-z0-9]).*$
7b   Sxx or Season xx marker and the rest (sets season), then 6g again
     (?i)(?:^|[\s\-.])(?:S|Season\s?)0*(\d{1,2})(?![A-Za-z0-9\-]).*$
8    no year yet: bare year at the end, up to 2030
     (?<=\S)[\s\-]+((?:19[3-9]|20[0-3])\d)$
9a   empty brackets
     [\(\[]\s*[\)\]]   ->  " "
9b   trim spaces, dashes, colons, pipes, commas and slashes at both ends
     ^[\s\-:|,/]+|[\s\-:|,/]+$
10   part number from Part, Chapter, Vol (title keeps the words)
     (?i)\b(?:part|chapter|vol\.?|volume)\s*[:.\-]?\s*(\d{1,2}|i{1,3}|iv|v|vi{0,3}|ix|x|one|two|three|four|five|six)(?![A-Za-z0-9])
```

Tag tokens, tried in this order at the start of the remaining tag text (case ignored, each must end at a non letter or digit, separators `^[\s\+\-/&,\.\|\(\)\[\]]+`):

```
multi                dual\s*\.?\s*audio
multi                multi\s*\.?\s*(?:audio|language|lang)
multi                multiaudio
dub                  dub(?:bed|bing|b)?
lang          hi+en  hinen|hineng
lang          bn     bangla|bengali|bangali|bengla
lang          hi     hindi
lang          en     english
lang          ta     tamil
lang          te     telugu
lang          ml     malayalam
lang          kn     kannada
lang          mr     marathi
lang          pa     punjabi
lang          gu     gujarati
lang          ur     urdu
lang          ko     korean
lang          ja     japanese
lang          zh     chinese|mandarin
lang          tr     turkish
lang          es     spanish
lang          fr     french
lang          ar     arabic
lang          th     thai
lang          id     indonesian
lang          hi     hin|hn|hi
lang          en     eng|en
lang          bn     ban|bn|bng
lang          ta     tam|ta
lang          te     tel|te
lang          ml     mal|ml
lang          kn     kan|kn
lang          ko     kor|kr|ko
lang          ja     jap|jp
quality       4K     2160p|4k|uhd
quality       FHD    1080p|fhd|full\s*hd
quality       HD     720p|hd
quality       SD     480p|360p|sd
quality       CAM    dvdscr|hdcam|camrip|hdts|cam|scr
junk                 hdrip|web\s*-?\s*dl|webrip|web\s*-?\s*rip|bluray|blu\s*-?\s*ray|brrip|bdrip|dvdrip|hdtv|rip
junk                 hevc|x264|x265|h\.?264|h\.?265|10\s*bit|hdr|aac|ac3|dd5\.?1|5\.1
season_note          s\s*0*(\d{1,2})\s+(?:added|updated)
season_range         s\s*0*(\d{1,2})\s*-\s*s?\s*0*(\d{1,2})
season_range         season\s*0*(\d{1,2})\s*-\s*0*(\d{1,2})
season               s\s*0*(\d{1,2})\s*e\s*0*(\d{1,4})
season               s\s*0*(\d{1,2})
season               season\s*0*(\d{1,2})
junk                 e\s*0*(\d{1,4})
junk                 full\s*movie|full|complete|updated|added|new|to
junk                 web\s*series|series|shorts|natok|telefilm|teleflim|teleflims|eid
platform             bongo|binge|chorki|hoichoi|zee5|iscreen|netflix|nf|hotstar|sonyliv|amazon|prime|jiocinema|addatimes|klikk|toffee
junk                 reloaded|extended|uncut|unrated|remastered|directors\s*cut|official|org|original|hq
junk                 18\+|\+18|a
```

Result fields: title, year, lang (audio languages joined by `+`, the language next to `dubbed`
wins, `mul` for multi audio with no names), dubbed, quality (best of 4K, FHD, HD, SD, CAM),
season, part, alt (bracket text that is not a tag, or the Bengali script name).

### Score

For each candidate, all terms add up. Confidence is the sum clamped to 0..1.

```
title      0.6 * sim
           sim = best over provider names x (title, original_title, alternative titles) of
                 max(ratio(a, b), ratio(sorted words a, sorted words b),
                     0.9 * ratio of the parts before ":" or " - " when one has 2+ words)
           ratio = 2 * LCS / (len a + len b) on text that is lowercased, accent free,
                   apostrophes removed, & -> and, other punctuation -> space
year       max(-0.3, 0.2 - 0.08 * |year difference|)
           -0.05 when either side has no year
lang       when the category gives a language and the name has no audio tag or dubbed flag:
           bn +0.1 / -0.15, hi +0.08 / -0.08, en +0.05 / -0.05
           (Bangla and Kolkata -> bn, Hindi -> hi, English -> en, Others -> none)
runtime    +0.05 if within 10 minutes, -0.1 if more than 30 apart (details only)
poster     +0.4 if the provider poster file is the candidate poster_path or one of its posters
plot       +0.2 if word overlap >= 0.5, +0.1 if >= 0.3
           overlap = shared words of 4+ letters / size of the smaller set (both need 5+ words)
provider   +0.15 if the candidate is the provider tmdb_id
people     +0.15 if a provider director or cast name (first 2 directors, first 4 cast)
           is in the candidate credits (name ratio >= 0.85),
           -0.15 if both sides list 2+ people and none is shared (details only)
popularity 0.03 * min(1, log10(1 + vote_count) / 3)
unique     +0.05 for the one candidate with sim >= 0.95 when no other has sim >= 0.90
```

### Steps and threshold

1. Provider tmdb_id: fetch `/movie/{id}` with alternative titles, posters (languages `en,bn,hi,ta,te,ml,kn,ko,null`) and credits.
   Accept when the candidate passes the rule in step 6.
2. Search with the clean title and year, then without the year, then each second name (alt, o_name).
   Stop early when a candidate reaches 0.9. The whole first page (20 results) is scored.
3. When the best is below 0.9, or the top two are less than 0.1 apart, fetch details
   (alternative titles, runtime, all posters, credits) for the top 3 at 0.45 or more and score them again.
4. Still below the threshold: look through the credits of the director and the first two cast names
   and keep titles with the provider poster or a title similarity of 0.6 or more.
5. Still below: search the first word of the title (4+ letters) with the year, then step 3 again.
6. Accept the best candidate when its score is at least **0.7** and, if its title similarity is
   below 0.8, the poster, plot or provider id backs it. Keep the top 5 with their scores.
   The `unique` bonus is added before this test.

### Precision on the hand check

100 accepted movie matches, drawn at random from the full run outside the tuning sample, checked by hand
(name, category, year and plot against the TMDB title, original title, year and overview).
Sources in the check: search 100.

**100 correct, 0 wrong: precision 100.0%.** The rows are in `handcheck.csv`.

### Weak evidence check

The random check mostly sees easy matches. So every accepted movie with no poster, plot or
provider id behind it (title, year, language and people only) was also checked by hand.
A first pass found 4 wrong out of 128: `Sir (2023)` went to a Tamil film of 2024, `Ali (2025)` to a
short film (the provider runtime 15 is a placeholder), `Khowab` to `Khowabnama` and `Tritiyo` to
`Tritiyo Purush`. The people term, the close tie refine and the weak title rule came from these.
After them: **123 weak matches, 120 correct, 0 wrong, 3 unsure**. The rows are in `handcheck_weak.csv`.

- `Emperor (2022) Bengali Dubbed` -> Emperor (2022): unsure, TMDB has a Russian film of this name, the dubbed film may be another one
- `Gangster Bros (2025)` -> Gangster Bros (2025): unsure, TMDB entry has language English and no cast to compare
- `Nogor Baul Kotha (2022)` -> Nogor Baul Kotha (2024): unsure, TMDB year is 2024, same title and language

### Match rates

Tuning sample: 485 of 500 movies and 57 of 60 series accepted.

Movie rates are over the 3115 movies in kept categories. The 19 Music titles are hidden
by SPEC 4.7, so they are left out of the sample, the hand check and these rates.

All movies by category:

| Category | Titles | Accepted | Rate |
|---|---|---|---|
| Bangla | 317 | 270 | 85.2% |
| Others | 508 | 501 | 98.6% |
| Kolkata | 315 | 306 | 97.1% |
| Hindi | 989 | 987 | 99.8% |
| English | 986 | 986 | 100.0% |
| All | 3115 | 3050 | 97.9% |

All movies by source:

| Source | Movies | Share |
|---|---|---|
| search | 2849 | 91.5% |
| provider_id | 181 | 5.8% |
| not accepted | 65 | 2.1% |
| people | 20 | 0.6% |

`provider_id` is only possible for the 200 movies in the `get_vod_info` sample, so most matches here
come from search. The app gets the provider id from `get_vod_info` when a details page opens.

Search check against the provider ids: the 181 movies with a provider tmdb_id were matched again
with the id hidden. 180 were accepted and 180 of them picked the same TMDB id.

Confidence of accepted movies: 3 below 0.8, 3047 at 0.8 or more.

All series by category:

| Category | Series | Accepted | Rate |
|---|---|---|---|
| Kolkata | 115 | 109 | 94.8% |
| Hindi | 318 | 315 | 99.1% |
| Bangla | 94 | 83 | 88.3% |
| English | 317 | 317 | 100.0% |
| Others | 28 | 27 | 96.4% |
| All | 872 | 851 | 97.6% |

All series by source:

| Source | Series | Share |
|---|---|---|
| search | 845 | 96.9% |
| not accepted | 21 | 2.4% |
| people | 6 | 0.7% |

Series have no provider tmdb_id (the episode `tmdb_id` is an episode id), so every series match
comes from search or the credits fallback.

### Failures left

- Titles TMDB does not have: Bangla TV dramas (`Eid Natok`) and small Bangla web films.
  These keep the provider name, poster and plot.
- Romanized Bangla spelled differently from TMDB (`Chhutir Ghonta`, `Kalo Projapoti`). TMDB search
  is word based, so no candidate comes back. The credits fallback helps only when cast or director
  is filled and the person search finds the right person.
- Names with no year and a common title: the score stays under the threshold on purpose
  (`Basu Poribar` would hit a 1952 film of the same Bengali name).
- Very short or generic titles with no poster or plot support (`Juju`, `Chok`) stay unmatched.
- When the provider attached another film's poster and plot, the poster and plot bonuses follow
  the provider's choice. The language term is the only guard against that.
- TMDB `original_language` is wrong on some Bangla entries (`en` or `hi`). The language term then
  works against the right film. People or poster support usually wins it back, but not always.
- Dubbed films matched on title and year only can land on a film of the same name from another
  country (`Emperor (2022) Bengali Dubbed` went to a Russian film of that name, likely not the
  dubbed one). The language term is off for dubbed names, so nothing guards these.
- TMDB stubs with no release date lose the year term and fall under the threshold
  (`Morichika` in the search check). Recall is given up here on purpose.
