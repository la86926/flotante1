package com.luis.velyt;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.RectF;
import android.graphics.Region;
import android.hardware.display.DisplayManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Botón flotante con tres formas: panel (− velocidad + ⌄ ×), burbuja redonda y
 * la tarjeta de la X ("Volver a mostrar"). También pone la "cubierta": una foto de la
 * pantalla encima de todo mientras se toca el menú de YouTube, para que no se vea.
 */
class Overlay {

    private static final int BG = 0xEB1C1C1E;
    private static final int MODE_PANEL = 0, MODE_BUBBLE = 1, MODE_CLOSE = 2, MODE_DOCK = 3;
    private static final int DOCK_W = 24, DOCK_H = 64;
    private TextView dock;
    private int dockSide; // 0 = no, 1 = borde izquierdo, 2 = borde derecho

    private final SpeedService s;
    private final WindowManager wm;
    private final SharedPreferences prefs;
    private final WindowManager.LayoutParams lp;
    private final int slop;

    private final LinearLayout panel, closeCard;
    // Filas nuevas: saltos de tiempo, tiempo + sección, y lista de secciones
    private LinearLayout row1, row3, chList;
    private ScrollViewLite chScroll;
    private TextView timeText, sectionText, skipM5, skipP10;
    private ImageView listBtn;
    private ImageView startBtn, nextBtn;
    private ProgressLine progress;
    private final List<TextView> chRows = new ArrayList<>();
    boolean listOpen;
    private int chCurrent = -2;
    private final TextView minus, label, plus, bubble, optNext, optReopen;
    private final ImageView minimize, close, shotBtn, coverBtn;
    private float k = 1f; // en pantallas angostas los botones se achican para que quepan todos
    private final LinearLayout shotTimeBtn;
    private final TextView shotTimeLabel;

    private View current;
    private int mode;
    boolean shown;

    // Cubierta
    private View coverView;
    private Rect coverRect;
    boolean covered;
    private int lastSW, lastSH;

    Overlay(SpeedService s) {
        this.s = s;
        wm = (WindowManager) s.getSystemService(Context.WINDOW_SERVICE);
        prefs = s.getSharedPreferences("overlay", Context.MODE_PRIVATE);
        slop = ViewConfiguration.get(s).getScaledTouchSlop();
        mode = MODE_BUBBLE; // cada video empieza en burbuja

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = s.getResources().getDisplayMetrics();
        lp.x = prefs.getInt("x", dm.widthPixels - dp(250));
        lp.y = prefs.getInt("y", (int) (dm.heightPixels * 0.42f));

        // ----- Panel -----
        panel = new LinearLayout(s);
        panel.setOrientation(LinearLayout.VERTICAL);
        row1 = new LinearLayout(s);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(row1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Point sc0 = screen();
        k = Math.min(1f, (Math.min(sc0.x, sc0.y) / s.getResources().getDisplayMetrics().density - 60f) / 300f);
        panel.setPadding(dp(5), dp(5), dp(5), dp(5));
        panel.setBackground(round(BG, dp(26)));

        minus = circleButton("−", 24, "Bajar velocidad");
        plus = circleButton("+", 24, "Subir velocidad");

        label = new TextView(s);
        label.setTextColor(Color.WHITE);
        label.setTextSize(16);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setGravity(Gravity.CENTER);
        label.setMinWidth(dp(52));
        label.setPadding(dp(4), 0, dp(4), 0);
        label.setContentDescription("Velocidad (tocar: volver a 1x)");

        minimize = new ImageView(s);
        minimize.setImageResource(R.drawable.ic_minus); // − como en Windows, del mismo grosor que la X
        minimize.setScaleType(ImageView.ScaleType.CENTER);
        minimize.setContentDescription("Minimizar");

        close = new ImageView(s);
        close.setImageResource(R.drawable.ic_close);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setContentDescription("Cerrar");

        // Foto del frame / Foto del frame con tiempo
        shotBtn = new ImageView(s);
        shotBtn.setImageResource(R.drawable.ic_frame);
        shotBtn.setScaleType(ImageView.ScaleType.CENTER);
        shotBtn.setContentDescription("Foto del frame");
        shotTimeBtn = new LinearLayout(s);
        shotTimeBtn.setOrientation(LinearLayout.VERTICAL);
        shotTimeBtn.setGravity(Gravity.CENTER);
        shotTimeBtn.setContentDescription("Foto del frame con tiempo");
        ImageView stIcon = new ImageView(s);
        stIcon.setImageResource(R.drawable.ic_frame_time);
        shotTimeBtn.addView(stIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        shotTimeLabel = new TextView(s);
        shotTimeLabel.setText("0:00");
        shotTimeLabel.setTextColor(0xD9FFFFFF);
        shotTimeLabel.setTextSize(9);
        shotTimeLabel.setIncludeFontPadding(false);
        shotTimeBtn.addView(shotTimeLabel);

        // Portada del video
        coverBtn = new ImageView(s);
        coverBtn.setImageResource(R.drawable.ic_cover);
        coverBtn.setScaleType(ImageView.ScaleType.CENTER);
        coverBtn.setContentDescription("Portada del video");

        int hh = dp(42 * k);
        row1.addView(minus, new LinearLayout.LayoutParams(hh, hh));
        row1.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, hh));
        row1.addView(plus, new LinearLayout.LayoutParams(hh, hh));
        View line = separator();
        row1.addView(shotBtn, new LinearLayout.LayoutParams(dp(38 * k), hh));
        row1.addView(shotTimeBtn, new LinearLayout.LayoutParams(hh, hh));
        row1.addView(coverBtn, new LinearLayout.LayoutParams(dp(38 * k), hh));
        View line2 = separator();
        row1.addView(minimize, new LinearLayout.LayoutParams(dp(36 * k), hh));
        row1.addView(close, new LinearLayout.LayoutParams(dp(36 * k), hh));

        // Fila 2: retroceder / adelantar
        LinearLayout row2 = new LinearLayout(s);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        int[] jumps = {-60, -30, -20, -15, -10, -5, 5, 10, 15, 20, 30, 60};
        startBtn = iconChip(R.drawable.ic_restart, "Volver al inicio del video", () -> s.seekTo(0));
        row2.addView(startBtn, new LinearLayout.LayoutParams(0, dp(34 * k), 1.15f));
        for (int j : jumps) {
            if (j == 5) {
                View mid = new View(s);
                mid.setBackgroundColor(0x33FFFFFF);
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(1), dp(18 * k));
                mp.leftMargin = mp.rightMargin = dp(2);
                row2.addView(mid, mp);
            }
            TextView b = new TextView(s);
            b.setText((j < 0 ? "−" : "+") + Math.abs(j));
            b.setTextColor(0xE6FFFFFF);
            b.setTextSize(11.5f * Math.max(0.85f, k));
            b.setGravity(Gravity.CENTER);
            b.setIncludeFontPadding(false);
            b.setSingleLine(true);
            b.setContentDescription((j < 0 ? "Retroceder " : "Adelantar ") + Math.abs(j) + " segundos");
            final int sec = j;
            b.setOnTouchListener(new Drag(() -> s.seekBy(sec)));
            row2.addView(b, new LinearLayout.LayoutParams(0, dp(34 * k), 1f));
            if (j == -5) skipM5 = b;
            if (j == 10) skipP10 = b;
        }
        nextBtn = iconChip(R.drawable.ic_next, "Siguiente video", s::nextVideo);
        row2.addView(nextBtn, new LinearLayout.LayoutParams(0, dp(34 * k), 1.15f));
        row2.setOnTouchListener(new Drag(null));
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2.topMargin = dp(2);
        panel.addView(row2, r2);

