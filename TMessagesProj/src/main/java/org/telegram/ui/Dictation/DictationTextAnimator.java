

package org.telegram.ui.Dictation;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.ReplacementSpan;
import android.text.style.UpdateAppearance;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;

public class DictationTextAnimator {

    public static final long WORD_DURATION = 750;
    private static final long POP_DURATION = 320, POP_STAGGER = 22;
    private static final float DRAFT_ALPHA = .5f;
    private static final long SETTLE_DURATION = 300;
    private static final float POP_FROM_SCALE = .6f;

    public interface WordListener {

        void onWordBorn(int start, int end);
    }


    public static class FormingSpan extends CharacterStyle implements UpdateAppearance {
        final long start;
        long appear;
        int accent, base;
        boolean announced;

        FormingSpan(long start, int accent, int base) {
            this.start = start;
            this.accent = accent;
            this.base = base;
        }

        float progress(long now) {
            return Math.max(0f, Math.min(1f, (now - start) / (float) WORD_DURATION));
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            final long now = SystemClock.uptimeMillis();
            final float c = easeInOut(progress(now));
            final int color = ColorUtils.blendARGB(accent, base, c);
            tp.setColor(color);
            if (appear > 0) {
                final float a = easeOut(Math.max(0f, Math.min(1f, (now - appear) / 220f)));
                tp.setAlpha((int) (android.graphics.Color.alpha(color) * a));
            }
        }
    }


    public static class DraftSpan extends CharacterStyle implements UpdateAppearance {
        long settle;

        float alpha(long now) {
            if (settle == 0) return DRAFT_ALPHA;
            return DRAFT_ALPHA + (1f - DRAFT_ALPHA) * easeInOut(Math.max(0f, Math.min(1f, (now - settle) / (float) SETTLE_DURATION)));
        }

        boolean done(long now) {
            return settle != 0 && now >= settle + SETTLE_DURATION;
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            final int a0 = tp.getAlpha();
            tp.setAlpha((int) (a0 * alpha(SystemClock.uptimeMillis())));
        }
    }


    static float draftAlpha(CharSequence text, int i, long now) {
        if (!(text instanceof Spanned)) return 1f;
        float a = 1f;
        for (DraftSpan d : ((Spanned) text).getSpans(i, i + 1, DraftSpan.class)) a *= d.alpha(now);
        return a;
    }


    public static class PopSpan extends ReplacementSpan {
        final long appear;
        final int color;


        PopSpan(long appear, int color) {
            this.appear = appear;
            this.color = color;
        }

        int length;

        boolean done(long now) {
            return now >= appear + Math.max(0, length - 1) * POP_STAGGER + POP_DURATION;
        }

        @Override
        public int getSize(@NonNull android.graphics.Paint paint, CharSequence text, int start, int end, android.graphics.Paint.FontMetricsInt fm) {
            if (fm != null) paint.getFontMetricsInt(fm);
            return Math.round(paint.measureText(text, start, end));
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull android.graphics.Paint paint) {
            final long now = SystemClock.uptimeMillis();
            final int color0 = paint.getColor();
            final float cy = y - paint.getTextSize() * .35f;
            paint.setColor(color);
            int i = start;
            while (i < end) {

                int n = i + Character.charCount(Character.codePointAt(text, i));
                while (n < end && Character.getType(text.charAt(n)) == Character.NON_SPACING_MARK) n++;
                final float t = Math.max(0f, Math.min(1f, (now - appear - (i - start) * POP_STAGGER) / (float) POP_DURATION));
                if (t > 0f) {
                    final float cx = x + paint.measureText(text, start, i);
                    final float w = paint.measureText(text, i, n);
                    final float sc = POP_FROM_SCALE + (1f - POP_FROM_SCALE) * easeOutBack(t);
                    paint.setAlpha((int) (android.graphics.Color.alpha(color) * easeOut(Math.min(1f, t * 1.6f)) * draftAlpha(text, i, now)));
                    canvas.save();
                    canvas.scale(sc, sc, cx + w / 2f, cy);
                    canvas.drawText(text, i, n, cx, y, paint);
                    canvas.restore();
                }
                i = n;
            }
            paint.setColor(color0);
        }
    }


    public static class ShimmerSpan extends CharacterStyle implements UpdateAppearance {
        final DictationTextAnimator owner;

        ShimmerSpan(DictationTextAnimator owner) {
            this.owner = owner;
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            if (owner.shimmerShader == null || owner.shimmerAmount <= 0f) return;
            tp.setShader(owner.shimmerShader);
            tp.setColor(0xFFFFFFFF);
        }
    }

    static float easeOut(float t) {
        final float u = 1f - t;
        return 1f - u * u * u;
    }

    static float easeOutBack(float t) {
        final float c = 1.4f, u = t - 1f;
        return 1f + (c + 1f) * u * u * u + c * u * u;
    }

