package de.gobrowser.lite;

import org.jsoup.nodes.Entities;

/** Kleine lokale Seiten: Rahmen (404 usw.) und das Log. */
public final class Pages {
    private Pages() {}

    private static final String CSS =
            "body{background:#14161a;color:#eee;font:18px/1.5 sans-serif;margin:0;padding:20px}"
          + "h1{font-size:26px;margin:6px 0 16px}a{color:#7cf}"
          + "pre{background:#000;color:#8f8;padding:12px;font-size:14px;white-space:pre-wrap;word-break:break-all}";

    static String wrap(String title, String body) {
        return "<!DOCTYPE html><html><head><meta charset='utf-8'>"
             + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
             + "<title>" + Entities.escape(title) + "</title><style>" + CSS + "</style></head><body>"
             + body + "</body></html>";
    }

    public static String log(String dump) {
        return wrap("GoTube Log", "<h1>GoTube Log</h1><p><a href='/tube'>GoTube</a> &middot; "
                + "<a href='/log'>Aktualisieren</a></p><pre>" + Entities.escape(dump) + "</pre>");
    }
}
