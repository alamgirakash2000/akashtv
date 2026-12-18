# Things tried that did not work

## Bengali transliteration inside the TMDB matcher (Phase 1)
Tried scoring provider names against TMDB titles after transliterating Bengali script to Latin. It produced false matches on short names with no year, so the matcher compares Latin text only. Transliteration is still used for search, where a wrong extra hit is cheap.

## U+FFFD repair
The provider text looked like it had broken characters. They were only the Windows console showing curly quotes and dashes. The repair step stays in the cleaner because it costs nothing.
