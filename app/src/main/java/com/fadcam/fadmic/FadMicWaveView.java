package com.fadcam.fadmic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;

import com.fadcam.R;

/** Scrolling level history, drawn in the theme's accent colour. */
public class FadMicWaveView extends View {
    private final float[] levels = new float[48];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public FadMicWaveView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedValue accent = new TypedValue();
        context.getTheme().resolveAttribute(R.attr.homeRailAccent, accent, true);
        paint.setColor(accent.data);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** @param amplitude MediaRecorder range, 0..32767 */
    public void push(int amplitude) {
        System.arraycopy(levels, 1, levels, 0, levels.length - 1);
        // Square root lifts quiet speech so it is visible.
        float target = (float) Math.sqrt(Math.min(amplitude, 32767) / 32767f);
        float previous = levels[levels.length - 2];
        levels[levels.length - 1] = previous + (target - previous) * 0.7f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float step = (float) getWidth() / levels.length;
        float middle = getHeight() / 2f;
        paint.setStrokeWidth(step * 0.55f);
        for (int i = 0; i < levels.length; i++) {
            float half = Math.max(step * 0.1f, levels[i] * (middle - step));
            paint.setAlpha(80 + (int) (175f * i / levels.length));
            float x = step * i + step / 2f;
            canvas.drawLine(x, middle - half, x, middle + half, paint);
        }
    }
}
