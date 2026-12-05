package de.gobrowser.lite;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lesezeichen mit Ordnern (Stern in der Kopfzeile). Android-frei, speichert in eine JSON-Datei.
 *
 *  - Eintrag: id, title, url (ORIGINAL-Adresse des Portals, damit der Export auch im normalen Browser geht),
 *    app (optional: interne GoTube-Seite, z. B. eine Suche), thumb, folder ("" = ohne Ordner), added.
 *  - Export: Netscape-Lesezeichen-HTML (das Format von Firefox/Chrome), nur mit Original-Adressen, nie 127.0.0.1.
 *  - Import: dasselbe Format (Firefox/Chrome/Edge-Export). Ordner werden uebernommen, verschachtelte Ordner
 *    als "A / B" zusammengefasst. Doppelte Adressen werden uebersprungen.
 */
final class Bookmarks {
    private Bookmarks() {}

    static final class Item {
        String id, title, url, app = "", thumb = "", folder = "";
        long added;
    }

    /** Ordner fuer bookmarks.json (ProxyBoot setzt ihn; null = nur Speicher, z.B. PC-Test). */
    static volatile File dir;
    /** Ordner, aus dem "Import aus Datei" liest / in den "Export" schreibt (z. B. .../files/bookmarks). */
    static volatile File exchangeDir;

    private static final List<Item> ITEMS = new ArrayList<Item>();
    private static final List<String> FOLDERS = new ArrayList<String>();
    private static boolean loaded;

    // ------------------------------------------------------------------ Zugriff
    static synchronized List<Item> items() { ensureLoaded(); return new ArrayList<Item>(ITEMS); }
    static synchronized List<String> folders() { ensureLoaded(); return new ArrayList<String>(FOLDERS); }
    static synchronized int count() { ensureLoaded(); return ITEMS.size(); }

    static synchronized Item findByUrl(String url) {
        ensureLoaded();
        String n = norm(url);
        for (Item it : ITEMS) if (norm(it.url).equals(n)) return it;
        return null;
    }

    /** Stern: hinzufuegen, falls noch nicht da, sonst entfernen. Liefert true, wenn jetzt gemerkt. */
    static synchronized boolean toggle(String title, String url, String app, String thumb) {
        ensureLoaded();
        Item ex = findByUrl(url);
        if (ex != null) { ITEMS.remove(ex); save(); return false; }
        addInternal(title, url, app, thumb, "");
        save();
        return true;
    }

    static synchronized void rename(String id, String title) {
        ensureLoaded();
        Item it = byId(id);
        if (it != null && title != null && !title.trim().isEmpty()) { it.title = clip(title.trim(), 200); save(); }
    }

    static synchronized void move(String id, String folder) {
        ensureLoaded();
        Item it = byId(id);
        if (it == null) return;
        String f = folder == null ? "" : folder.trim();
        if (!f.isEmpty() && !FOLDERS.contains(f)) FOLDERS.add(f);
        it.folder = f;
        save();
    }

    static synchronized void delete(String id) {
        ensureLoaded();
        Item it = byId(id);
        if (it != null) { ITEMS.remove(it); save(); }
    }

    static synchronized void addFolder(String name) {
        ensureLoaded();
        String n = name == null ? "" : clip(name.trim(), 80);
        if (!n.isEmpty() && !FOLDERS.contains(n)) { FOLDERS.add(n); save(); }
    }

    static synchronized void renameFolder(String old, String name) {
        ensureLoaded();
        String n = name == null ? "" : clip(name.trim(), 80);
        int i = FOLDERS.indexOf(old);
        if (i < 0 || n.isEmpty()) return;
        if (FOLDERS.contains(n)) {                      // Zusammenfuehren
            FOLDERS.remove(i);
        } else {
            FOLDERS.set(i, n);
        }
        for (Item it : ITEMS) if (it.folder.equals(old)) it.folder = n;
        save();
    }

    /** Ordner loeschen: Eintraege wandern nach "ohne Ordner" (es geht nie ein Lesezeichen verloren). */
    static synchronized void deleteFolder(String name) {
        ensureLoaded();
        FOLDERS.remove(name);
        for (Item it : ITEMS) if (it.folder.equals(name)) it.folder = "";
        save();
    }

    private static Item byId(String id) {
        if (id == null) return null;
        for (Item it : ITEMS) if (it.id.equals(id)) return it;
        return null;
    }

