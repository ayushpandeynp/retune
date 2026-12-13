package dev.songtuner;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Locale;

public class MainActivity extends Activity implements MicEngine.Listener {
    private static final String[] NOTE_NAMES = {"C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"};
    private static final String[] TUNING_NAMES = {
            "E Standard", "E♭ Standard", "D Standard", "Drop D", "Drop C♯", "Drop C", "Open G", "DADGAD"};
    // Strings low to high, as MIDI note numbers.
    private static final int[][] TUNINGS = {
            {40, 45, 50, 55, 59, 64}, {39, 44, 49, 54, 58, 63}, {38, 43, 48, 53, 57, 62},
            {38, 45, 50, 55, 59, 64}, {37, 44, 49, 54, 58, 63}, {36, 43, 48, 53, 57, 62},
            {38, 43, 50, 55, 59, 62}, {38, 45, 50, 55, 57, 62}};

    private static final int MODE_OFF = 0, MODE_TUNER = 1, MODE_CALIBRATE = 2;
    private static final int TAB_TUNE = 0, TAB_SONG = 1;
    private static final int CALIBRATE_SECONDS = 30;
    private static final int TUNER_WINDOW = 4096;
    private static final long IDLE_MS = 1500;
    // The phone's raw mic signal is quiet; keep this low so a guitar at arm's length still registers.
    private static final double TUNER_SILENCE_RMS = 0.0012;

    private MicEngine mic;
    private final TonePlayer tone = new TonePlayer();
    private SharedPreferences prefs;

    private volatile int mode = MODE_OFF;
    private int pendingMode = MODE_OFF;
    private int tab = TAB_TUNE;
    private boolean resumed;
    private double a4 = 440;
    private int tuning = 0;
    private int locked = -1;
    private final boolean[] tuned = new boolean[6];

    // Mic-thread state.
    private Dsp.OffsetEstimator estimator;
    private long calibrateStart, lastProgressPost, lastPitchAt, lastLevelPost;
    private boolean idlePosted = true;
    private final double[] history = new double[5];
    private int historyLen, historyPos;

    private double resultA4 = Double.NaN;
    private int[] currentTint;

    private float dp;
    private LinearLayout root, tabBar, tuneTab, songTab, applyBtn;
    private View tunePage, songPage;
    private TextView a4Pill, tuningPill, songA4, songCents;
    private DialView dial;
    private HeadstockView headstock;
    private SongViews.ListenRing ring;
    private SongViews.Bars bars;
    private SongViews.Hist hist;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("tuner", MODE_PRIVATE);
        a4 = prefs.getFloat("a4", 440f);
        tuning = Math.min(TUNINGS.length - 1, prefs.getInt("tuning", 0));
        mic = new MicEngine((AudioManager) getSystemService(Context.AUDIO_SERVICE));
        goEdgeToEdge();
        setContentView(buildUi());
        updateA4Pill();
        updateTuning();
        resetSongResult();
        selectTab(TAB_TUNE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (tab == TAB_TUNE) requestMode(MODE_TUNER);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        stopMic();
        tone.stop();
    }

