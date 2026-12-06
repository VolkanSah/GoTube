# AGENTS.md

This file is for coding agents and LLMs that work on this repo. Humans read `README.md`.

UI texts are German and English (see `Lang.java`). Docs and code identifiers are English, except `VORLAGEN.md` which is German.

## What this project is

Android app `de.gobrowser.lite` (GoTube, version in `android/app/build.gradle`). It runs a small HTTP server on `127.0.0.1:8080` and serves simplified video pages for adult portals. Target device: Oculus Go (Android 7.1, API 25, WebView based on Chromium 61). The pages are opened in the Oculus Browser, where `<video>` fullscreen starts the native Oculus player.

How a request flows: the browser asks `/tube/...`, `ProxyServer` routes it, `TubeEngine` downloads and parses the portal page using a JSON template, `TubePages` renders HTML. Video bytes are streamed through the server (`/r`, `/h/`) so the headset never talks to the portal directly.

## Commands

Run from the repo root.

| Purpose | Command | Success |
|---|---|---|
| Test all templates | `android/pc-test/run.sh --check all` | exit code 0, last line `ALLES OK` |
| Test one template | `android/pc-test/run.sh --check <id> [extra_folder]` | exit code 0 |
| Run the server on the PC | `android/pc-test/run.sh [extra_folder]` | `http://127.0.0.1:8080/tube` opens |
| Analyse a new portal | `python3 starter/analyse.py <list-url> [<video-url>]` | suggestions for `videoUrl`, sources, search |
| Build the APK locally | `cd android && ./build.sh --clean` | `GoTube.apk` in the repo root |

The APK is normally built by the GitHub workflow `.github/workflows/gotube-build.yml`. Do not commit APK files yourself.

## Hard rules

* Java 8 language level, Android API 25. No `var`, no `List.of`, no `String.isBlank`, no `java.net.http`.
* `org.json` on Android throws checked `JSONException`. Handle it.
* HTML, CSS and JS must run in Chromium 61 and in the Oculus Browser. JavaScript is ES5 only: no `let`, `const`, arrow functions or `fetch`. CSS: grid, variables and sticky are fine. Not allowed: flexbox `gap`, `aspect-ratio`, `clamp()`, `min()`, `:focus-visible`.
* `Color.parseColor` only with `#RRGGBB` or `#AARRGGBB`. `build.sh` checks this.
* Never change the package name `de.gobrowser.lite` or `android/keystore/debug.keystore`. Updates with `adb install -r` depend on both.
* The 18+ question (`/tube/ok`, cookie `gotube18=1`) stays. Machine routes `/tube/play` and `/tube/m3u` and `/tube/quit` are exempt.
* GoTube is not a proxy and must never touch traffic that is not its own. No CONNECT tunnel, no forwarding of `http://other-host/` requests, no fetching of private addresses (`192.168.x.x`, `10.x`, `172.16-31.x`, loopback, link local), no Wi-Fi or captive portal checks. `ProxyServer.requirePublic(url)` guards every outgoing request. Links to pages without a template open directly in the normal browser, never through the app. Do not reintroduce a generic page fetching route.
* No autostart (`BOOT_COMPLETED`), no `WRITE_SETTINGS`, no system or Wi-Fi proxy, no wake locks.
* Never start another app on your own. Handing over to the Oculus Browser or an external player happens only after a user click, or when the user turned on the opt in setting "open VR browser automatically".
* Every user visible string goes into `Lang.java` with a German and an English text. Use `Lang.t("key")` or `Lang.f("key", args)`. A missing key shows the key itself, so a forgotten translation is easy to spot.
* Keep the repo small. After a build run `build.sh --clean` and delete `pc-test/lib` and `pc-test/out`.

## Code map

All Java files are in `android/app/src/main/java/de/gobrowser/lite/`.

| File | Job |
|---|---|
| `TubeActivity` | Main window, starts the server, WebView, hands over to the VR browser and external players, opt in auto open |
| `PlayerActivity` | Built in 2D player (VideoView) |
| `KeepAliveService` | Foreground service only while streaming to another app, stops with `/tube/quit` |
| `ProxyBoot` | Loads templates, sets up preferences, cache folder and bookmark folders, starts the server |
| `ProxyServer`, `Network` | HTTP server for `/tube*`, video streaming (`/r`, `/h/`), `/log`, `/ping`. Rejects proxy style requests. `Network` only turns exceptions into readable text |
| `SiteTemplate`, `SiteRegistry` | Template parser and list of loaded portals. `listUrl(...)` builds every list URL |
| `TubeEngine`, `VideoExtractor` | Parses lists and video pages, finds sources, VR detection, 12 hour list cache on disk, quality and format filter |
| `TubePages` | All HTML pages, CSS and the small JS for navigation |
| `Lang` | German and English strings |
| `Prefs` | Settings (language, auto VR, format, hidden resolutions, orientation) |
| `Bookmarks` | Bookmarks and folders, Netscape HTML export and import |
| `TlsSetup`, `CaBundle` | TLS 1.3 with bundled CA certificates |

