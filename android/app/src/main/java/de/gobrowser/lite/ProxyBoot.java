package de.gobrowser.lite;

import android.content.Context;

/**
 * Startet und stoppt den lokalen Go-Tube-Server.
 * Seit 2.1: KEIN Hintergrund-Dienst mehr. Der Server lebt nur, solange die App offen ist
 * (TubeActivity startet ihn, beim Schliessen wird er gestoppt).
 */
final class ProxyBoot {
    private ProxyBoot() {}

    /** Startet den Proxy (idempotent). Kann aus Activity und Service aufgerufen werden. */
    public static synchronized void ensureProxy(Context ctx) {
        initPrefsAndCache(ctx.getApplicationContext());
        if (SiteRegistry.size() == 0) loadTemplates(ctx.getApplicationContext());
        if (!ProxyServer.isRunning()) {
            ProxyServer.startOnce(TlsSetup.buildClient(ctx.getApplicationContext()));
        }
    }

    /** Einstellungen (SharedPreferences) und Listen-Cache auf der Platte einrichten. */
    private static void initPrefsAndCache(Context ctx) {
        final android.content.SharedPreferences sp = ctx.getSharedPreferences("gotube", Context.MODE_PRIVATE);
        Prefs.setStore(new Prefs.Store() {
            @Override public String get(String key, String def) { return sp.getString(key, def); }
            @Override public void put(String key, String value) { sp.edit().putString(key, value).apply(); }
        });
        TubeEngine.cacheDir = new java.io.File(ctx.getCacheDir(), "lists");
        Bookmarks.dir = ctx.getFilesDir();                                   // intern: bleibt bei App-Updates erhalten
        java.io.File ex = ctx.getExternalFilesDir("bookmarks");              // .../files/bookmarks (adb push/pull)
        if (ex != null) Bookmarks.exchangeDir = ex;
    }

    /** Portal-Vorlagen: eingebaute (assets/sites) + eigene im App-Ordner auf der Brille. */
    private static void loadTemplates(Context ctx) {
        try {
            String[] files = ctx.getAssets().list("sites");
            if (files != null) {
                java.util.Arrays.sort(files);
                for (String f : files) {
                    if (!f.endsWith(".json")) continue;
                    try (java.io.InputStream in = ctx.getAssets().open("sites/" + f)) { SiteRegistry.add(f, in); }
                }
            }
        } catch (java.io.IOException e) {
            ProxyLog.e("Vorlagen (assets)", e);
        }
        java.io.File ext = ctx.getExternalFilesDir("sites");   // /sdcard/Android/data/de.gobrowser.lite/files/sites
        if (ext != null) {
            if (!ext.exists()) ext.mkdirs();
            SiteRegistry.loadDir(ext);
        }
        ProxyLog.i(SiteRegistry.size() + " Portal-Vorlagen geladen");
    }

    /** Server stoppen (App wird geschlossen). */
    static synchronized void stop() {
        ProxyServer.stopAll();
    }
}
