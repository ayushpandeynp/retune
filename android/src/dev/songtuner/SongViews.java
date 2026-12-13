package dev.songtuner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Views used on the Song tab. */
final class SongViews {
    private SongViews() {}

    /** Round listen button with a progress ring. Drawn on a 240x240 grid. */
    static final class ListenRing extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF(10, 10, 230, 230);
        private float progress;
        private String label = "";

        ListenRing(Context ctx) {
            super(ctx);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(10);
            ring.setStrokeCap(Paint.Cap.ROUND);
            fill.setColor(Theme.CARD);
            text.setColor(Theme.MUTED);
            text.setTextSize(15);
            text.setTextAlign(Paint.Align.CENTER);
        }

        void set(float progress, String label) {
            this.progress = progress;
            this.label = label;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()) / 240f;
            c.save();
            c.translate((getWidth() - 240 * s) / 2, (getHeight() - 240 * s) / 2);
            c.scale(s, s);
            ring.setColor(Theme.TRACK);
            c.drawCircle(120, 120, 110, ring);
            if (progress > 0) {
                ring.setColor(Theme.ACCENT);
                c.drawArc(oval, -90, 360 * Math.min(1, progress), false, ring);
            }
            c.drawCircle(120, 120, 88, fill);
            boolean hasLabel = !label.isEmpty();
            Icons.draw(c, Icons.MIC, 120, hasLabel ? 108 : 120, hasLabel ? 40 : 48, Theme.ACCENT, 2, icon);
            if (hasLabel) c.drawText(label, 120, 152, text);
            c.restore();
        }
    }

    /** Three signal-style bars: 3 green = high confidence, 2 amber = medium, 1 red = low, 0 = none. */
    static final class Bars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp;
        private int level;

        Bars(Context ctx) {
            super(ctx);
            dp = ctx.getResources().getDisplayMetrics().density;
        }

        void setLevel(int level) {
            this.level = level;
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension((int) (21 * dp), (int) (16 * dp));
        }

        @Override
        protected void onDraw(Canvas c) {
            int on = level == 3 ? Theme.GOOD : level == 2 ? Theme.WARN : Theme.BAD;
            for (int i = 0; i < 3; i++) {
                paint.setColor(i < level ? on : Theme.OFF);
                float x = i * 8 * dp, top = (8 - 4 * i) * dp;
                c.drawRoundRect(x, top, x + 5 * dp, 16 * dp, 2 * dp, 2 * dp, paint);
            }
        }
    }

    /** Histogram of note deviations from the A440 grid; the center line marks 0 cents. */
    static final class Hist extends View {
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double[] bins = new double[0];

        Hist(Context ctx) {
            super(ctx);
            bar.setColor(Theme.ACCENT);
            bar.setAlpha(150);
            line.setColor(0xff5a5a55);
            line.setStrokeWidth(ctx.getResources().getDisplayMetrics().density);
        }

        void set(double[] bins) {
            this.bins = bins;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            double max = 0;
            for (double b : bins) max = Math.max(max, b);
            if (max > 0) {
                // Merge pairs of 2-cent bins into 4-cent bars for a calmer look.
                int n = bins.length / 2;
                double[] merged = new double[n];
                double mmax = 0;
                for (int i = 0; i < n; i++) {
                    merged[i] = bins[2 * i] + bins[2 * i + 1];
                    mmax = Math.max(mmax, merged[i]);
                }
                float bw = w / n, gap = Math.max(1, bw * 0.15f);
                for (int i = 0; i < n; i++) {
                    float bh = (float) (Math.max(0.06, merged[i] / mmax) * h);
                    c.drawRoundRect(i * bw + gap / 2, h - bh, (i + 1) * bw - gap / 2, h, 1, 1, bar);
                }
            }
            c.drawLine(w / 2, 0, w / 2, h, line);
        }
    }
}