Templates: `android/app/src/main/assets/sites/NN_id.json`. On the headset, extra templates go to `/sdcard/Android/data/de.gobrowser.lite/files/sites/`. The same `id` replaces a built in template.

## How to add a portal

Work on the PC first. The headset is the last step.

1. Pick a list URL (newest videos) and the URL of one video page.
2. Run `python3 starter/analyse.py <list-url> <video-url>`. If it reports a Cloudflare check page, stop: the portal cannot be supported.
3. Copy `starter/neuesportal.json` to `my_templates/09_<id>.json`. Replace every MEINPORTAL placeholder. Fields that start with `_` are comments.
4. Fill in at least `id`, `videoUrl`, `home` and `search`. Add `sources` using the table below.
5. Run `android/pc-test/run.sh --check <id> my_templates/`. Fix the template until it ends with `ALLES OK`. Read every line, not only the last one.
6. Start `android/pc-test/run.sh my_templates/`, open `http://127.0.0.1:8080/tube` and click through: list, page 2, search, a video, a quality switch, VR only.
7. Move the file to `android/app/src/main/assets/sites/` and use the next free number `NN`. The number sets the order of the tiles.
8. Add the portal to the list in `README.md`.

### Which source type fits

| The analysis finds | Use as model |
|---|---|
| a `.mp4` link directly in the HTML | `starter/neuesportal.json` (`regex`) |
| `html5player.setVideoUrlHigh` | `02_xvideos.json` |
| `"mediaDefinitions":` | `04_pornhub.json` |
| `mediaDefinition` with `remote` or `/media/mp4?s=` | `05_youporn.json`, `06_redtube.json` |
| `<source src=.../get_file/...>` (KVS engine) | `08_pornhat.json` |
| only an encrypted player but a `.m3u8` in the text | `07_xhamster.json` |
| list is almost empty but `window.initials` or `__NEXT_DATA__` exists | `jsonLists` like in `07_xhamster.json` |
| video API with hash or token | `custom` source in `VideoExtractor.java`, like `01_eporner.json` |

### Template fields that matter most

* `videoUrl`: regex that matches links to video pages. In JSON every backslash is doubled. Too wide a pattern pulls categories and profiles into the list, too narrow a pattern hides videos.
* `home`, `homeFirst`, `pageStart`, `search`, `searchFirst`: `{page}` is the page number, `{q}` the URL encoded query, `{q-}` the query with hyphens.
* `vrHome`, `vrSearch`, `vrCatUrl`, `tagUrl`: the portal's own VR and tag URLs. If `vrSearch` is missing, the engine searches for `vr <word>` instead.
* `sections`, `categories`: buttons above the list and the category page.
* `sorts`: sorting of search results. Each entry has `key` (`new`, `top`, `views` or `long`) and its own `search` and `vrSearch` URL with `{q}` and `{page}`. Only add sorts whose URL parameters you verified in a browser.
* `orient`: optional search word per orientation, for example `{"trans": "shemale"}`. Default words are `gay` and `trans`. The word is put in front of the search when the user switches the orientation.
* `sources`: where the video files are. Types: `regex` (URL in the page text), `json` (list of qualities after a marker), `custom` (Java code).

The full field reference with examples is in `VORLAGEN.md`.

### Things that go wrong

* The Go cannot play HLS, AV1 or WebM in the browser. The engine drops AV1 and WebM. HLS is shown but MP4 is the default. A portal that only has HLS will not play on the Go. Say so in the template `note`.
* Thumbnails in AVIF do not show. Use `thumbReplace`, for example `[[".avif", ".jpg"]]`.
* Do not guess URL parameters for sorting or categories. Open the portal in a browser, use its own filter and copy the resulting URL.
* A template that works at home can fail on the headset because of a different user agent or region. Open `127.0.0.1:8080/log` on the headset if a list stays empty.

## Definition of done for a change

* `android/pc-test/run.sh --check all` ends with `ALLES OK`.
* The code compiles with Java 8 (`run.sh` does this, it uses `--release 8`).
* New UI text exists in German and English in `Lang.java`.
* New HTML, CSS and JS follow the Chromium 61 limits above.
* `README.md`, `VORLAGEN.md` and this file match the new behavior.
* Say clearly what was only tested on the PC. Do not claim a test on the headset that did not happen.
