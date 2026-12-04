package de.gobrowser.lite;

import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.security.cert.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.*;
import okhttp3.*;

/**
 * Go Tube am PC (gleicher Code wie in der APK, nur ohne Android).
 *
 *   DesktopMain <cacert.pem> <vorlagen-ordner> [weitere ordner ...]          -> Proxy auf 127.0.0.1:8080
 *   DesktopMain <cacert.pem> --check <id|id1,id2|all> <ordner> [ordner ...]  -> Selbsttest, Exit-Code 0 = alles OK
 *
 * Spaetere Ordner ueberschreiben Vorlagen mit gleicher "id" (wie auf der Brille).
 */
public class DesktopMain {

    public static void main(String[] a) throws Exception {
        if (a.length < 2) {
            System.err.println("Aufruf: DesktopMain <cacert.pem> [--check <id|all>] <ordner> [ordner ...]");
            System.exit(2);
        }
        String pem = a[0];
        int i = 1;
        String check = null;
        if ("--check".equals(a[1])) { check = a[2]; i = 3; }
        for (; i < a.length; i++) SiteRegistry.loadDir(new File(a[i]));

        OkHttpClient http = client(pem);
        if (check == null) {
            ProxyServer.startOnce(http);
            Thread.sleep(Long.MAX_VALUE);
        } else {
            System.exit(check(http, check));
        }
    }

    /** Wie in der App: nur der mitgelieferten Mozilla-CA-Liste vertrauen. */
    static OkHttpClient client(String pem) throws Exception {
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        int n = 0;
        try (InputStream in = new FileInputStream(pem)) {
            for (Certificate c : CertificateFactory.getInstance("X.509").generateCertificates(in)) ks.setCertificateEntry("ca" + (n++), c);
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        X509TrustManager tm = (X509TrustManager) tmf.getTrustManagers()[0];
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{tm}, null);
        ProxyServer.providerInfo = "Desktop-JDK + Mozilla-CA (" + n + ")";
        return new OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                .sslSocketFactory(ctx.getSocketFactory(), tm)
                .cookieJar(new JavaNetCookieJar(new CookieManager(null, CookiePolicy.ACCEPT_ALL))).build();
    }

    // ------------------------------------------------------------------ Selbsttest
    private static int fails;

    private static void ok(boolean good, String what) {
        System.out.println("  " + (good ? "OK     " : "FEHLER ") + what);
        if (!good) fails++;
    }