        // Barra delgada de avance del video (gris = todo, rojo = lo visto)
        progress = new ProgressLine(s);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24));
        pl.leftMargin = dp(1);
        pl.rightMargin = dp(1);
        panel.addView(progress, pl);

        // Fila 3: tiempo, sección actual y botón de la lista de secciones
        row3 = new LinearLayout(s);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setGravity(Gravity.CENTER_VERTICAL);
        row3.setPadding(dp(8), 0, dp(2), 0);
        timeText = new TextView(s);
        timeText.setTextColor(Color.WHITE);
        timeText.setTextSize(12.5f * Math.max(0.85f, k));
        timeText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        timeText.setSingleLine(true);
        timeText.setText("0:00");
        row3.addView(timeText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30 * k)));
        timeText.setGravity(Gravity.CENTER_VERTICAL);
        sectionText = new TextView(s);
        sectionText.setTextColor(0xCCFFFFFF);
        sectionText.setTextSize(12.5f * Math.max(0.85f, k));
        sectionText.setSingleLine(true);
        sectionText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sectionText.setGravity(Gravity.CENTER_VERTICAL);
        sectionText.setPadding(dp(10), 0, dp(4), 0);
        sectionText.setOnTouchListener(new Drag(this::toggleList));
        row3.addView(sectionText, new LinearLayout.LayoutParams(0, dp(30 * k), 1f));
        listBtn = new ImageView(s);
        listBtn.setImageResource(R.drawable.ic_min); // flecha: hacia abajo = desplegar, hacia arriba = ocultar
        listBtn.setScaleType(ImageView.ScaleType.CENTER);
        listBtn.setBackground(round(0x26FFFFFF, dp(12)));
        listBtn.setContentDescription("Secciones del video");
        listBtn.setOnTouchListener(new Drag(this::toggleList));
        row3.addView(listBtn, new LinearLayout.LayoutParams(dp(40 * k), dp(26 * k)));
        row3.setOnTouchListener(new Drag(null));
        panel.addView(row3, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Lista de secciones (se despliega con el botón; solo ese botón la oculta)
        chScroll = new ScrollViewLite(s, dp(200 * k));
        chScroll.setVerticalScrollBarEnabled(true);
        chList = new LinearLayout(s);
        chList.setOrientation(LinearLayout.VERTICAL);
        chScroll.addView(chList);
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpL.topMargin = dp(4);
        panel.addView(chScroll, lpL);
        listOpen = prefs.getBoolean("lista", false);
        setChapters(null, false);

        // ----- Burbuja -----
        bubble = new TextView(s);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(13);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable bb = new GradientDrawable();
        bb.setShape(GradientDrawable.OVAL);
        bb.setColor(BG);
        bb.setStroke(dp(2), 0x66FFFFFF);
        bubble.setBackground(bb);
        bubble.setContentDescription("Abrir controles de velocidad");
        bubble.setMinWidth(dp(56));
        bubble.setMinHeight(dp(56));

        // ----- Tarjeta de la X -----
        closeCard = new LinearLayout(s);
        closeCard.setOrientation(LinearLayout.VERTICAL);
        closeCard.setPadding(dp(14), dp(10), dp(14), dp(14));
        closeCard.setBackground(round(BG, dp(18)));
        TextView q = new TextView(s);
        q.setText("Volver a mostrar");
        q.setTextColor(0x99FFFFFF);
        q.setTextSize(12);
        q.setPadding(dp(2), 0, 0, dp(8));
        closeCard.addView(q);
        optNext = option("Próximo video");
        optReopen = option("Al reabrir YouTube");
        closeCard.addView(optNext, fullWidth(0));
        closeCard.addView(optReopen, fullWidth(dp(8)));

        // ----- Toques -----
        minus.setOnTouchListener(new Drag(() -> s.step(-1)));
        plus.setOnTouchListener(new Drag(() -> s.step(+1)));
        label.setOnTouchListener(new Drag(s::reset));
        minimize.setOnTouchListener(new Drag(() -> setMode(MODE_BUBBLE)));
        close.setOnTouchListener(new Drag(() -> setMode(MODE_CLOSE)));
        line.setOnTouchListener(new Drag(null));
        line2.setOnTouchListener(new Drag(null));
        shotBtn.setOnTouchListener(new Drag(() -> s.capture(false)));
        shotTimeBtn.setOnTouchListener(new Drag(() -> s.capture(true)));
        coverBtn.setOnTouchListener(new Drag(s::cover));
        panel.setOnTouchListener(new Drag(null));
        bubble.setOnTouchListener(new Drag(() -> setMode(MODE_PANEL)));
        optNext.setOnClickListener(v -> { setMode(MODE_PANEL); s.dismiss(false); });
        optReopen.setOnClickListener(v -> { setMode(MODE_PANEL); s.dismiss(true); });
        closeCard.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { setMode(MODE_PANEL); return true; }
            return false;
        });

        // Pestaña cuando está escondido en un borde
        dock = new TextView(s);
        dock.setTextColor(Color.WHITE);
        dock.setTextSize(22);
        dock.setTypeface(Typeface.DEFAULT_BOLD);
        dock.setGravity(Gravity.CENTER);
        dock.setIncludeFontPadding(false);
        dock.setMinWidth(dp(DOCK_W));
        dock.setMinHeight(dp(DOCK_H));
        dock.setContentDescription("Mostrar botón de velocidad");
        dock.setOnTouchListener(new Drag(this::undock));
        dockSide = prefs.getInt("dock", 0);
        if (dockSide != 0) { mode = MODE_DOCK; styleDock(); }

        setSpeed(1f);
        Point sc = screen();
        lastSW = sc.x;
        lastSH = sc.y;
    }

    void toBubble() { if (mode != MODE_DOCK) setMode(MODE_BUBBLE); }

    // ---------- Escondido en el borde ----------

    @android.annotation.TargetApi(29)
    private void excludeGestures() {
        dock.setSystemGestureExclusionRects(
                java.util.Collections.singletonList(new Rect(0, 0, dock.getWidth(), dock.getHeight())));
    }

    private void styleDock() {
        boolean left = dockSide == 1;
        dock.setText(left ? "›" : "‹"); // la flecha apunta hacia donde vuelve
        float r = dp(14);
        GradientDrawable g = new GradientDrawable();
        g.setColor(BG);
        g.setStroke(dp(1.5f), 0x66FFFFFF);
        g.setCornerRadii(left ? new float[]{0, 0, r, r, r, r, 0, 0} : new float[]{r, r, 0, 0, 0, 0, r, r});
        dock.setBackground(g);
    }

    /** 1 si el dedo está pegado al borde izquierdo, 2 al derecho, 0 si no. */
    private int nearEdge(float rawX) {
        return rawX <= dp(14) ? 1 : rawX >= screen().x - dp(14) ? 2 : 0;
    }

    private void dock(int side) {
        dockSide = side;
        prefs.edit().putInt("dock", side).apply();
        styleDock();
        setMode(MODE_DOCK);
        savePos();
    }

    private void undock() {
        if (mode != MODE_DOCK) return;
        setMode(MODE_BUBBLE);
        savePos();
    }

    // ---------- Tiempo y secciones ----------

    void setClock(String t) { if (!t.contentEquals(timeText.getText())) timeText.setText(t); }

    /** Lista de secciones del video actual (null o vacía = no tiene). */
    void setChapters(List<Chapters.Item> items, boolean loading) {
        chList.removeAllViews();
        chRows.clear();
        chCurrent = -2;
        boolean has = items != null && !items.isEmpty();
        if (has) {
            for (int i = 0; i < items.size(); i++) {
                Chapters.Item it = items.get(i);
                TextView r = new TextView(s);
                r.setText(Frame.clock(it.startMs) + "   " + it.title);
                r.setTextColor(0xE6FFFFFF);
                r.setTextSize(13);
                r.setSingleLine(true);
                r.setEllipsize(android.text.TextUtils.TruncateAt.END);
                r.setPadding(dp(10), dp(8), dp(10), dp(8));
                final long ms = it.startMs;
                r.setOnClickListener(x -> s.seekTo(ms)); // clic normal: así la lista se puede desplazar
                chList.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                chRows.add(r);
            }
        }
        sectionText.setText(has ? "" : loading ? "…" : "");
        listBtn.setVisibility(has ? View.VISIBLE : View.GONE);
        listBtn.setImageResource(listOpen ? R.drawable.ic_chev_up : R.drawable.ic_min);
        chScroll.setVisibility(has && listOpen ? View.VISIBLE : View.GONE);
        if (shown) current.post(this::reclamp);
    }

    private ImageView iconChip(int res, String desc, Runnable tap) {
        ImageView b = new ImageView(s);
        b.setImageResource(res);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setContentDescription(desc);
        b.setOnTouchListener(new Drag(tap));
        return b;
    }

    /** Texto tenue en lugar de la sección cuando no hay secciones. */
    void setStatus(String t) {
        sectionText.setText(t);
        sectionText.setAlpha(0.55f);
    }

    /** Marca la sección que se está viendo. */
    void setCurrentChapter(int i, String title) {
        if (title != null && !title.contentEquals(sectionText.getText())) { sectionText.setText(title); sectionText.setAlpha(1f); }
        if (i == chCurrent) return;
        chCurrent = i;
        for (int j = 0; j < chRows.size(); j++) {
            TextView r = chRows.get(j);
            boolean on = j == i;
            r.setBackground(on ? round(0x33FFFFFF, dp(10)) : null);
            r.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        if (listOpen && i >= 0 && i < chRows.size()) {
            final View r = chRows.get(i);
            chScroll.post(() -> chScroll.smoothScrollTo(0, Math.max(0, r.getTop() - dp(40))));
        }
    }

    private void toggleList() {
        if (chRows.isEmpty()) return;
        listOpen = !listOpen;
        prefs.edit().putBoolean("lista", listOpen).apply();
        listBtn.setImageResource(listOpen ? R.drawable.ic_chev_up : R.drawable.ic_min);
        D.i("VYT_LIST " + (listOpen ? "open" : "closed"));
        int c = chCurrent;
        chCurrent = -2;
        setCurrentChapter(c, null);
        blind(listOpen);
        if (shown) current.postDelayed(this::logPos, 380);
    }

    private android.animation.ValueAnimator blindAnim;

    /** Abre o recoge la lista como una persiana: la altura cambia suavemente, con un leve desvanecido. */
    private void blind(boolean open) {
        if (blindAnim != null) blindAnim.cancel();
        final ViewGroup.LayoutParams lpS = chScroll.getLayoutParams();
        int from = chScroll.getVisibility() == View.VISIBLE ? chScroll.getHeight() : 0;
        int to = 0;
        if (open) {
            int w = chScroll.getWidth() > 0 ? chScroll.getWidth() : panel.getWidth() - panel.getPaddingLeft() - panel.getPaddingRight();
            chScroll.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, w), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            to = chScroll.getMeasuredHeight();
            chScroll.setVisibility(View.VISIBLE);
        }
        final int a0 = from, a1 = to;
        blindAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        blindAnim.setDuration(220);
        blindAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        blindAnim.addUpdateListener(an -> {
            float t = (float) an.getAnimatedValue();
            lpS.height = Math.round(a0 + (a1 - a0) * t);
            chScroll.setAlpha(open ? 0.35f + 0.65f * t : 1f - 0.65f * t);
            chScroll.setLayoutParams(lpS);
        });
        blindAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (cancelled) return;
                lpS.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                chScroll.setAlpha(1f);
                if (!open) chScroll.setVisibility(View.GONE);
                chScroll.setLayoutParams(lpS);
                if (shown) current.post(Overlay.this::reclamp);
            }
        });
        blindAnim.start();
    }

    void setProgress(float f) { progress.set(f); }

    String barEnds() {
        int[] l = new int[2];
        progress.getLocationOnScreen(l);
        int y = l[1] + progress.getHeight() / 2, p = (int) progress.pad();
        return (l[0] + p) + "," + y + " barR=" + (l[0] + progress.getWidth() - p) + "," + y;
    }

    boolean scrubbing;

    /** Barra de avance: gris = todo, rojo = lo visto; el círculo blanco se desliza para moverse por el video. */
    private final class ProgressLine extends View {
        private final android.graphics.Paint track = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint done = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint thumb = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float f = 0f;
        private long lastLog;
        ProgressLine(Context c) {
            super(c);
            track.setColor(0x40FFFFFF);
            done.setColor(0xFFFF0033);
            thumb.setColor(Color.WHITE);
            thumb.setShadowLayer(dp(2), 0, dp(0.5f), 0x66000000);
            setLayerType(LAYER_TYPE_SOFTWARE, thumb);
            setContentDescription("Barra de avance del video");
        }
        float pad() { return dp(9); }
        void set(float v) {
            if (scrubbing) return;
            setF(v);
        }
        private void setF(float v) {
            v = Math.max(0f, Math.min(1f, v));
            if (Math.abs(v - f) < 0.0005f) return;
            f = v;
            invalidate();
        }
        float get() { return f; }
        private float fracAt(float x) { return (x - pad()) / Math.max(1f, getWidth() - 2 * pad()); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!s.canSeek()) { flash(); return false; }
                    scrubbing = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    move(e.getX(), true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    move(e.getX(), false);
                    return true;
                case MotionEvent.ACTION_UP:
                    move(e.getX(), true);
                    scrubbing = false;
                    s.scrubEnd(f);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    scrubbing = false;
                    invalidate();
                    return true;
            }
            return false;
        }
        private void move(float x, boolean force) {
            setF(fracAt(x));
            String t = s.scrubPreview(f);
            long now = android.os.SystemClock.uptimeMillis();
            if (force || now - lastLog > 250) { lastLog = now; D.i("VYT_SCRUB preview=" + t.replace(" ", "")); }
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), p = pad(), cy = h / 2f;
            float th = dp(scrubbing ? 6 : 4), r = th / 2f;
            float x = p + (w - 2 * p) * f;
            c.drawRoundRect(p, cy - r, w - p, cy + r, r, r, track);
            c.drawRoundRect(p, cy - r, Math.max(p + th, x), cy + r, r, r, done);
            c.drawCircle(x, cy, dp(scrubbing ? 8 : 6), thumb);
        }
    }

    /** ScrollView con altura máxima. */
    private static final class ScrollViewLite extends android.widget.ScrollView {
        private final int maxH;
        ScrollViewLite(Context c, int maxH) { super(c); this.maxH = maxH; }
        @Override
        protected void onMeasure(int w, int h) {
            int lim = Math.min(maxH, (int) (getResources().getDisplayMetrics().heightPixels * 0.35f));
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(lim, MeasureSpec.AT_MOST));
        }
    }

    void setTime(String t) { if (!t.equals(shotTimeLabel.getText().toString())) shotTimeLabel.setText(t); }

    private View separator() {
        View v = new View(s);
        v.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(1), dp(24));
        p.leftMargin = dp(4 * k);
        p.rightMargin = dp(2 * k);
        row1.addView(v, p);
        return v;
    }

    Point screen() {
        Point p = new Point();
        try {
            ((DisplayManager) s.getSystemService(Context.DISPLAY_SERVICE))
                    .getDisplay(Display.DEFAULT_DISPLAY).getRealSize(p);
        } catch (Exception e) {
            DisplayMetrics dm = s.getResources().getDisplayMetrics();
            p.set(dm.widthPixels, dm.heightPixels);
        }
        return p;
    }

    /** Al girar el teléfono, el botón queda en el mismo lugar relativo de la pantalla. */
    void rotated() {
        Point sc = screen();
        if (lastSW > 0 && (sc.x != lastSW || sc.y != lastSH)) {
            View v = current != null ? current : viewFor(mode);
            int w = v.getWidth() > 0 ? v.getWidth() : dp(56);
            int hh = v.getHeight() > 0 ? v.getHeight() : dp(56);
            float fx = (lp.x + w / 2f) / lastSW, fy = (lp.y + hh / 2f) / lastSH;
            lp.x = Math.round(fx * sc.x - w / 2f);
            lp.y = Math.round(fy * sc.y - hh / 2f);
            if (mode == MODE_DOCK) lp.x = dockSide == 1 ? 0 : sc.x - dp(DOCK_W);
            lastSW = sc.x;
            lastSH = sc.y;
            uncover(); // la foto ya no corresponde
            if (shown) {
                try { wm.updateViewLayout(current, lp); } catch (Exception ignored) { }
            }
            reclamp();
            savePos();
            D.i("VYT_ROTATED " + sc.x + "x" + sc.y);
            if (shown) current.postDelayed(this::logPos, 300);
        }
    }

    // ---------- Mostrar / ocultar ----------

    private View viewFor(int m) {
        return m == MODE_BUBBLE ? bubble : m == MODE_CLOSE ? closeCard : m == MODE_DOCK ? dock : panel;
    }

    void show() {
        if (shown) return;
        current = viewFor(mode);
        if (mode == MODE_CLOSE) lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        else lp.flags &= ~WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        if (mode == MODE_DOCK) lp.x = dockSide == 1 ? 0 : screen().x - dp(DOCK_W);
        try {
            wm.addView(current, lp);
            shown = true;
            if (mode == MODE_DOCK && Build.VERSION.SDK_INT >= 29) {
                // Para que el gesto "atrás" del borde no le quite los toques a la pestaña.
                dock.post(this::excludeGestures);
            }
            D.i("VYT_STATE overlay=shown mode=" + modeName());
            current.post(this::reclamp);
            current.postDelayed(this::logPos, 250);
        } catch (Exception e) {
            D.i("VYT_ERR addView " + e);
        }
    }

    void hide() {
        if (!shown) return;
        try { wm.removeView(current); } catch (Exception ignored) { }
        shown = false;
        if (mode == MODE_CLOSE) mode = MODE_PANEL;
        D.i("VYT_STATE overlay=hidden");
    }

    private void setMode(int m) {
        if (m == mode) return;
        View old = viewFor(mode);
        int oldW = old.getWidth();
        boolean wasShown = shown;
        if (wasShown) {
            try { wm.removeView(current); } catch (Exception ignored) { }
            shown = false;
        }
        View nv = viewFor(m);
        int newW = nv.getWidth() > 0 ? nv.getWidth() : dp(m == MODE_BUBBLE ? 56 : m == MODE_CLOSE ? 190 : 352 * k);
        if (m == MODE_DOCK) {
            lp.y += (dp(56) - dp(DOCK_H)) / 2;
        } else if (mode == MODE_DOCK) {
            lp.x = dockSide == 1 ? dp(8) : screen().x - dp(56 + 8);
            lp.y += (dp(DOCK_H) - dp(56)) / 2;
            dockSide = 0;
            prefs.edit().putInt("dock", 0).apply();
        } else if (oldW > 0) {
            lp.x = lp.x + oldW - newW; // mantiene alineado el borde derecho
        }
        mode = m;
        D.i("VYT_MODE " + modeName());
        if (wasShown) show();
        if (coverView != null) coverView.invalidate();
    }

    private String modeName() {
        return mode == MODE_BUBBLE ? "bubble" : mode == MODE_CLOSE ? "close" : mode == MODE_DOCK ? "dock" : "expanded";
    }

    // ---------- Cubierta (para que no se vea el menú de YouTube) ----------
    //
    // Se tapa SOLO la zona donde sale el menú, nunca el video:
    //  - Video arriba (vertical): foto de la parte de abajo (título, comentarios: no se mueve).
    //  - Video a pantalla completa: tarjeta oscura con la velocidad sobre la zona del menú.
    // El botón queda visible y tocable por un hueco con su misma forma.

    void cover(Runnable then) {
        if (covered || !shown || Build.VERSION.SDK_INT < 30) { then.run(); return; }
        Point sc = screen();
        boolean land = sc.x > sc.y;
        Rect player = s.automator.playerRect();
        Rect learned = region(land);
        int pb = -1;
        if (player != null && player.height() < sc.y * 0.6f && player.bottom < sc.y * 0.65f) pb = player.bottom;
        else if (!land) pb = statusBar() + sc.x * 9 / 16; // video arriba en 16:9
        Rect r;
        if (pb > 0) r = new Rect(0, pb, sc.x, sc.y);           // solo debajo del video: el video sigue
        else if (learned != null) r = new Rect(learned);
        else r = new Rect((int) (sc.x * 0.15f), (int) (sc.y * 0.25f), (int) (sc.x * 0.85f), sc.y);
        if (!r.intersect(0, 0, sc.x, sc.y)) { then.run(); return; }
        String info = " top=" + r.top + " playerBottom=" + pb + " src=" + (pb > 0 ? "player" : learned != null ? "learned" : "default");
        shot(r, info, then, true);
    }

    int statusBar() {
        int id = s.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? s.getResources().getDimensionPixelSize(id) : dp(24);
    }

    @android.annotation.TargetApi(30)
    private void shot(Rect r, String info, Runnable then, boolean canRetry) {
        try {
            s.takeScreenshot(Display.DEFAULT_DISPLAY, s.getMainExecutor(),
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(AccessibilityService.ScreenshotResult res) {
                            Bitmap bm = null;
                            try {
                                HardwareBuffer hb = res.getHardwareBuffer();
                                bm = Bitmap.wrapHardwareBuffer(hb, res.getColorSpace());
                                pendingBuffer = hb; // sin copiar a la CPU: menos tirones
                            } catch (Exception e) {
                                D.i("VYT_ERR cover " + e);
                            }
                            if (bm != null) addCover(bm, r, "shot" + info);
                            then.run();
                        }

                        @Override
                        public void onFailure(int code) {
                            D.i("VYT_COVER fallo=" + code);
                            // Android permite una foto por segundo: se reintenta una vez.
                            if (canRetry && code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                                s.h.postDelayed(() -> shot(r, info, then, false), 1050);
                            } else {
                                then.run(); // sin cubierta antes que algo feo
                            }
                        }
                    });
        } catch (Exception e) {
            then.run();
        }
    }

    private HardwareBuffer pendingBuffer, coverBuffer;

    private void addCover(Bitmap bm, Rect r, String desc) {
        HardwareBuffer hb = pendingBuffer;
        pendingBuffer = null;
        if (covered || !s.ytForeground) { if (hb != null) hb.close(); return; }
        coverBuffer = hb; // nunca dos cubiertas, ni sobre otra app
        CoverView v = new CoverView(bm, r);
        WindowManager.LayoutParams c = new WindowManager.LayoutParams(
                r.width(), r.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        c.gravity = Gravity.TOP | Gravity.START;
        c.x = r.left;
        c.y = r.top;
        if (Build.VERSION.SDK_INT >= 28) {
            c.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        try {
            wm.addView(v, c);
            coverView = v;
            coverRect = new Rect(r);
            covered = true;
            D.i("VYT_COVER on mode=" + desc);
        } catch (Exception e) {
            D.i("VYT_ERR addCover " + e);
        }
    }

    Rect coverRect() { return covered ? coverRect : null; }

    void uncover() {
        if (!covered) return;
        try { wm.removeView(coverView); } catch (Exception ignored) { }
        covered = false;
        coverRect = null;
        final HardwareBuffer hb = coverBuffer;
        coverBuffer = null;
        if (hb != null) s.h.postDelayed(hb::close, 600);
        coverView = null; // sin recycle(): la vista puede estar dibujándose aún
        D.i("VYT_COVER off");
    }

    /** Forma exacta del botón (para el hueco de la cubierta). */
    private Path holePath() {
        Path p = new Path();
        Rect r = screenRect();
        if (r == null) return p;
        RectF f = new RectF(r);
        if (mode == MODE_BUBBLE) {
            p.addOval(f, Path.Direction.CW);
        } else {
            float rad = mode == MODE_CLOSE ? dp(18) : Math.min(dp(29), f.height() / 2f);
            p.addRoundRect(f, rad, rad, Path.Direction.CW);
        }
        return p;
    }

    void saveRegion(Rect r) {
        Point sc = screen();
        prefs.edit().putString(sc.x > sc.y ? "reg_land" : "reg_port", r.flattenToString()).apply();
    }

    private Rect region(boolean land) {
        String v = prefs.getString(land ? "reg_land" : "reg_port", null);
        return v == null ? null : Rect.unflattenFromString(v);
    }

    private class CoverView extends View {
        private final Bitmap bm;
        private final Rect r;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] loc = new int[2];
        private Bitmap sw;

        CoverView(Bitmap bm, Rect r) {
            super(s);
            this.bm = bm;
            this.r = new Rect(r);
            bg.setColor(0xFF1C1C1E);
            tx.setColor(Color.WHITE);
            tx.setTextAlign(Paint.Align.CENTER);
            tx.setTypeface(Typeface.DEFAULT_BOLD);
            tx.setTextSize(34 * s.getResources().getDisplayMetrics().scaledDensity);
        }

        @Override
        protected void onDraw(Canvas c) {
            getLocationOnScreen(loc);
            c.save();
            c.translate(-loc[0], -loc[1]); // a partir de aquí, coordenadas de pantalla
            Path hole = holePath();
            if (Build.VERSION.SDK_INT >= 26) c.clipOutPath(hole);
            else c.clipPath(hole, Region.Op.DIFFERENCE);
            if (bm != null) {
                Bitmap d = bm;
                if (Build.VERSION.SDK_INT >= 26 && bm.getConfig() == Bitmap.Config.HARDWARE && !c.isHardwareAccelerated()) {
                    if (sw == null) sw = bm.copy(Bitmap.Config.ARGB_8888, false);
                    d = sw;
                }
                if (d != null) c.drawBitmap(d, r, r, null);
            } else {
                c.drawRoundRect(new RectF(r), dp(20), dp(20), bg);
                c.drawText(fmt(s.target), r.exactCenterX(), r.exactCenterY() - (tx.descent() + tx.ascent()) / 2f, tx);
            }
            c.restore();
        }
    }

    // ---------- Velocidad ----------

    void setSpeed(float v) {
        String t = fmt(v);
        label.setText(t);
        bubble.setText(t);
        if (coverView != null) coverView.invalidate();
    }

    static String fmt(float v) {
        String t = String.format(Locale.US, "%.2f", v);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        return t + "x";
    }

    void flash() {
        View v = mode == MODE_BUBBLE ? bubble : mode == MODE_DOCK ? dock : label;
        v.animate().cancel();
        v.setAlpha(0.3f);
        v.animate().alpha(1f).setDuration(350).start();
    }

    /** Rectángulo del botón en pantalla (para no tocarlo al automatizar). */
    Rect screenRect() {
        if (!shown || current == null) return null;
        int[] l = new int[2];
        current.getLocationOnScreen(l);
        return new Rect(l[0], l[1], l[0] + current.getWidth(), l[1] + current.getHeight());
    }

    // ---------- Posición ----------

    void reclamp() {
        if (!shown || current == null) return;
        int[] c = clampXY(lp.x, lp.y);
        if (c[0] != lp.x || c[1] != lp.y) {
            lp.x = c[0];
            lp.y = c[1];
            try { wm.updateViewLayout(current, lp); } catch (Exception ignored) { }
        }
    }

    private int[] clampXY(int x, int y) {
        Point sc = screen();
        int w = current != null && current.getWidth() > 0 ? current.getWidth() : dp(56);
        int hh = current != null && current.getHeight() > 0 ? current.getHeight() : dp(56);
        x = Math.max(0, Math.min(x, sc.x - w));
        y = Math.max(0, Math.min(y, sc.y - hh));
        return new int[]{x, y};
    }

    private void savePos() {
        prefs.edit().putInt("x", lp.x).putInt("y", lp.y).apply();
    }

    void logPos() {
        if (!shown) return;
        if (mode == MODE_BUBBLE) {
            D.i("VYT_POS mode=bubble bubble=" + center(bubble));
        } else if (mode == MODE_DOCK) {
            D.i("VYT_POS mode=dock dock=" + center(dock) + " side=" + (dockSide == 1 ? "left" : "right"));
        } else if (mode == MODE_CLOSE) {
            D.i("VYT_POS mode=close next=" + center(optNext) + " reopen=" + center(optReopen));
        } else {
            D.i("VYT_POS mode=expanded minus=" + center(minus) + " label=" + center(label)
                    + " plus=" + center(plus) + " min=" + center(minimize) + " close=" + center(close)
                    + " shot=" + center(shotBtn) + " shott=" + center(shotTimeBtn) + " cover=" + center(coverBtn)
                    + " m5=" + center(skipM5) + " p10=" + center(skipP10)
                    + " start=" + center(startBtn) + " next=" + center(nextBtn)
                    + String.format(Locale.US, " prog=%.3f", progress.get()) + " barL=" + barEnds()
                    + (listBtn.getVisibility() == View.VISIBLE ? " list=" + center(listBtn) : "")
                    + " lista=" + (listOpen && chScroll.getVisibility() == View.VISIBLE ? "open" : "closed")
                    + (chRows.size() > 2 && chScroll.getVisibility() == View.VISIBLE ? " ch2=" + center(chRows.get(2)) : "")
                    + " time=" + timeText.getText().toString().replace(" ", "") + " section=" + sectionText.getText().toString().replace(' ', '_'));
        }
    }

    private static String center(View v) {
        int[] l = new int[2];
        v.getLocationOnScreen(l);
        return (l[0] + v.getWidth() / 2) + "," + (l[1] + v.getHeight() / 2);
    }

    // ---------- Arrastrar / tocar ----------

    private class Drag implements View.OnTouchListener {
        private final Runnable onTap;
        private float downX, downY;
        private int startX, startY;
        private boolean dragging, gone;

        Drag(Runnable onTap) { this.onTap = onTap; }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            if (gone && e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    gone = false;
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    dragging = false;
                    if (onTap != null) { v.setAlpha(0.55f); D.i("VYT_TOUCH d"); }
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    // En los botones se tolera un poco más de movimiento antes de arrastrar,
                    // para que un toque con el dedo algo inclinado no se pierda.
                    float limit = onTap != null ? slop * 2.5f : slop;
                    if (!dragging && Math.hypot(dx, dy) > limit) {
                        dragging = true;
                        v.setAlpha(onTap != null ? 0.85f : 1f);
                    }
                    if (dragging && shown && mode == MODE_DOCK) {
                        // Escondido en el borde: solo sube o baja; un pequeño jalón hacia adentro lo devuelve.
                        if ((dockSide == 1 ? dx : -dx) > dp(12) && Math.abs(dx) > Math.abs(dy)) { gone = true; v.setAlpha(1f); undock(); return true; }
                        int[] c = clampXY(lp.x, startY + (int) dy);
                        lp.y = c[1];
                        try { wm.updateViewLayout(current, lp); } catch (Exception ignored) { }
                        return true;
                    }
                    if (dragging && shown && v == bubble && mode == MODE_BUBBLE) {
                        // Apenas la burbuja toca el borde izquierdo o derecho, se esconde.
                        int want = startX + (int) dx, w = current.getWidth() > 0 ? current.getWidth() : dp(56);
                        int side = want <= 0 && dx < 0 ? 1 : want >= screen().x - w && dx > 0 ? 2 : 0;
                        if (side != 0) {
                            gone = true;
                            v.setAlpha(1f);
                            lp.y = clampXY(lp.x, startY + (int) dy)[1];
                            dock(side);
                            return true;
                        }
                    }
                    if (dragging && shown) {
                        int[] c = clampXY(startX + (int) dx, startY + (int) dy);
                        lp.x = c[0];
                        lp.y = c[1];
                        try { wm.updateViewLayout(current, lp); } catch (Exception ignored) { }
                        if (coverView != null) coverView.invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    v.setAlpha(1f);
                    if (dragging) {
                        savePos();
                        D.i("VYT_MOVED x=" + lp.x + " y=" + lp.y);
                        v.postDelayed(Overlay.this::logPos, 150);
                    } else if (onTap != null) {
                        onTap.run();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.setAlpha(1f);
                    // Android cancela el toque del dedo si coincide con un toque que hace la app
                    // sobre YouTube: si fue un toque corto, igual cuenta.
                    if (!dragging && onTap != null && e.getEventTime() - e.getDownTime() < 400) {
                        D.i("VYT_TOUCH cancelado_cuenta");
                        onTap.run();
                    }
                    return true;
            }
            return false;
        }
    }

    // ---------- Utilidades ----------

    private TextView circleButton(String text, int sp, String desc) {
        TextView b = new TextView(s);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(sp);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x26FFFFFF);
        b.setBackground(g);
        b.setContentDescription(desc);
        return b;
    }

    private TextView option(String text) {
        TextView t = new TextView(s);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(11), dp(16), dp(11));
        t.setBackground(round(0x26FFFFFF, dp(14)));
        return t;
    }

    private static LinearLayout.LayoutParams fullWidth(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        return p;
    }

    private static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private int dp(float v) {
        return (int) (v * s.getResources().getDisplayMetrics().density + 0.5f);
    }
}
