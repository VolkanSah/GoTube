package de.gobrowser.lite;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Winzige Einstellungs-Ablage ohne Android-Abhaengigkeit (laeuft auch im PC-Test).
 * Auf der Brille steckt dahinter SharedPreferences (ProxyBoot setzt den Store), am PC ein Speicher-Map.
 */
final class Prefs {
    private Prefs() {}

    interface Store {
        String get(String key, String def);
        void put(String key, String value);
    }

    private static volatile Store store;
    private static final Map<String, String> MEM = new ConcurrentHashMap<String, String>();

    static void setStore(Store s) { store = s; }

    static String get(String key, String def) {
        Store s = store;
        if (s != null) return s.get(key, def);
        String v = MEM.get(key);
        return v == null ? def : v;
    }

    static void put(String key, String value) {
        Store s = store;
        if (s != null) s.put(key, value);
        else MEM.put(key, value);
    }

    /** "de" (Standard) oder "en". */
    static String lang() {
        String l = get("lang", "de");
        return "en".equals(l) ? "en" : "de";
    }

    static void setLang(String l) { put("lang", "en".equals(l) ? "en" : "de"); }

    /** Beim App-Start den Oculus Browser selbst oeffnen (nur wenn der Nutzer es eingeschaltet hat). */
    static boolean autoVr() { return "1".equals(get("autovr", "0")); }

    static void setAutoVr(boolean on) { put("autovr", on ? "1" : "0"); }

    /** Videoformate: "mp4" = nur MP4 zeigen (HLS nur wenn es keine MP4 gibt), "both" = beide zeigen, MP4 zuerst (Standard), "hls" = beide, HLS bevorzugt. */
    static String fmt() {
        String v = get("fmt", "both");
        return "mp4".equals(v) || "hls".equals(v) ? v : "both";
    }
    static void setFmt(String v) { put("fmt", "mp4".equals(v) || "hls".equals(v) ? v : "both"); }

    /** Ausgeblendete Aufloesungen (Standard 144, 240, 360). Aufloesungen werden auf Stufen gerundet (TubeEngine.BUCKETS). */
    static java.util.Set<Integer> qHidden() {
        java.util.Set<Integer> out = new java.util.HashSet<Integer>();
        for (String p : get("qoff", "144,240,360").split(",")) {
            try { if (!p.trim().isEmpty()) out.add(Integer.parseInt(p.trim())); } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    static void toggleQ(int h) {
        java.util.Set<Integer> s = qHidden();
        if (!s.remove(h)) s.add(h);
        StringBuilder b = new StringBuilder();
        for (int v : s) { if (b.length() > 0) b.append(','); b.append(v); }
        put("qoff", b.length() == 0 ? "-" : b.toString());   // "-" = nichts ausgeblendet (leer waere = Standard)
    }

    /** "straight" = Alle/kein Filter (Standard), "gay" oder "trans". */
    static String orient() {
        String v = get("orient", "straight");
        return "gay".equals(v) || "trans".equals(v) ? v : "straight";
    }
    static void setOrient(String v) { put("orient", "gay".equals(v) || "trans".equals(v) ? v : "straight"); }
}
