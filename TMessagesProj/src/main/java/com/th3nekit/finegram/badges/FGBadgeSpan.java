/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
import android.view.View;

import androidx.annotation.NonNull;

import com.th3nekit.finegram.core.ui.FGLiveLayer;

import java.util.List;

public final class FGBadgeSpan extends ReplacementSpan {

    private static final String PLACE = "\uFFFC";
    private static final float SIZE = 1.22f;
    private static final float MIDDLE = 0.35f;
    private static final long FRAME_MS = 33;

    private final List<FGBadge> badges;
    private final View host;
    private final boolean named;
    private final FGLiveLayer layer;

    private float left, middle, size;
    private int color, alpha;

    FGBadgeSpan(List<FGBadge> badges, View host, Runnable refresh, boolean named) {
        this.badges = badges;
        this.host = host;
        this.named = named;
        layer = host == null ? null : new FGLiveLayer(host, refresh != null ? refresh : host::invalidate, FRAME_MS, this::paint);
    }

    public CharSequence append(CharSequence name) {
        final SpannableStringBuilder out = new SpannableStringBuilder(name == null ? "" : name).append(PLACE);
        out.setSpan(this, out.length() - 1, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    public CharSequence append(CharSequence name, TextPaint paint, float width) {
        return append(TextUtils.ellipsize(name, paint, Math.max(0, width - width(paint)), TextUtils.TruncateAt.END));
    }

    public int width(Paint paint) {
        float width = 0;
        for (FGBadge badge : badges) {
            width += dp(3) + FGBadgePainter.width(badge.icon, paint.getTextSize() * SIZE);
        }
        return (int) Math.ceil(width);
    }

    public static int indexAt(CharSequence text, TextPaint paint, float x) {
        final FGBadgeSpan span = last(text);
        if (span == null) return -1;
        final float size = paint.getTextSize() * SIZE;
        float right = 0;
        for (int i = 0; i < span.badges.size(); i++) {
            right += dp(3) + FGBadgePainter.width(span.badges.get(i).icon, size);
            if (x < right + dp(1.5f)) return i;
        }
        return span.badges.size() - 1;
    }

    private static FGBadgeSpan last(CharSequence text) {
        if (!(text instanceof Spanned) || text.length() == 0 || text.charAt(text.length() - 1) != PLACE.charAt(0)) return null;
        final FGBadgeSpan[] spans = ((Spanned) text).getSpans(text.length() - 1, text.length(), FGBadgeSpan.class);
        return spans.length == 0 ? null : spans[0];
    }

    public static boolean in(CharSequence text) {
        return last(text) != null;
    }

    public static CharSequence ellipsize(CharSequence text, TextPaint paint, float width) {
        final FGBadgeSpan span = last(text);
        if (span == null) return TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END);
        final CharSequence name = text.subSequence(0, text.length() - 1);
        return paint.measureText(name, 0, name.length()) + span.width(paint) <= width ? text : span.append(name, paint, width);
    }

    public static CharSequence strip(CharSequence text) {
        return in(text) ? text.subSequence(0, text.length() - 1) : text;
    }

    public static int badgesWidth(CharSequence text, Paint paint) {
        final FGBadgeSpan span = last(text);
        return span == null ? 0 : span.width(paint);
    }

    public static void drawBadges(Canvas canvas, CharSequence text, Paint paint, float x, float baseline) {
        final FGBadgeSpan span = last(text);
        if (span == null) return;
        final float size = paint.getTextSize() * SIZE;
        final float middle = baseline - paint.getTextSize() * MIDDLE;
        final int color = FGBadgePainter.color(paint.getColor(), span.named);
        for (FGBadge badge : span.badges) {
            x += dp(3);
            FGBadgePainter.draw(canvas, badge.icon, color, paint.getAlpha(), x, middle, size, false);
            x += FGBadgePainter.width(badge.icon, size);
        }
    }

    public static float measure(CharSequence text, TextPaint paint) {
        final FGBadgeSpan span = last(text);
        if (span == null) return paint.measureText(text.toString());
        return paint.measureText(text.toString().substring(0, text.length() - 1)) + span.width(paint);
    }

    @Override
    public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
        return width(paint);
    }

    @Override
    public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
        left = x;
        size = paint.getTextSize() * SIZE;
        middle = y - paint.getTextSize() * MIDDLE;
        color = FGBadgePainter.color(paint.getColor(), named);
        alpha = paint.getAlpha();
        if (layer == null) {
            paint(canvas);
        } else {
            layer.draw(canvas, x, middle - size / 2, x + width(paint), middle + size / 2, FGBadgePainter.animated());
        }
    }

    private void paint(Canvas canvas) {
        final boolean animated = FGBadgePainter.animated();
        float x = left;
        for (FGBadge badge : badges) {
            x += dp(3);
            FGBadgePainter.draw(canvas, badge.icon, color, alpha, x, middle, size, animated);
            x += FGBadgePainter.width(badge.icon, size);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FGBadgeSpan && ((FGBadgeSpan) other).host == host && ((FGBadgeSpan) other).badges.equals(badges);
    }

    @Override
    public int hashCode() {
        return badges.hashCode();
    }
}