    private static Item addInternal(String title, String url, String app, String thumb, String folder) {
        Item it = new Item();
        it.id = Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1296), 36);
        it.title = clip(title == null || title.trim().isEmpty() ? url : title.trim(), 200);
        it.url = url;
        it.app = app == null ? "" : app;
        it.thumb = thumb == null ? "" : thumb;
        it.folder = folder == null ? "" : folder;
        it.added = System.currentTimeMillis();
        ITEMS.add(0, it);
        return it;
    }

    // ------------------------------------------------------------------ Export / Import (Netscape-HTML)
    static synchronized String exportHtml() {
        ensureLoaded();
        StringBuilder b = new StringBuilder();
        b.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n<!-- Von GoTube erzeugt. Nur Original-Adressen, keine lokalen Links. -->\n")
         .append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n<TITLE>GoTube Lesezeichen</TITLE>\n<H1>GoTube Lesezeichen</H1>\n<DL><p>\n");
        for (Item it : ITEMS) if (it.folder.isEmpty() && exportable(it)) line(b, it, "    ");
        for (String f : FOLDERS) {
            StringBuilder inner = new StringBuilder();
            for (Item it : ITEMS) if (it.folder.equals(f) && exportable(it)) line(inner, it, "        ");
            if (inner.length() == 0) continue;
            b.append("    <DT><H3>").append(esc(f)).append("</H3>\n    <DL><p>\n").append(inner).append("    </DL><p>\n");
        }
        return b.append("</DL><p>\n").toString();
    }

    static synchronized int exportableCount() {
        ensureLoaded();
        int n = 0;
        for (Item it : ITEMS) if (exportable(it)) n++;
        return n;
    }

    private static boolean exportable(Item it) {
        String u = it.url == null ? "" : it.url.toLowerCase(Locale.ROOT);
        return (u.startsWith("http://") || u.startsWith("https://")) && !u.contains("://127.0.0.1") && !u.contains("://localhost");
    }

    private static void line(StringBuilder b, Item it, String indent) {
        b.append(indent).append("<DT><A HREF=\"").append(esc(it.url)).append("\" ADD_DATE=\"").append(it.added / 1000L).append("\">")
         .append(esc(it.title)).append("</A>\n");
    }

    private static final Pattern TOKEN = Pattern.compile(
            "(?is)<h3[^>]*>(.*?)</h3>|<a\\s[^>]*?href\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))[^>]*>(.*?)</a>|(<dl[^>]*>)|(</dl\\s*>)");

    /** Liest Netscape-Lesezeichen-HTML. Liefert die Zahl neu hinzugefuegter Eintraege. */
    static synchronized int importHtml(String html) {
        ensureLoaded();
        if (html == null) return 0;
        List<String> stack = new ArrayList<String>();    // je <DL>: Ordnername oder ""
        String pending = null;
        int added = 0;
        Matcher m = TOKEN.matcher(html);
        while (m.find()) {
            if (m.group(1) != null) {                    // <H3>Ordner</H3>
                pending = unesc(strip(m.group(1))).trim();
            } else if (m.group(6) != null) {             // <DL>
                stack.add(pending == null ? "" : pending);
                pending = null;
            } else if (m.group(7) != null) {             // </DL>
                if (!stack.isEmpty()) stack.remove(stack.size() - 1);
            } else {                                     // <A HREF>
                String href = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
                href = unesc(href == null ? "" : href.trim());
                String low = href.toLowerCase(Locale.ROOT);
                if (!(low.startsWith("http://") || low.startsWith("https://"))) continue;   // place:, javascript:, about: ...
                if (findByUrl(href) != null) continue;
                String title = unesc(strip(m.group(5))).trim();
                StringBuilder path = new StringBuilder();
                for (String s : stack) {
                    if (s.isEmpty() || isRootName(s)) continue;
                    if (path.length() > 0) path.append(" / ");
                    path.append(s);
                }
                String folder = clip(path.toString(), 80);
                if (!folder.isEmpty() && !FOLDERS.contains(folder)) FOLDERS.add(folder);
                addInternal(title, href, "", "", folder);
                added++;
            }
        }
        if (added > 0) save();
        return added;
    }

    /** Firefox/Chrome-Wurzelordner nicht als eigenen Ordner mitnehmen. */
    private static boolean isRootName(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        return l.equals("bookmarks menu") || l.equals("lesezeichen-men\u00FC") || l.equals("lesezeichenmen\u00FC")
                || l.equals("bookmarks bar") || l.equals("bookmarks toolbar") || l.equals("lesezeichen-symbolleiste")
                || l.equals("lesezeichenleiste") || l.equals("gotube lesezeichen") || l.equals("bookmarks")
                || l.equals("favorites bar") || l.equals("favoriten");
    }

    /** Export in den Austauschordner schreiben (fuer adb pull); liefert den Pfad oder null. */
    static String writeExportFile() {
        File d = exchangeDir;
        if (d == null) return null;
        try {
            if (!d.isDirectory() && !d.mkdirs()) return null;
            File f = new File(d, "gotube-bookmarks.html");
            try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) { w.write(exportHtml()); }
            return f.getAbsolutePath();
        } catch (Exception e) {
            ProxyLog.e("Export schreiben", e);
            return null;
        }
    }

    /** Import aus dem Austauschordner: alle *.html / *.htm darin. Liefert Anzahl neuer Eintraege oder -1 (kein Ordner/keine Datei). */
    static int importFromExchangeDir() {
        File d = exchangeDir;
        File[] fs = d == null ? null : d.listFiles();
        if (fs == null) return -1;
        int total = 0;
        boolean any = false;
        for (File f : fs) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (!(n.endsWith(".html") || n.endsWith(".htm")) || n.equals("gotube-bookmarks.html")) continue;
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (FileInputStream in = new FileInputStream(f)) {
                    byte[] buf = new byte[8192]; int r;
                    while ((r = in.read(buf)) != -1) bo.write(buf, 0, r);
                }
                total += importHtml(bo.toString("UTF-8"));
                any = true;
            } catch (Exception e) {
                ProxyLog.e("Import " + f.getName(), e);
            }
        }
        return any ? total : -1;
    }

    // ------------------------------------------------------------------ Speicher
    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        File f = file();
        if (f == null || !f.isFile()) return;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[8192]; int r;
                while ((r = in.read(buf)) != -1) bo.write(buf, 0, r);
            }
            JSONObject o = new JSONObject(bo.toString("UTF-8"));
            JSONArray fo = o.optJSONArray("folders");
            if (fo != null) for (int i = 0; i < fo.length(); i++) FOLDERS.add(fo.getString(i));
            JSONArray a = o.optJSONArray("items");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Item it = new Item();
                it.id = j.getString("id"); it.title = j.optString("title", ""); it.url = j.getString("url");
                it.app = j.optString("app", ""); it.thumb = j.optString("thumb", ""); it.folder = j.optString("folder", "");
                it.added = j.has("added") ? j.getLong("added") : 0L;
                ITEMS.add(it);
            }
        } catch (Exception e) {
            ProxyLog.e("Lesezeichen laden", e);
        }
    }

    private static File file() { File d = dir; return d == null ? null : new File(d, "bookmarks.json"); }

    private static void save() {
        File f = file();
        if (f == null) return;
        try {
            JSONObject o = new JSONObject();
            JSONArray fo = new JSONArray();
            for (String s : FOLDERS) fo.put(s);
            o.put("folders", fo);
            JSONArray a = new JSONArray();
            for (Item it : ITEMS) {
                JSONObject j = new JSONObject();
                j.put("id", it.id); j.put("title", it.title); j.put("url", it.url);
                j.put("app", it.app); j.put("thumb", it.thumb); j.put("folder", it.folder); j.put("added", it.added);
                a.put(j);
            }
            o.put("items", a);
            if (!f.getParentFile().isDirectory()) f.getParentFile().mkdirs();
            File tmp = new File(f.getParentFile(), "bookmarks.json.tmp");
            try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8")) { w.write(o.toString()); }
            if (!tmp.renameTo(f)) {               // aeltere Android-Versionen: erst loeschen
                f.delete();
                tmp.renameTo(f);
            }
        } catch (Exception e) {
            ProxyLog.e("Lesezeichen speichern", e);
        }
    }

    // ------------------------------------------------------------------ Helfer
    private static String norm(String u) {
        if (u == null) return "";
        String s = u.trim();
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String clip(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    private static String strip(String s) { return s == null ? "" : s.replaceAll("(?s)<[^>]*>", ""); }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String unesc(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&amp;", "&");
    }
}