    static int check(OkHttpClient http, String which) {
        TubeEngine tube = new TubeEngine(http);
        List<SiteTemplate> sites = new ArrayList<>();
        if ("all".equals(which)) sites.addAll(SiteRegistry.all());
        else for (String id : which.split(",")) {
            SiteTemplate t = SiteRegistry.get(id.trim());
            if (t == null) { System.out.println("FEHLER Vorlage '" + id + "' nicht geladen (JSON-Fehler? id falsch?)"); fails++; }
            else sites.add(t);
        }
        for (SiteTemplate t : sites) {
            System.out.println("\n== " + t.id + " (" + t.name + ")");
            // 1) Liste
            String lu = t.listUrl(null, t.pageStart);
            TubeEngine.ListResult l = tube.list(t, lu);
            int withThumb = 0, withDur = 0;
            for (TubeEngine.Item it : l.items) { if (it.thumb != null) withThumb++; if (!it.duration.isEmpty()) withDur++; }
            ok(l.items.size() >= 10, "Liste: " + l.items.size() + " Videos, " + withThumb + " mit Bild, " + withDur
                    + " mit Dauer  <- " + lu + (l.error != null ? "  [" + l.error + "]" : ""));
            if (l.items.size() > 0) ok(withThumb * 2 >= l.items.size(), "Vorschaubilder bei mind. der Haelfte");
            // 2) Seite 2
            TubeEngine.ListResult l2 = tube.list(t, t.listUrl(null, t.pageStart + 1));
            Set<String> p1 = new HashSet<>();
            for (TubeEngine.Item it : l.items) p1.add(it.url);
            int same = 0;
            for (TubeEngine.Item it : l2.items) if (p1.contains(it.url)) same++;
            ok(!l2.items.isEmpty() && same * 2 < l2.items.size(),
                    "Seite 2: " + l2.items.size() + " Videos, davon " + same + " schon auf Seite 1 (Blaettern klappt)");
            // 3) Suche
            if (t.search != null) {
                TubeEngine.ListResult s = tube.list(t, t.listUrl("massage", t.pageStart));
                ok(!s.items.isEmpty(), "Suche 'massage': " + s.items.size() + " Videos");
            }
            // 4) Rubriken + Kategorie (nur erste, um die Seite zu schonen)
            if (!t.sections.isEmpty()) {
                TubeEngine.ListResult s = tube.list(t, t.listUrl(null, t.pageStart, 0, null));
                ok(!s.items.isEmpty(), "Rubrik '" + t.sections.get(0).name + "': " + s.items.size() + " Videos");
            }
            if (!t.categories.isEmpty()) {
                String c = t.categories.get(0)[0];
                TubeEngine.ListResult s = tube.list(t, t.listUrl(null, t.pageStart, -1, c));
                ok(!s.items.isEmpty(), "Kategorie '" + c + "': " + s.items.size() + " Videos");
            }
            if (t.vrHome != null || t.vrSearch != null) {
                String vu = t.listUrl("massage", t.pageStart, -1, null, null, true);
                TubeEngine.ListResult vr = tube.list(t, vu, true);
                ok(!vr.items.isEmpty(), "VR-Suche 'massage': " + vr.items.size() + " Videos  <- " + vu);
            }
            if (l.items.isEmpty()) continue;
            // 5) Videoseite
            TubeEngine.Item first = l.items.get(0);
            TubeEngine.VideoInfo v = tube.video(t, first.url);
            StringBuilder q = new StringBuilder();
            for (TubeEngine.Source s : v.sources) q.append(s.label).append(" | ");
            ok(!v.sources.isEmpty(), "Video: " + v.sources.size() + " Quellen  " + q + (v.error != null ? " [" + v.error + "]" : ""));
            ok(!v.title.isEmpty(), "Titel: " + v.title);
            System.out.println("  info   " + v.related.size() + " aehnliche Videos" + (v.vr ? ", VR erkannt" : ""));
            // 6) Datei wirklich abrufbar?
            TubeEngine.Source d = TubeEngine.pickDefault(v.sources, 1080);
            if (d != null) {
                Request rq = new Request.Builder().url(d.url).header("Referer", first.url)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
                        .header("Range", "bytes=0-2047").build();
                try (Response r = http.newCall(rq).execute()) {
                    byte[] b = new byte[2048];
                    int len = 0;
                    if (r.body() != null) {
                        InputStream in = r.body().byteStream();
                        for (int k; len < b.length && (k = in.read(b, len, b.length - len)) > 0; ) len += k;
                    }
                    b = Arrays.copyOf(b, len);
                    String head = new String(b, 0, Math.min(b.length, 64), "ISO-8859-1");
                    boolean media = head.contains("ftyp") || head.startsWith("#EXTM3U") || (b.length > 0 && b[0] == 0x47);
                    ok(r.code() < 400 && media, "Abspielen (" + d.label + "): HTTP " + r.code() + " " + r.header("Content-Type", "?") + " " + len + " Bytes"
                            + (head.contains("ftyp") ? " MP4" : head.startsWith("#EXTM3U") ? " HLS" : media ? " TS" : " UNBEKANNT"));
                } catch (Exception e) {
                    ok(false, "Abspielen: " + e);
                }
            }
        }
        System.out.println("\n" + (fails == 0 ? "ALLES OK" : fails + " FEHLER"));
        return fails == 0 ? 0 : 1;
    }
}
