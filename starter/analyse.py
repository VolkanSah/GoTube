#!/usr/bin/env python3
"""
Go Tube – Seiten-Analyse fuer neue Vorlagen (nur Python 3 Standardbibliothek).

    python3 analyse.py <Listen-URL> [<Video-URL>]

Zeigt:
  * ob die Seite ohne Browser erreichbar ist (Cloudflare-Check = K.O.)
  * Vorschlaege fuer "videoUrl" (haeufigste Link-Muster der Liste)
  * Paginierung / Suche (Links mit Seitenzahlen, Suchformular)
  * auf der Videoseite: alle .mp4/.m3u8-Fundstellen mit Kontext und bekannte Marker
    (html5player, mediaDefinitions, flashvars, og:video, <source>, JSON-Bloecke ...)
Danach: Vorlage schreiben und mit  ../android/pc-test/run.sh --check <id> .  pruefen.

Fuer mehrere Portale auf einmal: siehe batch.py (schreibt Entwuerfe direkt als Dateien).
"""
import collections, gzip, html, re, sys, urllib.parse, urllib.request, zlib

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

MARKERS = {
    "html5player.setVideoUrl": "xvideos-Stil: regex auf setVideoUrlHigh('...')",
    "html5player.setVideoHLS": "xvideos-Stil HLS",
    "mediaDefinitions": "Pornhub-Stil: type json, marker \"mediaDefinitions\":",
    "mediaDefinition": "YouPorn/RedTube-Stil: type json, marker mediaDefinition:",
    "flashvars": "flashvars-Objekt: oft JSON mit Qualitaeten",
    "og:video": "og:video-Tag: generischer Extraktor findet es automatisch",
    "<source": "<source>-Tag: generischer Extraktor findet es automatisch",
    "sources:": "JS-Player-Konfig (jwplayer/videojs): regex auf file:/src:",
    "\"file\"": "jwplayer-Konfig",
    "video_url": "KVS-Engine (viele Tube-Seiten): regex video_url: '...'",
    "EP.video.player.hash": "eporner-Stil: braucht custom-Code",
    "window.initials": "xHamster-Stil: JSON",
    "/get_media": "Nachlade-API (wie Pornhub get_media)",
    "embed": "Embed-Player: evtl. iframe-URL stattdessen analysieren",
}
# Diese Marker heissen: die Datei im HTML/og:video/<source> ist schon genug, der eingebaute
# generische Extraktor der App findet die Videodatei von selbst. Kein eigenes "sources" noetig.
GENERIC_OK_MARKERS = ("og:video", "<source")
# Diese Marker brauchen eigenen Java-Code in VideoExtractor.java, eine JSON-Vorlage reicht nicht.
CUSTOM_CODE_MARKERS = ("EP.video.player.hash",)


def fetch(url, ref=None):
    h = {"User-Agent": UA, "Accept": "text/html,*/*", "Accept-Language": "de-DE,de;q=0.9,en;q=0.8",
         "Accept-Encoding": "gzip, deflate"}
    if ref:
        h["Referer"] = ref
    try:
        r = urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=25)
        code, hdr, raw, final = r.status, r.headers, r.read(), r.geturl()
    except urllib.error.HTTPError as e:
        code, hdr, raw, final = e.code, e.headers, e.read(), url
    enc = (hdr.get("Content-Encoding") or "").lower()
    if enc == "gzip":
        raw = gzip.decompress(raw)
    elif enc == "deflate":
        raw = zlib.decompress(raw)
    return code, hdr, raw.decode("utf-8", "replace"), final


def head(title):
    print("\n" + "=" * 70 + "\n" + title + "\n" + "=" * 70)


def check_reachable(code, hdr, body):
    """(ok, grund). grund ist None wenn ok, sonst ein kurzer Text (Cloudflare/Fehlercode)."""
    cf = hdr.get("cf-mitigated") or ("Just a moment" in body[:5000]) or ("challenge-platform" in body and len(body) < 30000)
    if cf:
        return False, "Cloudflare-Pruefseite - diese Seite geht mit Go Tube NICHT (braucht echten Browser)."
    if code >= 400:
        return False, f"HTTP {code} - evtl. Geo-Sperre, Bot-Schutz oder falsche URL."
    return True, None


def reachable(code, hdr, body, url):
    print(f"HTTP {code}  {url}  ({len(body) // 1024} KB)")
    ok, reason = check_reachable(code, hdr, body)
    if not ok:
        print("!!", reason)
    return ok


