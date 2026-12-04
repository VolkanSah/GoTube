package de.gobrowser.lite;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * Go Tube mischt sich nicht ins Netz ein.
 *
 * Ist auf der Brille ein System-/WLAN-Proxy auf 127.0.0.1:8080 eingestellt, schickt der Browser ALLES hierher.
 * Alles, was nicht Go Tube selbst ist, wird dann unveraendert durchgereicht:
 *   - CONNECT host:443  -> reiner TCP-Tunnel. Der TLS-Handshake laeuft direkt zwischen Browser und Server,
 *                          Go Tube sieht nur verschluesselte Bytes (keine Zertifikate, kein Mitlesen).
 *   - GET http://host/  -> Anfrage 1:1 weiter (alle Header, Cookies, Sitzungstoken, POST-Daten),
 *                          Antwort 1:1 zurueck. So klappt z.B. die Hotspot-Anmeldung per IP.
 */
final class Passthrough {
    private Passthrough() {}

    private static final int CONNECT_TIMEOUT = 15000;

    /** true, wenn die Ziel-URL auf diesen Proxy selbst zeigt (dann normal routen). */
    static boolean isSelf(String host, int port) {
        if (port != ProxyServer.PORT) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("127.0.0.1") || h.equals("localhost") || h.equals("[::1]") || h.equals("::1");
    }

    /** CONNECT: blinder Tunnel. */
    static void tunnel(Socket client, InputStream in, OutputStream out, String target, Executor pool) throws IOException {
        int colon = target.lastIndexOf(':');
        String host = colon > 0 ? target.substring(0, colon) : target;
        int port = 443;
        try { if (colon > 0) port = Integer.parseInt(target.substring(colon + 1)); } catch (NumberFormatException ignored) {}
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);

        final Socket up = new Socket();
        try {
            up.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
        } catch (IOException e) {
            out.write(("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1"));
            out.flush();
            up.close();
            return;
        }
        out.write("HTTP/1.1 200 Connection established\r\n\r\n".getBytes("ISO-8859-1"));
        out.flush();
        client.setSoTimeout(0);
        up.setSoTimeout(0);
        pipeBoth(client, in, out, up, pool);
    }

    /** Absolute http://-URL: Anfrage unveraendert an den Zielserver, Antwort unveraendert zurueck. */
    static void forward(Socket client, InputStream in, OutputStream out, String method, String target, String version,
                        List<String> rawHeaders, byte[] body, Executor pool) throws IOException {
        URI u;
        try { u = URI.create(target); } catch (IllegalArgumentException e) { badRequest(out); return; }
        if (u.getHost() == null || !"http".equalsIgnoreCase(u.getScheme())) { badRequest(out); return; }
        int port = u.getPort() > 0 ? u.getPort() : 80;
        String path = u.getRawPath() == null || u.getRawPath().isEmpty() ? "/" : u.getRawPath();
        if (u.getRawQuery() != null) path += "?" + u.getRawQuery();

        final Socket up = new Socket();
        try {
            up.connect(new InetSocketAddress(u.getHost(), port), CONNECT_TIMEOUT);
        } catch (IOException e) {
            String msg = "Go Tube: Verbindung zu " + u.getHost() + " fehlgeschlagen (" + e.getMessage() + ")";
            byte[] b = msg.getBytes("UTF-8");
            out.write(("HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: " + b.length
                    + "\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1"));
            out.write(b);
            out.flush();
            up.close();
            return;
        }
        StringBuilder req = new StringBuilder();
        req.append(method).append(' ').append(path).append(' ').append(version == null ? "HTTP/1.1" : version).append("\r\n");
        for (String h : rawHeaders) {
            String low = h.toLowerCase(Locale.ROOT);
            // nur die Proxy-eigenen Header entfernen, alles andere bleibt exakt wie vom Browser
            if (low.startsWith("proxy-connection:") || low.startsWith("proxy-authorization:")
                    || low.startsWith("connection:") || low.startsWith("keep-alive:")) continue;
            req.append(h).append("\r\n");
        }
        req.append("Connection: close\r\n\r\n");   // eine Anfrage pro Verbindung = einfach und robust
        OutputStream upOut = up.getOutputStream();
        upOut.write(req.toString().getBytes("ISO-8859-1"));
        if (body != null && body.length > 0) upOut.write(body);
        upOut.flush();

        client.setSoTimeout(0);
        up.setSoTimeout(120000);
        copy(up.getInputStream(), out);            // Antwort roh zurueck (Status, Header, Cookies, Body)
        out.flush();
        up.close();
    }

    private static void badRequest(OutputStream out) throws IOException {
        out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("ISO-8859-1"));
        out.flush();
    }

    private static void pipeBoth(final Socket client, final InputStream cin, final OutputStream cout,
                                 final Socket up, Executor pool) throws IOException {
        final InputStream uin = up.getInputStream();
        final OutputStream uout = up.getOutputStream();
        Runnable down = () -> {
            try { copy(uin, cout); } catch (IOException ignored) {
            } finally { closeQuietly(client); closeQuietly(up); }
        };
        Thread t = new Thread(down, "GoTube-Tunnel");   // eigener Thread: Tunnel leben lange, Pool bleibt frei
        t.setDaemon(true);
        t.start();
        try { copy(cin, uout); } catch (IOException ignored) {
        } finally { closeQuietly(up); }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[32 * 1024];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            if (in.available() == 0) out.flush();
        }
        out.flush();
    }

    private static void closeQuietly(Socket s) {
        try { s.close(); } catch (IOException ignored) {}
    }
}
