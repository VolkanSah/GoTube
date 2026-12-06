package de.gobrowser.lite;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Die generische Portal-Engine.
 *   list()  -> Vorschau-Kacheln (Titel, Bild, Dauer, HD/VR) aus jeder Listen-/Such-/Tag-Seite
 *   video() -> Titel, Poster, alle Videoqualitaeten, Tags, VR-Erkennung, aehnliche Videos
 * Die Vorlage liefert nur: wie Video-Links aussehen + wo die Videodateien stehen.
 */
public final class TubeEngine {

    public static final class Item {
        public String url, title = "", thumb, duration = "";
        public boolean hd, vr;
    }

    public static final class Source {
        public final String url, label;
        public final int height;
        public final boolean hls;
        Source(String url, String label, int height, boolean hls) {
            this.url = url; this.label = label; this.height = height; this.hls = hls;
        }
    }

    public static final class VideoInfo {
        public String pageUrl, title = "", poster, error;
        public boolean vr;
        public final List<Source> sources = new ArrayList<>();
        public final List<String[]> tags = new ArrayList<>();   // {slug, Anzeigename}
        public final List<Item> related = new ArrayList<>();
        long created = System.currentTimeMillis();
    }

    public static final class ListResult {
        public String url, error;
        public final List<Item> items = new ArrayList<>();
        long created = System.currentTimeMillis();
        boolean fromCache;
    }

    static final String UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/131.0.0.0 Mobile Safari/537.36";

    private static final Pattern HEIGHT = Pattern.compile("(?<![\\d])(2160|1920|1440|1080|720|540|480|360|240|144)[pP]?(?![\\d])");
    private static final Pattern DURATION = Pattern.compile(
            "(?<![\\d:])(\\d{1,2}:\\d{2}(?::\\d{2})?)(?![\\d:])|(\\d{1,3})\\s?(min|Min)\\b");
    private static final Pattern VR = Pattern.compile(
            "(?i)(\\bVR\\b|\\bVR180\\b|\\bVR360\\b|\\b180\\s?°|\\b360\\s?°|\\b180x180\\b|\\b3D\\s*SBS\\b|\\bSBS\\b|virtual[-\\s]reality|\\boculus\\b|\\bquest\\b|\\bgearvr\\b)");
    private static final Pattern VR_URL = Pattern.compile(
            "(?i)(/vr(?:/|-porn|-videos|\\?|$)|/tags?/vr(?:/|-|$)|/porntags/[^/?#]*vr|[?&]format=vr\\b)");
    private static final Pattern TAG_HREF = Pattern.compile(
            "(?i)/(?:porntags|tags?)/([a-z0-9][a-z0-9_\\-]{1,40})(?:/|\\?|$)");
    private static final String[] THUMB_ATTRS = {"data-src", "data-original", "data-thumb_url", "data-mediumthumb",
            "data-thumb", "data-lazy-src", "data-poster", "src", "data-sfwthumb", "data-image"};

    private final OkHttpClient http;
    private final Map<String, VideoInfo> videoCache = lru(60);
    private final Map<String, ListResult> listCache = lru(40);

    public TubeEngine(OkHttpClient http) { this.http = http; }

