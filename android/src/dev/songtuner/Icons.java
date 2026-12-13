package dev.songtuner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Small stroke icons drawn on a 24-unit grid. */
final class Icons {
    static final int MIC = 0, FORK = 1, NOTE = 2, CHECK = 3;

    private Icons() {}

    static void draw(Canvas c, int type, float cx, float cy, float size, int color, float strokeUnits, Paint p) {
        float s = size / 24f;
        c.save();
        c.translate(cx - size / 2, cy - size / 2);
        c.scale(s, s);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(strokeUnits);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        switch (type) {
            case MIC:
                c.drawRoundRect(new RectF(9, 3, 15, 14), 3, 3, p);
                c.drawArc(new RectF(5, 4, 19, 18), 0, 180, false, p);
                c.drawLine(12, 18, 12, 21, p);
                break;
            case FORK:
                c.drawLine(9, 3, 9, 11, p);
                c.drawArc(new RectF(9, 8, 15, 14), 0, 180, false, p);
                c.drawLine(15, 11, 15, 3, p);
                c.drawLine(12, 14, 12, 21, p);
                break;
            case NOTE:
                c.drawCircle(8, 18, 3, p);
                c.drawCircle(17, 15, 3, p);
                c.drawLine(11, 18, 11, 5, p);
                c.drawLine(11, 5, 20, 3, p);
                c.drawLine(20, 3, 20, 15, p);
                break;
            case CHECK:
                c.drawLine(5, 12, 10, 17, p);
                c.drawLine(10, 17, 20, 7, p);
                break;
        }
        c.restore();
    }

    /** A view showing one icon, sized by its layout params. */
    static final class IconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private int color;

        IconView(Context ctx, int type, int color) {
            super(ctx);
            this.type = type;
            this.color = color;
        }

        void setColor(int color) {
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float size = Math.min(getWidth(), getHeight());
            Icons.draw(c, type, getWidth() / 2f, getHeight() / 2f, size, color, 2, paint);
        }
    }
}
