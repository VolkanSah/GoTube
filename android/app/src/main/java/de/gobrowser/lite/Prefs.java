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
}
