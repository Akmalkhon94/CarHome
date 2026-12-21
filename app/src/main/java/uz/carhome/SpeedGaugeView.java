package uz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/** Round speed gauge: 240° arc, gradient progress, big number in the middle. */
public class SpeedGaugeView extends View {

    private static final float START = 150f;
    private static final float SWEEP = 240f;
    private static final float MAX_SPEED = 160f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int speed = 0;
    private float shown = 0f;

    public SpeedGaugeView(Context c) {
        this(c, null);
    }

    public SpeedGaugeView(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setColor(0x14FFFFFF);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        number.setColor(Color.WHITE);
        number.setTextAlign(Paint.Align.CENTER);
        number.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        unit.setColor(0xFF8C9AB8);
        unit.setTextAlign(Paint.Align.CENTER);
        unit.setLetterSpacing(0.12f);
        unit.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        track.setStrokeWidth(8 * d);
        arc.setStrokeWidth(8 * d);
    }

    public void setSpeed(int kmh) {
        if (kmh == speed) return;
        speed = Math.max(0, kmh);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float stroke = arc.getStrokeWidth();
        float size = Math.min(w, h * 1.12f) - stroke * 2;
        float cx = w / 2f;
        float cy = h / 2f + size * 0.06f;
        box.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        SweepGradient g = new SweepGradient(cx, cy,
                new int[]{0xFF22D3EE, 0xFF3D8BFF, 0xFF6A5CFF, 0xFF22D3EE},
                new float[]{0f, SWEEP / 360f * 0.5f, SWEEP / 360f, 1f});
        Matrix m = new Matrix();
        m.setRotate(START, cx, cy);
        g.setLocalMatrix(m);
        arc.setShader(g);
        number.setTextSize(size * 0.34f);
    }

    @Override
    protected void onDraw(Canvas c) {
        // ease the needle towards the real speed
        shown += (speed - shown) * 0.25f;
        if (Math.abs(speed - shown) > 0.5f) postInvalidateOnAnimation();
        else shown = speed;

        c.drawArc(box, START, SWEEP, false, track);
        float frac = Math.min(shown, MAX_SPEED) / MAX_SPEED;
        if (frac > 0.005f) c.drawArc(box, START, SWEEP * frac, false, arc);

        float cx = box.centerX();
        float cy = box.centerY();
        c.drawText(String.valueOf(Math.round(shown)), cx, cy + number.getTextSize() * 0.36f, number);
        c.drawText("KM/H", cx, cy + number.getTextSize() * 0.36f + unit.getTextSize() * 1.9f, unit);
    }
}