    static float easeInOut(float t) {
        return t < .5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    private final TextView editText;
    private int accent, base, shimmerMid, shimmerEnd;
    private float tintK = .5f;
    private boolean ticking;
    private WordListener wordListener;
    private DraftSpan draft;


    private ShimmerSpan shimmerSpan;
    LinearGradient shimmerShader;
    private final Matrix shimmerMatrix = new Matrix();
    float shimmerAmount;

    public DictationTextAnimator(TextView editText) {
        this.editText = editText;
    }

    public void setWordListener(WordListener l) {
        wordListener = l;
    }

    public void setColors(int accent, int base, boolean dark) {
        this.accent = accent;
        this.base = base;

        this.shimmerMid = DictationGlow.nightTint(dark ? 0xFF5B8CFF : 0xFF1565C8);
        this.shimmerEnd = DictationGlow.nightTint(dark ? 0xFFA27CFF : 0xFF0E8C84);
        this.tintK = dark ? .6f : .75f;
        shimmerShader = null;
    }

    private void ensureShimmerShader() {
        if (shimmerShader != null) return;
        final float w = AndroidUtilities.dp(150);
        final int a = ColorUtils.blendARGB(base, shimmerMid, tintK), b = ColorUtils.blendARGB(base, shimmerEnd, tintK);
        shimmerShader = new LinearGradient(0, 0, w, 0,
            new int[]{base, a, ColorUtils.blendARGB(a, b, .5f), b, base},
            new float[]{0f, .3f, .5f, .7f, 1f}, Shader.TileMode.MIRROR);
    }


    public void setRegionText(int regionStart, String next) {
        setRegionText(regionStart, next, -1);
    }


    public void setRegionText(int regionStart, String next, int stable) {
        final Editable e = editText.getEditableText();
        if (e == null) return;
        regionStart = Math.max(0, Math.min(regionStart, e.length()));
        final String cur = e.subSequence(regionStart, e.length()).toString();
        if (cur.equals(next)) {
            setDraftFrom(e, stable < 0 ? e.length() : regionStart + stable);
            return;
        }
        int p = 0;
        final int max = Math.min(cur.length(), next.length());
        while (p < max && cur.charAt(p) == next.charAt(p)) p++;
        final String add = next.substring(p);


        final int revised = letterWords(cur.substring(p));


        android.view.inputmethod.BaseInputConnection.removeComposingSpans(e);
        final boolean append = regionStart + p == e.length();
        if (append) {
            e.append(add);
        } else {
            e.replace(regionStart + p, e.length(), add);
        }

        markLive(e, regionStart + p, regionStart + p + add.length(), append ? 0 : revised);
        setDraftFrom(e, stable < 0 ? e.length() : regionStart + stable);
        if (editText instanceof EditText) ((EditText) editText).setSelection(e.length());
        tick();
    }


    public void settleDraft() {
        final Editable e = editText.getEditableText();
        if (e != null) setDraftFrom(e, e.length());
    }


    private void setDraftFrom(Editable e, int from) {
        final int end = e.length();
        from = Math.max(0, Math.min(from, end));
        final long now = SystemClock.uptimeMillis();
        if (draft != null) {
            final int ds = e.getSpanStart(draft);
            if (ds >= 0 && ds < from) {
                final DraftSpan settled = new DraftSpan();
                settled.settle = now;
                e.setSpan(settled, ds, from, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            e.removeSpan(draft);
            draft = null;
        }

        for (DraftSpan d : e.getSpans(0, end, DraftSpan.class)) {
            final int st = e.getSpanStart(d), en = e.getSpanEnd(d);
            e.removeSpan(d);
            if (en > st) e.setSpan(d, st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (from < end) {
            draft = new DraftSpan();
            e.setSpan(draft, from, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        tick();
    }


    private void markLive(Editable e, int from, int to, int revised) {
        final long now = SystemClock.uptimeMillis();
        int k = 0, w = 0;
        int i = from;
        while (i < to) {
            while (i < to && Character.isWhitespace(e.charAt(i))) i++;
            if (i >= to) break;
            int j = i;
            while (j < to && !Character.isWhitespace(e.charAt(j))) j++;
            final boolean isRevision = w < revised;
            if (hasLetter(e, i, j)) w++;
            addWord(e, i, j, isRevision ? 0 : now + k * POP_STAGGER, now);
            if (!isRevision) k += j - i;
            i = j;
        }
    }

    private static boolean hasLetter(CharSequence s, int from, int to) {
        for (int i = from; i < to; i++) {
            if (Character.isLetterOrDigit(s.charAt(i))) return true;
        }
        return false;
    }

    private static int letterWords(String s) {
        int n = 0;
        for (String w : s.trim().split("\\s+")) {
            if (hasLetter(w, 0, w.length())) n++;
        }
        return n;
    }


    public void formRange(int from, int to, long stagger) {
        final Editable e = editText.getEditableText();
        if (e == null) return;
        final long now = SystemClock.uptimeMillis();
        int i = from, k = 0;
        while (i < to) {
            while (i < to && Character.isWhitespace(e.charAt(i))) i++;
            if (i >= to) break;
            int j = i;
            while (j < to && !Character.isWhitespace(e.charAt(j))) j++;
            final FormingSpan span = new FormingSpan(now + k * stagger + 260, accent, base);
            span.appear = now + k * stagger;
            e.setSpan(span, i, j, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            k++;
            i = j;
        }
        tick();
    }

    private void addWord(Editable e, int i, int j, long appear, long now) {

        int ws = i, we = j;
        while (ws > 0 && !Character.isWhitespace(e.charAt(ws - 1))) ws--;
        while (we < e.length() && !Character.isWhitespace(e.charAt(we))) we++;
        for (FormingSpan old : e.getSpans(ws, we, FormingSpan.class)) {
            if (e.getSpanStart(old) < we && e.getSpanEnd(old) > ws) e.removeSpan(old);
        }
        if (appear > 0) {
            final PopSpan pop = new PopSpan(appear, accent);
            pop.length = j - i;
            e.setSpan(pop, i, j, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        e.setSpan(new FormingSpan(Math.max(now, appear), accent, base), ws, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    public boolean isAnimating() {
        final Editable e = editText.getEditableText();
        return e != null && e.getSpans(0, e.length(), FormingSpan.class).length > 0;
    }

    public void clear() {
        final Editable e = editText.getEditableText();
        if (e == null) return;
        for (FormingSpan s : e.getSpans(0, e.length(), FormingSpan.class)) {
            e.removeSpan(s);
        }
        for (PopSpan s : e.getSpans(0, e.length(), PopSpan.class)) {
            e.removeSpan(s);
        }
        for (DraftSpan s : e.getSpans(0, e.length(), DraftSpan.class)) {
            e.removeSpan(s);
        }
        draft = null;
    }


    public void setShimmer(boolean on) {
        final Editable e = editText.getEditableText();
        if (e == null) return;
        if (on) {
            ensureShimmerShader();
            if (shimmerSpan == null) shimmerSpan = new ShimmerSpan(this);
            shimmerAmount = 1f;
            e.setSpan(shimmerSpan, 0, e.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            tick();
        } else if (shimmerSpan != null) {
            shimmerAmount = 0f;
            e.removeSpan(shimmerSpan);
        }
    }


    public void setOrganic(float seconds) {
        if (shimmerShader == null) return;
        final float ang = 28f * (float) Math.sin(seconds * .45f) + 12f * (float) Math.sin(seconds * .23f + 1.3f);
        shimmerMatrix.reset();
        shimmerMatrix.setRotate(ang);
        shimmerMatrix.postTranslate(AndroidUtilities.dp(46) * seconds, AndroidUtilities.dp(10) * (float) Math.sin(seconds * .7f));
        shimmerShader.setLocalMatrix(shimmerMatrix);
    }

    private void tick() {
        if (ticking) return;
        ticking = true;
        editText.postOnAnimation(frame);
    }

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            final Editable e = editText.getEditableText();
            if (e == null) {
                ticking = false;
                return;
            }
            final long now = SystemClock.uptimeMillis();
            boolean any = false;
            for (PopSpan s : e.getSpans(0, e.length(), PopSpan.class)) {
                final int st = e.getSpanStart(s), en = e.getSpanEnd(s);
                if (st < 0 || en <= st || s.done(now)) {
                    e.removeSpan(s);
                } else {
                    e.setSpan(s, st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    any = true;
                }
            }
            final FormingSpan[] spans = e.getSpans(0, e.length(), FormingSpan.class);
            for (FormingSpan s : spans) {
                final int st = e.getSpanStart(s), en = e.getSpanEnd(s);
                if (st < 0 || en <= st) {
                    e.removeSpan(s);
                    continue;
                }
                if (s.progress(now) >= 1f) {
                    e.removeSpan(s);
                } else {
                    if (now >= (s.appear > 0 ? s.appear : s.start) - 16) {
                        if (!s.announced) {
                            s.announced = true;
                            if (wordListener != null) wordListener.onWordBorn(st, en);
                        }

                        e.setSpan(s, st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    any = true;
                }
            }
            for (DraftSpan s : e.getSpans(0, e.length(), DraftSpan.class)) {
                if (s.settle == 0) continue;
                final int st = e.getSpanStart(s), en = e.getSpanEnd(s);
                if (st < 0 || en <= st || s.done(now)) {
                    e.removeSpan(s);
                } else {
                    e.setSpan(s, st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    any = true;
                }
            }
            if (shimmerSpan != null && shimmerAmount > 0f) {
                final int st = e.getSpanStart(shimmerSpan);
                if (st >= 0) {
                    e.setSpan(shimmerSpan, 0, e.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
                    any = true;
                }
            }
            if (any) {
                editText.postOnAnimation(this);
            } else {
                ticking = false;
            }
        }
    };
}