    @SuppressWarnings("deprecation")
    private void goEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
    }

    // ---------------------------------------------------------------- UI

    @SuppressWarnings("deprecation")
    private View buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        FrameLayout pages = new FrameLayout(this);
        root.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        tunePage = buildTunePage();
        songPage = buildSongPage();
        pages.addView(tunePage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages.addView(songPage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabBar = new LinearLayout(this);
        tabBar.setBackgroundColor(Theme.SHADE);
        tuneTab = tabItem(Icons.FORK, "Tune");
        songTab = tabItem(Icons.NOTE, "Song");
        tuneTab.setOnClickListener(v -> selectTab(TAB_TUNE));
        songTab.setOnClickListener(v -> selectTab(TAB_SONG));
        tabBar.addView(tuneTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tabBar.addView(songTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(tabBar);

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
            tabBar.setPadding(0, px(10), 0, px(14) + insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        return root;
    }

    private View buildTunePage() {
        LinearLayout page = vbox();
        page.setPadding(px(20), px(16), px(20), px(8));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        a4Pill = pill();
        a4Pill.setOnClickListener(v -> promptA4());
        tuningPill = pill();
        tuningPill.setOnClickListener(this::pickTuning);
        top.addView(a4Pill);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        top.addView(tuningPill);
        page.addView(top);

        dial = new DialView(this);
        LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 225);
        dp1.topMargin = px(14);
        page.addView(dial, dp1);

        headstock = new HeadstockView(this);
        headstock.setOnPegListener(this::onPeg);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 330);
        hp.topMargin = px(10);
        page.addView(headstock, hp);
        return page;
    }

    private View buildSongPage() {
        LinearLayout page = vbox();
        page.setBackgroundColor(Theme.BG);
        page.setGravity(Gravity.CENTER);
        page.setPadding(px(22), px(16), px(22), px(16));

        ring = new SongViews.ListenRing(this);
        ring.setOnClickListener(v -> {
            if (mode == MODE_CALIBRATE) finishCalibration();
            else requestMode(MODE_CALIBRATE);
        });
        page.addView(ring, new LinearLayout.LayoutParams(px(240), px(240)));

        LinearLayout readout = new LinearLayout(this);
        readout.setGravity(Gravity.BOTTOM);
        songA4 = text("", 52, Theme.TEXT);
        songA4.setTypeface(Typeface.DEFAULT_BOLD);
        readout.addView(songA4);
        TextView hz = text("Hz", 18, Theme.MUTED);
        hz.setPadding(px(6), 0, 0, px(10));
        readout.addView(hz);
        LinearLayout.LayoutParams rp = wrap();
        rp.topMargin = px(22);
        page.addView(readout, rp);

        LinearLayout sub = new LinearLayout(this);
        sub.setGravity(Gravity.CENTER_VERTICAL);
        songCents = text("", 18, Theme.ACCENT);
        songCents.setTypeface(Typeface.DEFAULT_BOLD);
        sub.addView(songCents);
        bars = new SongViews.Bars(this);
        LinearLayout.LayoutParams bp = wrap();
        bp.leftMargin = px(10);
        sub.addView(bars, bp);
        page.addView(sub, wrap());

        hist = new SongViews.Hist(this);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48));
        hp.topMargin = px(26);
        page.addView(hist, hp);

        applyBtn = new LinearLayout(this);
        applyBtn.setGravity(Gravity.CENTER);
        applyBtn.setBackground(rounded(Theme.ACCENT, 12));
        applyBtn.setPadding(0, px(13), 0, px(13));
        Icons.IconView check = new Icons.IconView(this, Icons.CHECK, 0xffffffff);
        applyBtn.addView(check, new LinearLayout.LayoutParams(px(18), px(18)));
        TextView applyText = text("Apply", 16, 0xffffffff);
        applyText.setTypeface(Typeface.DEFAULT_BOLD);
        applyText.setPadding(px(8), 0, 0, 0);
        applyBtn.addView(applyText);
        applyBtn.setOnClickListener(v -> {
            // While listening, Apply stops early and uses the estimate so far.
            if (mode == MODE_CALIBRATE) finishCalibration();
            if (Double.isNaN(resultA4)) return;
            setA4(resultA4);
            selectTab(TAB_TUNE);
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = px(26);
        page.addView(applyBtn, ap);
        return page;
    }

    private LinearLayout tabItem(int icon, String label) {
        LinearLayout item = vbox();
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        Icons.IconView iv = new Icons.IconView(this, icon, Theme.SOFT);
        iv.setTag("icon");
        item.addView(iv, new LinearLayout.LayoutParams(px(24), px(24)));
        TextView t = text(label, 12, Theme.SOFT);
        t.setTag("label");
        t.setPadding(0, px(4), 0, 0);
        item.addView(t, wrap());
        return item;
    }

    private void styleTab(LinearLayout item, boolean active) {
        int c = active ? 0xffffffff : Theme.SOFT;
        Icons.IconView iv = item.findViewWithTag("icon");
        TextView t = item.findViewWithTag("label");
        iv.setColor(active && item == songTab ? Theme.ACCENT : c);
        t.setTextColor(c);
        t.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void selectTab(int t) {
        tab = t;
        tunePage.setVisibility(t == TAB_TUNE ? View.VISIBLE : View.GONE);
        songPage.setVisibility(t == TAB_SONG ? View.VISIBLE : View.GONE);
        styleTab(tuneTab, t == TAB_TUNE);
        styleTab(songTab, t == TAB_SONG);
        if (t == TAB_TUNE) {
            applyTint(Theme.TINT_IDLE);
            if (resumed) requestMode(MODE_TUNER);
        } else {
            if (mode == MODE_TUNER) stopMic();
            currentTint = null;
            root.setBackgroundColor(Theme.BG);
        }
    }

    private void applyTint(int[] tint) {
        if (tint == currentTint) return;
        currentTint = tint;
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, tint));
    }

    // ---------------------------------------------------------------- A4 / tuning

    private void setA4(double v) {
        a4 = Math.round(Math.max(415, Math.min(466, v)) * 10) / 10.0;
        prefs.edit().putFloat("a4", (float) a4).apply();
        Arrays.fill(tuned, false);
        updateA4Pill();
        updateTuning();
    }

    private void updateA4Pill() {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append("A4  ");
        sb.setSpan(new ForegroundColorSpan(Theme.SOFT), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new AbsoluteSizeSpan(12, true), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int start = sb.length();
        sb.append(fmt1(a4));
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        a4Pill.setText(sb);
    }

    private void updateTuning() {
        tuningPill.setText(TUNING_NAMES[tuning] + "  ▾");
        int[] strings = TUNINGS[tuning];
        String[] labels = new String[6], freqs = new String[6];
        for (int i = 0; i < 6; i++) {
            labels[i] = label(i);
            freqs[i] = fmt1(freq(strings[i]));
        }
        headstock.setStrings(labels, freqs);
        headstock.setTuned(tuned);
        headstock.setLocked(locked);
    }

    private void pickTuning(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (int i = 0; i < TUNING_NAMES.length; i++) menu.getMenu().add(0, i, i, TUNING_NAMES[i]);
        menu.setOnMenuItemClickListener(item -> {
            tuning = item.getItemId();
            locked = -1;
            Arrays.fill(tuned, false);
            prefs.edit().putInt("tuning", tuning).apply();
            updateTuning();
            return true;
        });
        menu.show();
    }

    private void promptA4() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(fmt1(a4));
        input.setSelectAllOnFocus(true);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(px(20), px(8), px(20), 0);
        box.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("A4 (Hz)")
                .setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    try { setA4(Double.parseDouble(input.getText().toString())); } catch (NumberFormatException ignored) {}
                })
                .setNeutralButton("440", (d, w) -> setA4(440))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void onPeg(int i) {
        locked = locked == i ? -1 : i;
        historyLen = 0;
        headstock.setLocked(locked);
        if (locked >= 0) tone.play(freq(TUNINGS[tuning][i]));
    }

    // ---------------------------------------------------------------- mic modes

    private void requestMode(int m) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingMode = m;
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        startMode(m);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        boolean stillWanted = pendingMode == MODE_TUNER ? tab == TAB_TUNE : tab == TAB_SONG;
        if (granted && stillWanted && resumed) startMode(pendingMode);
    }

    private void startMode(int m) {
        stopMic();
        historyLen = 0;
        estimator = null;
        mode = m;
        if (m == MODE_TUNER) {
            idlePosted = false;
            lastPitchAt = 0;
            showTunerIdle();
        } else {
            tone.stop();
            calibrateStart = System.currentTimeMillis();
            lastProgressPost = 0;
            resetSongResult();
            ring.set(0.001f, "0 / " + CALIBRATE_SECONDS + " s");
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mic.start(this);
    }

    private void stopMic() {
        int was = mode;
        mode = MODE_OFF;
        mic.stop();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (was == MODE_TUNER) showTunerIdle();
        if (was == MODE_CALIBRATE && Double.isNaN(resultA4)) ring.set(0, "");
    }

    private void resetSongResult() {
        resultA4 = Double.NaN;
        songA4.setText("–");
        songCents.setText("");
        bars.setLevel(0);
        hist.set(new double[0]);
        applyBtn.setAlpha(0.35f);
        applyBtn.setEnabled(false);
    }

    private void finishCalibration() {
        Dsp.OffsetEstimator est = estimator;
        stopMic();
        if (est == null || est.framesUsed < Dsp.OffsetEstimator.MIN_FRAMES) {
            resetSongResult();
            ring.set(0, "");
            return;
        }
        resultA4 = Math.round(est.a4() * 10) / 10.0;
        showCalibration(est);
        ring.set(1, "");
        applyBtn.setAlpha(1f);
        applyBtn.setEnabled(true);
    }

    private void showCalibration(Dsp.OffsetEstimator est) {
        double conf = est.confidence();
        songA4.setText(fmt1(est.a4()));
        songCents.setText(String.format(Locale.US, "%+.0f¢", est.cents()));
        bars.setLevel(conf > 0.4 ? 3 : conf > 0.2 ? 2 : 1);
        hist.set(est.hist.clone());
    }

    @Override
    public void onAudio(float[] window, int sr) {
        int m = mode;
        if (m == MODE_TUNER) {
            long now = System.currentTimeMillis();
            int off = window.length - TUNER_WINDOW;
            double rms = Dsp.rms(window, off, TUNER_WINDOW);
            double f = rms < TUNER_SILENCE_RMS ? -1 : Dsp.yin(window, off, TUNER_WINDOW, sr);
            if (f < 60 || f > 1200) {
                if (now - lastLevelPost > 80) {
                    // Show the input level on the idle dial so it is clear the tuner is listening.
                    lastLevelPost = now;
                    final float level = (float) Math.max(0, Math.min(1, (20 * Math.log10(rms + 1e-9) + 66) / 40));
                    runOnUiThread(() -> { if (mode == MODE_TUNER) dial.setLevel(level); });
                }
                if (f < 0) historyLen = 0;
                if (!idlePosted && now - lastPitchAt > IDLE_MS) {
                    idlePosted = true;
                    runOnUiThread(() -> { if (mode == MODE_TUNER) showTunerIdle(); });
                }
                return;
            }
            lastPitchAt = now;
            idlePosted = false;
            history[historyPos] = f;
            historyPos = (historyPos + 1) % history.length;
            historyLen = Math.min(history.length, historyLen + 1);
            double[] sorted = new double[historyLen];
            for (int i = 0; i < historyLen; i++)
                sorted[i] = history[(historyPos - 1 - i + history.length) % history.length];
            Arrays.sort(sorted);
            final double med = sorted[sorted.length / 2];
            runOnUiThread(() -> { if (mode == MODE_TUNER) showPitch(med); });
        } else if (m == MODE_CALIBRATE) {
            if (estimator == null) estimator = new Dsp.OffsetEstimator(sr, MicEngine.WINDOW);
            estimator.process(window);
            long now = System.currentTimeMillis();
            final long elapsedMs = now - calibrateStart;
            if (elapsedMs >= CALIBRATE_SECONDS * 1000L) {
                runOnUiThread(() -> { if (mode == MODE_CALIBRATE) finishCalibration(); });
            } else if (now - lastProgressPost > 250) {
                lastProgressPost = now;
                final Dsp.OffsetEstimator est = estimator;
                runOnUiThread(() -> {
                    if (mode != MODE_CALIBRATE) return;
                    ring.set(elapsedMs / (CALIBRATE_SECONDS * 1000f),
                            (elapsedMs / 1000) + " / " + CALIBRATE_SECONDS + " s");
                    if (est.framesUsed >= Dsp.OffsetEstimator.MIN_FRAMES) {
                        showCalibration(est);
                        applyBtn.setAlpha(1f);
                        applyBtn.setEnabled(true);
                    }
                });
            }
        }
    }

    @Override
    public void onMicError() {
        runOnUiThread(() -> {
            int was = mode;
            stopMic();
            if (was == MODE_CALIBRATE) { resetSongResult(); ring.set(0, ""); }
        });
    }

    private void showTunerIdle() {
        dial.setIdle();
        headstock.setDetected(-1, 0);
        if (tab == TAB_TUNE) applyTint(Theme.TINT_IDLE);
    }

    private void showPitch(double f) {
        int[] strings = TUNINGS[tuning];
        int idx = locked;
        if (idx < 0) {
            // Auto mode: snap to the nearest string in the current tuning.
            double best = Double.MAX_VALUE;
            for (int i = 0; i < strings.length; i++) {
                double c = Math.abs(cents(f, freq(strings[i])));
                if (c < best) { best = c; idx = i; }
            }
        }
        double c = cents(f, freq(strings[idx]));
        double abs = Math.abs(c);
        int color = abs < 3 ? Theme.GOOD : abs < 10 ? Theme.WARN : Theme.BAD;
        applyTint(abs < 3 ? Theme.TINT_GOOD : abs < 10 ? Theme.TINT_WARN : Theme.TINT_BAD);
        dial.setReading(label(idx), c, color);
        headstock.setDetected(idx, color);
        if (abs < 3 && !tuned[idx]) {
            tuned[idx] = true;
            headstock.setTuned(tuned);
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Pitch class of a string; the top string is lower-case when it shares a name with the bottom one. */
    private String label(int i) {
        int[] s = TUNINGS[tuning];
        String name = NOTE_NAMES[s[i] % 12];
        return i == 5 && s[5] % 12 == s[0] % 12 ? name.toLowerCase(Locale.US) : name;
    }

    private double freq(int midi) { return a4 * Math.pow(2, (midi - 69) / 12.0); }
    private static double cents(double f, double ref) { return 1200 * Math.log(f / ref) / Math.log(2); }
    private static String fmt1(double v) { return String.format(Locale.US, "%.1f", v); }
    private int px(float v) { return Math.round(v * dp); }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private TextView pill() {
        TextView t = text("", 15, Theme.TEXT);
        t.setBackground(rounded(Theme.SHADE, 999));
        t.setPadding(px(14), px(9), px(14), px(9));
        return t;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(radiusDp));
        return d;
    }
}
