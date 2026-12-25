# Go Tube – Portal-Vorlagen

Jedes Portal ist **eine kleine JSON-Datei**. Den Rest erledigt die Engine automatisch:
Vorschaubilder, Titel, Dauer, HD-/VR-Erkennung, ähnliche Videos, das Zerlegen von HLS-Streams in einzelne
Qualitäten, Spulen und die Kodi-Playlist.

| Wo | Wofür |
|---|---|
| `android/app/src/main/assets/sites/NN_id.json` | eingebaut (nur mit neuer APK). `NN` legt die Kachel-Reihenfolge fest |
| `/sdcard/Android/data/de.gobrowser.lite/files/sites/` | auf der Brille, **ohne neue APK**. Gleiche `id` ersetzt eine eingebaute Vorlage |
| `starter/neuesportal.json` | kommentierte Starter-Vorlage zum Kopieren |

```bash
adb push 09_meinportal.json /sdcard/Android/data/de.gobrowser.lite/files/sites/
# danach Go Tube beenden und neu öffnen
```

---

## In 5 Schritten zur neuen Seite

**1. Seite analysieren.** Du brauchst eine Listen-URL (Startseite oder „Neueste“) und eine Video-URL:
```bash
python3 starter/analyse.py https://www.seite.com/ https://www.seite.com/video/ein-video/
```
Das Werkzeug meldet, ob die Seite überhaupt geht (Cloudflare = geht nicht), und schlägt Folgendes vor:
`videoUrl`, Blätter-Links, Suchformular, Fundstellen von `.mp4`/`.m3u8` und bekannte Player-Muster.

**2. Starter kopieren** und die Werte eintragen:
```bash
mkdir meine && cp starter/neuesportal.json meine/09_seite.json
```
Felder, die mit `_` beginnen, sind Kommentare und werden ignoriert. Du kannst sie stehen lassen oder löschen.

**3. Prüfen** (am PC, ohne Brille):
```bash
android/pc-test/run.sh --check seite meine/
```
```
== seite (Seite)
  OK     Liste: 59 Videos, 59 mit Bild, 59 mit Dauer
  OK     Seite 2: 59 Videos, davon 1 schon auf Seite 1 (Blaettern klappt)
  OK     Suche 'massage': 59 Videos
  OK     Video: 4 Quellen  720p HLS | 480p HLS | 360p HLS | Auto (HLS)
  OK     Abspielen (720p HLS): HTTP 200 application/vnd.apple.mpegurl HLS
ALLES OK
```

**4. Anschauen:** `android/pc-test/run.sh meine/` starten und im PC-Browser `http://127.0.0.1:8080/tube` öffnen.

**5. Auf die Brille:** per `adb push` (siehe oben), oder die Datei nach `assets/sites/` legen und die APK neu bauen.

---

## Alle Felder

