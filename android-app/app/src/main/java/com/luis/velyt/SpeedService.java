package com.luis.velyt;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;
import java.util.Locale;

public class SpeedService extends AccessibilityService {

    static final String YT = "com.google.android.youtube";
    static final String TAG = "VYT";
    static final float MIN = 0.25f, MAX = 4f, STEP = 0.25f;

    final Handler h = new Handler(Looper.getMainLooper());
    Overlay overlay;
    Automator automator;
    MediaSessionManager msm;
    AudioManager audio;
    MediaController yt;
    boolean sessionPerm;
    boolean ytForeground;
    long lastAudio;
    float target = 1f;
    boolean pending;
    boolean scheduled;
    boolean covering;
    int coverSeq;
    boolean needBubble = true;
    String shownKey;
    long leftYtAt;
    float lastSessionSpeed = -1f;
    boolean connected;

    // Cerrado con la X
    boolean hideVideo;        // hasta el próximo video
    boolean hideUntilReopen;  // hasta salir de YouTube y volver
    String hiddenKey;
    long inactiveSince;

    private final MediaController.Callback controllerCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { onSessionState(s); evaluate(); }
        @Override public void onMetadataChanged(MediaMetadata m) { evaluate(); }
        @Override public void onSessionDestroyed() { setController(null); evaluate(); }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsCb = this::onSessions;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            periodic();
            h.postDelayed(this, 1000);
        }
    };

    private final Runnable applyRun = this::apply;
    private final Runnable hideRun = () -> { hidePending = false; if (overlay != null) overlay.hide(); };
    private final Runnable uncoverRun = () -> { if (overlay != null) overlay.uncover(); };
    private boolean hidePending;

    @Override
    protected void onServiceConnected() {
        connected = true;
        overlay = new Overlay(this);
        automator = new Automator(this);
        msm = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        trySessions();
        h.post(tick);
        instance = this;
        D.i("VYT_READY");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (!connected) return;
        int t = e.getEventType();
        if (t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || t == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (!updateForeground() && t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getPackageName() != null) {
                String p = e.getPackageName().toString();
                if (!p.equals(getPackageName()) && !p.equals("com.android.systemui")) setYtForeground(YT.equals(p));
            }
            evaluate();
        }
    }

    @Override public void onInterrupt() { }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (overlay != null) h.postDelayed(overlay::rotated, 300);
    }

    @Override
    public void onDestroy() {
        connected = false;
        h.removeCallbacksAndMessages(null);
        if (instance == this) instance = null;
        try { notifyHidden(false); } catch (Exception ignored) { }
        if (overlay != null) { overlay.uncover(); overlay.hide(); }
        if (msm != null && sessionPerm) {
            try { msm.removeOnActiveSessionsChangedListener(sessionsCb); } catch (Exception ignored) { }
        }
        setController(null);
        super.onDestroy();
    }

    // ---------- ¿Hay un video en YouTube? ----------

    void trySessions() {
        if (sessionPerm || msm == null) return;
        try {
            ComponentName cn = new ComponentName(this, MediaListener.class);
            msm.addOnActiveSessionsChangedListener(sessionsCb, cn, h);
            sessionPerm = true;
            onSessions(msm.getActiveSessions(cn));
            D.i("VYT_SESSIONS ok");
        } catch (SecurityException ex) {
            sessionPerm = false;
        }
    }

    void onSessions(List<MediaController> list) {
        MediaController found = null;
        if (list != null) {
            for (MediaController c : list) {
                if (YT.equals(c.getPackageName())) { found = c; break; }
            }
        }
        setController(found);
        evaluate();
    }

    void setController(MediaController c) {
        if (yt != null && c != null && yt.getSessionToken().equals(c.getSessionToken())) return;
        if (yt != null) {
            try { yt.unregisterCallback(controllerCb); } catch (Exception ignored) { }
        }
        yt = c;
        lastSessionSpeed = -1f;
        if (yt != null) {
            yt.registerCallback(controllerCb, h);
            onSessionState(yt.getPlaybackState());
        }
    }

    void onSessionState(PlaybackState s) {
        if (s == null || automator == null) return;
        float sp = s.getPlaybackSpeed();
        if (sp <= 0f) return;
        // Si la velocidad cambió desde YouTube (no por nosotros), la reflejamos.
        if (lastSessionSpeed > 0f && Math.abs(sp - lastSessionSpeed) > 0.01f && !automator.busy && !scheduled) {
            target = clamp(sp);
            overlay.setSpeed(target);
            lastApplied = -1f;
        }
        lastSessionSpeed = sp;
    }

    boolean videoActive() {
        if (yt != null) {
            PlaybackState s = yt.getPlaybackState();
            if (s == null) return false;
            switch (s.getState()) {
                case PlaybackState.STATE_PLAYING:
                case PlaybackState.STATE_PAUSED:
                case PlaybackState.STATE_BUFFERING:
                case PlaybackState.STATE_CONNECTING:
                case PlaybackState.STATE_FAST_FORWARDING:
                case PlaybackState.STATE_REWINDING:
                    return true;
                default:
                    return false;
            }
        }
        // Sin sesión de YouTube visible: se usa el audio como respaldo.
        return System.currentTimeMillis() - lastAudio < 5000;
    }

    /** Identifica el video actual (título + duración), si YouTube lo informa. */
    static SpeedService instance;
    String speedTitle;
    boolean notifShown;

    String videoTitle() {
        if (yt == null) return null;
        try {
            MediaMetadata m = yt.getMetadata();
            String t = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
            return t == null || t.trim().isEmpty() ? null : t;
        } catch (Exception e) {
            return null;
        }
    }

    /** Otro video: YouTube lo arranca a su velocidad normal, y el botón debe mostrar esa. */
    void newVideoSpeed() {
        float sp = 1f;
        try {
            PlaybackState st = yt.getPlaybackState();
            if (st != null && st.getPlaybackSpeed() > 0.05f) sp = st.getPlaybackSpeed();
        } catch (Exception ignored) { }
        target = clamp(sp);
        overlay.setSpeed(target);
        lastApplied = -1f;
        D.i(String.format(Locale.US, "VYT_NEWVIDEO speed=%.2f", target));
    }

    /** Notificación para volver a mostrar el botón cuando se cerró con la X. */
    void notifyHidden(boolean on) {
        android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
        if (nm == null) return;
        if (!on) {
            if (notifShown) { nm.cancel(1); notifShown = false; D.i("VYT_NOTIF off"); }
            return;
        }
        if (notifShown) return;
        try {
            if (!nm.areNotificationsEnabled()) { D.i("VYT_NOTIF sin_permiso"); notifShown = true; return; }
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new android.app.NotificationChannel("volver", "Volver a mostrar",
                        android.app.NotificationManager.IMPORTANCE_LOW));
            }
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, 0,
                    new android.content.Intent(this, RestoreReceiver.class),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(this, "volver") : new android.app.Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_notif)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("Tocar para mostrar el botón")
                    .setContentIntent(pi)
                    .setShowWhen(false)
                    .setOngoing(true)
                    .setAutoCancel(true);
            nm.notify(1, b.build());
            notifShown = true;
            D.i("VYT_NOTIF on");
        } catch (Exception e) {
            D.i("VYT_NOTIF error " + e);
        }
    }

    void restore() {
        if (!hideVideo && !hideUntilReopen) return;
        hideVideo = false;
        hideUntilReopen = false;
        D.i("VYT_RESTORE notificacion");
        evaluate();
    }

    String videoKey() {
        if (yt == null) return null;
        try {
            MediaMetadata m = yt.getMetadata();
            if (m == null) return null;
            String t = m.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (t == null) return null;
            return t + "|" + m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Tiempo, saltos y secciones ----------

    /** {posición, duración} en ms según YouTube (la posición avanza sola mientras se reproduce). */
    long[] posDur() {
        long pos = -1, dur = -1;
        try {
            if (yt != null) {
                PlaybackState st = yt.getPlaybackState();
                if (st != null) {
                    pos = st.getPosition();
                    if (pos >= 0 && st.getState() == PlaybackState.STATE_PLAYING && st.getLastPositionUpdateTime() > 0) {
                        float rate = st.getPlaybackSpeed();
                        if (Math.abs(rate - 1f) < 0.01f && target > 0.2f) rate = target; // YouTube puede informar 1x aunque vaya más rápido
                        pos += (long) ((android.os.SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * rate);
                    }
                }
                MediaMetadata m = yt.getMetadata();
                if (m != null) dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            }
        } catch (Exception ignored) { }
        if (dur > 0 && pos > dur) pos = dur;
        return new long[]{pos, dur};
    }

    void seekTo(long ms) {
        try {
            PlaybackState st = yt == null ? null : yt.getPlaybackState();
            if (st == null || (st.getActions() & PlaybackState.ACTION_SEEK_TO) == 0) {
                D.i("VYT_SEEK sin_soporte");
                overlay.flash();
                return;
            }
            long dur = posDur()[1];
            long t = Math.max(0, dur > 0 ? Math.min(ms, dur - 500) : ms);
            yt.getTransportControls().seekTo(t);
            D.i("VYT_SEEK to=" + t);
            h.postDelayed(uiTick, 120);
        } catch (Exception e) {
            D.i("VYT_SEEK error " + e);
            overlay.flash();
        }
    }

    /** Siguiente video (como el botón ⏭ de YouTube). */
    void nextVideo() {
        try {
            PlaybackState st = yt == null ? null : yt.getPlaybackState();
            if (st == null || (st.getActions() & PlaybackState.ACTION_SKIP_TO_NEXT) == 0) {
                D.i("VYT_NEXT sin_soporte");
                overlay.flash();
                return;
            }
            yt.getTransportControls().skipToNext();
            D.i("VYT_NEXT ok");
        } catch (Exception e) {
            D.i("VYT_NEXT error " + e);
            overlay.flash();
        }
    }

    boolean canSeek() {
        try {
            PlaybackState st = yt == null ? null : yt.getPlaybackState();
            return st != null && (st.getActions() & PlaybackState.ACTION_SEEK_TO) != 0 && posDur()[1] > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** Mientras se desliza la barra: el reloj y la sección muestran el punto elegido. */
    String scrubPreview(float f) {
        long dur = posDur()[1];
        long ms = (long) (f * Math.max(0, dur));
        String t = Frame.clock(ms) + " / " + Frame.clock(dur);
        overlay.setClock(t);
        showChapterAt(ms);
        return t;
    }

    private long holdMs = -1, holdUntil;

    void scrubEnd(float f) {
        long dur = posDur()[1];
        if (dur <= 0) return;
        long ms = (long) (f * dur);
        holdMs = ms;
        holdUntil = android.os.SystemClock.uptimeMillis() + 1500; // hasta que YouTube confirme el salto
        seekTo(ms);
    }

    private void showChapterAt(long ms) {
        if (chItems == null || ms < 0) return;
        int i = 0;
        for (int j = 0; j < chItems.size(); j++) if (chItems.get(j).startMs <= ms + 300) i = j;
        overlay.setCurrentChapter(i, chItems.get(i).title);
    }

    void seekBy(int sec) {
        long pos = posDur()[0];
        if (pos < 0) { overlay.flash(); return; }
        seekTo(pos + sec * 1000L);
    }

    // Secciones del video actual
    private String chKey, chLoading;
    private java.util.List<Chapters.Item> chItems;
    private long chRetryAt;

    private String chapterBase() {
        String b = getSharedPreferences("ajustes", MODE_PRIVATE).getString("yt_base", null);
        return b != null ? b : "https://www.youtube.com";
    }

    private void loadChapters() {
        if (yt == null) return;
        MediaMetadata m;
        try { m = yt.getMetadata(); } catch (Exception e) { return; }
        if (m == null) return;
        final String title = m.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null || title.trim().isEmpty()) return;
        final long dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        final String key = title + "|" + dur;
        if (key.equals(chKey) || key.equals(chLoading)) return;
        if (System.currentTimeMillis() < chRetryAt && key.equals(failedKey)) return;
        final String channel = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        final String mid = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        final String base = chapterBase();
        chLoading = key;
        chItems = null;
        overlay.setChapters(null, true);
        new Thread(() -> {
            Chapters.Result r = Chapters.fetch(base, mid, title, channel, dur);
            h.post(() -> {
                if (!key.equals(chLoading)) return; // ya es otro video
                chLoading = null;
                D.i("VYT_CHAPTERS n=" + r.items.size() + " src=" + r.source + " id=" + r.videoId
                        + (r.error != null ? " error=" + r.error : "")
                        + " | titulo=" + title + " canal=" + channel + " dur=" + dur + " mid=" + mid + r.diag);
                if (r.error != null && r.videoId == null && !r.error.equals("video_no_encontrado")) {
                    failedKey = key; // error de red: se reintenta en 30 s
                    chRetryAt = System.currentTimeMillis() + 30000;
                } else {
                    chKey = key;
                }
                chItems = r.items.isEmpty() ? null : r.items;
                overlay.setChapters(chItems, false);
                if (chItems == null) overlay.setStatus(r.videoId == null
                        ? ("video_no_encontrado".equals(r.error) ? "Video no ubicado" : "Sin conexión")
                        : "Sin secciones");
                uiTick.run();
            });
        }, "secciones").start();
    }
    private String failedKey;

    final Runnable uiTick = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            if (overlay == null || !overlay.shown) return;
            loadChapters();
            if (overlay.scrubbing) { h.postDelayed(this, 250); return; } // el dedo manda mientras se desliza
            long[] pd = posDur();
            if (holdMs >= 0) {
                if (android.os.SystemClock.uptimeMillis() < holdUntil && Math.abs(pd[0] - holdMs) > 1500) pd[0] = holdMs;
                else holdMs = -1;
            }
            if (pd[0] >= 0) {
                overlay.setClock(Frame.clock(pd[0]) + (pd[1] > 0 ? " / " + Frame.clock(pd[1]) : ""));
                overlay.setProgress(pd[1] > 0 ? pd[0] / (float) pd[1] : 0f);
                overlay.setTime(Frame.clock(pd[0]));
            }
            if (pd[0] >= 0) showChapterAt(pd[0]);
            h.postDelayed(this, 250);
        }
    };

    void periodic() {
        if (overlay != null && overlay.shown) { h.removeCallbacks(uiTick); h.post(uiTick); }
        trySessions();
        if (audio != null && audio.isMusicActive()) lastAudio = System.currentTimeMillis();
        updateForeground();
        evaluate();
    }

    /** Devuelve true si pudo determinar la app en primer plano. */
    boolean updateForeground() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                if (!w.isActive() && !w.isFocused()) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null) continue;
                String p = r.getPackageName().toString();
                if (p.equals(getPackageName())) continue;
                setYtForeground(YT.equals(p));
                return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    void setYtForeground(boolean b) {
        if (b == ytForeground) return;
        ytForeground = b;
        D.i("VYT_FG youtube=" + b);
    }

    void evaluate() {
        if (overlay == null || capturing) return;
        boolean active = videoActive();

        long nowMs = System.currentTimeMillis();
        if (ytForeground) leftYtAt = 0;
        else if (leftYtAt == 0) leftYtAt = nowMs;
        // Fuera de YouTube: nunca dejar la foto encima de otra app.
        if (!ytForeground && overlay.covered) overlay.uncover();
        // "Al reabrir YouTube": solo cuenta si se salió de YouTube de verdad (1.5 s).
        if (hideUntilReopen && !ytForeground && nowMs - leftYtAt > 1500) {
            hideUntilReopen = false;
            D.i("VYT_RESTORE reabrir");
        }
        if (hideVideo) {
            long now = System.currentTimeMillis();
            String k = videoKey();
            if (hiddenKey == null && k != null) hiddenKey = k;
            if (!active) {
                if (inactiveSince == 0) inactiveSince = now;
                if (now - inactiveSince > 2000) { hideVideo = false; D.i("VYT_RESTORE video_terminado"); }
            } else {
                inactiveSince = 0;
            }
            if (hideVideo && k != null && hiddenKey != null && !k.equals(hiddenKey)) {
                hideVideo = false;
                D.i("VYT_RESTORE otro_video");
            }
        }

        // Otro video: mostrar la velocidad con la que YouTube lo empieza.
        String title = videoTitle();
        if (title != null && !title.equals(speedTitle)) {
            if (speedTitle != null && !automator.busy && !covering && !scheduled) newVideoSpeed();
            speedTitle = title;
        }

        // Cada video nuevo empieza en burbuja.
        String key = videoKey();
        if (!active && !automator.busy && !covering) needBubble = true;
        if (key != null && shownKey != null && !key.equals(shownKey)) { needBubble = true; lastApplied = -1f; }

        boolean dismissed = hideVideo || hideUntilReopen;
        notifyHidden(dismissed);
        boolean want = ytForeground && !dismissed && (active || automator.busy);
        if (want) {
            if (needBubble) { overlay.toBubble(); needBubble = false; }
            if (key != null) shownKey = key;
            h.removeCallbacks(hideRun);
            hidePending = false;
            boolean was = overlay.shown;
            overlay.show();
            if (!was) h.post(uiTick);
        } else if (dismissed || automator.busy) {
            h.removeCallbacks(hideRun);
            hidePending = false;
            overlay.hide();
        } else if (overlay.shown && !hidePending) {
            // Un pequeño margen evita que parpadee (y que se pierdan toques)
            // cuando YouTube cambia de estado por un instante.
            hidePending = true;
            h.postDelayed(hideRun, ytForeground ? 1500 : 600);
        }
    }

    // ---------- Botones ----------

    static float clamp(float v) {
        v = Math.round(v * 100f) / 100f;
        return Math.max(MIN, Math.min(MAX, v));
    }

    void step(int dir) {
        float n = dir > 0
                ? (float) (Math.floor(target / STEP + 1e-3) * STEP + STEP)
                : (float) (Math.ceil(target / STEP - 1e-3) * STEP - STEP);
        n = clamp(n);
        if (Math.abs(n - target) < 0.001f) { overlay.flash(); return; }
        target = n;
        overlay.setSpeed(target);
        D.i(String.format(Locale.US, "VYT_STEP target=%.2f", target));
        schedule();
    }

    void reset() {
        target = 1f;
        overlay.setSpeed(target);
        schedule();
    }

    /** X: "Próximo video" (untilReopen=false) o "Al reabrir YouTube" (true). */
    void dismiss(boolean untilReopen) {
        if (untilReopen) {
            hideUntilReopen = true;
        } else {
            hideVideo = true;
            hiddenKey = videoKey();
            inactiveSince = 0;
        }
        D.i("VYT_DISMISS " + (untilReopen ? "reabrir" : "video"));
        evaluate();
    }

    void schedule() {
        scheduled = true;
        h.removeCallbacks(applyRun);
        h.postDelayed(applyRun, 150);
    }

    float lastApplied = -1f;
    long applyStart;
    int reruns;

    void apply() {
        scheduled = false;
        if (automator.busy || covering) { pending = true; return; }
        pending = false;
        final float t = target;
        if (Math.abs(t - lastApplied) < 0.001f) return; // ya está en esa velocidad
        applyStart = android.os.SystemClock.uptimeMillis();
        covering = true;
        final int seq = ++coverSeq;
        // Seguro: si el sistema nunca responde, no se queda trabado.
        h.postDelayed(() -> {
            if (seq == coverSeq && covering) { covering = false; coverSeq++; runAutomation(); }
        }, 1500);
        // 1) Si YouTube acepta el cambio directo, no se toca nada en pantalla.
        automator.trySession(t, yt, ok -> {
            if (seq != coverSeq || !covering) return;
            covering = false;
            if (ok) {
                D.i(String.format(Locale.US, "VYT_APPLY target=%.2f result=%.2f ok=true via=session ms=%d",
                        t, t, android.os.SystemClock.uptimeMillis() - applyStart));
                lastApplied = t;
                if (Math.abs(target - t) > 0.001f) { apply(); return; }
                done(t, true, t);
                return;
            }
            // 2) Si no: se usa el menú de YouTube, lo más rápido posible.
            runAutomation();
        });
    }

    // ---------- Foto del frame ----------
    boolean capturing;

    void cover() {
        if (Build.VERSION.SDK_INT < 29) { overlay.flash(); return; }
        Cover.save(this);
    }

    @android.annotation.TargetApi(30)
    void capture(boolean withTime) {
        if (Build.VERSION.SDK_INT < 30 || capturing || automator.busy || covering || scheduled) { overlay.flash(); return; }
        capturing = true;
        overlay.uncover();
        overlay.hide();
        automator.hideControls(() -> h.postDelayed(() -> shoot(withTime, true), 150));
    }

    @android.annotation.TargetApi(30)
    private void shoot(boolean withTime, boolean retry) {
        final android.graphics.Rect area = Frame.videoRect(this);
        final Frame.Info info = Frame.info(this);
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult r) {
                    endCapture();
                    Frame.save(SpeedService.this, r.getHardwareBuffer(), r.getColorSpace(), area, withTime, info);
                }

                @Override
                public void onFailure(int code) {
                    if (retry && code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                        h.postDelayed(() -> shoot(withTime, false), 1050);
                    } else {
                        endCapture();
                        D.i("VYT_SHOT fallo=" + code);
                        toast("No se pudo");
                    }
                }
            });
        } catch (Exception e) {
            endCapture();
            toast("No se pudo");
        }
    }

    private void endCapture() {
        capturing = false;
        evaluate();
    }

    void toast(String m) {
        h.post(() -> android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_SHORT).show());
    }

    private void runAutomation() {
        automator.setSpeed(target, r -> {
            final float t = automator.asked();
            D.i(String.format(Locale.US, "VYT_APPLY target=%.2f result=%.2f ok=%b via=%s ms=%d",
                    t, r.speed, r.ok, r.via, android.os.SystemClock.uptimeMillis() - applyStart));
            pending = false;
            if (r.ok) lastApplied = r.speed;
            // Si mientras tanto se pidió otra velocidad, se aplica enseguida.
            if (Math.abs(target - t) > 0.001f && reruns < 4) {
                reruns++;
                applyStart = android.os.SystemClock.uptimeMillis();
                runAutomation();
                return;
            }
            reruns = 0;
            done(t, r.ok, r.speed);
        });
    }

    private void done(float t, boolean ok, float speed) {
        if (ok && Math.abs(target - t) < 0.001f) {
            target = clamp(speed);
            overlay.setSpeed(target);
        } else if (!ok) {
            overlay.flash();
        }
        // Se destapa cuando YouTube terminó de cerrar su menú.
        h.postDelayed(uncoverRun, 250);
        evaluate();
    }
}
