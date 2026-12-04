package de.gobrowser.lite;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

import okio.ByteString;

/**
 * Liest die Mozilla-CA-Liste (cacert.pem von curl.se).
 *
 * WICHTIG: Androids CertificateFactory.generateCertificates() liest eine PEM-Datei mit Kommentarzeilen
 * (Name des Zertifikats, "=====" usw.) als 0 Zertifikate – ohne Fehlermeldung. Der Desktop-JDK ist toleranter.
 * Deshalb schneiden wir jeden BEGIN/END-Block selbst aus und dekodieren ihn einzeln. So verhaelt es sich
 * am PC und auf der Brille identisch.
 */
final class CaBundle {
    private CaBundle() {}

    static final String BEGIN = "-----BEGIN CERTIFICATE-----";
    static final String END = "-----END CERTIFICATE-----";

    /** KeyStore mit allen Zertifikaten aus dem PEM-Strom. */
    static KeyStore load(InputStream in) throws Exception {
        String pem = readAll(in);
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        int n = 0, bad = 0, pos = 0;
        while (true) {
            int b = pem.indexOf(BEGIN, pos);
            if (b < 0) break;
            int e = pem.indexOf(END, b);
            if (e < 0) break;
            String b64 = pem.substring(b + BEGIN.length(), e).replaceAll("\\s+", "");
            pos = e + END.length();
            ByteString der = ByteString.decodeBase64(b64);
            if (der == null) { bad++; continue; }
            try {
                Certificate c = cf.generateCertificate(new ByteArrayInputStream(der.toByteArray()));
                ks.setCertificateEntry("ca" + n, c);
                n++;
            } catch (Exception ex) {
                bad++;
            }
        }
        ProxyLog.i("Mozilla-CA-Liste geladen: " + n + " Zertifikate" + (bad > 0 ? " (" + bad + " unlesbar)" : ""));
        if (n == 0) throw new IllegalStateException("CA-Liste enthaelt keine lesbaren Zertifikate");
        return ks;
    }

    static int size(KeyStore ks) {
        try { return ks.size(); } catch (Exception e) { return -1; }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int r;
        while ((r = in.read(buf)) != -1) b.write(buf, 0, r);
        return b.toString("ISO-8859-1");
    }
}
