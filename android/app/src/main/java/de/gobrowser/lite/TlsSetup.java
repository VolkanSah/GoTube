package de.gobrowser.lite;

import android.content.Context;

import org.conscrypt.Conscrypt;

import java.io.InputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.Provider;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.ConnectionPool;
import okhttp3.JavaNetCookieJar;
import okhttp3.OkHttpClient;

/**
 * DER entscheidende Teil: modernes TLS fuer Android 7.1.
 *
 * Android 7.1 bringt nur TLS 1.2 und eine Zertifikatsliste von 2017 mit.
 * Wir liefern deshalb mit:
 *   1) Conscrypt (BoringSSL)  -> TLS 1.3 + moderne Cipher
 *   2) aktuelle Mozilla-CA-Liste (assets/cacert.pem) -> neue Root-Zertifikate
 * Ein Proxy ohne das haette dieselbe "Krankheit" wie der eingebaute Browser.
 */
public final class TlsSetup {

    private TlsSetup() {}

    public static OkHttpClient buildClient(Context ctx) {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .connectionPool(new ConnectionPool(8, 2, TimeUnit.MINUTES));

        CookieManager cm = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        b.cookieJar(new JavaNetCookieJar(cm));

        try {
            // Trust-Manager VOR dem Einfuegen von Conscrypt holen (System-Standard)
            X509TrustManager system = defaultTrustManager(null);
            X509TrustManager bundled = bundledTrustManager(ctx);

            Provider conscrypt = Conscrypt.newProvider();
            Security.insertProviderAt(conscrypt, 1);

            X509TrustManager trust = bundled == null ? system : new CompositeTrustManager(bundled, system);
            SSLContext sslContext = SSLContext.getInstance("TLS", conscrypt);
            sslContext.init(null, new TrustManager[]{trust}, null);

            b.sslSocketFactory(new ModernTlsFactory(sslContext.getSocketFactory()), trust);
            ProxyServer.providerInfo = "Conscrypt " + Conscrypt.version().major() + "."
                    + Conscrypt.version().minor() + "." + Conscrypt.version().patch()
                    + " (BoringSSL) + " + (bundled != null ? "aktuelle Mozilla-CA-Liste" : "System-CAs");
        } catch (Throwable t) {
            ProxyLog.e("Conscrypt-Init – falle auf System-TLS zurueck", t);
            ProxyServer.providerInfo = "System-TLS (Fallback, nur TLS 1.2!)";
        }
        return b.build();
    }

    private static X509TrustManager defaultTrustManager(KeyStore ks) throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager) return (X509TrustManager) tm;
        }
        throw new IllegalStateException("kein X509TrustManager");
    }

    private static X509TrustManager bundledTrustManager(Context ctx) {
        try (InputStream in = ctx.getAssets().open("cacert.pem")) {
            return defaultTrustManager(CaBundle.load(in));   // eigener PEM-Leser (Android liest sonst 0 Zertifikate)
        } catch (Exception e) {
            ProxyLog.e("cacert.pem", e);
            return null;
        }
    }

    /** Vertraut, wenn entweder die mitgelieferte oder die System-CA-Liste passt. */
    static final class CompositeTrustManager implements X509TrustManager {
        private final X509TrustManager a, b;
        CompositeTrustManager(X509TrustManager a, X509TrustManager b) { this.a = a; this.b = b; }

        @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            try { a.checkClientTrusted(chain, authType); } catch (CertificateException e) { b.checkClientTrusted(chain, authType); }
        }
        @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            try {
                a.checkServerTrusted(chain, authType);
            } catch (CertificateException e1) {
                try {
                    b.checkServerTrusted(chain, authType);
                } catch (CertificateException e2) {
                    String who = chain != null && chain.length > 0 ? chain[0].getSubjectX500Principal().getName() : "?";
                    String root = chain != null && chain.length > 0 ? chain[chain.length - 1].getIssuerX500Principal().getName() : "?";
                    throw new CertificateException("Trust anchor for certification path not found – Zertifikat '" + who
                            + "', ausgestellt von '" + root + "' ist weder in der Mozilla- noch in der System-Liste", e1);
                }
            }
        }
        @Override public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> all = new ArrayList<>(Arrays.asList(a.getAcceptedIssuers()));
            all.addAll(Arrays.asList(b.getAcceptedIssuers()));
            return all.toArray(new X509Certificate[0]);
        }
    }

    /** Erzwingt TLS 1.3 + 1.2 und setzt SNI ueber die Conscrypt-API. */
    static final class ModernTlsFactory extends SSLSocketFactory {
        private static final String[] PROTOCOLS = {"TLSv1.3", "TLSv1.2"};
        private final SSLSocketFactory d;
        ModernTlsFactory(SSLSocketFactory d) { this.d = d; }

        private Socket patch(Socket s, String host) {
            if (s instanceof SSLSocket) {
                SSLSocket ss = (SSLSocket) s;
                List<String> supported = Arrays.asList(ss.getSupportedProtocols());
                List<String> use = new ArrayList<>();
                for (String p : PROTOCOLS) if (supported.contains(p)) use.add(p);
                if (!use.isEmpty()) ss.setEnabledProtocols(use.toArray(new String[0]));
                if (host != null && Conscrypt.isConscrypt(ss)) {
                    Conscrypt.setHostname(ss, host);
                    Conscrypt.setUseSessionTickets(ss, true);
                }
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return d.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return d.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws java.io.IOException {
            return patch(d.createSocket(s, host, port, autoClose), host);
        }
        @Override public Socket createSocket() throws java.io.IOException { return patch(d.createSocket(), null); }
        @Override public Socket createSocket(String host, int port) throws java.io.IOException {
            return patch(d.createSocket(host, port), host);
        }
        @Override public Socket createSocket(String host, int port, InetAddress la, int lp) throws java.io.IOException {
            return patch(d.createSocket(host, port, la, lp), host);
        }
        @Override public Socket createSocket(InetAddress host, int port) throws java.io.IOException {
            return patch(d.createSocket(host, port), null);
        }
        @Override public Socket createSocket(InetAddress a, int port, InetAddress la, int lp) throws java.io.IOException {
            return patch(d.createSocket(a, port, la, lp), null);
        }
    }
}
