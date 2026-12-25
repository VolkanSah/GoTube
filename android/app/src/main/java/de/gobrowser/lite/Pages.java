package de.gobrowser.lite;

import org.jsoup.nodes.Entities;

/** Lokal erzeugte Seiten: Startseite, Fehlerseite, Player, Log, TLS-Test. */
public final class Pages {
    private Pages() {}

    private static final String CSS =
            "body{background:#14161a;color:#eee;font:22px/1.5 sans-serif;margin:0;padding:20px}"
          + "h1{font-size:34px;margin:6px 0 16px}h2{font-size:24px;color:#9cf;margin-top:28px}"
          + "a{color:#7cf}"
          + ".grid{display:flex;flex-wrap:wrap;margin:0 -7px}.grid>*{margin:7px}"
          + ".tile{display:block;width:220px;padding:22px 14px;background:#232833;border-radius:14px;"
          + "text-align:center;text-decoration:none;color:#fff;font-size:22px}"
          + ".tile small{display:block;color:#9aa;font-size:15px;margin-top:6px}"
          + "form{display:flex;margin:10px 0 20px}form>*{margin-right:10px}"
          + "input[type=text]{flex:1;font-size:26px;padding:14px;border-radius:10px;border:0}"
          + "button{font-size:24px;padding:14px 24px;border-radius:10px;border:0;background:#2a6;color:#fff}"
          + "pre{background:#000;color:#8f8;padding:12px;font-size:15px;white-space:pre-wrap;word-break:break-all}"
          + ".ok{color:#7f7}.bad{color:#f77}"
          + "video{width:100%;max-height:80vh;background:#000}";

    static String wrap(String title, String body) {
        return "<!DOCTYPE html><html><head><meta charset='utf-8'>"
             + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
             + "<title>" + Entities.escape(title) + "</title><style>" + CSS + "</style></head><body>"
             + body + "</body></html>";
    }

    private static String tile(String url, String name, String note) {
        return "<a class='tile' href='" + PageRewriter.page(url) + "'>" + name
             + "<small>" + note + "</small></a>";
    }

    public static String start(boolean keepCss) {
        StringBuilder b = new StringBuilder();
        b.append("<h1>\u26A1 Go Browser Turbo</h1>");
        b.append("<form action='/go' method='get'><input type='text' name='q' "
               + "placeholder='Adresse oder Suchbegriff'><button>Los</button></form>");
        b.append("<div class='grid'><a class='tile' style='background:#e0245e;width:460px' href='/tube'>"
               + "\uD83D\uDD25 Go Tube<small style='color:#fdd'>Videoportale · Suche über alle · Player</small></a></div>");
        b.append("<h2>Testseiten</h2><div class='grid'>")
         .append(tile("https://html.duckduckgo.com/html/", "DuckDuckGo", "Suche ohne JS"))
         .append(tile("https://de.m.wikipedia.org/", "Wikipedia", "mobil"))
         .append(tile("https://old.reddit.com/", "Reddit", "old.reddit"))
         .append(tile("https://www.tagesschau.de/", "Tagesschau", "News"))
         .append(tile("https://www.heise.de/", "heise", "Tech-News"))
         .append(tile("https://github.com/", "GitHub", "Code"))
         .append(tile("https://news.ycombinator.com/", "Hacker News", "simpel"))
         .append("</div>");
        b.append("<h2>Werkzeuge</h2><div class='grid'>")
         .append("<a class='tile' href='/tls'>\uD83D\uDD12 TLS-Test<small>Kann der Proxy TLS 1.3?</small></a>")
         .append("<a class='tile' href='/log'>\uD83D\uDCDC Proxy-Log<small>Fehlersuche</small></a>")
         .append("</div>");
        b.append("<p style='color:#9aa;font-size:17px;margin-top:30px'>Modus: ")
         .append(keepCss ? "Turbo (Seiten-Design bleibt, ohne JavaScript)" : "Lesemodus (nur Text, Bilder, Videos)")
         .append(" · <a href='/mode?m=turbo&back=/'>Turbo</a> | <a href='/mode?m=lite&back=/'>Lesemodus</a>"
               + " · Alle Seiten laufen über den lokalen Proxy 127.0.0.1:8080 auf der Brille mit modernem TLS.</p>");
        return wrap("Go Browser Turbo", b.toString());
    }

    public static String error(String url, Throwable t) {
        String msg = Network.explain(t);
        String hint = Network.banner();   // Hotspot-Anmeldung / offline – sonst leer
        return wrap("Fehler", "<h1 class='bad'>Seite konnte nicht geladen werden</h1>"
                + "<p>" + Entities.escape(url) + "</p><pre>" + Entities.escape(msg) + "</pre>"
                + "<p>" + hint + "</p><p><a href='" + PageRewriter.page(url) + "'>Nochmal versuchen</a> · "
                + "<a href='/'>Startseite</a></p>");
    }

    public static String httpError(String url, int code, String bodySnippet) {
        String hint = (code == 403 || code == 503)
                ? "Die Seite blockiert vermutlich automatisierte Zugriffe (Cloudflare/Bot-Schutz). "
                  + "Das kann auch der Proxy nicht immer umgehen."
                : "";
        return wrap("HTTP " + code, "<h1 class='bad'>Server antwortet mit HTTP " + code + "</h1>"
                + "<p>" + Entities.escape(url) + "</p><p>" + hint + "</p>"
                + "<pre>" + Entities.escape(bodySnippet) + "</pre><p><a href='/'>Startseite</a></p>");
    }

    public static String player(String videoUrl, String ref, String label) {
        String src = PageRewriter.raw(videoUrl, ref);
        return wrap("Video", "<p><a href='" + (ref != null ? PageRewriter.page(ref) : "/")
                + "'>\u2190 Zurück zur Seite</a></p>"
                + "<video controls autoplay playsinline src='" + src + "'></video>"
                + "<p>" + Entities.escape(label == null ? "" : label) + " · Vollbild über den Knopf im Player</p>"
                + "<p style='font-size:16px;color:#9aa'>Direkte URL: <a href='" + src + "'>"
                + Entities.escape(PageRewriter.shortHost(videoUrl)) + "</a></p>");
    }

    public static String log(String dump) {
        return wrap("Proxy-Log", "<h1>Proxy-Log</h1><p><a href='/'>Startseite</a> · "
                + "<a href='/log'>Aktualisieren</a></p><pre>" + Entities.escape(dump) + "</pre>");
    }

    public static String tls(String providerInfo, String result, boolean ok) {
        return wrap("TLS-Test", "<h1>\uD83D\uDD12 TLS-Test</h1>"
                + "<p>Sicherheits-Provider: <b>" + Entities.escape(providerInfo) + "</b></p>"
                + "<p class='" + (ok ? "ok" : "bad") + "'>" + (ok ? "\u2714 " : "\u2718 ")
                + Entities.escape(result) + "</p>" + (ok ? "" : Network.banner())
                + "<p style='color:#9aa;font-size:17px'>Zum Vergleich: der eingebaute Browser der Go "
                + "(Chromium 61) kann nur TLS 1.2.</p><p><a href='/'>Startseite</a></p>");
    }
}
