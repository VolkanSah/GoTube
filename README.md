# 🔥 Go Tube (v2.2)

**Videoportale & echtes VR (180°/360°/3D) auf der Oculus Go – schnell, breit, in bis zu 4K.**
Läuft ab Android 7.1 (API 25), auch auf freigeschalteten Oculus Go ohne Meta-Konto (Unlocked OS) sowie Quest.

Der alte System-WebView der Go (Chromium 61) scheitert an heutigen Webseiten (kein TLS 1.3, alte Zertifikate, schweres JS).
Go Tube löst das mit einem **lokalen Stream-Server (`127.0.0.1:8080`)** + **1-Klick-Übergabe an den internen Oculus-VR-Player**:

```
Go Tube (breites 1280x720-Fenster) ──▶ lokaler Server (127.0.0.1:8080) ──TLS 1.3 (Conscrypt)──▶ Portal
   │                                      • extrahiert Listen, Qualitäten (MP4/HLS bis 4K) & VR-Tags
   ├── ▶ In App abspielen (2D)            • reicht Videos mit Referer & Spulen (HTTP Range) durch
   ├── 🥽 Im VR-Player (Oculus Browser) ──▶ <video> Vollbild = nativer Oculus-VR-Player (2D / 3D-SBS / 180° / 360°)
   └── 🎬 DeoVR / VLC / Kodi              • direkter Stream ohne Werbung/JS-Ballast
```

| Eingebaut | Besonderheiten |
|---|---|
| EPORNER | MP4 bis 4K (2160p), 60 fps, VR + VR-Kategorien, anklickbare Tags, 82 Kategorien |
| XVIDEOS, XNXX | MP4 + HLS bis 1080p, VR-Rubrik & VR-Suche, Tags |
| Pornhub, YouPorn, RedTube | MP4 bis 4K/1080p, VR-Rubriken (180°/360°) & VR-Suche |
| xHamster | HLS bis 4K, native VR-Suche (`format=vr`), VR Neueste & VR Top |
| PornHat | HLS bis 1080p, VR-Tags, Rubriken & Kategorien (KVS-Engine) |

---

## 1. Installieren & Starten (`adb install`)

```powershell
adb install -r GoTube.apk
```

Starten auf der freigeschalteten Go (ohne Bibliothek/Account):
- **Als breites Fenster in VR mit Go-Controller-Laserpointer:**
  ```powershell
  adb shell 'am start -a android.intent.action.VIEW -d com.oculus.vrshell.desktop -e uri de.gobrowser.lite/.TubeActivity com.oculus.vrshell/.MainActivity'
  ```
- **Oder im Vollbild (mit Root):**
  ```powershell
  adb root
  adb shell 'am stack start 0 -n de.gobrowser.lite/.TubeActivity'
  ```

## 2. Echtes VR (2D / 3D-SBS / 180° / 360°) abspielen

1. **Einzelnes Video in VR schauen:** Auf der Videoseite auf **„🥽 Im VR-Player (Oculus Browser)“** klicken → im Oculus Browser auf **„🥽 VR-Vollbild starten“** klicken → unten im Oculus-Player **2D · 3D (SBS/TB) · 180° · 360°** wählen.
2. **Ganze Go Tube direkt auf der riesigen gebogenen VR-Leinwand nutzen:** Oben rechts auf **„🥽 Im VR-Browser“** klicken (oder im Oculus Browser direkt `http://127.0.0.1:8080/tube` als Lesezeichen speichern).
3. **VR-Filter & Tags:** Oben im Suchbalken oder über jeder Liste **„🥽 Nur VR“** einschalten — durchsucht gezielt VR-Rubriken, VR-Kategorien, Titel **und** VR-Tags. Auf jeder Videoseite sind alle gefundenen `#Tags` direkt anklickbar.
4. **Sauber beenden:** Ein Klick auf **„✖ Beenden“** (in der App, oben rechts im Oculus Browser oder in der Benachrichtigung) stoppt Server und Hintergrund-Stream sofort komplett. **Kein Autostart beim Booten, kein System-Proxy.**

## 3. Safe-Mode zum Entwickeln am PC (ohne APK-Installation)

```bash
android/pc-test/run.sh                 # startet Server nur am PC auf 127.0.0.1:8080
adb reverse tcp:8080 tcp:8080          # Tunnel über USB zur Brille (keine Änderung an der Brille!)
```
Danach in der Brille im Oculus Browser `http://127.0.0.1:8080/tube` öffnen. Kabel abziehen = alles spurlos weg.

## 4. Selbst bauen & testen

```bash
android/pc-test/run.sh --check all     # prüft alle 8 Portale inkl. VR-Suche & Stream-Abruf am PC
cd android && ./build.sh --clean       # baut & signiert ../GoTube.apk und räumt Toolchain/Caches wieder weg
```

Weitere Details: [`VORLAGEN.md`](VORLAGEN.md) (eigene JSON-Portale), [`TESTPLAN.md`](TESTPLAN.md), [`AGENTS.md`](AGENTS.md), Lizenz: [`LICENSE`](LICENSE) (MIT).
