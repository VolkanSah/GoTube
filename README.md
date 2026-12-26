# GoTube

Version 2.4.2

GoTube is a local app for the Oculus Go (and Quest). It runs on the headset and serves simple, fast video pages on `127.0.0.1`. You open those pages in the Oculus Browser and watch from there. Fullscreen on a video starts the built in Oculus player, so you get 2D, 3D, 180 and 360 modes like on any other site.

The app loads the portal pages itself, picks out the video list and the video files, and throws away the rest (ads, trackers, heavy scripts). That is why it is faster than the original sites on old hardware.

## Install

1. On the headset, allow installation from unknown sources.
2. Sideload the APK with ADB:

```
adb install -r GoTube.apk
```

3. Open GoTube from the library (Unknown Sources). Tap the icon once or twice until it starts. The first start can take a moment.

You can build the APK yourself without installing anything: put this repo on GitHub, open Actions, run "GoTube Build" and download the APK from the run page. See "Build" below.

## Use

1. Start the app. In its window, use the VR browser button, or open the Oculus Browser yourself.
2. Go to:

```
127.0.0.1:8080/tube
```

3. Confirm the 18+ question once, then pick a portal or use the search.
4. To stop everything, use the power icon in the top bar. This closes the server and the app. Nothing keeps running in the background and nothing starts by itself after a reboot.

The server only listens on `127.0.0.1`. Other devices on your network cannot reach it.

GoTube is not a proxy. It never touches traffic that is not its own, so addresses like `http://192.168.x.x` in your browser work as usual. Do not enter `127.0.0.1:8080` as a Wi-Fi or system proxy. If an older version or tool did that, remove it in the Wi-Fi settings of the headset.

In Settings you can turn on "open the VR browser automatically" so you do not have to type the address. It is off by default.

## Features

* Search one portal or all portals at once, with a "VR only" switch that stays on while you browse.
* Filters stay in place: searching, switching to newest or VR only, sorting and paging do not reset each other.
* Sorting of search results where the portal supports it (newest, top rated, most viewed, longest).
* Orientation switch: All (default, no filter), Gay, Trans.
* Video formats: MP4 first, HLS selectable. The Go can only play MP4, Quest usually plays HLS too. You can choose in Settings.
* Hide resolutions you do not want (default: 144p, 240p, 360p).
* Bookmarks with folders (star icon in the top bar). Export and import as a normal HTML bookmarks file.
* Lists are cached for up to 12 hours. The footer shows when the data was fetched and has a refresh link.
* German and English interface.
* Gamepad and controller friendly navigation.

## Bookmarks

Use "Save" under a video or on a list page. Open the star icon to rename, move into folders or delete entries.

Export writes a standard bookmarks file (the same format Firefox and Chrome use). It contains only the original portal addresses, never `127.0.0.1`, so it also works in a normal browser on your PC.

Import reads a bookmarks export from Firefox, Chrome or Edge. Folders are kept, duplicates are skipped. You can pick the file in the Oculus Browser or paste its content. With ADB you can also copy a `.html` file to:

```
/sdcard/Android/data/de.gobrowser.lite/files/bookmarks/
```

and press "Import file from the headset".

## Supported portals

* eporner
* xvideos
* xnxx
* pornhub
* youporn
* redtube
* xhamster
* pornhat
* add your own sites, see below

xhamster and pornhat only offer HLS streams. On the Go those videos will not play inside the browser just on quest.

## Add your own sites

Every portal is one small JSON file. No code is needed for most sites. Copy `starter/neuesportal.json`, fill in the values and push it to the headset:

```
adb push 09_myportal.json /sdcard/Android/data/de.gobrowser.lite/files/sites/
```

Then quit and start GoTube again. The full field list is in `VORLAGEN.md` (German). If you work with an AI agent, give it `AGENTS.md`, it explains the whole process.

You can test a template on your PC before it goes to the headset:

```
android/pc-test/run.sh --check myportal my_templates/
```

Sites that sit behind a Cloudflare check page do not work.

## Build

With GitHub: put the content of this folder in the root of a repo, add `.github/workflows/gotube-build.yml`, open Actions, run "GoTube Build". The APK is in the Artifacts of the run (and, if you chose that option, committed as `GoTube.apk`).

Local: JDK 17, Android SDK 33, Gradle 7.5.1.

```
cd android
./build.sh
```

## Privacy

GoTube has no account, no analytics and no server of its own. It talks to the portals you open and nothing else. Bookmarks and settings stay on the headset.

## Notes

* The app is meant for adults. The 18+ question is part of the app and stays.
* GoTube does not change system settings and does not install a system proxy.
* Tested on a Go with the community "Unlocked OS". Other firmware may behave differently.

## License

GPL3. See the `LICENSE` file.
