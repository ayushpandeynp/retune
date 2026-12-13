package dev.songtuner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/**
 * A 3+3 guitar headstock whose pegs are the string buttons. Drawn on a 350x330 grid.
 * String indexes run low to high: left column bottom-up (0-2), right column top-down (3-5).
 */
final class HeadstockView extends View {
    interface OnPegListener {
        void onPeg(int index);
    }

    private static final float W = 350, H = 330, PEG_R = 28;
    private static final float[][] PEGS = {{58, 240}, {58, 160}, {58, 80}, {292, 80}, {292, 160}, {292, 240}};
    private static final float[][] POSTS = {{138, 240}, {138, 160}, {138, 80}, {212, 80}, {212, 160}, {212, 240}};
    private static final float[] NUT_X = {140, 154, 168, 182, 196, 210};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint freq = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();

    private String[] labels = new String[6];
    private String[] freqs = new String[6];
    private boolean[] tuned = new boolean[6];
    private int detected = -1, locked = -1, detectedColor;
    private OnPegListener listener;
    private float scale = 1, offX, offY;

    HeadstockView(Context ctx) {
        super(ctx);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        label.setTextSize(20);
        label.setFakeBoldText(true);
        label.setTextAlign(Paint.Align.CENTER);
        freq.setTextSize(11);
        freq.setColor(Theme.SOFT);
        freq.setTextAlign(Paint.Align.CENTER);
        shape.moveTo(122, 318);
        shape.lineTo(110, 48);
        shape.quadTo(110, 18, 140, 16);
        shape.lineTo(210, 16);
        shape.quadTo(240, 18, 240, 48);
        shape.lineTo(228, 318);
        shape.close();
    }

    void setOnPegListener(OnPegListener l) { listener = l; }

    void setStrings(String[] labels, String[] freqs) {
        this.labels = labels;
        this.freqs = freqs;
        invalidate();
    }

    void setDetected(int index, int color) {
        if (index == detected && color == detectedColor) return;
        detected = index;
        detectedColor = color;
        invalidate();
    }

    void setLocked(int index) {
        locked = index;
        invalidate();
    }

    void setTuned(boolean[] tuned) {
        this.tuned = tuned.clone();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / W, getHeight() / H);
        offX = (getWidth() - W * scale) / 2;
        offY = (getHeight() - H * scale) / 2;
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);

        fill.setColor(0x47000000);
        c.drawPath(shape, fill);
        stroke.setColor(0x14ffffff);
        stroke.setStrokeWidth(1.5f);
        c.drawPath(shape, stroke);
        fill.setColor(0x2effffff);
        c.drawRoundRect(118, 312, 232, 320, 2, 2, fill);

        // Shafts from pegs into the headstock.
        stroke.setColor(0x59000000);
        stroke.setStrokeWidth(6);
        for (float[] p : PEGS) {
            boolean left = p[0] < W / 2;
            c.drawLine(left ? 86 : 238, p[1], left ? 112 : 264, p[1], stroke);
        }

        stroke.setStrokeWidth(1.5f);
        fill.setColor(0x66ffffff);
        for (int i = 0; i < 6; i++) {
            stroke.setColor(i == detected ? detectedColor : 0x80ffffff);
            c.drawLine(POSTS[i][0], POSTS[i][1], NUT_X[i], 314, stroke);
            c.drawCircle(POSTS[i][0], POSTS[i][1], 5, fill);
        }

        for (int i = 0; i < 6; i++) {
            float x = PEGS[i][0], y = PEGS[i][1];
            int text = Theme.TEXT;
            if (i == detected) {
                fill.setColor(detectedColor);
                c.drawCircle(x, y, PEG_R, fill);
                text = Theme.DARK_TEXT;
            } else {
                fill.setColor(Theme.SHADE);
                c.drawCircle(x, y, PEG_R, fill);
                boolean ok = tuned[i];
                stroke.setColor(ok ? Theme.GOOD : 0x1affffff);
                stroke.setStrokeWidth(ok ? 2 : 1.5f);
                c.drawCircle(x, y, PEG_R, stroke);
                if (ok) text = Theme.GOOD;
            }
            if (i == locked) {
                stroke.setColor(Theme.TEXT);
                stroke.setStrokeWidth(3);
                c.drawCircle(x, y, PEG_R + 5, stroke);
            }
            label.setColor(text);
            if (labels[i] != null) c.drawText(labels[i], x, y + 7, label);
            if (freqs[i] != null) c.drawText(freqs[i], x, y + 46, freq);
        }
        c.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return pegAt(e) >= 0;
        if (e.getAction() == MotionEvent.ACTION_UP) {
            int i = pegAt(e);
            if (i >= 0) {
                performClick();
                if (listener != null) listener.onPeg(i);
            }
            return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private int pegAt(MotionEvent e) {
        float x = (e.getX() - offX) / scale, y = (e.getY() - offY) / scale;
        for (int i = 0; i < 6; i++) {
            float dx = x - PEGS[i][0], dy = y - PEGS[i][1];
            if (dx * dx + dy * dy <= 40 * 40) return i;
        }
        return -1;
    }
}
