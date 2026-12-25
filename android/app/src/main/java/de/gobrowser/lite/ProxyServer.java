package de.gobrowser.lite;

import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Der lokale Turbo-Proxy. Laeuft auf 127.0.0.1:8080 direkt auf der Brille.
 * Reines Java (kein Android-Code) -> auch am PC testbar.
 *
 * Routen:
 *   /                 Startseite
 *   /p?url=...        Seite laden + vereinfachen   (Alias: /fetch?url=...)
 *   /r?url=...&ref=   Datei/Bild/Video durchreichen (mit Range = Spulen im Video)
 *   /watch?url=...    Video-Player-Seite
 *   /form?...         GET-Formulare (z.B. Suche)
 *   /post?url=...     POST-Formulare
 *   /go?q=...         Adresse oder Suchbegriff
 *   /tls              TLS-Test     /log   Log
 */
public final class ProxyServer {

    public static final int PORT = 8080;
    public static volatile boolean keepCss = true;     // Turbo vs. Lesemodus
    public static volatile String providerInfo = "unbekannt";
    public static volatile Runnable onQuit;            // Beenden-Hook fuer Android-Activity/Service

    private static final String UA_MOBILE =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) "
          + "Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int MAX_HTML = 8 * 1024 * 1024;

    private static ProxyServer instance;

    private final OkHttpClient http;
    private final TubeEngine tube;
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(
            4, 160, 30, TimeUnit.SECONDS, new SynchronousQueue<Runnable>(),
            new ThreadPoolExecutor.CallerRunsPolicy());
    private volatile ServerSocket server;

    private ProxyServer(OkHttpClient http) { this.http = http; this.tube = new TubeEngine(http); Network.init(http); }

    /** Idempotent: startet den Server genau einmal und wartet, bis der Port offen ist. */
    public static synchronized ProxyServer startOnce(OkHttpClient http) {
        if (instance == null) {
            instance = new ProxyServer(http);
            instance.start();
        }
        return instance;
    }

    /** Server komplett beenden: Port schliessen, alle Arbeits-Threads stoppen. Danach ist startOnce wieder moeglich. */
    public static synchronized void stopAll() {
        if (instance == null) return;
        try { if (instance.server != null) instance.server.close(); } catch (IOException ignored) {}
        instance.pool.shutdownNow();
        instance = null;
        ProxyLog.i("Server gestoppt (App geschlossen)");
    }

    public static synchronized boolean isRunning() {
        return instance != null && instance.server != null && !instance.server.isClosed();
    }

    private void start() {
        final CountDownLatch ready = new CountDownLatch(1);
        Thread t = new Thread(() -> {
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 64);
                server = ss;
                ProxyLog.i("Proxy laeuft auf 127.0.0.1:" + PORT + " (" + providerInfo + ")");
                ready.countDown();
                while (!ss.isClosed()) {
                    final Socket c = ss.accept();
                    pool.execute(() -> handle(c));
                }
            } catch (IOException e) {
                ProxyLog.e("Server", e);
            } finally {
                ready.countDown();
            }
        }, "GoProxy-Accept");
        t.setDaemon(true);
        t.start();
        try { ready.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    }

    // ------------------------------------------------------------------ HTTP-Server
    private static final class Req {
        String method, path, rawQuery = "", target, version;
        boolean absolute;                                    // "GET http://host/..." = Anfrage als System-Proxy
        final List<String> rawHeaders = new ArrayList<>();   // Original-Header (fuers unveraenderte Durchreichen)
        final Map<String, String> headers = new HashMap<>();
        final List<String[]> params = new ArrayList<>();
        byte[] body = new byte[0];
        String param(String k) {
            for (String[] p : params) if (p[0].equals(k)) return p[1];
            return null;
        }
    }

    private void handle(Socket client) {
        try {
            client.setSoTimeout(60000);
            InputStream in = new BufferedInputStream(client.getInputStream());
            OutputStream out = client.getOutputStream();
            Req r = parse(in);
            if (r == null) return;
            // Go Tube ist auch als System-/WLAN-Proxy neutral: Fremdes wird unveraendert durchgereicht
            if ("CONNECT".equals(r.method)) { Passthrough.tunnel(client, in, out, r.target, pool); return; }
            if (r.absolute) {
                java.net.URI u = null;
                try { u = java.net.URI.create(r.target); } catch (IllegalArgumentException ignored) {}
                int port = u == null ? -1 : (u.getPort() > 0 ? u.getPort() : 80);
                if (u == null || u.getHost() == null || !Passthrough.isSelf(u.getHost(), port)) {
                    Passthrough.forward(client, in, out, r.method, r.target, r.version, r.rawHeaders, r.body, pool);
                    return;
                }
            }
            route(r, out);
            out.flush();
        } catch (SocketException ignored) {
            // Browser hat Verbindung abgebrochen (z.B. beim Spulen) – normal
        } catch (Exception e) {
            ProxyLog.e("handle", e);
        } finally {
            try { client.close(); } catch (IOException ignored) {}
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 65536) throw new IOException("Zeile zu lang");
        }
        if (c == -1 && b.size() == 0) return null;
        return b.toString("ISO-8859-1");
    }

    private static Req parse(InputStream in) throws IOException {
        String line = readLine(in);
        if (line == null || line.isEmpty()) return null;
        String[] parts = line.split(" ");
        if (parts.length < 2) return null;
        Req r = new Req();
        r.method = parts[0].toUpperCase(Locale.ROOT);
        r.target = parts[1];
        r.version = parts.length > 2 ? parts[2] : "HTTP/1.1";
        String target = parts[1];
        if (target.regionMatches(true, 0, "http://", 0, 7) || target.regionMatches(true, 0, "https://", 0, 8)) {
            r.absolute = true;
            int slash = target.indexOf('/', target.indexOf("//") + 2);
            target = slash < 0 ? "/" : target.substring(slash);
        }
        int q = target.indexOf('?');
        r.path = q >= 0 ? target.substring(0, q) : target;
        if (q >= 0) {
            r.rawQuery = target.substring(q + 1);
            for (String kv : r.rawQuery.split("&")) {
                if (kv.isEmpty()) continue;
                String[] p = kv.split("=", 2);
                r.params.add(new String[]{dec(p[0]), p.length > 1 ? dec(p[1]) : ""});
            }
        }
        String h;
        while ((h = readLine(in)) != null && !h.isEmpty()) {
            r.rawHeaders.add(h);
            int i = h.indexOf(':');
            if (i > 0) r.headers.put(h.substring(0, i).trim().toLowerCase(Locale.ROOT), h.substring(i + 1).trim());
        }
        String cl = r.headers.get("content-length");
        if (cl != null) {
            int len = Math.min(Integer.parseInt(cl.trim()), 4 * 1024 * 1024);
            byte[] body = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(body, off, len - off);
                if (n < 0) break;
                off += n;
            }
            r.body = body;
        }
        return r;
    }

    private static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    // ------------------------------------------------------------------ Routing
    private void route(Req r, OutputStream out) throws IOException {
        String url = r.param("url");
        if (r.path.startsWith("/h/")) {          // HLS: Pfad endet auf .m3u8 -> Player erkennt HLS sicher
            if (url == null) { sendText(out, 400, "url fehlt"); return; }
            fetchRaw(r, out, url, r.param("ref"));
            return;
        }
        if (r.path.startsWith("/tube")) { routeTube(r, out); return; }
        switch (r.path) {
            case "/":
            case "/start":
                sendHtml(out, 200, Pages.start(keepCss));
                return;
            case "/p":
            case "/fetch":
                if (url == null) { sendHtml(out, 400, Pages.wrap("Fehler", "url fehlt")); return; }
                SiteTemplate known = SiteRegistry.forVideoUrl(url);
                if (known != null && !"1".equals(r.param("raw"))) {
                    sendRedirect(out, "/tube/v?site=" + PageRewriter.enc(known.id) + "&url=" + PageRewriter.enc(url));
                    return;
                }
                fetchPage(r, out, url, null, null);
                return;
            case "/r":
                if (url == null) { sendText(out, 400, "url fehlt"); return; }
                fetchRaw(r, out, url, r.param("ref"));
                return;
            case "/watch":
                sendHtml(out, 200, Pages.player(url, r.param("ref"), r.param("label")));
                return;
            case "/form": {
                String target = r.param("__gob_target");
                if (target == null) { sendText(out, 400, "Ziel fehlt"); return; }
                StringBuilder qs = new StringBuilder();
                for (String[] p : r.params) {
                    if (p[0].equals("__gob_target")) continue;
                    if (qs.length() > 0) qs.append('&');
                    qs.append(PageRewriter.enc(p[0])).append('=').append(PageRewriter.enc(p[1]));
                }
                String base = target.contains("?") ? target.substring(0, target.indexOf('?')) : target;
                fetchPage(r, out, qs.length() > 0 ? base + "?" + qs : base, null, null);
                return;
            }
            case "/post":
                if (url == null) { sendText(out, 400, "url fehlt"); return; }
                String ct = r.headers.containsKey("content-type") ? r.headers.get("content-type")
                        : "application/x-www-form-urlencoded";
                fetchPage(r, out, url, r.body, ct);
                return;
            case "/go": {
                String q = r.param("q");
                sendRedirect(out, PageRewriter.page(smartUrl(q == null ? "" : q)));
                return;
            }
            case "/mode":
                keepCss = !"lite".equals(r.param("m"));
                if (r.param("back") != null) sendRedirect(out, r.param("back"));
                else sendText(out, 200, keepCss ? "turbo" : "lite");
                return;
            case "/log":
                sendHtml(out, 200, Pages.log(ProxyLog.dump()));
                return;
            case "/tls":
                tlsTest(out);
                return;
            case "/ping":
                sendText(out, 200, "ok");
                return;
            default:
                sendHtml(out, 404, Pages.wrap("404", "<h1>Nicht gefunden</h1><a href='/'>Startseite</a>"));
        }
    }

    // ------------------------------------------------------------------ Go Tube
    private static final int TUBE_SEARCH_TIMEOUT_S = 15;

    private void routeTube(Req r, OutputStream out) throws IOException {
        Lang.use(Prefs.lang());
        try { routeTube0(r, out); } finally { Lang.clear(); }
    }

    private void routeTube0(Req r, OutputStream out) throws IOException {
        String cookie = r.headers.get("cookie");
        boolean adult = cookie != null && cookie.contains("gotube18=1");
        String full = r.path + (r.rawQuery.isEmpty() ? "" : "?" + r.rawQuery);

        if (r.path.equals("/tube/quit")) {
            sendHtml(out, 200, TubePages.quitDone());
            out.flush();
            new Thread(() -> {
                try { Thread.sleep(250); } catch (InterruptedException ignored) {}
                Runnable qHook = onQuit;
                if (qHook != null) qHook.run();
                else stopAll();
            }, "GoTube-Quit").start();
            return;
        }
        if (r.path.equals("/tube/ok")) {
            String next = r.param("next");
            if (next == null || !next.startsWith("/")) next = "/tube";
            sendBytes(out, 302, "text/plain", new byte[0], "Location: " + next + "\r\n"
                    + "Set-Cookie: gotube18=1; Max-Age=31536000; Path=/\r\n");
            return;
        }
        if (r.path.equals("/tube/set")) {
            String l = r.param("lang");
            if (l != null) { Prefs.setLang(l); Lang.use(Prefs.lang()); }
            String o = r.param("orient");
            if (o != null) Prefs.setOrient(o);
            String fm = r.param("fmt");
            if (fm != null) Prefs.setFmt(fm);
            String qt = r.param("qtoggle");
            if (qt != null) Prefs.toggleQ(parseInt(qt, 0));
            String av = r.param("autovr");
            if (av != null) Prefs.setAutoVr("1".equals(av));
            if ("1".equals(r.param("clear"))) tube.clearCache();
            String next = r.param("next");
            if (next == null || !next.startsWith("/")) next = "/tube";
            sendRedirect(out, next);
            return;
        }
        if (r.path.equals("/tube/settings")) {
            sendHtml(out, 200, TubePages.settings(r.param("next"), tube.cacheFiles()));
            return;
        }
        // Lesezeichen (Stern). Aenderungen per GET von der eigenen Seite; Import per POST (Text im Body).
        if (r.path.startsWith("/tube/fav")) {
            if (!adult) { sendHtml(out, 200, TubePages.ageGate(full)); return; }
            routeFav(r, out);
            return;
        }
        // Kodi/VLC schicken keine Cookies -> Playlist/Play ohne Abfrage (wurde vorher im Browser bestaetigt)
        boolean machine = r.path.equals("/tube/play") || r.path.equals("/tube/m3u");
        if (!adult && !machine) { sendHtml(out, 200, TubePages.ageGate(full)); return; }

        String host = r.headers.containsKey("host") ? r.headers.get("host") : "127.0.0.1:" + PORT;
        String base = "http://" + host;
        SiteTemplate t = SiteRegistry.get(r.param("site"));
        String url = r.param("url");
        String q = r.param("q");
        int page = parseInt(r.param("page"), t != null ? t.pageStart : 1);
        int sec = parseInt(r.param("sec"), -1);
        int srt = parseInt(r.param("srt"), -1);
        boolean refresh = "1".equals(r.param("refresh"));
        String cat = r.param("cat");
        String tag = r.param("tag");
        boolean vrOnly = "1".equals(r.param("vr"));

        switch (r.path) {
            case "/tube":
            case "/tube/":
                sendHtml(out, 200, TubePages.home(vrOnly));
                return;
            case "/tube/list": {
                if (t == null) { sendRedirect(out, vrOnly ? "/tube?vr=1" : "/tube"); return; }
                String listUrl = t.listUrl(q, page, sec, srt, cat, tag, vrOnly);
                if (listUrl == null) { sendHtml(out, 200, Pages.wrap(Lang.t("search.title"), Lang.en() ? "This site has no search." : "Dieses Portal hat keine Suche.")); return; }
                sendHtml(out, 200, TubePages.list(t, q, page, sec, srt, cat, tag, vrOnly, tube.list(t, listUrl, vrOnly, refresh)));
                return;
            }
            case "/tube/cats": {
                if (t == null || t.categories.isEmpty()) {
                    sendRedirect(out, t == null ? (vrOnly ? "/tube?vr=1" : "/tube") : "/tube/list?site=" + PageRewriter.enc(t.id) + (vrOnly ? "&vr=1" : ""));
                    return;
                }
                sendHtml(out, 200, TubePages.categories(t, vrOnly));
                return;
            }
            case "/tube/search": {
                if (q == null || q.trim().isEmpty()) {
                    if (t != null) sendRedirect(out, "/tube/list?site=" + PageRewriter.enc(t.id) + (vrOnly ? "&vr=1" : ""));
                    else sendRedirect(out, vrOnly ? "/tube?vr=1" : "/tube");
                    return;
                }
                if (t != null) {
                    sendRedirect(out, "/tube/list?site=" + PageRewriter.enc(t.id) + "&q=" + PageRewriter.enc(q) + (vrOnly ? "&vr=1" : ""));
                    return;
                }
                sendHtml(out, 200, TubePages.searchAll(q, vrOnly, searchAll(q, vrOnly)));
                return;
            }
            case "/tube/v": {
                if (url == null) { sendRedirect(out, vrOnly ? "/tube?vr=1" : "/tube"); return; }
                if (t == null) t = SiteRegistry.forVideoUrl(url);
                if (t == null) { sendRedirect(out, PageRewriter.page(url) + "&raw=1"); return; }
                sendHtml(out, 200, TubePages.video(t, TubeEngine.filtered(tube.video(t, url)), parseInt(r.param("s"), -1), vrOnly));
                return;
            }
            case "/tube/vr": {
                if (url == null) { sendRedirect(out, "/tube?vr=1"); return; }
                if (t == null) t = SiteRegistry.forVideoUrl(url);
                if (t == null) { sendRedirect(out, PageRewriter.page(url) + "&raw=1"); return; }
                sendHtml(out, 200, TubePages.vrWatch(t, TubeEngine.filtered(tube.video(t, url)), parseInt(r.param("s"), -1)));
                return;
            }
            case "/tube/play": {
                if (url == null) { sendText(out, 400, "url fehlt"); return; }
                if (t == null) t = SiteRegistry.forVideoUrl(url);
                if (t == null) { sendText(out, 404, "Portal unbekannt"); return; }
                TubeEngine.VideoInfo v = TubeEngine.filtered(tube.video(t, url));
                TubeEngine.Source s = TubeEngine.pickDefault(v.sources, parseInt(r.param("max"), v.vr ? 2160 : 1080));
                if (s == null) { sendText(out, 404, v.error != null ? v.error : "kein Video"); return; }
                sendRedirect(out, base + PageRewriter.raw(s.url, url));
                return;
            }
            case "/tube/m3u": {
                if (t == null) { sendText(out, 400, "site fehlt"); return; }
                String lu = t.listUrl(q, page, sec, srt, cat, tag, vrOnly);
                if (lu == null) { sendText(out, 400, "keine Liste"); return; }
                TubeEngine.ListResult res = tube.list(t, lu, vrOnly);
                byte[] data = TubePages.m3u(t, res.items, base).getBytes("UTF-8");
                sendBytes(out, 200, "audio/x-mpegurl; charset=utf-8", data,
                        "Content-Disposition: inline; filename=\"gotube-" + t.id + ".m3u\"\r\n");
                return;
            }
            default:
                sendRedirect(out, "/tube");
        }
    }

    private void routeFav(Req r, OutputStream out) throws IOException {
        String next = r.param("next");
        if (next == null || !next.startsWith("/")) next = "/tube/fav";
        switch (r.path) {
            case "/tube/fav":
                sendHtml(out, 200, TubePages.favorites(r.param("f"), r.param("m")));
                return;
            case "/tube/fav/add": {
                String u = r.param("url");
                if (u != null && !u.isEmpty()) Bookmarks.toggle(r.param("title"), u, r.param("app"), r.param("thumb"));
                sendRedirect(out, next);
                return;
            }
            case "/tube/fav/do": {
                String op = r.param("op") == null ? "" : r.param("op");
                String msg = null;
                switch (op) {
                    case "rename": Bookmarks.rename(r.param("id"), r.param("name")); break;
                    case "move": Bookmarks.move(r.param("id"), r.param("folder")); break;
                    case "del": Bookmarks.delete(r.param("id")); break;
                    case "addfolder": Bookmarks.addFolder(r.param("name")); break;
                    case "renamefolder": Bookmarks.renameFolder(r.param("old"), r.param("name")); break;
                    case "delfolder": Bookmarks.deleteFolder(r.param("old")); break;
                    case "exportfile": {
                        String path = Bookmarks.writeExportFile();
                        msg = path != null ? Lang.f("fav.msg.exported", path) : Lang.t("fav.msg.noexport");
                        break;
                    }
                    case "importfile": {
                        int n = Bookmarks.importFromExchangeDir();
                        msg = n < 0 ? Lang.t("fav.msg.nofile") : Lang.f("fav.msg.imported", n);
                        break;
                    }
                    default: break;
                }
                if (msg != null) next = "/tube/fav?m=" + PageRewriter.enc(msg);
                sendRedirect(out, next);
                return;
            }
            case "/tube/fav/import": {
                String text = new String(r.body, "UTF-8");
                int n = Bookmarks.importHtml(text);
                sendBytes(out, 200, "text/plain; charset=utf-8", Lang.f("fav.msg.imported", n).getBytes("UTF-8"), "");
                return;
            }
            case "/tube/fav/export": {
                byte[] data = Bookmarks.exportHtml().getBytes("UTF-8");
                sendBytes(out, 200, "text/html; charset=utf-8", data,
                        "Content-Disposition: attachment; filename=\"gotube-bookmarks.html\"\r\n");
                return;
            }
            default:
                sendRedirect(out, "/tube/fav");
        }
    }

    /** Alle Portale parallel durchsuchen. */
    private Map<SiteTemplate, TubeEngine.ListResult> searchAll(final String q, final boolean vrOnly) {
        Map<SiteTemplate, java.util.concurrent.Future<TubeEngine.ListResult>> futures = new java.util.LinkedHashMap<>();
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(6);
        for (final SiteTemplate s : SiteRegistry.all()) {
            final String u = s.listUrl(q, s.pageStart, -1, null, null, vrOnly);
            if (u == null) continue;
            futures.put(s, ex.submit(() -> tube.list(s, u, vrOnly)));
        }
        Map<SiteTemplate, TubeEngine.ListResult> res = new java.util.LinkedHashMap<>();
        long deadline = System.currentTimeMillis() + TUBE_SEARCH_TIMEOUT_S * 1000L;
        for (Map.Entry<SiteTemplate, java.util.concurrent.Future<TubeEngine.ListResult>> en : futures.entrySet()) {
            try {
                long left = Math.max(1, deadline - System.currentTimeMillis());
                res.put(en.getKey(), en.getValue().get(left, TimeUnit.MILLISECONDS));
            } catch (Exception e) {
                res.put(en.getKey(), null);
            }
        }
        ex.shutdownNow();
        return res;
    }

    private static int parseInt(String s, int def) {
        try { return s == null ? def : Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    /** Eingabe -> URL. Kein Punkt oder Leerzeichen drin = Suche. */
    public static String smartUrl(String q) {
        q = q.trim();
        if (q.matches("(?i)^https?://.*")) return q;
        if (!q.contains(" ") && q.matches("^[\\w.-]+\\.[a-zA-Z]{2,}(:\\d+)?(/.*)?$")) return "https://" + q;
        return "https://html.duckduckgo.com/html/?q=" + PageRewriter.enc(q);
    }

    // ------------------------------------------------------------------ Seiten
    private Request.Builder baseRequest(String url) {
        return new Request.Builder().url(url)
                .header("User-Agent", UA_MOBILE)
                .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.8");
    }

    private void fetchPage(Req r, OutputStream out, String url, byte[] postBody, String postType)
            throws IOException {
        long t0 = System.currentTimeMillis();
        Request.Builder rb;
        try {
            rb = baseRequest(url).header("Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8");
        } catch (IllegalArgumentException e) {
            sendHtml(out, 400, Pages.error(url, e));
            return;
        }
        if (postBody != null) rb.post(RequestBody.create(postBody, MediaType.parse(postType)));
        String range = r.headers.get("range");

        Response resp;
        try {
            resp = http.newCall(rb.build()).execute();
        } catch (Exception e) {
            ProxyLog.e("Laden " + url, e);
            sendHtml(out, 502, Pages.error(url, e));
            return;
        }
        try {
            ResponseBody body = resp.body();
            String finalUrl = resp.request().url().toString();
            String ctype = resp.header("Content-Type", "");
            boolean isHtml = ctype.isEmpty() || ctype.contains("html");

            if (!isHtml) {
                // Kein HTML (z.B. direkter MP4-Link) -> neu mit Range durchreichen
                resp.close();
                fetchRaw(r, out, finalUrl, null);
                return;
            }
            byte[] bytes = readLimited(body.byteStream(), MAX_HTML);
            Charset cs = body.contentType() != null ? body.contentType().charset(null) : null;
            String rawHtml = new String(bytes, cs != null ? cs : Charset.forName("UTF-8"));

            if (!resp.isSuccessful() && resp.code() != 404) {
                ProxyLog.i("HTTP " + resp.code() + " " + url);
                if (rawHtml.contains("cf-chl") || rawHtml.contains("challenge-platform")
                        || rawHtml.contains("Just a moment")) {
                    sendHtml(out, 200, Pages.httpError(url, resp.code(),
                            "Cloudflare-Challenge erkannt – diese Seite verlangt einen echten Browser mit JavaScript."));
                    return;
                }
            }

            Document doc = Jsoup.parse(rawHtml, finalUrl);
            List<VideoExtractor.Video> videos = VideoExtractor.extract(http, finalUrl, rawHtml, doc);
            String html = PageRewriter.rewrite(doc, finalUrl, videos, keepCss);
            sendHtml(out, 200, html);
            ProxyLog.i("OK " + resp.code() + " " + finalUrl + " (" + bytes.length / 1024 + " KB -> "
                    + html.length() / 1024 + " KB, " + videos.size() + " Videos, "
                    + (System.currentTimeMillis() - t0) + " ms, " + resp.protocol() + ")");
        } catch (SocketException se) {
            throw se;
        } catch (Exception e) {
            ProxyLog.e("Verarbeiten " + url, e);
            sendHtml(out, 500, Pages.error(url, e));
        } finally {
            resp.close();
        }
    }

    // ------------------------------------------------------------------ Dateien / Medien
    private void fetchRaw(Req r, OutputStream out, String url, String ref) throws IOException {
        Request.Builder rb;
        try { rb = baseRequest(url).header("Accept", "*/*"); }
        catch (IllegalArgumentException e) { sendText(out, 400, "ungueltige URL"); return; }

        if (ref == null) ref = refererFromClient(r);
        if (ref != null) rb.header("Referer", ref);
        String range = r.headers.get("range");
        if (range != null) rb.header("Range", range);

        Response resp;
        try {
            resp = http.newCall(rb.build()).execute();
        } catch (Exception e) {
            ProxyLog.e("Datei " + url, e);
            sendText(out, 502, "Fehler: " + e.getMessage());
            return;
        }
        try {
            ResponseBody body = resp.body();
            String ctype = resp.header("Content-Type", "application/octet-stream");
            String lowUrl = url.toLowerCase(Locale.ROOT);
            String finalUrl = resp.request().url().toString();

            // CSS: url(...) umschreiben
            if (ctype.contains("text/css")) {
                String css = body.string();
                sendBytes(out, resp.code(), "text/css; charset=utf-8",
                        PageRewriter.rewriteCss(css, finalUrl).getBytes("UTF-8"), null);
                return;
            }
            // HLS-Playlist: Segment-URLs umschreiben
            if (ctype.contains("mpegurl") || lowUrl.contains(".m3u8")) {
                String m3u = body.string();
                sendBytes(out, resp.code(), "application/vnd.apple.mpegurl",
                        rewriteM3u8(m3u, finalUrl, ref).getBytes("UTF-8"), null);
                return;
            }

            // Alles andere streamen (Bilder, MP4 mit Range)
            StringBuilder head = new StringBuilder();
            head.append("HTTP/1.1 ").append(resp.code()).append(' ').append(reason(resp.code())).append("\r\n");
            head.append("Content-Type: ").append(ctype).append("\r\n");
            copyHeader(resp, head, "Content-Length");
            copyHeader(resp, head, "Content-Range");
            copyHeader(resp, head, "Last-Modified");
            head.append("Accept-Ranges: bytes\r\n");
            head.append("Cache-Control: ").append(resp.header("Cache-Control", "max-age=86400")).append("\r\n");
            head.append("Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n");
            out.write(head.toString().getBytes("ISO-8859-1"));
            if (!"HEAD".equals(r.method) && body != null) {
                InputStream is = body.byteStream();
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
            }
            if (ctype.startsWith("video") || range != null) {
                ProxyLog.i("Stream " + resp.code() + " " + ctype + " " + (range != null ? range : "") + " "
                        + PageRewriter.shortHost(url));
            }
        } finally {
            resp.close();
        }
    }

    /** Wenn der Browser als Referer eine Proxy-URL schickt, die Original-Seite herausziehen. */
    private static String refererFromClient(Req r) {
        String ref = r.headers.get("referer");
        if (ref == null) return null;
        int i = ref.indexOf("url=");
        if (i < 0) return null;
        String v = ref.substring(i + 4);
        int amp = v.indexOf('&');
        if (amp >= 0) v = v.substring(0, amp);
        return dec(v);
    }

    static String rewriteM3u8(String m3u, String base, String ref) {
        StringBuilder sb = new StringBuilder();
        for (String line : m3u.split("\n")) {
            String l = line.trim();
            if (l.isEmpty()) { sb.append('\n'); continue; }
            if (l.startsWith("#")) {
                int i = l.indexOf("URI=\"");
                if (i >= 0) {
                    int j = l.indexOf('"', i + 5);
                    String abs = PageRewriter.resolve(base, l.substring(i + 5, j));
                    if (abs != null) l = l.substring(0, i + 5) + PageRewriter.raw(abs, ref) + l.substring(j);
                }
                sb.append(l).append('\n');
            } else {
                String abs = PageRewriter.resolve(base, l);
                sb.append(abs != null ? PageRewriter.raw(abs, ref) : l).append('\n');
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ TLS-Test
    private void tlsTest(OutputStream out) throws IOException {
        String result;
        boolean ok = false;
        try (Response resp = http.newCall(baseRequest("https://www.howsmyssl.com/a/check").build()).execute()) {
            JSONObject j = new JSONObject(resp.body().string());
            String ver = j.optString("tls_version");
            ok = ver.contains("1.3");
            result = "Proxy verbindet mit " + ver + " · Bewertung: " + j.optString("rating")
                    + " · HTTP-Protokoll: " + resp.protocol();
        } catch (Exception e) {
            result = "Test fehlgeschlagen: " + Network.explain(e);
        }
        ProxyLog.i("TLS-Test: " + result);
        sendHtml(out, 200, Pages.tls(providerInfo, result, ok));
    }

    // ------------------------------------------------------------------ Antwort-Helfer
    private static byte[] readLimited(InputStream is, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) != -1) {
            b.write(buf, 0, n);
            if (b.size() > max) break;
        }
        return b.toByteArray();
    }

    private static void copyHeader(Response resp, StringBuilder sb, String name) {
        String v = resp.header(name);
        if (v != null) sb.append(name).append(": ").append(v).append("\r\n");
    }

    private static void sendHtml(OutputStream out, int code, String html) throws IOException {
        sendBytes(out, code, "text/html; charset=utf-8", html.getBytes("UTF-8"), null);
    }

    private static void sendText(OutputStream out, int code, String text) throws IOException {
        sendBytes(out, code, "text/plain; charset=utf-8", text.getBytes("UTF-8"), null);
    }

    private static void sendRedirect(OutputStream out, String location) throws IOException {
        sendBytes(out, 302, "text/plain", new byte[0], "Location: " + location + "\r\n");
    }

    private static void sendBytes(OutputStream out, int code, String type, byte[] data, String extra)
            throws IOException {
        String head = "HTTP/1.1 " + code + " " + reason(code) + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + (extra != null ? extra : "")
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("ISO-8859-1"));
        out.write(data);
    }

    private static String reason(int code) {
        switch (code) {
            case 200: return "OK";
            case 206: return "Partial Content";
            case 301: return "Moved Permanently";
            case 302: return "Found";
            case 304: return "Not Modified";
            case 400: return "Bad Request";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 416: return "Range Not Satisfiable";
            case 500: return "Internal Server Error";
            case 502: return "Bad Gateway";
            default: return "Status";
        }
    }
}
