# Lyrics in Vinyl

Vinyl first requests enhanced, standard and legacy lyrics from Navidrome as needed. [OpenSubsonic's structured lyrics](https://opensubsonic.netlify.app/docs/responses/structuredlyrics/) can carry translations and word timing. If a timed line is available, the app can show it while searching for word timing.

Open **Profile → Lyrics providers**. Online lyrics sends track metadata to enabled sources, including title, artist, album and duration depending on the service. Additional sources require a second opt-in. Audio and server credentials stay out of these requests. A provider key is sent only to its corresponding service. To remove cached results go to **Settings → Storage → Clear lyrics**.

| Source | How Vinyl uses it |
| --- | --- |
| [LyricsPlus](https://github.com/ibratabian17/lyricsplus/blob/cookie/docs/endpoints.md) | TTML lyrics with syllable timing where available. |
| [NetEase Cloud Music](https://music.163.com/) | Search for a matching recording and parse timed YRC or LRC text. |
| [BiniLyrics](https://lrc.red/) | Look up a community TTML file on lrc.red. |
| [PaxSenix](https://lyrics.paxsenix.org/) | Match Apple catalogue metadata before requesting enhanced LRC. The separate [Musixmatch option](https://api.paxsenix.org/) needs a PaxSenix key. |
| [LRCLIB](https://lrclib.net/docs) | Direct lookup followed by a search with checks for artist, title and duration. |
| [Better Lyrics](https://docs.betterlyrics.org/docs/providers) | TTML timing and separate switches for QQ Music QRC and KuGou LRC. Uncached TTML may require an [API key](https://docs.betterlyrics.org/docs/authentication). |
| [Unison](https://github.com/better-lyrics/unison#who-can-use-unison) | Personal use of community submissions. The lyrics screen credits the contributor and links to the source. |
| [Karalyr](https://www.karalyr.com/docs) | Enhanced LRC for personal use. |
| [lrcmux](https://api.lrcmux.dev/openapi.json) | LRCLIB-compatible lookup through an aggregator. Its upstream coverage depends on the service. |
| [Musixmatch](https://www.postman.com/musixmatch-dev/musixmatch-apis/collection/pqm8o6w/lyrics-api) | Requires an authorised subtitle API key. The app does not cache Musixmatch results. |
| [lyrics.ovh](https://github.com/NTag/lyrics.ovh) | Last resort plain text by artist and title. Different versions can share these fields. |

Results favour word timing, then line timing, then readable plain text. The lookup stops when the requested timing is reached or the search time budget is exhausted. A missing result or unavailable service can still leave a track without lyrics. This personal build does not scrape web pages or use private streaming-service credentials. Direct licensed catalogues such as [LyricFind](https://www.lyricfind.com/) are outside this build.
