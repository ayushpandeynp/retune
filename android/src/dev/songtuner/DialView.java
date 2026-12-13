package dev.songtuner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.Locale;

/** Semicircular -50..+50 cent gauge with the note name in the middle. Drawn on a 350x225 grid. */
final class DialView extends View {
    private static final float W = 350, H = 225, CX = 175, CY = 180, R = 150;

    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointer = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noteText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centsText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF(CX - R, CY - R, CX + R, CY + R);

    private String note = "–";
    private double cents;
    private boolean active;
    private int color = Theme.TEXT;
    private float level = -1; // mic input level 0..1 while idle; -1 = not listening
    private final Paint mic = new Paint(Paint.ANTI_ALIAS_FLAG);

    DialView(Context ctx) {
        super(ctx);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(10);
        tick.setColor(Theme.FAINT);
        tick.setStrokeWidth(2);
        tick.setStrokeCap(Paint.Cap.ROUND);
        pointer.setStrokeWidth(6);
        pointer.setStrokeCap(Paint.Cap.ROUND);
        noteText.setTextSize(76);
        noteText.setFakeBoldText(true);
        noteText.setTextAlign(Paint.Align.CENTER);
        centsText.setTextSize(20);
        centsText.setFakeBoldText(true);
        centsText.setTextAlign(Paint.Align.CENTER);
    }

    void setIdle() {
        note = "–";
        active = false;
        level = -1;
        invalidate();
    }

    /** While idle, show a mic icon whose brightness follows the input level. */
    void setLevel(float level) {
        if (active) return;
        this.level = level;
        invalidate();
    }

    void setReading(String note, double cents, int color) {
        this.note = note;
        this.cents = cents;
        this.color = color;
        this.active = true;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / W, getHeight() / H);
        c.save();
        c.translate((getWidth() - W * s) / 2, (getHeight() - H * s) / 2);
        c.scale(s, s);

        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(0x59000000);
        c.drawArc(oval, 180, 180, false, arc);
        arc.setStrokeCap(Paint.Cap.BUTT);
        arc.setColor((Theme.WARN & 0x00ffffff) | 0x5a000000);
        c.drawArc(oval, 270 - 18, 36, false, arc); // +/-10 cents
        arc.setColor(Theme.GOOD);
        c.drawArc(oval, 270 - 5.4f, 10.8f, false, arc); // +/-3 cents

        for (int i = -5; i <= 5; i++) {
            double t = Math.toRadians(i * 18);
            c.drawLine((float) (CX + 138 * Math.sin(t)), (float) (CY - 138 * Math.cos(t)),
                    (float) (CX + R * Math.sin(t)), (float) (CY - R * Math.cos(t)), tick);
        }

        if (active) {
            double t = Math.toRadians(Math.max(-50, Math.min(50, cents)) * 1.8);
            pointer.setColor(color);
            c.drawLine((float) (CX + 100 * Math.sin(t)), (float) (CY - 100 * Math.cos(t)),
                    (float) (CX + 140 * Math.sin(t)), (float) (CY - 140 * Math.cos(t)), pointer);
        }

        if (!active && level >= 0) {
            int alpha = (int) (90 + 165 * level);
            Icons.draw(c, Icons.MIC, CX, 132, 46 + 10 * level, (alpha << 24) | 0x00ffffff, 2, mic);
        } else {
            noteText.setColor(active ? color : Theme.SOFT);
            c.drawText(note, CX, 165, noteText);
        }
        if (active) {
            double abs = Math.abs(cents);
            String txt = String.format(Locale.US, "%s%d¢", cents >= 0.5 ? "+" : cents <= -0.5 ? "−" : "",
                    Math.round(abs));
            centsText.setColor(color);
            c.drawText(abs < 3 ? "✓ " + txt : txt, CX, 206, centsText);
        }
        c.restore();
    }
}
