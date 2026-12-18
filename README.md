# Vinyl · Obsidian Studio

Personal native Android Navidrome client. Kotlin and Compose, Android 10 or later, ARM64. The app ID is `dev.vinyl.studio`. The chosen design is [Obsidian Studio](design/studio-board.jpg). Open [the comparison gallery](design/index.html) locally to review all 15 mockups. The [screen guide](design/Obsidian-Studio.md) describes the 49 planned screens and states.

## Listen

Start with **Try the demo library** for five original 48-second stereo instrumental recordings and illustrative lyric cues. Tap the cover for its tracklist. The mini-player opens playback, with lyrics on the left and queue on the right. Tap the format to see the signal path. Rotate from Home or open the carousel in Library. Tap a centred sleeve for tracks.

Choose **Vinyl** to browse the walnut record shelf. Swipe sideways between records or tap an adjacent sleeve. Filter the shelf by genre, recently added records or favourites. Tap the cover or **Tracks** to flip it, then choose a song. **Play record** puts the whole album on the turntable. The current song continues until the needle drops.

To explore with the character, enable Settings → Vinyl settings → Walk around. Enter the room and tap a crate. Swipe vertically through the sleeves. Choose a track or **Take record**, then tap **Play here** at the deck.

## Version 0.3.6

Word-timed lyrics have a continuous highlight that follows playback through each word and across wrapped lines. The player reuses the measured lyrics panel when switching views. Reduce motion keeps word and line sizes fixed. Line-only lyrics continue to follow their supplied line timings.

## Version 0.3.5

The 50 dp mini-player aligns with both edges of the navigation bar. Swipe up to open it. Pausing eases the artwork back, and the same cover moves between Now Playing, Lyrics and Up Next.

Word-timed lyrics lift and brighten each word as it starts. Pausing holds the highlight. Line-only lyrics keep line focus. Reduce motion removes the word lift and zoom.

In Vinyl, **Rediscover** offers up to 24 records each day. It favours previously played albums outside recent listening history, with other albums filling any empty slots.

Output icons use the name Android supplies. Galaxy Buds3 and Sony WH-CH720N have distinct silhouettes. AirPods, Pixel Buds, Sony WF, Bose and Beats models also have earbud or headphone designs. A generic Bluetooth name can prevent matching.

## Version 0.3.4

Home artwork scrolls behind the transparent status bar. The browsing lists have no edge fade. The heart responds as soon as you tap it, while the favourite saves to Navidrome.

**Settings → Audio** has two independent options, both off by default.

- **Autoplay** queues up to five distinct recommendations from your own library as soon as you reach the last track, so you can skip immediately. Songs you add take priority. It considers genre, artist, favourites and recent selections. You can also use the infinity button in Up Next. Repeat and the end-of-track timer take priority.
- **AutoMix** prepares the next song and overlaps it with the outro. It uses the decoded audio level to shorten loud transitions and lengthen quiet ones, up to 5.3 seconds. It skips short tracks, consecutive album tracks and repeats of the same song. It leaves the normal transition in place if the next track is still loading. Strict USB and direct bit-perfect playback prevent mixing. The signal path indicates an active overlap.

Tap Home to return to the top and refresh recommendations. Server refreshes are limited to once every 30 seconds. Tap Search again to bring up the keyboard. Lyrics follow the player clock on each visible frame. Tapping a timed line uses the same song-specific adjustment as the highlight.

Glass tint defaults to 0.64 on the 0.08–0.75 slider, preserving saved values. Recognised wired EarPods use the label **Wired EarPods**.

## Version 0.2.8

**Library → Songs → Shuffle all** mixes the full track list. **Library → Albums → Shuffle all** randomises the albums while keeping each record in disc and track order. With a filter applied, the button plays the matching songs or matching albums. Tap or drag the alphabet beside Songs to move between sections.

