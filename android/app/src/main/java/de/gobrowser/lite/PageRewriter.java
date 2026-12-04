package de.gobrowser.lite;

import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Baut eine moderne Seite in eine "2015er-Seite" um, die Chromium 61 problemlos kann:
 *  - alle Scripts raus (kein modernes JS, keine Bot-Challenges, keine Werbung)
 *  - Lazy-Load-Bilder reparieren (data-src -> src)
 *  - alle Links/Bilder/CSS ueber den lokalen Proxy umleiten
 *  - gefundene Videos als simples <video controls> oben einblenden
 */
public final class PageRewriter {

    private static final Pattern CSS_URL = Pattern.compile("url\\(\\s*(['\"]?)([^'\")]+)\\1\\s*\\)");
    private static final Pattern CSS_IMPORT = Pattern.compile("@import\\s+(['\"])([^'\"]+)\\1");
    private static final String[] LAZY_ATTRS = {
            "data-src", "data-original", "data-lazy-src", "data-lazy", "data-url",
            "data-thumb", "data-thumb_url", "data-mediumthumb", "data-echo"};

    private PageRewriter() {}

    // ---------- URL-Helfer ----------
    public static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); }
        catch (UnsupportedEncodingException e) { return s; }
    }
    /** Seiten-Link durch den Proxy */
    public static String page(String abs) { return "/p?url=" + enc(abs); }
    /** Datei/Medien durch den Proxy (Bilder, Video, CSS) – mit Referer */
    public static String raw(String abs, String referer) {
        String path = abs.toLowerCase().contains(".m3u8") ? "/h/v.m3u8" : "/r";
        return path + "?url=" + enc(abs) + (referer != null ? "&ref=" + enc(referer) : "");
    }

    static String resolve(String base, String rel) {
        try {
            if (rel == null) return null;
            rel = rel.trim();
            if (rel.isEmpty() || rel.startsWith("data:") || rel.startsWith("javascript:")
                    || rel.startsWith("#") || rel.startsWith("mailto:") || rel.startsWith("tel:")) return null;
            if (rel.startsWith("//")) rel = URI.create(base).getScheme() + ":" + rel;
            return URI.create(base).resolve(rel.replace(" ", "%20")).toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** CSS-Text umschreiben: url(...) und @import ueber den Proxy */
    public static String rewriteCss(String css, String baseUrl) {
        Matcher m = CSS_URL.matcher(css);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String abs = resolve(baseUrl, m.group(2));
            String rep = abs == null ? m.group() : "url(\"" + raw(abs, null) + "\")";
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        Matcher im = CSS_IMPORT.matcher(sb.toString());
        StringBuffer sb2 = new StringBuffer();
        while (im.find()) {
            String abs = resolve(baseUrl, im.group(2));
            String rep = abs == null ? im.group() : "@import \"" + raw(abs, null) + "\"";
            im.appendReplacement(sb2, Matcher.quoteReplacement(rep));
        }
        im.appendTail(sb2);
        return sb2.toString();
    }

    /**
     * @param keepCss true = Turbo (Seiten-CSS behalten), false = Lesemodus (nur eigenes CSS)
     */
    public static String rewrite(Document doc, String pageUrl, List<VideoExtractor.Video> videos, boolean keepCss) {
        String host = "";
        try { host = URI.create(pageUrl).getHost(); } catch (Exception ignored) {}

        // 1) noscript-Inhalte auspacken (enthalten oft die "echten" Bilder)
        for (Element ns : doc.select("body noscript")) ns.unwrap();

        // 2) Scripts & aktive Inhalte entfernen
        doc.select("script, template, object, embed, applet, portal, base").remove();
        doc.select("link[rel~=(?i)(preload|prefetch|preconnect|dns-prefetch|modulepreload|manifest|icon|apple-touch-icon|alternate|amphtml)]").remove();
        doc.select("meta[http-equiv~=(?i)content-security-policy]").remove();

        // 3) iframes -> Link (Embeds/Player bleiben so erreichbar)
        for (Element f : doc.select("iframe, frame")) {
            String abs = resolve(pageUrl, f.attr("src"));
            if (abs != null && !looksLikeAd(abs)) {
                Element a = doc.createElement("a").attr("href", page(abs)).addClass("gob-embed")
                        .text("\u25B6 Eingebetteten Inhalt öffnen (" + shortHost(abs) + ")");
                f.replaceWith(a);
            } else {
                f.remove();
            }
        }

        // 4) on*-Handler und JS-Links entfernen
        for (Element el : doc.getAllElements()) {
            List<String> drop = new ArrayList<>();
            for (Attribute at : el.attributes()) {
                if (at.getKey().toLowerCase().startsWith("on")) drop.add(at.getKey());
            }
            for (String k : drop) el.removeAttr(k);
        }

        // 5) Links
        for (Element a : doc.select("a[href], area[href]")) {
            String href = a.attr("href").trim();
            if (href.startsWith("javascript:")) { a.removeAttr("href"); continue; }
            if (href.startsWith("#") || href.startsWith("mailto:") || href.startsWith("tel:")) continue;
            String abs = resolve(pageUrl, href);
            if (abs == null) continue;
            a.attr("href", page(abs));
            a.removeAttr("target");
        }

        // 6) Bilder (inkl. Lazy-Load)
        for (Element img : doc.select("img, input[type=image]")) {
            String src = null;
            for (String la : LAZY_ATTRS) {
                String v = img.attr(la);
                if (!v.isEmpty() && !v.startsWith("data:")) { src = v; break; }
            }
            if (src == null) {
                String ss = img.hasAttr("data-srcset") ? img.attr("data-srcset") : img.attr("srcset");
                if (!ss.isEmpty() && (img.attr("src").isEmpty() || img.attr("src").startsWith("data:"))) {
                    src = ss.split(",")[0].trim().split("\\s+")[0];
                }
            }
            if (src == null) src = img.attr("src");
            String abs = resolve(pageUrl, src);
            if (abs != null) img.attr("src", raw(abs, pageUrl));
            img.removeAttr("srcset").removeAttr("data-srcset").removeAttr("loading").removeAttr("sizes");
            img.removeClass("lazyload").removeClass("lazyimg").removeClass("lazy");
        }
        doc.select("picture > source").remove();

        // 7) Medien & Poster
        for (Element m : doc.select("video[src], audio[src], source[src], track[src]")) {
            String abs = resolve(pageUrl, m.attr("src"));
            if (abs != null) m.attr("src", raw(abs, pageUrl));
        }
        for (Element v : doc.select("video[poster]")) {
            String abs = resolve(pageUrl, v.attr("poster"));
            if (abs != null) v.attr("poster", raw(abs, pageUrl));
        }
        for (Element v : doc.select("video, audio")) {
            v.attr("controls", "");
            v.removeAttr("autoplay");
        }

        // 8) CSS
        if (keepCss) {
            for (Element l : doc.select("link[rel~=(?i)stylesheet]")) {
                String abs = resolve(pageUrl, l.attr("href"));
                if (abs != null) l.attr("href", raw(abs, pageUrl)); else l.remove();
                l.removeAttr("integrity").removeAttr("crossorigin").removeAttr("media");
            }
            for (Element s : doc.select("style")) {
                s.html(rewriteCss(s.data(), pageUrl));
            }
            for (Element el : doc.select("[style]")) {
                el.attr("style", rewriteCss(el.attr("style"), pageUrl));
            }
        } else {
            doc.select("link[rel~=(?i)stylesheet], style").remove();
            doc.select("[style]").removeAttr("style");
            doc.select("svg").remove(); // riesige Icon-SVGs ohne CSS
        }

        // 9) Formulare
        for (Element form : doc.select("form")) {
            String method = form.attr("method").trim().toLowerCase();
            String action = resolve(pageUrl, form.attr("action").isEmpty() ? pageUrl : form.attr("action"));
            if (action == null) action = pageUrl;
            if (method.equals("post")) {
                form.attr("action", "/post?url=" + enc(action));
            } else {
                form.attr("action", "/form");
                form.attr("method", "get");
                form.prependChild(doc.createElement("input").attr("type", "hidden")
                        .attr("name", "__gob_target").attr("value", action));
            }
            form.removeAttr("target");
        }

        // 10) meta refresh umleiten
        for (Element meta : doc.select("meta[http-equiv~=(?i)refresh]")) {
            String c = meta.attr("content");
            int i = c.toLowerCase().indexOf("url=");
            if (i >= 0) {
                String abs = resolve(pageUrl, c.substring(i + 4).replace("'", "").replace("\"", ""));
                if (abs != null) meta.attr("content", c.substring(0, i) + "url=" + page(abs));
            }
        }

        // 11) Head ergaenzen: Viewport + eigenes CSS
        Element head = doc.head();
        head.select("meta[name=viewport]").remove();
        head.prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1");
        head.prependElement("meta").attr("charset", "utf-8");
        head.appendElement("style").appendText(keepCss ? TURBO_CSS : LITE_CSS);

        // 12) Kopfzeile + Videobox oben einfuegen
        Element body = doc.body();
        StringBuilder top = new StringBuilder();
        top.append("<div id='gob-bar'>")
           .append(keepCss ? "\u26A1 Turbo" : "\uD83D\uDCD6 Lesemodus")
           .append(" · ").append(Entities.escape(host)).append("</div>");
        if (videos != null && !videos.isEmpty()) {
            VideoExtractor.Video def = VideoExtractor.pickDefault(videos);
            top.append("<div id='gob-video'>");
            if (def != null) {
                top.append("<video controls preload='metadata' playsinline src='")
                   .append(raw(def.url, pageUrl)).append("'></video>");
                top.append("<div class='gob-now'>Läuft: ").append(Entities.escape(def.label)).append("</div>");
            }
            top.append("<div class='gob-q'>Qualität: ");
            for (VideoExtractor.Video v : videos) {
                top.append("<a class='gob-btn' href='/watch?url=").append(enc(v.url))
                   .append("&ref=").append(enc(pageUrl))
                   .append("&label=").append(enc(v.label)).append("'>")
                   .append(Entities.escape(v.label)).append("</a> ");
            }
            top.append("</div></div>");
        }
        body.prepend(top.toString());

        doc.outputSettings().charset("UTF-8").prettyPrint(false);
        return "<!DOCTYPE html>" + doc.outerHtml();
    }

    private static boolean looksLikeAd(String u) {
        String l = u.toLowerCase();
        return l.contains("doubleclick") || l.contains("googlesyndication") || l.contains("/ads")
                || l.contains("adserver") || l.contains("exoclick") || l.contains("trafficjunky")
                || l.contains("juicyads") || l.contains("adsco.re") || l.contains("popads")
                || l.contains("tsyndicate") || l.contains("realsrv") || l.contains("magsrv");
    }

    static String shortHost(String u) {
        try { return URI.create(u).getHost(); } catch (Exception e) { return u; }
    }

    // Kopfzeile + Videobox (Turbo: Seiten-CSS bleibt, wir ergaenzen nur)
    private static final String COMMON_CSS =
            "#gob-bar{position:relative;z-index:99999;background:#111;color:#8f8;font:16px sans-serif;padding:6px 10px}"
          + "#gob-video{position:relative;z-index:99999;background:#000;padding:8px;text-align:center}"
          + "#gob-video video{width:100%;max-height:70vh;background:#000}"
          + ".gob-now{color:#ccc;font:16px sans-serif;margin:4px}"
          + ".gob-q{font:18px sans-serif;color:#fff;margin:6px 0}"
          + ".gob-btn{display:inline-block;background:#2a6;color:#fff!important;padding:10px 16px;margin:4px;"
          + "border-radius:8px;text-decoration:none;font-size:18px}"
          + ".gob-embed{display:block;background:#333;color:#fff!important;padding:14px;margin:8px 0;font-size:18px}";

    private static final String TURBO_CSS = COMMON_CSS
          + "img{opacity:1!important;visibility:visible!important}"
          + "html,body{overflow:auto!important;position:static!important}";

    private static final String LITE_CSS = COMMON_CSS
          + "body{font:20px/1.5 sans-serif;max-width:1000px;margin:0 auto;padding:0 12px;background:#fafafa;color:#111}"
          + "a{color:#0645ad}img{max-width:100%;height:auto}"
          + "a img{max-width:300px;vertical-align:middle;margin:4px}"
          + "nav ul,header ul,footer ul{padding-left:0}li{margin:4px 0}"
          + "input,select,textarea,button{font-size:20px;padding:6px}";
}
