#!/usr/bin/env python3
"""
Go Tube - Stapel-Analyse fuer viele neue Portale auf einmal (nur Python 3 Standardbibliothek).

    python3 batch.py <liste.txt> [--out ordner] [--delay sekunden]

liste.txt: pro Zeile ein Portal, so:

    <Listen-URL> <Video-URL>

Leerzeilen und Zeilen mit # am Anfang werden ignoriert. Beispiel:

    https://astalavr.com/ https://astalavr.com/videos/qBJwq/LATINA-LUNA-STAR-FUCKS-YOU-IN-HER-HOTEL-VR
    https://www.whoreshub.com/ https://www.whoreshub.com/video/123456/irgendein-titel/

Schreibt pro Zeile EINEN Entwurf nach <ordner>/<id>.json (Default-Ordner: ./drafts) und
am Ende einen Bericht <ordner>/bericht.txt mit Status je Portal (ok / Cloudflare / Fehler /
braucht manuelle Pruefung / braucht custom-Code).

Die Entwuerfe sind IMMER nur ein Vorschlag. Vor dem Einsatz jeden einzeln pruefen:
  android/pc-test/run.sh --check <id> <ordner-mit-deiner-vorlage>
Danach erst nach assets/sites/ verschieben (siehe AGENTS.md).

Nutzt dieselben Funktionen wie analyse.py (liegt in der gleichen starter/-Datei daneben) -
wer einzelne Seiten von Hand pruefen will, nutzt weiter analyse.py direkt.
"""
import collections, hashlib, html, os, re, sys, time, urllib.parse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import analyse as A


def make_id(url, used):
    host = urllib.parse.urlparse(url).netloc.lower()
    host = re.sub(r"^www\.", "", host)
    label = host.split(".")[0]
    ident = re.sub(r"[^a-z0-9]", "", label) or "portal"
    base = ident
    n = 2
    while ident in used:
        ident = f"{base}{n}"
        n += 1
    used.add(ident)
    return ident, host


def make_color(ident):
    h = hashlib.md5(ident.encode("utf-8")).hexdigest()
    # etwas abdunkeln, damit es auf dem Go-Display nicht blendet
    r, g, b = int(h[0:2], 16) // 2 + 40, int(h[2:4], 16) // 2 + 40, int(h[4:6], 16) // 2 + 40
    return f"#{r:02x}{g:02x}{b:02x}"


def home_template(final_list_url, body):
    """Versucht aus den gefundenen Paginierungs-Links ein {page}-Muster fuer 'home' zu bauen.
    Gibt (home, homeFirst, pageStart, sicher) zurueck. 'sicher' ist False, wenn nur geraten wurde."""
    pages = A.find_pagination(body)
    abs_pages = []
    for raw in pages:
        p = html.unescape(raw.strip("\"'"))
        abs_pages.append(urllib.parse.urljoin(final_list_url, p))
    tmpl = A.pagination_template(abs_pages) if abs_pages else None
    if tmpl:
        return tmpl, final_list_url, 1, True
    return final_list_url, final_list_url, 1, False


def source_strategy(video_final, video_body):
    """Entscheidet, ob/was ins 'sources'-Feld kommt. Gibt (sources_oder_None, hinweis_text) zurueck."""
    hits, preview, markers = A.find_video_sources(video_body)
    if any(m in markers for m in A.CUSTOM_CODE_MARKERS):
        return None, "BRAUCHT CUSTOM-CODE (Marker: " + ", ".join(m for m in markers if m in A.CUSTOM_CODE_MARKERS) + \
            ") - reicht nicht als JSON-Vorlage, siehe VideoExtractor.java / AGENTS.md"
    if any(m in markers for m in A.GENERIC_OK_MARKERS):
        return None, "ok, generischer Extraktor reicht (" + ", ".join(m for m in markers if m in A.GENERIC_OK_MARKERS) + " gefunden)"
    if hits:
        # Negativer Lookahead schliesst Vorschau-/Trailer-Clips aus der URL selbst aus (wie der
        # eingebaute Extraktor es tut). "max" begrenzt zusaetzlich auf wenige Treffer, falls die
        # Seite doch mehrere .mp4-Strings enthaelt (z.B. "aehnliche Videos" im gleichen Script-Block) -
        # regexSources() in TubeEngine.java hat sonst KEINEN eigenen preview/thumb-Filter wie der
        # generische Fallback, deshalb hier zur Sicherheit mit eingebaut. Trotzdem immer von Hand
        # pruefen, ob wirklich das richtige Video abgespielt wird!
        kinds = {k for k, _, _ in hits}
        srcs = []
        if "mp4" in kinds:
            srcs.append({"type": "regex",
                         "pattern": "\"(https?:(?:(?!preview|thumb|teaser)[^\"])+?\\.mp4[^\"]*)\"",
                         "label": "MP4", "max": 6})
        if "m3u8" in kinds:
            srcs.append({"type": "regex",
                         "pattern": "\"(https?:(?:(?!preview|thumb|teaser)[^\"])+?\\.m3u8[^\"]*)\"",
                         "label": "HLS", "hls": True, "max": 6})
        return srcs, ("generische .mp4/.m3u8-Fundstellen im Quelltext -> Regex-Vorschlag eingetragen "
                      "(Vorschau-Clips per Lookahead ausgeschlossen, max 6 Treffer) - BITTE IM BROWSER "
                      "TESTEN, ob die richtige Datei abgespielt wird, bevor du das uebernimmst")
    if markers:
        return None, "MANUELL PRUEFEN - bekannte(r) Marker ohne direkten Treffer: " + ", ".join(markers)
    return None, "MANUELL PRUEFEN - keine Video-URL und kein bekannter Marker im HTML gefunden"