def _tok(t):
    if re.fullmatch(r"\d+", t):
        return r"\d+"
    if re.search(r"\d", t) and re.search(r"[A-Za-z]", t):
        return "[A-Za-z0-9]+"
    return re.escape(t) if len(t) <= 12 else "[^/]+"


def _seg(seg):
    if not seg:
        return ""
    parts = re.split(r"([._-])", seg)
    words = parts[::2]
    if len(words) > 3 or len(seg) > 40:                      # Titel-Slug
        if re.search(r"\d", words[-1]) and len(words[-1]) <= 14:  # ...-xh12345 / ...-98765
            return "[^/]+" + re.escape(parts[-2]) + _tok(words[-1])
        return "[^/]+"
    return "".join(_tok(x) if i % 2 == 0 else re.escape(x) for i, x in enumerate(parts))


def pattern_of(path):
    """ /videos/12345/hot-girl-name/ -> /videos/\d+/[^/]+/    /video.abc123/slug -> /video\.[A-Za-z0-9]+/[^/]+ """
    return "/".join(_seg(x) for x in path.split("/"))


def find_links(body, final):
    """Liefert (links, with_img, base_dom). links/with_img sind Sets von Pfaden derselben Domain."""
    host = urllib.parse.urlparse(final).netloc
    base_dom = ".".join(host.split(".")[-2:])
    links, with_img = set(), set()
    for m in re.finditer(r"""<a\b[^>]*?href\s*=\s*["']([^"'#]+)["']""", body, re.I):
        u = urllib.parse.urljoin(final, html.unescape(m.group(1)))
        p = urllib.parse.urlparse(u)
        if p.netloc.endswith(base_dom) and len(p.path) > 8:
            links.add(p.path)
            rest = body[m.end():m.end() + 800]
            if re.search(r"<img\b", rest.split("</a>")[0], re.I):   # Link umschliesst ein Vorschaubild
                with_img.add(p.path)
    return links, with_img, base_dom, host


def suggest_video_url(links, with_img, base_dom):
    """(regex_fuer_json_oder_None, pats, imgs) - pats/imgs sind Counter fuers Ausdrucken."""
    pats = collections.Counter(pattern_of(p) for p in links)
    imgs = collections.Counter(pattern_of(p) for p in with_img)
    if not pats:
        return None, pats, imgs
    best = max(pats.items(), key=lambda x: (imgs.get(x[0], 0), "video" in x[0] or "watch" in x[0], x[1]))
    rx = re.escape(base_dom).replace("\\.", "\\.") + best[0].rstrip("/")
    return rx, pats, imgs


def find_pagination(body):
    """Rohe href-Fundstellen mit einer 2 oder 3 drin (z.B. '/videos?page=2'), unveraendert."""
    return sorted({m for m in re.findall(r"""href=["']([^"']*?(?:[/=]|page[=/]?)(?:2|3)/?["'])""", body)})[:6]


def pagination_template(pages):
    """Aus einer gefundenen Paginierungs-URL (z.B. '/videos?page=2"') ein {page}-Muster bauen,
    indem die erste 2 oder 3 (als eigenes Zahl-Token) durch {page} ersetzt wird. None wenn nichts gefunden."""
    for raw in pages:
        p = html.unescape(raw.strip("\"'"))
        m = re.search(r"(?<![0-9])([23])(?![0-9])", p)
        if m:
            return p[:m.start()] + "{page}" + p[m.end():]
    return None


def find_search_form(body, host):
    """(action, fields) der ersten Form mit einem erkennbaren Suchfeld, sonst (None, None)."""
    forms = re.findall(r"<form[^>]*action=[\"']([^\"']*)[\"'][^>]*>(.*?)</form>", body, re.S | re.I)
    for act, inner in forms:
        names = re.findall(r"<input[^>]*name=[\"']([^\"']+)[\"']", inner)
        if any(n.lower() in ("q", "k", "s", "search", "query", "keyword", "search_query") for n in names):
            return act, names
    return None, None


def find_json_markers(body):
    return [m for m in ("window.initials", "__NEXT_DATA__", "__NUXT__", "window.__INITIAL_STATE__", "video_related") if m in body]


def find_thumbs(body):
    return re.findall(r"""(?:data-src|data-original|data-thumb|data-poster|src)=["'](https?://[^"']+\.(?:jpe?g|png|webp|avif)[^"']*)""", body)


def find_og_title(body):
    t = re.search(r"""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)""", body)
    return html.unescape(t.group(1)) if t else None


def find_duration(body):
    d = re.search(r'"duration"\s*:\s*"?(PT[\dHMS]+|\d+)', body)
    return d.group(1) if d else None


