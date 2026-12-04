package de.gobrowser.lite;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Netz-Zustand erkennen und Fehler verstaendlich machen.
 *
 * Hotspot-/WLAN-Anmeldeseiten ("Captive Portal") fangen alle Verbindungen ab, bis man sich angemeldet hat.
 * HTTPS-Seiten liefern dann ein fremdes Zertifikat -> "Trust anchor for certification path not found".
 * Go Tube erkennt das und zeigt einen Knopf, der die Anmeldeseite DIREKT im Browser oeffnet (nicht ueber den Proxy),
 * damit Sitzungs-Token/Cookies des Hotspots beim Browser landen.
 */
final class Network {
    private Network() {}

    /** Gleicher Test wie Android selbst: liefert im freien Internet HTTP 204 ohne Inhalt. */
    static volatile String checkUrl = "http://connectivitycheck.gstatic.com/generate_204";
    private static volatile OkHttpClient http;
    private static volatile long checkedAt;
    private static volatile String state = "";   // "" = online, "portal:<url>", "offline:<grund>"

    static void init(OkHttpClient client) { http = client; }

    /** "" = online, "portal:<url>" = Anmeldung noetig, "offline:<grund>" = kein Netz. 15 s zwischengespeichert. */
    static String status() {
        OkHttpClient h = http;
        if (h == null) return "";
        long now = System.currentTimeMillis();
        if (now - checkedAt < 15000) return state;
        String s;
        OkHttpClient c = h.newBuilder().followRedirects(false).followSslRedirects(false)
                .connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build();
        try (Response r = c.newCall(new Request.Builder().url(checkUrl).header("User-Agent", "Mozilla/5.0").build()).execute()) {
            if (r.code() == 204) s = "";
            else {
                String loc = r.header("Location");
                s = "portal:" + (loc != null && loc.startsWith("http") ? loc : checkUrl);
            }
        } catch (Exception e) {
            s = "offline:" + explain(e);
        }
        state = s;
        checkedAt = now;
        if (!s.isEmpty()) ProxyLog.i("Netz-Check: " + s);
        return s;
    }

    static void invalidate() { checkedAt = 0; }

    /** Adresse der Hotspot-Anmeldeseite aus dem letzten Check, sonst null (prueft nicht neu). */
    static String portalUrl() {
        String s = state;
        return s.startsWith("portal:") ? s.substring(7) : null;
    }

    /** Hinweis-Kasten fuer die Seiten (leer, wenn alles ok). */
    static String banner() {
        String s = status();
        boolean en = Lang.en();
        if (s.startsWith("portal:")) {
            String url = s.substring(7);
            if (en) return "<div style='" + BOX + "'>\uD83D\uDCF6 <b>This Wi-Fi requires a login</b> (hotspot sign-in). "
                    + "Until then it blocks all secure connections.<br><br>"
                    + "<a style='" + BTN + "' href='" + esc(url) + "'>Sign in to Wi-Fi now</a> "
                    + "<span style='color:#cbb;font-size:17px'>opens the login page directly. Reload this page afterwards.</span></div>";
            return "<div style='" + BOX + "'>\uD83D\uDCF6 <b>Dieses WLAN verlangt eine Anmeldung</b> (Hotspot-Login). "
                    + "Bis dahin blockiert es alle sicheren Verbindungen.<br><br>"
                    + "<a style='" + BTN + "' href='" + esc(url) + "'>Jetzt im WLAN anmelden</a> "
                    + "<span style='color:#cbb;font-size:17px'>öffnet die Anmeldeseite direkt, ohne Go Tube dazwischen. "
                    + "Danach diese Seite neu laden.</span></div>";
        }
        if (s.startsWith("offline:")) {
            if (en) return "<div style='" + BOX + "'>\uD83D\uDCF5 <b>No internet connection.</b> Check Wi-Fi. "
                    + "<span style='color:#cbb;font-size:17px'>(" + esc(s.substring(8)) + ")</span></div>";
            return "<div style='" + BOX + "'>\uD83D\uDCF5 <b>Keine Internetverbindung.</b> WLAN prüfen. "
                    + "<span style='color:#cbb;font-size:17px'>(" + esc(s.substring(8)) + ")</span></div>";
        }
        return "";
    }

    private static final String BOX = "background:#3a1820;color:#fdd;padding:18px;border-radius:12px;margin:12px 0;font-size:21px";
    private static final String BTN = "display:inline-block;background:#e0245e;color:#fff;padding:14px 22px;border-radius:10px;"
            + "font-size:22px;text-decoration:none;margin-right:10px";

    static boolean isTrustProblem(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = String.valueOf(t.getMessage());
            if (t instanceof javax.net.ssl.SSLHandshakeException || t instanceof java.security.cert.CertificateException
                    || m.contains("Trust anchor") || m.contains("CertPathValidator") || m.contains("PKIX")) return true;
        }
        return false;
    }

    /** Technische Ausnahme -> deutscher Satz (+ Technik in Klammern fuer Fehlerberichte). */
    static String explain(Throwable e) {
        String tech = e.getClass().getSimpleName() + ": " + e.getMessage();
        if (isTrustProblem(e)) {
            invalidate();
            return "Sichere Verbindung abgelehnt: Die Gegenstelle zeigt ein unbekanntes Zertifikat. "
                    + "Meist ist das WLAN noch nicht angemeldet (Hotspot-Login) oder es filtert HTTPS. (" + tech + ")";
        }
        if (e instanceof UnknownHostException) {
            invalidate();
            return "Adresse nicht gefunden: kein Internet oder WLAN noch nicht angemeldet. (" + tech + ")";
        }
        if (e instanceof SocketTimeoutException) return "Zeitüberschreitung: Verbindung zu langsam oder blockiert. (" + tech + ")";
        return tech;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("'", "&#39;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