def build_draft(list_url, video_url, used_ids, delay):
    ident, host = make_id(list_url, used_ids)
    report = [f"== {ident}  ({host}) =="]
    draft = collections.OrderedDict()
    draft["_hilfe"] = ("ENTWURF von batch.py - ungeprueft! Erst mit run.sh --check testen, "
                        "dann erst nach assets/sites/ verschieben.")
    draft["id"] = ident
    draft["name"] = ident[:1].upper() + ident[1:]
    draft["color"] = make_color(ident)
    draft["note"] = ""

    code, hdr, body, final = A.fetch(list_url)
    ok, reason = A.check_reachable(code, hdr, body)
    report.append(f"Liste:  HTTP {code}  {final}  ({len(body)//1024} KB)")
    if not ok:
        report.append("  !! " + reason + "  -> KEIN Entwurf geschrieben (nicht erreichbar).")
        return None, ident, report

    links, with_img, base_dom, list_host = A.find_links(body, final)
    rx, pats, imgs = A.suggest_video_url(links, with_img, base_dom)
    if rx:
        draft["videoUrl"] = rx
        report.append(f"  videoUrl-Vorschlag: {rx}")
    else:
        draft["_videoUrl"] = "MANUELL: keine Links gefunden, bitte analyse.py einzeln pruefen"
        report.append("  !! kein videoUrl-Vorschlag gefunden -> MANUELL PRUEFEN")

    home, home_first, page_start, sicher = home_template(final, body)
    draft["home"] = home
    draft["homeFirst"] = home_first
    draft["pageStart"] = page_start
    if not sicher:
        report.append("  Paginierung nicht gefunden -> 'home' zeigt nur auf Seite 1, bitte manuell ergaenzen")

    act, names = A.find_search_form(body, list_host)
    if act is not None:
        q_field = names[0]
        act_url = urllib.parse.urljoin(final, act)
        sep = "&" if "?" in act_url else "?"
        draft["search"] = f"{act_url}{sep}{q_field}={{q}}"
        report.append(f"  Suchformular gefunden (Feld '{q_field}')")
    else:
        report.append("  kein Suchformular gefunden -> 'search' weggelassen")

    thumbs = A.find_thumbs(body)
    if any(".avif" in t for t in thumbs):
        draft["thumbReplace"] = [[".avif", ".jpg"]]
        report.append("  AVIF-Vorschaubilder gefunden -> thumbReplace eingetragen")

    draft["title"] = ["meta[property=og:title]@content", "h1"]

    if delay:
        time.sleep(delay)

    vcode, vhdr, vbody, vfinal = A.fetch(video_url, final)
    vok, vreason = A.check_reachable(vcode, vhdr, vbody)
    report.append(f"Video:  HTTP {vcode}  {vfinal}  ({len(vbody)//1024} KB)")
    if not vok:
        report.append("  !! " + vreason + "  -> 'sources' NICHT geprueft, MANUELL nachholen")
    else:
        srcs, hint = source_strategy(vfinal, vbody)
        if srcs:
            draft["sources"] = srcs
        report.append("  sources: " + hint)

    return draft, ident, report


def write_json(path, draft):
    import json
    with open(path, "w", encoding="utf-8") as f:
        json.dump(draft, f, ensure_ascii=False, indent=2)
        f.write("\n")


def main():
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        sys.exit(1)
    listfile = args[0]
    out = "drafts"
    delay = 1.0
    i = 1
    while i < len(args):
        if args[i] == "--out" and i + 1 < len(args):
            out = args[i + 1]; i += 2
        elif args[i] == "--delay" and i + 1 < len(args):
            delay = float(args[i + 1]); i += 2
        else:
            i += 1

    with open(listfile, "r", encoding="utf-8") as f:
        lines = [ln.strip() for ln in f]
    jobs = []
    for n, ln in enumerate(lines, 1):
        if not ln or ln.startswith("#"):
            continue
        parts = ln.split()
        if len(parts) != 2:
            print(f"Zeile {n} ignoriert (brauche genau 2 URLs, Listen-URL + Video-URL): {ln!r}")
            continue
        jobs.append((parts[0], parts[1]))

    if not jobs:
        print("Keine gueltigen Zeilen in " + listfile)
        sys.exit(1)

    os.makedirs(out, exist_ok=True)
    used_ids = set()
    all_report = [f"Go Tube batch.py - {len(jobs)} Portal(e) aus {listfile}\n"]
    written = 0
    for list_url, video_url in jobs:
        try:
            draft, ident, report = build_draft(list_url, video_url, used_ids, delay)
        except Exception as e:
            report = [f"== FEHLER bei {list_url} =="]
            report.append("  !! " + type(e).__name__ + ": " + str(e))
            draft = None
        all_report.extend(report)
        all_report.append("")
        if draft:
            path = os.path.join(out, draft["id"] + ".json")
            write_json(path, draft)
            written += 1
            print(f"[{draft['id']}] Entwurf geschrieben: {path}")
        else:
            print(f"[{list_url}] KEIN Entwurf geschrieben, siehe Bericht")

    report_path = os.path.join(out, "bericht.txt")
    with open(report_path, "w", encoding="utf-8") as f:
        f.write("\n".join(all_report) + "\n")
    print(f"\n{written} von {len(jobs)} Entwuerfen geschrieben nach {out}/")
    print(f"Bericht: {report_path}")
    print("\nNaechster Schritt pro Entwurf:")
    print("  android/pc-test/run.sh --check <id> " + out)
    print("Erst danach, und erst nach manueller Pruefung, nach assets/sites/ verschieben (siehe AGENTS.md).")


if __name__ == "__main__":
    main()