def find_video_sources(body):
    """(hits, preview, markers). hits/preview: Liste von (kind, url, kontext). markers: welche MARKERS-Keys vorkommen."""
    flat = body.replace("\\/", "/").replace("\\u0026", "&")
    hits = []
    for m in re.finditer(r"""https?://[^\s"'<>\\]+?\.(mp4|m3u8)[^\s"'<>\\]*""", flat):
        ctx = flat[max(0, m.start() - 60):m.start()].replace("\n", " ")
        hits.append((m.group(1), m.group(0), ctx))
    preview = [h for h in hits if re.search(r"preview|thumb|trailer|teaser|/tn/", h[1], re.I)]
    hits = [h for h in hits if h not in preview]
    markers = [k for k in MARKERS if k in body]
    return hits, preview, markers


# ------------------------------------------------------------------ Ausgabe fuer den Einzelaufruf (CLI)
def analyse_list(url):
    head("1) LISTE: " + url)
    code, hdr, body, final = fetch(url)
    if not reachable(code, hdr, body, final):
        return None
    links, with_img, base_dom, host = find_links(body, final)
    pats = collections.Counter(pattern_of(p) for p in links)
    imgs = collections.Counter(pattern_of(p) for p in with_img)
    print(f"\n{len(links)} interne Links. Haeufigste Muster ('mit Bild' = Link umschliesst ein Vorschaubild -> fast sicher Videos):")
    for pat, n in pats.most_common(8):
        ex = next(p for p in links if pattern_of(p) == pat)
        print(f"  {n:4d} x  {imgs.get(pat, 0):3d} mit Bild  {pat:42s}  z.B. {ex[:55]}")
    rx, _, _ = suggest_video_url(links, with_img, base_dom)
    if rx:
        print(f'\nVorschlag:  "videoUrl": "{rx.replace(chr(92), chr(92) * 2)}"')
        print("  (im JSON muss jeder Backslash doppelt stehen – so wie hier ausgegeben)")

    pages = find_pagination(body)
    if pages:
        print("\nPaginierung (Links mit 2/3):")
        for p in pages:
            print("  ", html.unescape(p.strip("\"'")))
    act, names = find_search_form(body, host)
    if act is not None:
        print(f"\nSuchformular: action={act!r} Felder={names}  -> z.B. \"search\": \"https://{host}{act}?{names[0]}={{q}}\"")
    for m in find_json_markers(body):
        print(f"  JSON-Block gefunden: {m}  (-> falls kaum Video-Links im HTML: \"jsonLists\" mit marker \"{m}=\")")
    thumbs = find_thumbs(body)
    print(f"\n{len(thumbs)} Bild-URLs (Vorschaubilder).", "AVIF gefunden -> thumbReplace noetig!" if any(".avif" in t for t in thumbs) else "")
    return final


def analyse_video(url, ref):
    head("2) VIDEOSEITE: " + url)
    code, hdr, body, final = fetch(url, ref)
    if not reachable(code, hdr, body, final):
        return
    title = find_og_title(body)
    print("og:title:", title if title else "(keins – \"title\": [\"h1\"] probieren)")
    print("Dauer (JSON-LD):", find_duration(body) or "–")

    hits, preview, markers = find_video_sources(body)
    print(f"\n{len(hits)} Video-URLs direkt im Quelltext (+{len(preview)} Vorschau-Clips ausgeblendet):")
    seen = set()
    for kind, u, ctx in hits:
        if u in seen:
            continue
        seen.add(u)
        print(f"  [{kind.upper():4s}] ...{ctx[-45:]!s:45s} -> {u[:110]}")
        if len(seen) >= 12:
            print("  ...")
            break
    print("\nBekannte Marker:")
    for k in markers:
        print(f"  + {k:26s} {MARKERS[k]}")
    if not hits:
        print("\n!! Keine Video-URL im HTML. Moeglichkeiten: JSON-Block (marker), Nachlade-API (custom),")
        print("   iframe/embed-Seite analysieren, oder Seite ist JS-verschluesselt (dann evtl. HLS-Link suchen).")


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    final = analyse_list(sys.argv[1])
    if len(sys.argv) > 2:
        analyse_video(sys.argv[2], final or sys.argv[1])
    print("\nNaechster Schritt: starter/neuesportal.json kopieren, Werte eintragen, dann:\n"
          "  android/pc-test/run.sh --check <id> <ordner-mit-deiner-vorlage>")


if __name__ == "__main__":
    main()
