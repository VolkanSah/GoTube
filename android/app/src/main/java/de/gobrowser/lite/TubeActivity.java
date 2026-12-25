package de.gobrowser.lite;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Go Tube Hauptfenster (ab 2.2 mit breiter VR-Ansicht + direkter Uebergabe an den Oculus-VR-Browser).
 *
 *  - Breites 16:9-Fenster (1280x720dp) fuer vrshell.desktop / Oculus TV.
 *  - Auf Wunsch 1-Klick-Uebergabe von Video oder ganzer Seite an den Oculus Browser
 *    (dort uebernimmt beim Vollbild sofort der native Oculus-VR-Player fuer 2D/3D/180/360).
 *  - Kein Autostart, kein Systemproxy. "Beenden" (in der App oder im Browser) schaltet Server & Dienst sofort ab.
 */
public class TubeActivity extends Activity {

    static final String BASE = "http://127.0.0.1:" + ProxyServer.PORT;
    static final String HOME = BASE + "/tube";
    static final String UA_MARK = " GoTubeApp/2.4.1";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private ProgressBar progress;
    private TextView status;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private boolean retried;
    private boolean quitting;
    private long lastBack;
    private boolean wasDirect;

    // ------------------------------------------------------------------ Lebenszyklus
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ProxyServer.onQuit = () -> handler.post(this::quit);
        buildUi();
        final boolean fresh = savedInstanceState == null;
        startServerThen(() -> {
            if (web != null) web.loadUrl(HOME);
            // Nur wenn der Nutzer es in den Einstellungen eingeschaltet hat (Standard: aus)
            if (fresh && Prefs.autoVr()) openInVrBrowser(HOME);
        });
    }

    /** Server im Hintergrund-Thread starten (TLS + Vorlagen laden dauert), danach r im UI-Thread. */
    private void startServerThen(final Runnable r) {
        new Thread(() -> {
            try {
                ProxyBoot.ensureProxy(getApplicationContext());
                handler.post(() -> { if (!quitting) r.run(); });
            } catch (Throwable t) {
                ProxyLog.e("Start", t);
                handler.post(() -> showStatus("\u2716 Start fehlgeschlagen:\n" + t, true));
            }
        }, "GoTube-Start").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        ProxyServer.onQuit = () -> handler.post(this::quit);
        if (web != null) web.onResume();
        if (!quitting && !ProxyServer.isRunning()) startServerThen(() -> {});
    }

    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        // Nur stoppen, wenn nicht gerade absichtlich im VR-Browser weitergestreamt wird
        if (isFinishing() && !KeepAliveService.isActive()) ProxyBoot.stop();
        if (web != null) {
            try { root.removeView(web); web.destroy(); } catch (Throwable ignored) {}
            web = null;
        }
        super.onDestroy();
        if (quitting) android.os.Process.killProcess(android.os.Process.myPid());
    }

    /** "Beenden": Cookies (18+-Bestaetigung) sichern, Dienst + Server stoppen, App komplett schliessen. */
    private void quit() {
        if (quitting) return;
        quitting = true;
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
        KeepAliveService.stop(this);
        ProxyBoot.stop();
        finishAndRemoveTask();
    }

    // ------------------------------------------------------------------ VR-Browser & externe Player
    /**
     * Oeffnet eine lokale Go-Tube-URL (z.B. /tube/vr?... oder /tube) im Oculus Browser.
     * Startet vorher KeepAliveService, damit Android den lokalen Stream im Hintergrund nicht beendet.
     */
    private void openInVrBrowser(String pathOrUrl) {
        String target = (pathOrUrl == null || pathOrUrl.isEmpty()) ? HOME
                : (pathOrUrl.startsWith("http") ? pathOrUrl : BASE + (pathOrUrl.startsWith("/") ? pathOrUrl : "/" + pathOrUrl));
        KeepAliveService.start(this);

        // 1) Direkter Aufruf von Oculus Browser WebVRActivity (auf Unlocked Oculus Go verifiziert)
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(target));
            i.setComponent(new ComponentName("com.oculus.browser", "com.oculus.browser.WebVRActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            Toast.makeText(this, Lang.t("toast.vrbrowser"), Toast.LENGTH_SHORT).show();
            return;
        } catch (Throwable ignored) {}

        // 2) Allgemeiner Paket-Aufruf fuer neuere Oculus/Quest-Browser-Versionen
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(target));
            i.setPackage("com.oculus.browser");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            Toast.makeText(this, Lang.t("toast.vrbrowser"), Toast.LENGTH_SHORT).show();
            return;
        } catch (Throwable ignored) {}

        // 3) Ueber vrshell Panel-URI
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setComponent(new ComponentName("com.oculus.vrshell", "com.oculus.vrshell.MainActivity"));
            i.setData(Uri.parse("apk://com.oculus.browser"));
            i.putExtra("uri", target);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            Toast.makeText(this, Lang.t("toast.vrbrowser"), Toast.LENGTH_SHORT).show();
            return;
        } catch (Throwable ignored) {}

        // 4) Fallback fuer andere Android-Geraete (Standard-Browser)
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(target));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, Lang.t("toast.novr"), Toast.LENGTH_LONG).show();
        }
    }

    /** Uebergibt den lokalen Stream (mit Referer + Range) an DeoVR, VLC, Skybox oder Kodi. */
    private void openExternalPlayer(String srcPath, boolean hls) {
        if (srcPath == null || srcPath.isEmpty()) return;
        String streamUrl = srcPath.startsWith("http") ? srcPath : BASE + srcPath;
        KeepAliveService.start(this);
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.parse(streamUrl), hls ? "application/x-mpegURL" : "video/mp4");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, Lang.t("toast.noplayer"), Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ Oberflaeche
    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0f1115"));

        try {
            web = new WebView(this);
            setupWebView();
            root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Throwable t) {
            ProxyLog.e("WebView", t);
            web = null;
        }

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.TOP));

        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(Color.parseColor("#0f1115"));
        status.setPadding(dp(30), dp(30), dp(30), dp(30));
        root.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        if (web == null) showNoWebView();
        else showStatus("\uD83D\uDD25 Go Tube\n\nstarte …", false);
    }

    private void showStatus(String text, boolean withButtons) {
        status.setText(text);
        status.setVisibility(View.VISIBLE);
        if (withButtons) addFallbackButtons();
    }

    private void hideStatus() {
        status.setVisibility(View.GONE);
        if (web != null) web.requestFocus();
    }

    private void showNoWebView() {
        showStatus("\u26A0 System-WebView fehlt.\n\n"
                + "Go Tube läuft auf:\n" + HOME + "\n\nDu kannst direkt im Oculus VR-Browser öffnen:", true);
    }

    private void addFallbackButtons() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.addView(button("\uD83E\uDD7D Im VR-Browser öffnen", Color.parseColor("#7a3cff"), () -> openInVrBrowser(HOME)));
        box.addView(button("\uD83D\uDD04 Neu starten", Color.parseColor("#2a3140"), this::recreate));
        box.addView(button("\u2716 Beenden", Color.parseColor("#e0245e"), this::quit));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.bottomMargin = dp(40);
        root.addView(box, lp);
        if (box.getChildCount() > 0) box.getChildAt(0).requestFocus();
    }

    private Button button(String text, int color, Runnable r) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        b.setFocusable(true);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(72));
        lp.setMargins(dp(10), 0, dp(10), 0);
        b.setPadding(dp(20), 0, dp(20), 0);
        b.setLayoutParams(lp);
        return b;
    }

    // ------------------------------------------------------------------ WebView
    @SuppressWarnings("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccess(false);
        s.setGeolocationEnabled(false);
        s.setUserAgentString(s.getUserAgentString() + UA_MARK);
        web.setBackgroundColor(Color.parseColor("#0f1115"));
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        CookieManager.getInstance().setAcceptCookie(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleNav(request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleNav(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progress.setVisibility(View.VISIBLE);
                boolean direct = url != null && url.startsWith("http") && !url.startsWith(BASE);
                if (wasDirect && !direct) Network.invalidate();
                wasDirect = direct;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                if (url != null && url.startsWith(BASE)) {
                    retried = false;
                    if (status.getVisibility() == View.VISIBLE && ProxyServer.isRunning()) hideStatus();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame() && req.getUrl().toString().startsWith(BASE) && !retried) {
                    retried = true;
                    final String failed = req.getUrl().toString();
                    startServerThen(() -> { if (web != null) web.loadUrl(failed); });
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) { progress.setProgress(p); }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view;
                customCallback = callback;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() { closeCustomView(); }
        });
    }

    private void closeCustomView() {
        if (customView == null) return;
        root.removeView(customView);
        customView = null;
        if (customCallback != null) customCallback.onCustomViewHidden();
        customCallback = null;
        if (web != null) web.requestFocus();
    }

    private boolean handleNav(String url) {
        if (url == null) return true;
        String cur = web != null ? web.getUrl() : null;
        boolean inLogin = cur != null && cur.startsWith("http") && !cur.startsWith(BASE);
        String portal = Network.portalUrl();
        if (!url.startsWith(BASE) && (inLogin || url.equals(portal))) {
            return !(url.startsWith("http://") || url.startsWith("https://"));
        }
        if (url.startsWith(BASE)) {
            Uri u = Uri.parse(url);
            String p = u.getPath() == null ? "/" : u.getPath();
            if (p.equals("/tube/quit")) { quit(); return true; }
            if (p.equals("/tube/open-vr")) { openInVrBrowser(u.getQueryParameter("path")); return true; }
            if (p.equals("/tube/ext")) {
                openExternalPlayer(u.getQueryParameter("src"), "1".equals(u.getQueryParameter("hls")));
                return true;
            }
            if (p.equals("/r") || p.startsWith("/h/") || p.equals("/tube/play")) { openPlayer(url); return true; }
            if (p.equals("/tube/m3u")) {
                Toast.makeText(this, "Playlists sind für Kodi/VLC gedacht – oben „DeoVR / VLC“ oder ein Video wählen.",
                        Toast.LENGTH_LONG).show();
                return true;
            }
            return false;
        }
        if (url.startsWith("http://") || url.startsWith("https://")) {
            if (web != null) web.loadUrl(BASE + PageRewriter.page(url));
            return true;
        }
        return !(url.startsWith("data:") || url.startsWith("about:"));
    }

    private void openPlayer(String url) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.setData(Uri.parse(url));
        String title = web != null ? web.getTitle() : null;
        if (title != null) i.putExtra(PlayerActivity.EXTRA_TITLE, title);
        startActivity(i);
    }

    private void js(String code) {
        if (web != null) web.evaluateJavascript("try{" + code + "}catch(e){}", null);
    }

    // ------------------------------------------------------------------ Tasten (Gamepad / Tastatur)
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (web != null && customView == null && status.getVisibility() != View.VISIBLE) {
            int k = e.getKeyCode();
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
            switch (k) {
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    web.dispatchKeyEvent(new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(),
                            KeyEvent.KEYCODE_ENTER, e.getRepeatCount(), e.getMetaState()));
                    return true;
                case KeyEvent.KEYCODE_BUTTON_B:
                    if (!down) onBackPressed();
                    return true;
                case KeyEvent.KEYCODE_BUTTON_Y:
                    if (down) js("gtSearch()");
                    return true;
                case KeyEvent.KEYCODE_BUTTON_L1:
                case KeyEvent.KEYCODE_PAGE_UP:
                    if (down) js("gtPage(-1)");
                    return true;
                case KeyEvent.KEYCODE_BUTTON_R1:
                case KeyEvent.KEYCODE_PAGE_DOWN:
                    if (down) js("gtPage(1)");
                    return true;
                case KeyEvent.KEYCODE_BUTTON_START:
                case KeyEvent.KEYCODE_MOVE_HOME:
                    if (down) web.loadUrl(HOME);
                    return true;
                default:
                    break;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) { closeCustomView(); return; }
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2500) { quit(); return; }
        lastBack = now;
        Toast.makeText(this, "Nochmal Zurück = Go Tube komplett beenden", Toast.LENGTH_SHORT).show();
    }
}
