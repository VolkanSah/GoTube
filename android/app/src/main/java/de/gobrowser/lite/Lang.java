package de.gobrowser.lite;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Deutsch/Englisch. Die Sprache gilt pro Anfrage (ThreadLocal, vom ProxyServer gesetzt)
 * und kommt aus Prefs.lang(). Fehlt ein Schluessel, wird der Schluessel selbst angezeigt
 * (so faellt eine vergessene Uebersetzung sofort auf).
 */
final class Lang {
    private Lang() {}

    private static final ThreadLocal<String> CUR = new ThreadLocal<String>();

    static void use(String l) { CUR.set("en".equals(l) ? "en" : "de"); }
    static void clear() { CUR.remove(); }
    static String cur() { String l = CUR.get(); return l != null ? l : Prefs.lang(); }
    static boolean en() { return "en".equals(cur()); }

    static String t(String key) {
        Map<String, String> m = en() ? EN : DE;
        String v = m.get(key);
        if (v == null) v = DE.get(key);
        return v != null ? v : key;
    }

    static String f(String key, Object... args) {
        return String.format(Locale.ROOT, t(key), args);
    }

    private static final Map<String, String> DE = new HashMap<String, String>();
    private static final Map<String, String> EN = new HashMap<String, String>();

    private static void p(String key, String de, String en) { DE.put(key, de); EN.put(key, en); }

