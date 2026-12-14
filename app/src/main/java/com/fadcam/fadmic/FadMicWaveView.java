package com.fadcam.fadmic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;

import com.fadcam.R;

/** Level meter, pulsing ring with a headphone face, and scrolling waveform. */
public class FadMicWaveView extends View {
    private final float[] levels = new float[90];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent;

    public FadMicWaveView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(R.attr.homeRailAccent, value, true);
        accent = value.data;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** @param amplitude MediaRecorder range, 0..32767 */
    public void push(int amplitude) {
        System.arraycopy(levels, 1, levels, 0, levels.length - 1);
        levels[levels.length - 1] = (float) Math.sqrt(Math.min(amplitude, 32767) / 32767f);
        invalidate();
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        c.drawLine(x1, y1, x2, y2, paint);
    }

    private void circle(Canvas c, float x, float y, float r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawCircle(x, y, r, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), level = levels[levels.length - 1];

        // Level meter (one mono level: MediaRecorder exposes no per-channel peaks).
        float meter = h * 0.05f;
        int lit = Math.round(level * 40);
        for (int i = 0; i < 40; i++) {
            int color = i >= 34 ? 0xFFE53935 : i >= 24 ? 0xFFFFCA28 : 0xFF43A047;
            float x = w * 0.05f + w * 0.9f * i / 39f;
            line(canvas, x, meter * 0.4f, x, meter * 1.4f,
                    i < lit ? color : (color & 0x00FFFFFF) | 0x33000000, w * 0.012f);
        }

        // Ring of spikes around the face.
        float cx = w / 2f, cy = h * 0.43f, r = Math.min(w * 0.22f, h * 0.22f);
        for (int i = 0; i < 90; i++) {
            double angle = Math.PI * 2 * i / 90;
            float length = r * (0.08f + 0.04f * (i % 4) + 0.3f * levels[levels.length - 1 - i % 12]);
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            line(canvas, cx + cos * r * 1.1f, cy + sin * r * 1.1f,
                    cx + cos * (r * 1.1f + length), cy + sin * (r * 1.1f + length), accent, r * 0.03f);
        }
        circle(canvas, cx, cy, r, accent);
        circle(canvas, cx, cy, r * 0.95f, 0xFF121212);
        float face = r * 0.5f;
        circle(canvas, cx, cy + r * 0.05f, face, 0xFF4A4A4A);
        for (int side = -1; side <= 1; side += 2) {
            line(canvas, cx + side * face * 0.2f, cy, cx + side * face * 0.55f, cy, 0xFF101010, r * 0.07f);
            circle(canvas, cx + side * face * 1.08f, cy + r * 0.05f, face * 0.25f, accent);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF777777);
        paint.setStrokeWidth(r * 0.07f);
        canvas.drawArc(cx - face * 1.1f, cy - face * 1.1f, cx + face * 1.1f, cy + face * 1.1f,
                180, 180, false, paint);

        // Waveform strip with playhead.
        float middle = h * 0.88f, half = h * 0.1f, step = w / levels.length;
        for (int i = 0; i < levels.length; i++) {
            float x = step * i + step / 2f, size = Math.max(1f, levels[i] * half);
            line(canvas, x, middle - size, x, middle + size, accent, step * 0.55f);
        }
        line(canvas, w - step, middle - half, w - step, middle + half, accent, step * 0.8f);
    }
}
