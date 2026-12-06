package de.gobrowser.lite;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * Macht technische Fehler verstaendlich. GoTube prueft NICHT das WLAN, erkennt keine Hotspot-Anmeldeseiten
 * und fasst keine Verbindungen an, die nicht zu den Portalen gehoeren.
 */
final class Network {
    private Network() {}

    /** Frueher: Hotspot-/Offline-Hinweis. Heute immer leer (keine Netzpruefung mehr). */
    static String banner() { return ""; }

    static boolean isTrustProblem(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = String.valueOf(t.getMessage());
            if (t instanceof javax.net.ssl.SSLHandshakeException || t instanceof java.security.cert.CertificateException
                    || m.contains("Trust anchor") || m.contains("CertPathValidator") || m.contains("PKIX")) return true;
        }
        return false;
    }

    /** Technische Ausnahme in einen Satz (Technik in Klammern fuer Fehlerberichte). */
    static String explain(Throwable e) {
        String tech = e.getClass().getSimpleName() + ": " + e.getMessage();
        boolean en = Lang.en();
        if (isTrustProblem(e)) {
            return (en ? "Secure connection refused: the other side shows an unknown certificate. The Wi-Fi may need a login or filters HTTPS. ("
                       : "Sichere Verbindung abgelehnt: Die Gegenstelle zeigt ein unbekanntes Zertifikat. Das WLAN verlangt evtl. eine Anmeldung oder filtert HTTPS. (") + tech + ")";
        }
        if (e instanceof UnknownHostException) {
            return (en ? "Address not found: no internet or Wi-Fi not logged in. (" : "Adresse nicht gefunden: kein Internet oder WLAN nicht angemeldet. (") + tech + ")";
        }
        if (e instanceof SocketTimeoutException) {
            return (en ? "Timed out: connection too slow or blocked. (" : "Zeit\u00FCberschreitung: Verbindung zu langsam oder blockiert. (") + tech + ")";
        }
        return tech;
    }
}
