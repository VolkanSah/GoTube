package de.gobrowser.lite;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Alle bekannten Portale. Vorlagen kommen aus:
 *   1) der APK (assets/sites/*.json)
 *   2) einem Ordner auf der Brille – eigene/neue Vorlagen ohne neue APK:
 *      /sdcard/Android/data/de.gobrowser.lite/files/sites/*.json  (per adb push)
 * Gleiche id im Ordner ueberschreibt die eingebaute Vorlage.
 */
public final class SiteRegistry {

    private static final Map<String, SiteTemplate> SITES =
            Collections.synchronizedMap(new LinkedHashMap<String, SiteTemplate>());

    private SiteRegistry() {}

    public static void add(String name, InputStream in) {
        try {
            String json = readAll(in);
            SiteTemplate t = SiteTemplate.parse(new JSONObject(json));
            SITES.put(t.id, t);
        } catch (Exception e) {
            ProxyLog.e("Vorlage " + name, e);
        }
    }

    public static void loadDir(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        java.util.Arrays.sort(files);
        for (File f : files) {
            if (!f.getName().endsWith(".json")) continue;
            try (InputStream in = new FileInputStream(f)) {
                add(f.getName(), in);
                ProxyLog.i("Eigene Vorlage geladen: " + f.getName());
            } catch (IOException e) {
                ProxyLog.e("Vorlage " + f, e);
            }
        }
    }

    public static List<SiteTemplate> all() {
        synchronized (SITES) { return new ArrayList<>(SITES.values()); }
    }

    public static SiteTemplate get(String id) {
        return id == null ? null : SITES.get(id);
    }

    /** Welches Portal kennt diese Video-URL? */
    public static SiteTemplate forVideoUrl(String url) {
        for (SiteTemplate t : all()) if (t.isVideoUrl(url)) return t;
        return null;
    }

    public static int size() { return SITES.size(); }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }
}
