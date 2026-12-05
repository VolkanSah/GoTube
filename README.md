# GoTube
> v.0.0.1 test time

GoTube is a local proxy app for Oculus Go and Quest. It runs on the headset and serves simplified video pages on localhost. You open the pages in the Oculus Browser and watch from there.

## Install

1. On the headset, enable installation from unknown sources.
2. Sideload the APK with ADB:

```bash
adb install -r GoTube.apk
```

3. Open GoTube. Tap the app icon one or two times until it starts. The first start can take a moment.

## Usage

1. When the app is running, choose "Use in browser" or open the Oculus Browser.
2. The browser opens the local page by itself. If it does not, go to:

```
127.0.0.1:8080/tube
```

3. Pick a portal or use the search. You can search across several portals at once and open videos directly.
4. To stop the proxy, close GoTube from the app UI.

The proxy only listens on `127.0.0.1`. It is not reachable from your network.

## Supported portals

- eporner
- xvideos
- xnxx
- pornhub
- youporn
- redtube
- xhamster
- pornhat
- add your own sites

## License

AGPLv3. See the `LICENSE` file.


New fresh cool adb tool and idle helpers -  Works well :D Sorry still yet in german
> https://github.com/VolkanSah/GoTool/
