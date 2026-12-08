#!/usr/bin/env python3
"""
Go Tube - Vorlagen-Ordner (z.B. drafts/ von batch.py) auf die Brille pushen.

    python3 pull_to_go.py <ordner> [--dest ZIELPFAD] [--adb PFAD] [--serial SERIENNUMMER]

Pusht jede *.json-Datei aus <ordner> EINZELN in den Zielordner auf der Brille
(nicht den Ordner selbst - sonst landet alles in einem Unterordner, den
SiteRegistry.loadDir() nicht findet, weil die nur eine Verzeichnisebene liest).

Standard-Ziel:   /sdcard/Android/data/de.gobrowser.lite/files/sites/
Braucht adb (platform-tools) im PATH, oder --adb <Pfad zu adb.exe> angeben.

Nach dem Push: GoTube auf der Brille einmal schliessen und neu oeffnen (oder die
Brille neu starten) - eigene Vorlagen werden nur beim App-Start eingelesen, nicht live.
"""
import argparse, os, subprocess, sys
from shutil import which


def find_adb(explicit):
    if explicit:
        return explicit
    found = which("adb") or which("adb.exe")
    if found:
        return found
    local = os.environ.get("LOCALAPPDATA")
    if local:
        cand = os.path.join(local, "Android", "Sdk", "platform-tools", "adb.exe")
        if os.path.isfile(cand):
            return cand
    return None


def run_adb(adb_path, serial, args, check=True):
    cmd = [adb_path]
    if serial:
        cmd += ["-s", serial]
    cmd += args
    r = subprocess.run(cmd, capture_output=True, text=True)
    out = (r.stdout + r.stderr).strip()
    if check and r.returncode != 0:
        raise RuntimeError(out or f"adb beendete sich mit Code {r.returncode}")
    return out


def list_devices(adb_path):
    """Liste von (seriennummer, status) aus 'adb devices -l', ohne die Kopfzeile."""
    out = run_adb(adb_path, None, ["devices", "-l"], check=False)
    devs = []
    for ln in out.splitlines():
        ln = ln.strip()
        if not ln or ln.startswith("List of devices") or ln.startswith("*"):
            continue
        parts = ln.split()
        if len(parts) >= 2:
            devs.append((parts[0], parts[1]))
    return devs


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("ordner", help="lokaler Ordner mit den .json-Vorlagen (z.B. drafts)")
    ap.add_argument("--dest", default="/sdcard/Android/data/de.gobrowser.lite/files/sites/",
                     help="Zielordner auf der Brille (Standard: eigene Vorlagen von GoTube)")
    ap.add_argument("--adb", default=None, help="Pfad zu adb.exe (Standard: aus PATH bzw. ueblicher SDK-Ort)")
    ap.add_argument("--serial", default=None, help="Seriennummer, falls mehrere Geraete verbunden sind")
    ap.add_argument("--pattern", default=".json", help="Datei-Endung, die gepusht wird (Standard: .json)")
    args = ap.parse_args()

    adb_path = find_adb(args.adb)
    if not adb_path:
        print("!! adb(.exe) nicht gefunden. --adb <Pfad> angeben oder platform-tools in den PATH legen.")
        sys.exit(1)

    if not os.path.isdir(args.ordner):
        print(f"!! Ordner nicht gefunden: {args.ordner}")
        sys.exit(1)

    files = sorted(f for f in os.listdir(args.ordner) if f.endswith(args.pattern))
    if not files:
        print(f"!! Keine *{args.pattern}-Dateien in {args.ordner}")
        sys.exit(1)

    try:
        devs = list_devices(adb_path)
    except RuntimeError as e:
        print("!! adb nicht erreichbar:", e)
        sys.exit(1)
    ready = [s for s, state in devs if state == "device"]
    if not ready:
        print("!! Keine Brille gefunden (adb devices zeigt nichts Verbundenes/Autorisiertes).")
        for s, state in devs:
            print(f"   {s}: {state}" + ("  -> USB-Debugging auf der Brille bestaetigen" if state == "unauthorized" else ""))
        sys.exit(1)
    if not args.serial and len(ready) > 1:
        print("!! Mehrere Geraete verbunden, bitte --serial angeben:")
        for s in ready:
            print("  ", s)
        sys.exit(1)
    serial = args.serial or ready[0]

    dest = args.dest if args.dest.endswith("/") else args.dest + "/"
    run_adb(adb_path, serial, ["shell", "mkdir", "-p", dest], check=False)

    print(f"{len(files)} Datei(en) aus {args.ordner} -> {dest}  (Geraet: {serial})\n")
    ok, fail = 0, 0
    for name in files:
        local = os.path.join(args.ordner, name)
        try:
            run_adb(adb_path, serial, ["push", local, dest + name])
            print(f"  OK      {name}")
            ok += 1
        except RuntimeError as e:
            print(f"  FEHLER  {name}: {e}")
            fail += 1

    print(f"\n{ok} von {len(files)} gepusht nach {dest}" + (f"  ({fail} Fehler)" if fail else ""))
    if ok:
        print("Jetzt GoTube auf der Brille einmal schliessen und neu oeffnen (oder Brille neu starten),")
        print("damit die neuen Vorlagen beim naechsten Start eingelesen werden.")


if __name__ == "__main__":
    main()