    static {
        // Navigation
        p("nav.home", "Start", "Home");
        p("nav.back", "Zurück", "Back");
        p("nav.quit", "Beenden", "Quit");
        p("nav.settings", "Einstellungen", "Settings");
        p("nav.vrbrowser", "In VR-Browser öffnen", "Open in VR browser");
        p("page", "Seite", "Page");
        p("pager.prev", "Zurück", "Previous");
        p("pager.next", "Weiter", "Next");

        // Suche
        p("search.ph", "Suchen …", "Search …");
        p("search.all", "Alle Portale", "All sites");
        p("search.go", "Suchen", "Search");
        p("search.title", "Suche", "Search");
        p("search.allhits", "Alle Treffer", "All results");
        p("searchall", "Suche: „%s“ in allen Portalen", "Search: “%s” on all sites");
        p("searchall.vr", "VR-Suche: „%s“ in allen Portalen", "VR search: “%s” on all sites");
        p("err.timeout", "Keine Antwort (Zeitüberschreitung).", "No response (timed out).");

        // Filter
        p("lbl.active", "Aktiv", "Active");
        p("lbl.mode", "Modus", "Mode");
        p("lbl.browse", "Stöbern", "Browse");
        p("lbl.sort", "Sortieren", "Sort");
        p("mode.all", "Alle", "All");
        p("mode.vr", "Nur VR", "VR only");
        p("chip.latest", "Neueste", "Latest");
        p("chip.cats", "Kategorien", "Categories");
        p("cats.vr", "VR-Kategorien", "VR categories");
        p("what.latest", "Neueste", "Latest");
        p("what.vr", "Neueste VR", "Latest VR");
        p("sort.rel", "Relevanz", "Relevance");
        p("sort.new", "Neueste", "Newest");
        p("sort.top", "Beste", "Top rated");
        p("sort.views", "Meistgesehen", "Most viewed");
        p("sort.long", "Längste", "Longest");

        // Rubriken aus den Vorlagen (deutsche Namen -> Englisch)
        p("sec.Top bewertet", "Top bewertet", "Top rated");
        p("sec.Beliebt", "Beliebt", "Popular");
        p("sec.VR Neueste", "VR Neueste", "VR latest");
        p("sec.VR Top", "VR Top", "VR top");

        // Startseite
        p("home.title", "Portale", "Sites");
        p("home.latest", "Neueste Videos", "Latest videos");
        p("home.hint", "%d Portale geladen. Eigene Vorlagen: siehe Einstellungen.",
                "%d sites loaded. Your own templates: see Settings.");

        // Fusszeile / Aktualitaet
        p("foot.asof", "Stand", "As of");
        p("foot.cached", "aus dem Speicher", "from cache");
        p("foot.refresh", "Neu laden", "Refresh");
        p("foot.m3u", "M3U-Liste", "M3U playlist");
        p("foot.orig", "Originalseite", "Original page");
        p("ago.now", "gerade eben", "just now");
        p("ago.min", "vor %d Min.", "%d min ago");
        p("ago.h", "vor %d Std.", "%d h ago");
        p("ago.d", "vor %d Tagen", "%d days ago");

        // Video
        p("video.vrplayer", "▶ Im Oculus-Player (VR)", "▶ In Oculus player (VR)");
        p("video.inapp", "In der App abspielen", "Play in app");
        p("video.ext", "Externer Player", "External player");
        p("video.vrfs", "▶ VR-Player starten", "▶ Start VR player");
        p("video.cinema", "Kino-Seite", "Cinema page");
        p("video.quality", "Qualität", "Quality");
        p("video.tags", "Tags", "Tags");
        p("video.related", "Ähnliche Videos", "Related videos");
        p("video.turbo", "Originalseite öffnen", "Open original page");
        p("video.direct", "Direktlink", "Direct link");
        p("video.tip", "Tipp: Vollbild im Oculus Browser startet den Oculus-Player (2D, 3D, 180°, 360° wählbar).",
                "Tip: fullscreen in the Oculus Browser starts the Oculus player (2D, 3D, 180°, 360° selectable).");
        p("hls.note", "HLS-Stream: Die Go kann das im Browser nicht abspielen (nur MP4), Quest meist schon. Falls es nicht l\u00E4uft, eine MP4-Qualit\u00E4t w\u00E4hlen.",
                "HLS stream: the Go cannot play this in the browser (MP4 only), Quest usually can. If it does not play, pick an MP4 quality.");

        // Kino-Seite
        p("vrw.videopage", "Videoseite", "Video page");
        p("vrw.back", "Zurück zur Videoseite", "Back to video page");
        p("vrw.start", "▶ VR-Player starten", "▶ Start VR player");
        p("vrw.tip", "Tipp: Auf „VR-Player starten“ klicken – danach öffnet sich der Oculus-Player mit allen Formaten.",
                "Tip: click “Start VR player” – the Oculus player opens with all formats.");

        // Altersabfrage / Beenden
        p("age.title", "Nur ab 18", "18+ only");
        p("age.text1", "Diese Seiten enthalten Inhalte für Erwachsene.", "These sites contain adult content.");
        p("age.text2", "GoTube läuft nur lokal auf dieser Brille und lädt Inhalte direkt von den Portalen.",
                "GoTube runs only locally on this headset and loads content directly from the sites.");
        p("age.ok", "Ich bin 18 oder älter", "I am 18 or older");
        p("quit.title", "GoTube beendet", "GoTube stopped");
        p("quit.text", "Der lokale Server ist aus.", "The local server is off.");
        p("quit.close", "Du kannst dieses Fenster schließen.", "You can close this window.");

        // Einstellungen
        p("set.lang", "Sprache", "Language");
        p("set.auto", "VR-Browser automatisch öffnen", "Open the VR browser automatically");
        p("set.auto.text", "Wenn an, öffnet die App beim Start den Oculus Browser mit GoTube. Standard: aus.",
                "When on, the app opens the Oculus Browser with GoTube on start. Default: off.");
        p("set.on", "An", "On");
        p("set.off", "Aus", "Off");
        p("set.cache", "Zwischenspeicher", "Cache");
        p("set.cache.text", "Listen werden bis zu 12 Stunden gespeichert (%d Dateien), damit nicht ständig neu geladen wird.",
                "Lists are kept for up to 12 hours (%d files) so nothing is re-fetched constantly.");
        p("set.cache.clear", "Zwischenspeicher leeren", "Clear cache");
        p("set.templates", "Eigene Portal-Vorlagen (.json) kommen nach:", "Put your own site templates (.json) in:");


        // Ausrichtung, Format, Qualitaet
        p("lbl.orient", "Ausrichtung", "Orientation");
        p("orient.straight", "Alle", "All");
        p("orient.gay", "Gay", "Gay");
        p("orient.trans", "Trans", "Trans");
        p("set.orient", "Ausrichtung", "Orientation");
        p("set.orient.text", "Alle = kein Filter, es wird global gesucht (Standard). Gay oder Trans stellt Startseite, Suche, Tags und Kategorien darauf um (das Suchwort wird jedem Portal vorangestellt).",
                "All = no filter, search everything (default). Gay or Trans switches home, search, tags and categories (the keyword is prefixed on every site).");
        p("set.fmt", "Videoformat", "Video format");
        p("set.fmt.text", "Die Go spielt nur MP4, Quest kann meist auch HLS. Standard: beide zeigen, MP4 zuerst.",
                "The Go plays MP4 only, Quest usually handles HLS too. Default: show both, MP4 first.");
        p("fmt.mp4", "Nur MP4 (HLS nur, wenn es keine MP4 gibt)", "MP4 only (HLS only if no MP4 exists)");
        p("fmt.both", "MP4 und HLS (MP4 zuerst)", "MP4 and HLS (MP4 first)");
        p("fmt.hls", "HLS bevorzugen", "Prefer HLS");
        p("set.q", "Qualit\u00E4ten ausblenden", "Hide qualities");
        p("set.q.text", "Tippe die Aufl\u00F6sungen an, die du NICHT sehen willst (durchgestrichen = ausgeblendet). Standard: 144p, 240p und 360p aus. Gibt es nichts anderes, bleibt die beste vorhandene Qualit\u00E4t.",
                "Tap the resolutions you do NOT want to see (struck through = hidden). Default: 144p, 240p and 360p hidden. If nothing else exists, the best available stays.");

        // Lesezeichen
        p("nav.fav", "Lesezeichen", "Bookmarks");
        p("fav.save", "Merken", "Save");
        p("fav.saved", "Gemerkt", "Saved");
        p("fav.folders", "Ordner", "Folders");
        p("fav.all", "Alle", "All");
        p("fav.nofolder", "Ohne Ordner", "No folder");
        p("fav.newfolder", "Neuer Ordner \u2026", "New folder \u2026");
        p("fav.create", "Anlegen", "Create");
        p("fav.rename", "Umbenennen", "Rename");
        p("fav.delfolder", "Ordner l\u00F6schen", "Delete folder");
        p("fav.edit", "Bearbeiten", "Edit");
        p("fav.move", "Verschieben", "Move");
        p("fav.delete", "L\u00F6schen", "Delete");
        p("fav.empty", "Noch keine Lesezeichen. Auf einer Videoseite oder Liste auf \u201EMerken\u201C tippen.",
                "No bookmarks yet. Tap \u201CSave\u201D on a video page or list.");
        p("fav.emptyfolder", "Dieser Ordner ist leer.", "This folder is empty.");
        p("fav.exchange", "Export & Import", "Export & import");
        p("fav.exchange.text", "Der Export (%d Eintr\u00E4ge) enth\u00E4lt nur die Original-Adressen der Portale \u2013 keine lokalen Links \u2013 und \u00F6ffnet sich in jedem Browser.",
                "The export (%d entries) contains only the original site addresses \u2013 no local links \u2013 and works in any browser.");
        p("fav.export", "Als HTML exportieren", "Export as HTML");
        p("fav.exportfile", "Datei auf der Brille schreiben", "Write file on the headset");
        p("fav.importfile", "Datei von der Brille importieren", "Import file from the headset");
        p("fav.importfile.text", "Zum Import eine Firefox-/Chrome-Exportdatei (.html) dorthin kopieren:", "To import, copy a Firefox/Chrome export (.html) to:");
        p("fav.import", "Importieren", "Import");
        p("fav.import.text", "Firefox-, Chrome- oder Edge-Lesezeichen (HTML-Export): Datei w\u00E4hlen oder den Inhalt unten einf\u00FCgen. Doppelte Adressen werden \u00FCbersprungen.",
                "Firefox, Chrome or Edge bookmarks (HTML export): pick the file or paste its contents below. Duplicate addresses are skipped.");
        p("fav.importgo", "Jetzt importieren", "Import now");
        p("fav.msg.imported", "%d Lesezeichen neu importiert.", "%d bookmarks imported.");
        p("fav.msg.exported", "Geschrieben nach: %s", "Written to: %s");
        p("fav.msg.noexport", "Konnte die Datei nicht schreiben.", "Could not write the file.");
        p("fav.msg.nofile", "Keine .html-Datei im Ordner gefunden.", "No .html file found in the folder.");

        // Toasts (TubeActivity)
        p("toast.vrbrowser", "Oculus Browser wird geöffnet …", "Opening the Oculus Browser …");
        p("toast.novr", "Konnte den Oculus Browser nicht öffnen – öffne ihn selbst und rufe 127.0.0.1:8080/tube auf.",
                "Could not open the Oculus Browser – open it yourself and go to 127.0.0.1:8080/tube.");
        p("toast.noplayer", "Kein externer Player gefunden.", "No external player found.");
    }
}