    private static <V> Map<String, V> lru(final int max) {
        return Collections.synchronizedMap(new LinkedHashMap<String, V>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, V> e) { return size() > max; }
        });
    }

    public static boolean isVrText(String s) {
        return s != null && VR.matcher(s).find();
    }

    // ------------------------------------------------------------------ Laden
    static final class Page { String url, html; int code; }

    Page fetch(String url, String referer) throws IOException {
        Request.Builder rb = new Request.Builder().url(url)
                .header("User-Agent", UA)
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.8");
        if (referer != null) rb.header("Referer", referer);
        ProxyServer.requirePublic(url);
        try (Response r = http.newCall(rb.build()).execute()) {
            ProxyServer.requirePublic(r.request().url().toString());
            Page p = new Page();
            p.code = r.code();
            p.url = r.request().url().toString();
            ResponseBody b = r.body();
            if (b == null) { p.html = ""; return p; }
            byte[] bytes = b.bytes();
            Charset cs = b.contentType() != null ? b.contentType().charset(null) : null;
            p.html = new String(bytes, cs != null ? cs : Charset.forName("UTF-8"));
            return p;
        }
    }

    static boolean isChallenge(String html) {
        return html.contains("cf-chl") || html.contains("challenge-platform") || html.contains("Just a moment...");
    }

    // ------------------------------------------------------------------ Listen
    public ListResult list(SiteTemplate t, String url) {
        return list(t, url, false);
    }

    public ListResult list(SiteTemplate t, String url, boolean vrOnly) {
        return list(t, url, vrOnly, false);
    }

    /** Listen werden bis zu 12 h gemerkt (Speicher + Platte, ueberlebt App-Neustart). refresh=true laedt neu. */
    static final long LIST_TTL_MS = 12L * 3600L * 1000L;
    /** Ordner fuer den Platten-Cache (ProxyBoot setzt ihn; null = nur Speicher, z.B. im PC-Test). */
    static volatile File cacheDir;

    public ListResult list(SiteTemplate t, String url, boolean vrOnly, boolean refresh) {
        String key = (vrOnly ? "VR|" : "") + url;
        long now = System.currentTimeMillis();
        if (!refresh) {
            ListResult cached = listCache.get(key);
            if (cached != null && now - cached.created < LIST_TTL_MS) { cached.fromCache = true; return cached; }
            ListResult disk = readDisk(key);
            if (disk != null && now - disk.created < LIST_TTL_MS) {
                disk.fromCache = true;
                listCache.put(key, disk);
                return disk;
            }
        }
        ListResult res = new ListResult();
        res.url = url;
        try {
            Page p = fetch(url, null);
            if (isChallenge(p.html)) {
                res.error = "Das Portal verlangt eine Browser-Prüfung (Cloudflare) – kann der Proxy leider nicht lösen.";
                return res;
            }
            Document doc = Jsoup.parse(p.html, p.url);
            boolean dedicatedVrPage = VR_URL.matcher(p.url).find();
            List<Item> all = items(t, doc, p.html, null, 120);
            if (dedicatedVrPage) {
                for (Item it : all) it.vr = true;
            } else if (vrOnly) {
                // Auf allgemeinen Suchseiten echte VR-Treffer nach oben ziehen
                List<Item> vrFirst = new ArrayList<>(), rest = new ArrayList<>();
                for (Item it : all) {
                    if (it.vr) vrFirst.add(it);
                    else rest.add(it);
                }
                all = new ArrayList<>(vrFirst.size() + rest.size());
                all.addAll(vrFirst);
                all.addAll(rest);
            }
            res.items.addAll(all);
            if (res.items.isEmpty()) res.error = p.code >= 400 ? "Portal antwortet mit HTTP " + p.code
                    : "Keine Videos gefunden – vielleicht hat das Portal sein Layout geändert.";
            ProxyLog.i("Liste " + t.id + ": " + res.items.size() + " Videos (" + p.url + ")");
        } catch (Exception e) {
            ProxyLog.e("Liste " + url, e);
            res.error = Network.explain(e);
        }
        if (res.error == null) { listCache.put(key, res); writeDisk(key, res); }
        return res;
    }

    // ---- Platten-Cache (JSON-Dateien, eine je Liste)
    private static File cacheFile(String key) {
        File d = cacheDir;
        if (d == null) return null;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest(key.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder("l-");
            for (int i = 0; i < 10; i++) b.append(String.format("%02x", h[i]));
            return new File(d, b.append(".json").toString());
        } catch (Exception e) { return null; }
    }

    private static void writeDisk(String key, ListResult r) {
        File f = cacheFile(key);
        if (f == null || r.items.isEmpty()) return;
        try {
            JSONObject o = new JSONObject();
            o.put("created", r.created);
            o.put("url", r.url);
            JSONArray a = new JSONArray();
            for (Item it : r.items) {
                JSONObject j = new JSONObject();
                j.put("u", it.url); j.put("t", it.title); j.put("th", it.thumb == null ? JSONObject.NULL : it.thumb);
                j.put("d", it.duration); j.put("hd", it.hd); j.put("vr", it.vr);
                a.put(j);
            }
            o.put("items", a);
            if (!f.getParentFile().isDirectory()) f.getParentFile().mkdirs();
            try (java.io.OutputStreamWriter w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8")) {
                w.write(o.toString());
            }
        } catch (Exception e) {
            ProxyLog.e("Cache schreiben", e);
        }
    }

    private static ListResult readDisk(String key) {
        File f = cacheFile(key);
        if (f == null || !f.isFile()) return null;
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
            }
            JSONObject o = new JSONObject(bo.toString("UTF-8"));
            ListResult r = new ListResult();
            r.created = o.getLong("created");
            r.url = o.optString("url", null);
            JSONArray a = o.getJSONArray("items");
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Item it = new Item();
                it.url = j.getString("u"); it.title = j.optString("t", "");
                it.thumb = j.isNull("th") ? null : j.optString("th", null);
                it.duration = j.optString("d", ""); it.hd = j.optBoolean("hd"); it.vr = j.optBoolean("vr");
                r.items.add(it);
            }
            return r.items.isEmpty() ? null : r;
        } catch (Exception e) {
            return null;
        }
    }

    public int cacheFiles() {
        File d = cacheDir;
        String[] n = d == null ? null : d.list();
        return n == null ? 0 : n.length;
    }

    public void clearCache() {
        listCache.clear();
        videoCache.clear();
        File d = cacheDir;
        File[] fs = d == null ? null : d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    /** Findet Video-Kacheln generisch: Link passt zur Vorlage -> umgebende "Karte" -> Bild, Titel, Dauer. */
    static List<Item> extractItems(SiteTemplate t, Document doc, String exclude, int max) {
        Map<String, Item> items = new LinkedHashMap<>();
        Map<Element, Integer> cardCache = new java.util.HashMap<>();
        for (Element a : doc.select("a[href]")) {
            String abs = stripFragment(a.absUrl("href"));
            if (abs.isEmpty() || !t.isVideoUrl(abs)) continue;
            if (exclude != null && sameVideo(abs, exclude)) continue;
            Item it = items.get(abs);
            if (it == null) {
                if (items.size() >= max) continue;
                it = new Item();
                it.url = abs;
                items.put(abs, it);
            }
            Element card = findCard(t, a, cardCache);
            fill(t, it, a, card);
        }
        List<Item> out = new ArrayList<>();
        for (Item it : items.values()) {
            if (it.title.isEmpty() && it.thumb == null) continue;   // reine Textlinks (Navigation)
            if (it.title.isEmpty()) it.title = slugTitle(it.url);
            if (VR.matcher(it.title).find() || VR_URL.matcher(it.url).find()) it.vr = true;
            out.add(it);
        }
        return out;
    }

    /** HTML-Kacheln + JSON-Listen der Vorlage zusammenfuehren. */
    static List<Item> items(SiteTemplate t, Document doc, String raw, String exclude, int max) {
        List<Item> html = extractItems(t, doc, exclude, max);
        if (t.jsonLists.isEmpty()) return html;
        Map<String, Item> merged = new LinkedHashMap<>();
        for (Item it : html) merged.put(it.url, it);
        for (SiteTemplate.JsonList jl : t.jsonLists) {
            try {
                String json = balancedJson(raw, jl.marker);
                if (json == null) continue;
                Object root = json.startsWith("[") ? new JSONArray(json) : new JSONObject(json);
                walkJson(root, jl, t, doc.location(), merged, exclude, max, 0);
            } catch (Exception e) {
                ProxyLog.e("JSON-Liste " + t.id, e);
            }
        }
        List<Item> out = new ArrayList<>();
        for (Item it : merged.values()) {
            if (it.title.isEmpty() && it.thumb == null) continue;
            if (it.title.isEmpty()) it.title = slugTitle(it.url);
            it.vr = it.vr || VR.matcher(it.title).find() || VR_URL.matcher(it.url).find();
            out.add(it);
        }
        return out;
    }

    private static void walkJson(Object node, SiteTemplate.JsonList jl, SiteTemplate t, String base,
                                 Map<String, Item> merged, String exclude, int max, int depth) {
        if (depth > 14) return;
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) walkJson(a.opt(i), jl, t, base, merged, exclude, max, depth + 1);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        Object u = o.opt(jl.url);
        if (u instanceof String) {
            String abs = PageRewriter.resolve(base, unescape((String) u));
            if (abs != null && t.isVideoUrl(abs) && (exclude == null || !sameVideo(abs, exclude))) {
                Item it = merged.get(abs);
                if (it == null && merged.size() < max) { it = new Item(); it.url = abs; merged.put(abs, it); }
                if (it != null) {
                    String title = org.jsoup.parser.Parser.unescapeEntities(o.optString(jl.title, ""), false).trim();
                    if (title.length() > it.title.length()) it.title = title;
                    if (it.thumb == null) {
                        String th = o.optString(jl.thumb, "");
                        if (th.startsWith("http") || th.startsWith("/")) it.thumb = fixThumb(t, PageRewriter.resolve(base, unescape(th)));
                    }
                    if (it.duration.isEmpty()) it.duration = formatDuration(o.opt(jl.duration));
                    if (o.optBoolean("isVR", false) || o.optBoolean("vr", false) || o.optBoolean("isVr", false)
                            || !o.optString("vrStereoType", "").isEmpty()) it.vr = true;
                    if (o.optBoolean("isHD", false) || o.optBoolean("isUHD", false)) it.hd = true;
                }
            }
        }
        java.util.Iterator<String> keys = o.keys();
        while (keys.hasNext()) {
            Object child = o.opt(keys.next());
            if (child instanceof JSONObject || child instanceof JSONArray) {
                walkJson(child, jl, t, base, merged, exclude, max, depth + 1);
            }
        }
    }

    static String formatDuration(Object d) {
        if (d == null) return "";
        String s = String.valueOf(d).trim();
        if (s.matches("\\d+")) {                       // Sekunden
            long sec = Long.parseLong(s);
            if (sec <= 0) return "";
            long h = sec / 3600, m = (sec % 3600) / 60, r = sec % 60;
            return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, r) : String.format(Locale.ROOT, "%d:%02d", m, r);
        }
        return s.replaceAll("\\s+", " ");
    }

    private static Element findCard(SiteTemplate t, Element a, Map<Element, Integer> cache) {
        Element card = a;
        Element p = a.parent();
        int depth = 0;
        while (p != null && depth < 7 && !"body".equals(p.tagName())) {
            Integer n = cache.get(p);
            if (n == null) { n = distinctVideoLinks(t, p); cache.put(p, n); }
            if (n > 1) break;
            card = p;
            p = p.parent();
            depth++;
        }
        return card;
    }

    private static int distinctVideoLinks(SiteTemplate t, Element el) {
        Set<String> seen = new HashSet<>();
        for (Element a : el.select("a[href]")) {
            String abs = stripFragment(a.absUrl("href"));
            if (t.isVideoUrl(abs)) {
                seen.add(abs);
                if (seen.size() > 1) return 2;
            }
        }
        return seen.size();
    }

    private static void fill(SiteTemplate t, Item it, Element a, Element card) {
        // Titel: title-Attribut > Linktext > alt-Text
        String cand = a.attr("title").trim();
        if (cand.isEmpty()) {
            Element sub = a.selectFirst("[title]");
            if (sub != null && !"img".equals(sub.tagName())) cand = sub.attr("title").trim();
        }
        if (cand.isEmpty()) cand = cleanTitle(a.text());
        if (betterTitle(cand, it.title)) it.title = cand;
        if (it.title.isEmpty()) {
            Element img = card.selectFirst("img[alt]");
            if (img != null && img.attr("alt").trim().length() > 3) it.title = img.attr("alt").trim();
        }
        // Bild
        if (it.thumb == null) {
            for (Element img : card.select("img")) {
                String s = pickThumb(t, img);
                if (s != null) { it.thumb = s; break; }
            }
        }
        // Dauer + HD + VR-Badge in der Karte
        if (it.duration.isEmpty()) {
            for (Element el : card.getAllElements()) {
                String own = el.ownText().trim();
                if (own.isEmpty() || own.length() > 12) continue;
                Matcher m = DURATION.matcher(own);
                if (m.find() && m.start() == 0) {
                    it.duration = m.group(1) != null ? m.group(1) : m.group(2) + " min";
                    break;
                }
            }
            if (it.duration.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Element el : card.getAllElements()) sb.append(el.ownText()).append(' ');
                Matcher m = DURATION.matcher(sb);
                if (m.find()) it.duration = m.group(1) != null ? m.group(1) : m.group(2) + " min";
            }
        }
        String ct = card.text();
        if (ct.contains("1080p") || ct.contains("1440p") || ct.contains("4K") || ct.contains("2160p")
                || ct.matches("(?s).*\\bHD\\b.*") || !card.select("[class*=hd]").isEmpty()) {
            it.hd = true;
        }
        if (VR.matcher(ct).find() || !card.select("[class*=vr-], [class*=-vr], [class*=is-vr], [data-vr]").isEmpty()) {
            it.vr = true;
        }
    }

    private static boolean betterTitle(String cand, String current) {
        if (cand == null || cand.length() < 4) return false;
        if (DURATION.matcher(cand).matches()) return false;
        return cand.length() > current.length();
    }

    private static String cleanTitle(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\s*\\d{1,2}:\\d{2}(:\\d{2})?\\s*$", "").replaceAll("\\s*\\d{1,3}\\s?[Mm]in\\s*$", "");
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    private static String pickThumb(SiteTemplate t, Element img) {
        String avif = null;
        for (String attr : THUMB_ATTRS) {
            String v = img.attr(attr).trim();
            if (v.isEmpty() || v.startsWith("data:") || v.endsWith(".gif") || v.contains("blank.")) continue;
            String abs = img.absUrl(attr);
            if (abs.isEmpty()) continue;
            if (abs.toLowerCase(Locale.ROOT).contains(".avif")) { if (avif == null) avif = abs; continue; }
            return fixThumb(t, abs);
        }
        String ss = img.hasAttr("data-srcset") ? img.attr("data-srcset") : img.attr("srcset");
        if (!ss.isEmpty()) {
            String first = ss.split(",")[0].trim().split("\\s+")[0];
            String abs = PageRewriter.resolve(img.baseUri(), first);
            if (abs != null && !abs.contains(".avif")) return fixThumb(t, abs);
        }
        if (avif != null) return fixThumb(t, avif);
        return null;
    }

    private static String fixThumb(SiteTemplate t, String url) {
        for (String[] r : t.thumbReplace) url = url.replace(r[0], r[1]);
        return url;
    }

    private static String stripFragment(String u) {
        int i = u.indexOf('#');
        return i >= 0 ? u.substring(0, i) : u;
    }

    private static boolean sameVideo(String a, String b) {
        return stripFragment(a).replaceAll("^https?://[^/]+", "")
                .equals(stripFragment(b).replaceAll("^https?://[^/]+", ""));
    }

    private static String slugTitle(String url) {
        String s = url.replaceAll("[?#].*$", "").replaceAll("/+$", "");
        s = s.substring(s.lastIndexOf('/') + 1).replace('_', ' ').replace('-', ' ');
        return s.isEmpty() ? url : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ Videoseite
    public VideoInfo video(SiteTemplate t, String url) {
        VideoInfo cached = videoCache.get(url);
        if (cached != null && System.currentTimeMillis() - cached.created < 20 * 60 * 1000) return cached;
        VideoInfo v = new VideoInfo();
        v.pageUrl = url;
        try {
            Page p = fetch(url, null);
            if (isChallenge(p.html)) {
                v.error = "Das Portal verlangt eine Browser-Prüfung (Cloudflare).";
                return v;
            }
            Document doc = Jsoup.parse(p.html, p.url);
            v.title = findTitle(t, doc);
            Element og = doc.selectFirst("meta[property=og:image]");
            if (og != null) v.poster = fixThumb(t, og.absUrl("content"));
            v.tags.addAll(findTags(t, doc));

            Map<String, Source> found = new LinkedHashMap<>();
            for (SiteTemplate.SourceRule r : t.sources) {
                try {
                    if ("regex".equals(r.type)) regexSources(r, p, found);
                    else if ("json".equals(r.type)) jsonSources(r, p, found);
                    else if ("custom".equals(r.type)) customSources(r, p, doc, found);
                } catch (Exception e) {
                    ProxyLog.e("Quelle " + r.type + " " + t.id, e);
                }
            }
            if (found.isEmpty()) {
                for (VideoExtractor.Video gv : VideoExtractor.extract(http, p.url, p.html, doc)) {
                    boolean hls = gv.url.toLowerCase(Locale.ROOT).contains(".m3u8");
                    found.put(gv.url, new Source(gv.url, gv.label, gv.height, hls));
                }
            }
            expandHls(found, p.url);
            for (Source s : found.values()) {
                String low = s.url.toLowerCase(Locale.ROOT);
                if (low.contains("av1") || low.contains(".webm")) continue;  // kann die Go nicht
                v.sources.add(s);
            }
            sortSources(v.sources);
            v.related.addAll(items(t, doc, p.html, url, 24));

            // VR erkennen ueber Titel, URL, Seiten-Tags und hohe VR-Aufloesungen (z.B. 1920p)
            v.vr = VR.matcher(v.title).find() || VR_URL.matcher(p.url).find();
            if (!v.vr) {
                for (String[] tg : v.tags) {
                    if (VR.matcher(tg[0].replace('-', ' ')).find() || VR.matcher(tg[1]).find()) {
                        v.vr = true;
                        break;
                    }
                }
            }
            if (!v.vr) {
                Element kw = doc.selectFirst("meta[name=keywords]");
                if (kw != null && VR.matcher(kw.attr("content")).find()) v.vr = true;
            }
            if (!v.vr && p.html.contains("\"isVR\":true")) v.vr = true;

            if (v.sources.isEmpty()) v.error = p.code >= 400 ? "Portal antwortet mit HTTP " + p.code
                    : "Keine abspielbare Videodatei gefunden.";
            ProxyLog.i("Video " + t.id + ": " + v.sources.size() + " Quellen, " + v.tags.size() + " Tags, "
                    + v.related.size() + " ähnliche" + (v.vr ? " [VR]" : "") + " – " + v.title);
        } catch (Exception e) {
            ProxyLog.e("Video " + url, e);
            v.error = Network.explain(e);
        }
        if (v.error == null) videoCache.put(url, v);
        return v;
    }

    /** Extrahiert anklickbare Tags der Videoseite (aus Tag-Links und Keywords, ohne Menue-Links). */
    private static List<String[]> findTags(SiteTemplate t, Document doc) {
        Map<String, String> map = new LinkedHashMap<>();
        for (Element a : doc.select("a[href]")) {
            if (inChrome(a)) continue;
            String href = a.attr("href");
            Matcher m = TAG_HREF.matcher(href);
            if (!m.find()) continue;
            String slug = m.group(1).toLowerCase(Locale.ROOT);
            if (slug.length() < 2 || map.containsKey(slug)) continue;
            String label = a.text().replaceAll("(?i)^#\\s*", "").replaceAll("\\s*\\(\\d+[kKmM]?\\)\\s*$", "").trim();
            if (label.isEmpty() || label.length() > 36) label = SiteTemplate.prettyName(slug);
            map.put(slug, label);
            if (map.size() >= 20) break;
        }
        if (map.size() < 4) {
            Element kw = doc.selectFirst("meta[name=keywords]");
            if (kw != null) {
                String portal = t.id.toLowerCase(Locale.ROOT);
                for (String raw : kw.attr("content").split(",")) {
                    String label = raw.trim();
                    String slug = label.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
                    if (slug.length() < 2 || slug.length() > 32 || map.containsKey(slug)) continue;
                    if (slug.equals("porn") || slug.equals("free") || slug.equals("free-porn")
                            || slug.equals("sex") || slug.equals("video") || slug.equals("videos")
                            || slug.contains(portal)) continue;
                    map.put(slug, label);
                    if (map.size() >= 18) break;
                }
            }
        }
        List<String[]> out = new ArrayList<>();
        // VR-Tags zuerst zeigen, damit man sofort nach VR-Untertags filtern kann
        for (Map.Entry<String, String> en : map.entrySet()) {
            if (VR.matcher(en.getKey().replace('-', ' ')).find() || VR.matcher(en.getValue()).find()) {
                out.add(new String[]{en.getKey(), en.getValue()});
            }
        }
        for (Map.Entry<String, String> en : map.entrySet()) {
            if (!(VR.matcher(en.getKey().replace('-', ' ')).find() || VR.matcher(en.getValue()).find())) {
                out.add(new String[]{en.getKey(), en.getValue()});
            }
        }
        return out;
    }

    private static boolean inChrome(Element el) {
        for (Element p = el.parent(); p != null; p = p.parent()) {
            String tag = p.tagName();
            if ("header".equals(tag) || "nav".equals(tag) || "footer".equals(tag)) return true;
        }
        return false;
    }

    private static String findTitle(SiteTemplate t, Document doc) {
        List<String> sel = new ArrayList<>(t.title);
        sel.add("meta[property=og:title]@content");
        sel.add("meta[name=twitter:title]@content");
        sel.add("h1");
        sel.add("title");
        for (String s : sel) {
            String css = s, attr = null;
            int at = s.lastIndexOf('@');
            if (at > 0) { css = s.substring(0, at); attr = s.substring(at + 1); }
            Element el = doc.selectFirst(css);
            if (el == null) continue;
            String v = (attr != null ? el.attr(attr) : el.text()).trim();
            if (v.length() < 2) continue;
            String n = t.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            Matcher m = Pattern.compile("^(.*?)\\s*[-|–]\\s*([^-|–]*)$").matcher(v);
            if (m.matches() && m.group(2).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(n)) {
                v = m.group(1).trim();
            }
            return v;
        }
        return "";
    }

    static String unescape(String s) {
        return s.replace("\\/", "/").replace("\\u0026", "&").replace("\\u002F", "/").replace("&amp;", "&");
    }

    private static int heightOf(String s) {
        if (s == null) return 0;
        Matcher m = HEIGHT.matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private void add(Map<String, Source> map, String url, String label, int height, boolean hls, String base) {
        if (url == null || url.isEmpty()) return;
        String abs = PageRewriter.resolve(base, unescape(url));
        if (abs == null || map.containsKey(abs)) return;
        if (!hls) hls = abs.toLowerCase(Locale.ROOT).contains(".m3u8");
        if (height <= 0 && !hls) height = heightOf(abs);
        String lab = height > 0 ? height + "p " + (hls ? "HLS" : "MP4") : (label != null ? label : (hls ? "HLS" : "MP4"));
        map.put(abs, new Source(abs, lab, height, hls));
    }

    private void regexSources(SiteTemplate.SourceRule r, Page p, Map<String, Source> map) {
        String html = unescape(p.html);
        Matcher m = r.compiled.matcher(html);
        int n = 0;
        while (m.find() && (r.max <= 0 || n++ < r.max)) {
            String u = m.groupCount() >= 1 && m.group(1) != null ? m.group(1) : m.group();
            String q = m.groupCount() >= 2 ? m.group(2) : null;
            int h = 0;
            if (q != null) {
                Matcher hm = HEIGHT.matcher(q);
                if (hm.find()) h = Integer.parseInt(hm.group(1));
            }
            String label = q == null ? r.label : (r.label != null ? q + " " + r.label : q);
            add(map, u, label, h, r.hls, p.url);
        }
    }

    private void jsonSources(SiteTemplate.SourceRule r, Page p, Map<String, Source> map) throws Exception {
        String raw = balancedJson(p.html, r.marker);
        if (raw == null) return;
        JSONArray arr = raw.startsWith("[") ? new JSONArray(raw) : new JSONArray().put(new JSONObject(raw));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString(r.urlField, "");
            String fmt = o.optString(r.formatField, "");
            if (url.isEmpty() || r.skipFormats.contains(fmt)) continue;
            if (o.optBoolean("remote", false) || r.remoteFormats.contains(fmt)) {
                if (!r.remoteFormats.isEmpty() && !r.remoteFormats.contains(fmt)) continue;
                String remote = PageRewriter.resolve(p.url, unescape(url));
                if (remote == null) continue;
                Page rp = fetch(remote, p.url);
                String body = rp.html.trim();
                if (!body.startsWith("[")) continue;
                JSONArray ra = new JSONArray(body);
                for (int k = 0; k < ra.length(); k++) {
                    JSONObject ro = ra.optJSONObject(k);
                    if (ro == null) continue;
                    String rf = ro.optString(r.formatField, fmt);
                    add(map, ro.optString(r.urlField, ""), rf.toUpperCase(Locale.ROOT),
                            heightOf(ro.optString(r.qualityField, "")), "hls".equals(rf), p.url);
                }
                continue;
            }
            Object q = o.opt(r.qualityField);
            int h = q instanceof String || q instanceof Number ? heightOf(String.valueOf(q)) : 0;
            add(map, url, fmt.toUpperCase(Locale.ROOT), h, "hls".equalsIgnoreCase(fmt), p.url);
        }
    }

    private void customSources(SiteTemplate.SourceRule r, Page p, Document doc, Map<String, Source> map) {
        if ("eporner".equals(r.name)) {
            for (VideoExtractor.Video v : VideoExtractor.eporner(http, p.url, p.html)) {
                map.put(v.url, new Source(v.url, v.label, v.height, false));
            }
        }
    }

    static String balancedJson(String h, String marker) {
        int i = h.indexOf(marker);
        if (i < 0) return null;
        int a = h.indexOf('[', i + marker.length()), b = h.indexOf('{', i + marker.length());
        int start = a < 0 ? b : (b < 0 ? a : Math.min(a, b));
        if (start < 0 || start - i - marker.length() > 20) return null;
        int depth = 0;
        boolean inStr = false, esc = false;
        for (int k = start; k < h.length(); k++) {
            char c = h.charAt(k);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
            } else if (c == '"') inStr = true;
            else if (c == '[' || c == '{') depth++;
            else if (c == ']' || c == '}') {
                if (--depth == 0) return h.substring(start, k + 1);
            }
        }
        return null;
    }

    private void expandHls(Map<String, Source> map, String referer) {
        int fetched = 0;
        for (Source s : new ArrayList<>(map.values())) {
            if (!s.hls || s.height > 0 || fetched >= 2) continue;
            fetched++;
            try {
                Page m3u = fetch(s.url, referer);
                if (!m3u.html.contains("#EXT-X-STREAM-INF")) continue;
                String[] lines = m3u.html.split("\n");
                for (int i = 0; i < lines.length - 1; i++) {
                    String l = lines[i].trim();
                    if (!l.startsWith("#EXT-X-STREAM-INF")) continue;
                    String next = lines[i + 1].trim();
                    if (next.isEmpty() || next.startsWith("#")) continue;
                    int h = 0;
                    Matcher rm = Pattern.compile("RESOLUTION=\\d+x(\\d+)").matcher(l);
                    if (rm.find()) h = Integer.parseInt(rm.group(1));
                    if (h == 0) h = heightOf(l);
                    if (l.toLowerCase(Locale.ROOT).contains("av01")) continue;
                    String abs = PageRewriter.resolve(m3u.url, next);
                    if (abs != null && !map.containsKey(abs)) {
                        map.put(abs, new Source(abs, (h > 0 ? h + "p " : "") + "HLS", h, true));
                    }
                }
                map.remove(s.url);
                map.put(s.url, new Source(s.url, "Auto (HLS)", 0, true));
            } catch (Exception e) {
                ProxyLog.e("HLS-Master", e);
            }
        }
    }

    private static void sortSources(List<Source> list) {
        Collections.sort(list, (a, b) -> {
            if (a.height != b.height) return Integer.compare(b.height, a.height);
            return Boolean.compare(a.hls, b.hls);   // MP4 vor HLS
        });
    }

    /**
     * Beste Quelle fuer die Go: MP4 bevorzugt (spielt ueberall), max. maxHeight (1080p fuer 2D, 2160p fuer VR).
     * HLS nur, wenn es keine brauchbare MP4 gibt.
     */
    /** Sicht nach den App-Einstellungen: Format (mp4/both/hls), Mindestaufloesung, Duplikate raus. Original bleibt unveraendert. */
    static final int[] BUCKETS = {144, 240, 360, 480, 720, 1080, 1440, 2160};

    /** Aufloesung auf die naechste Stufe oben runden (406 -> 480, 1088 -> 1080). */
    static int bucket(int h) {
        for (int b : BUCKETS) if (h <= b) return b;
        return 2160;
    }

    public static VideoInfo filtered(VideoInfo v) {
        String fmt = Prefs.fmt();
        Set<Integer> hide = Prefs.qHidden();
        boolean anyMp4 = false;
        for (Source s : v.sources) if (!s.hls) anyMp4 = true;
        List<Source> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Source s : v.sources) {
            if (s.hls && "mp4".equals(fmt) && anyMp4) continue;
            if (s.height > 0 && hide.contains(bucket(s.height))) continue;
            if (!seen.add((s.hls ? "h" : "m") + s.height + "|" + s.label)) continue;
            out.add(s);
        }
        if (out.isEmpty() && !v.sources.isEmpty()) out.add(v.sources.get(0));   // nie alles wegfiltern
        VideoInfo c = new VideoInfo();
        c.pageUrl = v.pageUrl; c.title = v.title; c.poster = v.poster; c.error = v.error; c.vr = v.vr;
        c.sources.addAll(out); c.tags.addAll(v.tags); c.related.addAll(v.related); c.created = v.created;
        return c;
    }

    public static Source pickDefault(List<Source> list, int maxHeight) {
        // Die Go kann HLS nicht: MP4 gewinnt IMMER (beste bis maxHeight, sonst die kleinste darueber),
        // HLS nur, wenn ueberhaupt keine MP4 existiert.
        Source mp4 = null, mp4Over = null, hls = null;
        for (Source s : list) {
            if (!s.hls) {
                if (s.height <= maxHeight) { if (mp4 == null || s.height > mp4.height) mp4 = s; }
                else if (mp4Over == null || s.height < mp4Over.height) mp4Over = s;
            } else if (s.height <= maxHeight && (hls == null || s.height > hls.height)) hls = s;
        }
        if (hls != null && "hls".equals(Prefs.fmt())) return hls;
        if (mp4 != null) return mp4;
        if (mp4Over != null) return mp4Over;
        if (hls != null) return hls;
        return list.isEmpty() ? null : list.get(0);
    }
}
