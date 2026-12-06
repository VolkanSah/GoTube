package de.gobrowser.lite;

import org.json.JSONObject;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Findet abspielbare Video-URLs (MP4/H.264, HLS) in einer Seite,
 * damit der Proxy sie als simples <video>-Tag ausliefern kann.
 * Chromium 61 auf der Go kann MP4/H.264 nativ – aber keine modernen JS-Player.
 */
public final class VideoExtractor {

    public static final class Video {
        public final String url;
        public final String label;
        public final int height;
        Video(String url, String label, int height) {
            this.url = url; this.label = label; this.height = height;
        }
    }

    private static final Pattern MEDIA_URL = Pattern.compile(
            "https?://[^\\s\"'<>\\\\]+?\\.(?:mp4|m3u8)(?:\\?[^\\s\"'<>\\\\]*)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HEIGHT = Pattern.compile("(\\d{3,4})[pP]");

    private static final Pattern EP_ID = Pattern.compile(
            "eporner\\.com/(?:video-|hd-porn/|embed/)([A-Za-z0-9]+)");
    private static final Pattern EP_HASH = Pattern.compile(
            "hash\\s*[:=]\\s*[\"']([0-9a-f]{32})");

    private VideoExtractor() {}

    /** Hauptfunktion: rawHtml = Original-HTML (inkl. Scripts), doc = geparstes Dokument. */
    public static List<Video> extract(OkHttpClient http, String pageUrl, String rawHtml, Document doc) {
        // 1) Seitenspezifisch (zuverlaessigste Variante)
        if (pageUrl.contains("eporner.com")) {
            List<Video> ep = eporner(http, pageUrl, rawHtml);
            if (!ep.isEmpty()) return ep;
        }

        Map<String, Video> found = new LinkedHashMap<>();
        boolean isVideoPage = false;

        // 2) Strukturierte Angaben: og:video, <video>, <source>, JSON-LD contentUrl
        for (Element m : doc.select("meta[property~=og:video(:url|:secure_url)?], meta[itemprop=contentUrl]")) {
            add(found, m.absUrl("content"));
            isVideoPage = true;
        }
        Element ogType = doc.selectFirst("meta[property=og:type]");
        if (ogType != null && ogType.attr("content").startsWith("video")) isVideoPage = true;

        for (Element v : doc.select("video[src], video source[src], source[type*=video][src], source[type*=mpegurl][src]")) {
            add(found, v.absUrl("src"));
            isVideoPage = true;
        }

        // 3) Regex durch das Roh-HTML (findet URLs in Player-Konfigs in Scripts)
        String unescaped = rawHtml.replace("\\/", "/").replace("\\u002F", "/").replace("&amp;", "&");
        Matcher m = MEDIA_URL.matcher(unescaped);
        List<String> regexHits = new ArrayList<>();
        while (m.find() && regexHits.size() < 40) {
            String u = m.group();
            String low = u.toLowerCase();
            // Hover-Vorschauclips auf Listen-Seiten ignorieren
            if (low.contains("preview") || low.contains("thumb") || low.contains("teaser")) continue;
            if (!regexHits.contains(u)) regexHits.add(u);
        }
        // Auf Uebersichtsseiten gibt es oft dutzende Clips -> nur wenige Treffer akzeptieren
        if (isVideoPage || regexHits.size() <= 6) {
            for (String u : regexHits) add(found, u);
        }

        List<Video> list = new ArrayList<>(found.values());
        sortBest(list);
        return list;
    }

    private static void add(Map<String, Video> map, String url) {
        if (url == null || url.isEmpty() || !url.startsWith("http")) return;
        if (map.containsKey(url)) return;
        int h = 0;
        Matcher hm = HEIGHT.matcher(url);
        if (hm.find()) { try { h = Integer.parseInt(hm.group(1)); } catch (NumberFormatException ignored) {} }
        String kind = url.toLowerCase().contains(".m3u8") ? "HLS" : "MP4";
        map.put(url, new Video(url, (h > 0 ? h + "p " : "") + kind, h));
    }

    /** eporner: Hash aus der Seite -> /xhr/video/ID -> JSON mit MP4-Quellen (Logik wie yt-dlp). */
    static List<Video> eporner(OkHttpClient http, String pageUrl, String rawHtml) {
        List<Video> out = new ArrayList<>();
        try {
            Matcher idm = EP_ID.matcher(pageUrl);
            Matcher hm = EP_HASH.matcher(rawHtml);
            if (!idm.find() || !hm.find()) return out;
            String id = idm.group(1);
            String hash = hm.group(1);
            StringBuilder calc = new StringBuilder();
            for (int i = 0; i < 32; i += 8) {
                calc.append(Long.toString(Long.parseLong(hash.substring(i, i + 8), 16), 36));
            }
            String api = "https://www.eporner.com/xhr/video/" + id + "?hash=" + calc
                    + "&device=generic&domain=www.eporner.com&fallback=false";
            Request req = new Request.Builder().url(api)
                    .header("Referer", pageUrl)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build();
            ProxyServer.requirePublic(api);
            try (Response r = http.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) {
                    ProxyLog.i("eporner API HTTP " + r.code());
                    return out;
                }
                JSONObject j = new JSONObject(r.body().string());
                if (!j.optBoolean("available", true)) {
                    ProxyLog.i("eporner: nicht verfuegbar: " + j.optString("message"));
                    return out;
                }
                JSONObject sources = j.optJSONObject("sources");
                JSONObject mp4 = sources != null ? sources.optJSONObject("mp4") : null;
                if (mp4 != null) {
                    Iterator<String> keys = mp4.keys();
                    while (keys.hasNext()) {
                        String q = keys.next();
                        JSONObject f = mp4.optJSONObject(q);
                        if (f == null) continue;
                        String src = f.optString("src", "");
                        if (!src.startsWith("http")) continue;
                        int h = 0;
                        Matcher qm = HEIGHT.matcher(q);
                        if (qm.find()) h = Integer.parseInt(qm.group(1));
                        out.add(new Video(src, q + " (MP4)", h));
                    }
                }
                // AV1 bewusst ignoriert: kann Chromium 61 / Snapdragon 821 nicht dekodieren
            }
            sortBest(out);
            ProxyLog.i("eporner: " + out.size() + " MP4-Qualitaeten gefunden");
        } catch (Exception e) {
            ProxyLog.e("eporner-Extraktor", e);
        }
        return out;
    }

    private static void sortBest(List<Video> list) {
        Collections.sort(list, (a, b) -> Integer.compare(b.height, a.height));
    }

    /** Standard-Qualitaet fuer die Go: hoechste <= 1080p (4K H.264 ueberfordert den Decoder). */
    public static Video pickDefault(List<Video> list) {
        for (Video v : list) if (v.height > 0 && v.height <= 1080 && !v.url.contains(".m3u8")) return v;
        for (Video v : list) if (!v.url.contains(".m3u8")) return v;
        return list.isEmpty() ? null : list.get(0);
    }
}
