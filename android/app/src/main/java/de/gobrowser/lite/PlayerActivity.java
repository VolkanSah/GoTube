package de.gobrowser.lite;

import android.app.Activity;
import android.graphics.Color;
import android.media.MediaPlayer;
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
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

/**
 * Eingebauter Video-Player (Android MediaPlayer: MP4 und HLS).
 * Holt das Video ueber den lokalen Go-Tube-Server (/r bzw. /h/v.m3u8), der Referer/Cookies setzt.
 *
 * Tasten: A/Enter/Mitte = Pause/Weiter · links/rechts = 10 s · hoch/runter = 1 min · B/Zurueck = schliessen
 */
public class PlayerActivity extends Activity {

    static final String EXTRA_TITLE = "title";
    private static final int OSD_MS = 3500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private VideoView video;
    private TextView osd;
    private ProgressBar spin;
    private String title = "";
    private boolean failed;
    private int resumeAt = -1;
    private int seekTarget = -1;
    private long lastSeek;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (osd.getVisibility() == View.VISIBLE && !failed) osd.setText(osdText());
            handler.postDelayed(this, 500);
        }
    };
    private final Runnable hideOsd = () -> { if (!failed && video.isPlaying()) osd.setVisibility(View.GONE); };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String t = getIntent().getStringExtra(EXTRA_TITLE);
        if (t != null) title = t;
        Uri uri = getIntent().getData();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        spin = new ProgressBar(this);
        root.addView(spin, new FrameLayout.LayoutParams(dp(80), dp(80), Gravity.CENTER));

        osd = new TextView(this);
        osd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        osd.setTextColor(Color.WHITE);
        osd.setBackgroundColor(Color.parseColor("#B0000000"));
        osd.setPadding(dp(24), dp(14), dp(24), dp(14));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(osd, lp);
        setContentView(root);

        MediaController mc = new MediaController(this);      // fuer Taps / Maus
        mc.setAnchorView(video);
        video.setMediaController(mc);

        video.setOnPreparedListener(mp -> {
            spin.setVisibility(View.GONE);
            mp.setOnInfoListener((p, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) spin.setVisibility(View.VISIBLE);
                else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)
                    spin.setVisibility(View.GONE);
                return false;
            });
            if (resumeAt > 0) { video.seekTo(resumeAt); resumeAt = -1; }
            video.start();
            showOsd();
        });
        video.setOnErrorListener((mp, what, extra) -> {
            failed = true;
            spin.setVisibility(View.GONE);
            osd.setText("\u2716 Das Video lässt sich nicht abspielen (Fehler " + what + "/" + extra + ").\n"
                    + "Zurück und eine andere Qualität wählen – z. B. MP4 statt HLS oder eine kleinere Auflösung.");
            osd.setVisibility(View.VISIBLE);
            ProxyLog.i("Player-Fehler " + what + "/" + extra + " bei " + getIntent().getData());
            return true;    // keinen System-Dialog zeigen
        });
        video.setOnCompletionListener(mp -> {
            osd.setText("\u23F9 Ende · Zurück = zur Liste · A = nochmal");
            osd.setVisibility(View.VISIBLE);
        });

        if (uri == null) { finish(); return; }
        osd.setText("\u23F3 lade … " + title);
        video.setVideoURI(uri);
        video.requestFocus();
        handler.post(tick);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private static String time(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000, h = s / 3600, m = (s / 60) % 60;
        s %= 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s)
                     : String.format(java.util.Locale.ROOT, "%d:%02d", m, s);
    }

    private String osdText() {
        int pos = seekTarget >= 0 ? seekTarget : video.getCurrentPosition();
        return (video.isPlaying() ? "\u25B6 " : "\u23F8 ") + time(pos) + " / " + time(video.getDuration())
                + "   " + title + "\nA = Pause · \u25C0\u25B6 10 s · \u25B2\u25BC 1 min · B = zurück";
    }

    private void showOsd() {
        if (failed) return;
        osd.setText(osdText());
        osd.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideOsd);
        handler.postDelayed(hideOsd, OSD_MS);
    }

    private void togglePause() {
        if (failed) return;
        if (video.isPlaying()) {
            video.pause();
            handler.removeCallbacks(hideOsd);
            osd.setText(osdText());
            osd.setVisibility(View.VISIBLE);       // pausiert: Anzeige bleibt
        } else {
            video.start();
            showOsd();
        }
    }

    /** Mehrfaches Druecken schnell hintereinander summiert sich. */
    private void seekBy(int deltaMs) {
        if (failed) return;
        long now = System.currentTimeMillis();
        int base = (seekTarget >= 0 && now - lastSeek < 1500) ? seekTarget : video.getCurrentPosition();
        int dur = video.getDuration();
        int to = Math.max(0, base + deltaMs);
        if (dur > 0) to = Math.min(to, Math.max(0, dur - 2000));
        seekTarget = to;
        lastSeek = now;
        video.seekTo(to);
        handler.postDelayed(() -> { if (System.currentTimeMillis() - lastSeek >= 1400) seekTarget = -1; }, 1500);
        showOsd();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (k) {
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_BUTTON_X:
                if (down && e.getRepeatCount() == 0) togglePause();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_BUTTON_L1:
                if (down) seekBy(-10_000);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_BUTTON_R1:
                if (down) seekBy(10_000);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) seekBy(60_000);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) seekBy(-60_000);
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
                if (!down) finish();
                return true;
            default:
                return super.dispatchKeyEvent(e);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    protected void onPause() {
        if (video.isPlaying() || video.getCurrentPosition() > 0) resumeAt = video.getCurrentPosition();
        video.pause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (resumeAt > 0 && !failed) { video.seekTo(resumeAt); video.start(); }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try { video.stopPlayback(); } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