| Feld | Pflicht | Bedeutung |
|---|---|---|
| `id` | ✔ | Kurzname `a-z0-9`, eindeutig |
| `videoUrl` | ✔ | **Regex für Links zu Videoseiten.** Das Wichtigste. Im JSON jeden `\` doppelt schreiben |
| `name`, `color`, `note` | | Anzeigename, Kachelfarbe, Untertitel |
| `home` | | Liste „Neueste“. `{page}` = Seitenzahl |
| `homeFirst` | | Abweichende URL für Seite 1 (z. B. ohne `/1/`) |
| `pageStart` | | Nummer der ersten Seite: `1` (Standard) oder `0` |
| `search` / `searchFirst` | | Suche. `{q}` = URL-kodiert (`big%20tits`), `{q-}` = mit Bindestrichen (`big-tits`) |
| `vrHome` / `vrHomeFirst` | | Eigene VR-Listen-URL des Portals für den Schalter **🥽 Nur VR** |
| `vrSearch` / `vrSearchFirst` | | Eigene VR-Such-URL (z. B. `format=vr` oder `vr-{q-}`). Fehlt sie, sucht Go Tube automatisch mit `vr <wort>` |
| `vrCatUrl` / `vrCatFirst` | | Kombinierte VR+Kategorie-URL (`{cat}` + `{page}`, z. B. `/cat/vr-porn/{cat}/`) |
| `tagUrl` / `tagFirst` | | Tag-Listen-URL (`{tag}` + `{page}`). Macht gefundene Tags auf Videoseiten direkt anklickbar |
| `sections` | | Rubriken-Knöpfe über der Liste (siehe unten) |
| `categories` | | Kategorien-Seite (siehe unten) |
| `title` | | CSS-Selektoren für den Titel, z. B. `"h1.title"` oder `"meta[property=og:title]@content"` |
| `thumbReplace` | | Ersetzungen in Bild-URLs, z. B. `[[".avif", ".jpg"]]` (die Go kann kein AVIF) |
| `jsonLists` | | Videos aus JSON-Blöcken, wenn die Liste per JavaScript entsteht |
| `sources` | | Wo die Videodateien stehen. Fehlt das Feld oder findet nichts, greift der generische Extraktor |

### Rubriken (`sections`)
```json
"sections": [
  {"name": "Top bewertet", "url": "https://www.seite.com/top-rated/{page}/", "first": "https://www.seite.com/top-rated/"},
  {"name": "4K",           "url": "https://www.seite.com/cat/4k/{page}/"}
]
```
Rubriken erscheinen als Knopfleiste über der Liste. In URLs werden sie mit `&sec=0`, `&sec=1` … angesprochen.

### Kategorien (`categories`)
```json
"categories": {
  "url":   "https://www.seite.com/cat/{cat}/{page}/",
  "first": "https://www.seite.com/cat/{cat}/",
  "list":  ["amateur", "big-tits", ["milf", "MILF"], ["pov-porn", "POV"]]
}
```
Ein Eintrag ist entweder das URL-Kürzel (`"big-tits"` wird als „Big Tits“ angezeigt) oder ein Paar `["kürzel", "Anzeigename"]`.

### Quellen (`sources`)

**`regex`**: Die URL steht als Text in der Seite. Gruppe 1 = URL, optionale Gruppe 2 = Qualität.
```json
{"type": "regex", "pattern": "setVideoUrlHigh\\('([^']+)'", "label": "MP4 hoch"}
{"type": "regex", "pattern": "<source src=\"([^\"]+)\"[^>]*label=\"(\\d{3,4}p)\"", "label": "MP4"}
{"type": "regex", "pattern": "setVideoHLS\\('([^']+)'", "label": "HLS", "hls": true}
{"type": "regex", "pattern": "<source src=\"([^\"]+)\"", "hls": true, "max": 1}
```
- `hls: true`: Der Treffer ist eine HLS-Master-Playlist. Go Tube zerlegt sie in 1080p, 720p usw. plus „Auto“.
- `max: 1`: Nur den ersten Treffer nehmen. Das ist nützlich, wenn alle Treffer auf dieselbe Playlist zeigen (KVS-Seiten wie PornHat).
- `\/` und `\u0026` im Quelltext werden vor dem Suchen automatisch zu `/` und `&`.

**`json`**: Liste von Qualitäten in einem JSON-Block nach einem Marker.
```json
{"type": "json", "marker": "\"mediaDefinitions\":", "url": "videoUrl", "quality": "quality",
 "format": "format", "remoteFormats": ["mp4"], "skipFormats": ["dash"]}
```
`remoteFormats`: Einträge dieses Formats sind nur ein Link auf eine weitere JSON-Liste, die nachgeladen wird
(so funktionieren Pornhub, YouPorn und RedTube).

**`custom`**: Spezial-Code in Java, aktuell `eporner` (Hash-Berechnung + API). Neue Spezialfälle kommen nach
`VideoExtractor.java`, siehe `AGENTS.md`.

### JSON-Listen (`jsonLists`)
```json
"jsonLists": [{"marker": "window.initials=", "url": "pageURL", "title": "title",
               "thumb": "thumbURL", "duration": "duration"}]
```
Go Tube nimmt den JSON-Block hinter dem Marker und sucht darin rekursiv nach Objekten, deren `url`-Feld zu
`videoUrl` passt. `duration` darf Sekunden (`702`) oder Text (`"11:42"`) sein.

---

## Welche Vorlage passt? (Spickzettel)

| Die Analyse findet … | Vorbild-Datei |
|---|---|
| `.mp4`-Link direkt im HTML | Starter (`regex`) |
| `html5player.setVideoUrlHigh` | `02_xvideos.json` |
| `"mediaDefinitions":` | `04_pornhub.json` |
| `mediaDefinition` mit `remote` / `/media/mp4?s=` | `05_youporn.json`, `06_redtube.json` |
| `<source src=…/get_file/…>` (KVS-Engine) | `08_pornhat.json` |
| nur verschlüsselter Player, aber `.m3u8` im Text | `07_xhamster.json` |
| Liste fast leer, aber `window.initials` / `__NEXT_DATA__` | `jsonLists` wie in `07_xhamster.json` |
| Video-API mit Hash/Token | `custom` (Java), wie `01_eporner.json` |
| „Cloudflare-Prüfseite“ | geht leider nicht |

## Tipps
- `videoUrl` nicht zu breit wählen, sonst landen Kategorien und Profile in der Liste. Aber auch nicht zu eng.
- AV1- und WebM-Quellen filtert Go Tube automatisch heraus (die Go kann sie nicht abspielen).
- Standardmäßig startet die beste MP4 bis 1080p. HLS wird nur gewählt, wenn es keine passende MP4 gibt.
- Ändert ein Portal sein Layout, zeigt `--check` sofort, welcher Teil kaputt ist.
