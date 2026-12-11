package org.telegram.ui.Dictation;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Shader;
import android.text.TextUtils;
import android.view.View;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.CubicBezierInterpolator;


public class FitHintText {

    private final AnimatedTextView.AnimatedTextDrawable text;
    private final AnimatedFloat shown;
    private boolean visible;

    public FitHintText(View view) {
        this(view, dp(16));
    }

    public FitHintText(View view, float textSize) {

        text = new AnimatedTextView.AnimatedTextDrawable(false, false, false, true, true) {
            @Override
            public void invalidateSelf() {
                view.invalidate();
            }
        };
        text.setTextSize(textSize);
        text.setAnimationProperties(.3f, 0, 420, 6f, CubicBezierInterpolator.EASE_OUT_QUINT);
        text.setScaleProperty(.2f);
        text.setAllowCancel(true);
        text.setOverrideFullWidth(dp(4000));
        text.ignoreRTL = true;
        shown = new AnimatedFloat(view, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
        shown.set(0f, true);
    }


    public void setText(CharSequence s, boolean animated) {
        final boolean show = !TextUtils.isEmpty(s);
        if (show) {

            text.setText(s, animated && visible && !LocaleController.isRTL);
        }
        if (visible != show) {
            visible = show;
            if (!animated) shown.set(show, true);
        }
        text.invalidateSelf();
    }

    public boolean isVisible() {
        return visible;
    }


    public float shown() {
        return shown.set(visible);
    }


    public void draw(Canvas canvas, float left, float right, float cy, float textSize, int color, Shader shader, int alpha) {
        final float k = shown.get();
        if (k <= 0f || right <= left) return;
        if (Math.abs(text.getTextSize() - textSize) > .1f) text.setTextSize(textSize);
        text.setTextColor(color);
        final float w = text.getCurrentWidth();
        if (w <= 0f) return;
        final float scale = Math.min(1f, (right - left) / w);
        final int h = (int) Math.ceil(textSize);
        final float x = LocaleController.isRTL ? right - w * scale : left;
        canvas.save();
        canvas.translate(x, cy);
        canvas.scale(scale, scale);
        text.setBounds(0, -h, dp(4000), h);
        text.setAlpha((int) (alpha * k));
        final Shader prev = text.getPaint().getShader();
        if (shader != null) text.getPaint().setShader(shader);
        text.draw(canvas);
        if (shader != null) text.getPaint().setShader(prev);
        canvas.restore();
    }
}