Use a song’s **⋯** menu, hold an album cover, or use the queue button on an album or playlist. **Play next** puts your selection first. **Add to queue** places it after your other picks and ahead of Autoplay. The infinity icon marks automatic picks. Clearing Up Next also turns off Autoplay.

Up Next groups suggested covers into pages. Swipe sideways to browse and tap a cover to enqueue its first song. Longer queues fade at their scrolling edges.

The expanded [Android media player](https://developer.android.com/media/implement/surfaces/mobile) receives Like and Shuffle actions. Like updates the same Navidrome favourite as the in-app heart. Previous moves straight to the preceding queue item. At the start of the queue, Vinyl looks for the last played song outside the queue, falling back to restarting the current song. Compact controls vary by device.

See the [earbud icons](design/v0.2.8/output-icons.svg), [Songs](design/v0.2.8/songs.png), [Albums](design/v0.2.8/albums.png), [Up Next](design/v0.2.8/up-next.png) and [Android player](design/v0.2.8/android-player.png).

## Version 0.2.7

Swipe up from the mini-player to open Now Playing. Reverse the drag to close it or release a short pull to cancel. Android media controls now receive the album cover, track information, a Vinyl notification icon and a shortcut back to Now Playing.

Vinyl uses the active Android route and [device product name](https://developer.android.com/reference/android/media/AudioDeviceInfo#getProductName()) in the player, Audio settings and signal path. USB DACs have a USB-C icon. Recognised wired earbuds and wireless earbuds use distinct silhouettes. A generic name or custom Bluetooth alias may prevent model recognition. Tap the device name to open the system output controls.

Vinyl uses an ARM64 ALAC decoder for Apple Lossless in M4A. Opening an album or playing a song checks ambiguous MP4 headers with bounded range reads. The quality badge shows **Hi-Res Lossless** for 24-bit ALAC and **Lossless** for 16-bit. Tap it to inspect the source and Android output separately. In **Library → Songs**, search for `format:alac` to see identified ALAC tracks or `format:m4a` to find containers still awaiting identification.

Music Haptics waits for four regularly spaced bass attacks before pulsing. Use **Settings → Audio** to adjust timing from 100 ms earlier to 300 ms later. The Vinyl shelf filters and header buttons refract the walnut backdrop on supported devices. Library blends the playing cover with recent artwork when artwork colours are enabled. See [lyrics sources](design/Lyrics-providers.md) for additional opt-in lookups.

The bundled decoder uses FFmpeg 8.1.4. [Rebuild the library](tools/build-alac.sh) with NDK 28.2 or set `ANDROID_NDK_HOME`. See the [JNI bridge](app/src/main/cpp/alac.c) and [LGPL licence](app/src/main/assets/licenses/ffmpeg-lgpl.txt). Run `./gradlew connectedDebugAndroidTest` on an ARM64 Android device to compare decoded PCM with the original 16-bit and 24-bit test signals. [Regenerate the fixtures](tools/alac-fixtures.py) with Python and FFmpeg.

## Version 0.2.6

The vibration icon beside the mini-player controls and the player output appears while Music Haptics is enabled on a phone with a vibration motor and playback is running. It hides when paused or buffering. Android may still suppress individual vibrations.

Tap the mini-player to expand it over the current screen. Use the down arrow, Back, or swipe down to collapse it. A short pull springs back to the full player. The browsing screen stays in place and the artwork is shared between the two sizes. **Reduce motion** skips the expansion.

## Version 0.2.5

The floating mini-player has no progress line. Tap the cover to open Now Playing and scrub the timeline there.

Enable **Settings → Audio → Music Haptics** and choose Light, Medium or Strong. The **⋯** menu in Now Playing also has a quick switch. This setting defaults to off and works independently of touch feedback.

Vinyl detects bass and percussion from a read-only view of decoded PCM, then schedules short vibrations against the audio sink clock. The feature uses no microphone or extra network requests. Seeking clears pending pulses. Android's [media vibration](https://developer.android.com/reference/android/os/VibrationAttributes#USAGE_MEDIA) controls and the phone's vibration motor affect the result. Wireless output may add latency.

## Version 0.2.4

Home greets you by local time and uses the first part of your Navidrome login. Choose the top-right avatar to set your preferred name and a local photo. Manage Navidrome libraries and [lyrics providers](design/Lyrics-providers.md) from Profile. Switching servers verifies and syncs the new library before stopping playback. Each server account has its own catalogue, listening history, covers and lyrics cache.

Home, album details and album grids sample the covers for their backgrounds. The grid blends the outer covers of the first visible row after scrolling settles. Switch off **Appearance → Artwork colours** for a flat background.

The **Vinyl** shelf uses the release year as an estimate for sleeve wear. Records five years old or newer and records with unknown dates stay clean. Wear increases gradually over the following 38 years. Artwork files are unchanged.

The two floating bars use a translucent midtone sampled from the current cover. Album and playlist headers show a waveform and source quality. Tap **Lossless** or **Hi-Res Lossless** to reveal the codec, bit depth and sample rate. Vinyl labels recognised lossless sources with 24-bit or greater precision **Hi-Res Lossless** and 16-bit sources **Lossless**. When the bit depth is missing, a sample rate above 48 kHz selects the higher tier. This differs from [Apple’s tiers](https://support.apple.com/guide/iphone/play-lossless-audio-iph14e213417/ios) for 24-bit files at 48 kHz or below. Mixed collections group files by format. The Android signal path is available when a track from that collection is selected.

Now Playing, Lyrics and Queue share a cover transition, the same timeline and transport controls. Short queues show suggestions from other albums. Tap a suggestion to append its first track. The menu on each upcoming song offers removal and, outside shuffle, reordering.

## Version 0.2.3

Tap the waveform under the artist to inspect the audio path. Version 0.2.3 used **Lossless** for recognised lossless codecs and **Hi-Res Lossless** above 48 kHz. For recognised lossy codecs it uses **High Quality** at 256 kbps or above and **Standard** below that. Unknown rates or formats fall back to a codec or format label. These are Vinyl's source classifications.

The sheet shows the source, PCM decoder, app processing, Android mixer and selected output. The Android music stream rate is a reference for identifying likely resampling. Only a verified active USB path can show the bit-perfect indicator.

## Version 0.2.2

The current lyric enlarges as it moves into focus. Other lines recede and fade at the edges of the screen. On tracks with timed lyrics, open **⋯ → Lyrics sync** in the player to adjust the timing by 100 ms per tap. Changes apply only to that song. Reduce motion keeps lyric sizes fixed.

The mini-player corners are softer. The record turns once every 2.4 seconds on Home and the turntable. The animation has no effect on audio speed. The slider draws its dot and track together to keep them aligned.

The [launcher icon](design/v0.2.2/Vinyl.svg) uses an ivory ring and a coral label. The output name and icon open Android output selection. USB audio devices use a USB-C symbol and identified headsets use headphones. Generic Bluetooth routes keep a Bluetooth symbol when Android does not distinguish headphones from speakers.

## Version 0.2.1

The [new launcher icon](design/v0.2.1/Vinyl.svg) has adaptive colour and monochrome variants. The mini-player has a rectangular shape and stronger text contrast. Now Playing uses a dithered background sampled from the artwork. Untimed lyrics occupy the full lyrics area. Timed lyrics retain their sync controls. For 16-bit FLAC the renderer requests 16-bit integer PCM when the source bit depth is available from STREAMINFO.

## Version 0.2

[Watch the silent emulator walkthrough](releases/Vinyl-0.2-shop.mp4) or view stills of the [dock](design/v0.2/glass.png) and [shop](design/v0.2/carry.png). The walkthrough uses the demo collection.

The dock and shop controls sample the scene behind them on Android 13 and above. Their edges bend the image and the centre remains sharp. Earlier Android versions use transparent surfaces with edge lighting. Adjust Glass tint in Appearance. Reduce motion removes the moving highlight and shortens transitions. The haptics preference works with system touch feedback on supported devices.

To switch to a real library, use Settings → Server → Leave demo. Connect with a Navidrome base URL (include a reverse-proxy path, omit /rest), username and password or API key. HTTPS uses system certificate checks. HTTP requires acknowledgement and can expose credentials and music. Use the final server URL because redirects are disabled for authenticated requests. Allow local network access when connecting to a LAN server. Logins are encrypted with an Android Keystore key. Profile lists saved servers. Disconnect clears the active library, its login and local app preferences. Other saved logins remain accessible on the welcome screen.

## Sound and lyrics

Vinyl requests `format=raw` and compares audio content type and response size or range total with server metadata. This is a consistency check, not a byte-for-byte proof. No app EQ, ReplayGain or simulated vinyl noise. Bluetooth and speaker output can be processed. Strict USB mode requires Android 14+, a bit-perfect mixer, a matching route, stereo FLAC, WAV or ALAC with known source parameters and exact integer PCM from the decoder. Device decoders may emit floats or a different resolution. In those cases strict mode refuses playback. Verify on the physical phone and DAC before relying on the signal indicator. Start at a safe hardware volume.

Lyrics first use Navidrome. Online lyrics are optional and send title, artist, duration and album metadata to LRCLIB and configured sources. An optional Musixmatch key requires access to the subtitle endpoint. The lyric screen has tap-to-seek and per-track offsets. Cached results can be removed in Settings → Storage.

Experimental local timing requires the separate model download and Auto timing switch. A private temporary audio copy is decoded independently for songs up to ten minutes and 300 MB. The optional [quantized MMS forced aligner](https://huggingface.co/onnx-community/mms-300m-1130-forced-aligner-ONNX/blob/main/onnx/model_quantized.onnx) from Meta / Mahmoud Ashraf / ONNX Community is provided under [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/). The app checks its SHA-256 before use. This model is for alignment of known words. Singing, non-Latin scripts and alternate versions can be difficult. Unreliable results fall back to plain text. The package and inference path still need physical-device evaluation.

## Build and verification

Set JAVA_HOME to JDK 21 and ANDROID_HOME to an SDK with Android 37 and build tools 37.0.0.

```sh
./gradlew testDebugUnitTest assembleDebug
sh personal-apk.sh
```

The second command generates a local personal signing key on first use and verifies the release output. Keep the ignored `.signing/` folder private and backed up to update the same installation. The debug installation uses the separate ID `dev.vinyl.studio.debug` and a different signature.

For an isolated HTTP test run `python3 tools/demo_server.py` and use the Android Emulator with `http://10.0.2.2:14533/music` and demo for both username and password. This fixture implements a subset of the API, uses loopback only, and serves the bundled artwork and FLAC. Stop with Ctrl+C.

Run `python3 tools/demo_server.py --songs 5001` for the larger test. Resync the fixture account and check for 501 albums. Search the Vinyl directory for 0500 and play the record. Verify Take 01 through Take 10 in the queue, rotate into Cover Flow and return to check playback position. These generated entries reuse one FLAC and five covers, so the test exercises pagination and navigation with a small media cache.

## Project notes

- The Media3 session owns playback. The catalogue holds track metadata, playlists, history and timing caches in Room. Preferences use DataStore. Server credentials never go into the MediaItem URI.
- Design assets were made with the built-in image generator. [Concept prompts](design/prompts.json) and [shop layer prompts](design/studio-prompts.json) are included. The mockups are rendered from local HTML and CSS. To reproduce them run `node design/export.cjs` with Playwright available and CHROMIUM set to the browser executable. The native app uses the artwork and native controls.
- First release limitations include no offline song downloads or playlist editing. Favourites group starred tracks by album and artist. Server-specific functionality, external provider access, USB hardware, Bluetooth and large-library performance require further verification.
