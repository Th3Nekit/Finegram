/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.os.Build;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class LyricsTextView extends View {
    public interface Actions {
        void seek(long positionMs);
        void copy(String text);
    }

    private static final class Fragment {
        final RectF bounds;
        final boolean rtl;
        final int ordinal;
        Fragment(RectF bounds, boolean rtl, int ordinal) { this.bounds = bounds; this.rtl = rtl; this.ordinal = ordinal; }
    }

    private static final class Token {
        final ArrayList<Fragment> fragments = new ArrayList<>();
        int graphemeCount;
    }

    private static final class Row {
        final StaticLayout layout;
        final int x;
        final boolean right;
        final ArrayList<Token> tokens = new ArrayList<>();
        final Path covered = new Path();
        Row(StaticLayout layout, int x, boolean opposite) {
            this.layout = layout;
            this.x = x;
            right = (layout.getLineCount() > 0 && layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT) != opposite;
        }
    }

    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final TextPaint smallPaint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final Path fillPath = new Path();
    private final LinkedHashMap<Integer, Row> cache = new LinkedHashMap<Integer, Row>(24, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Row> entry) { return size() > 24; }
    };
    private final GestureDetector gestures;
    private LyricsDocument document;
    private LyricsTimeline timeline;
    private Actions actions;
    private int[] tops = new int[]{0};
    private int layoutWidth;
    private float knownFontScale;
    private int ink, accent;
    private long positionMs = -1;
    private boolean continuous, fade;
    private int focus = -1;
    private final Rect visible = new Rect();

    public LyricsTextView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setFocusable(true);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                int index = rowAt((int) e.getY());
                if (index < 0 || actions == null || timeline == null) return false;
                Row row = row(index);
                int word = -1;
                float x = e.getX() - getPaddingLeft() - row.x, y = e.getY() - tops[index];
                for (int w = 0; w < row.tokens.size(); w++) {
                    for (Fragment part : row.tokens.get(w).fragments) {
                        if (part.bounds.contains(x, y)) { word = w; break; }
                    }
                    if (word >= 0) break;
                }
                long target = timeline.seekAt(index, word);
                if (target >= 0) { performClick(); actions.seek(target); return true; }
                return false;
            }
            @Override public void onLongPress(MotionEvent e) {
                int index = rowAt((int) e.getY());
                if (index >= 0 && actions != null) {
                    performLongClick();
                    actions.copy(document.lines.get(index).text);
                }
            }
        });
    }

    public void setActions(Actions value) { actions = value; }

    public void setDocument(LyricsDocument value, LyricsTimeline timing) {
        document = value;
        timeline = timing;
        focus = -1;
        positionMs = -1;
        layoutWidth = 0;
        cache.clear();
        requestLayout();
        invalidate();
    }

    public void setColors(int text, int highlight) {
        ink = text;
        accent = highlight;
        invalidate();
    }

    public int setPosition(long value, boolean animateFill) {
        int next = timeline == null ? -1 : timeline.focusAt(value);
        boolean changed = value != positionMs || continuous != animateFill;
        positionMs = value;
        continuous = animateFill;
        if (focus != next) {
            focus = next;
            setContentDescription(next < 0 ? null : document.lines.get(next).text);
        }
        if (changed) invalidate();
        return next;
    }

    public void setFadeEnabled(boolean value) {
        if (fade == value) return;
        fade = value;
        invalidate();
    }

    public boolean hasAnimation(long position) {
        if (!fade || document == null || timeline == null || layoutWidth <= 0 || !getLocalVisibleRect(visible)) return false;
        int first = Math.max(0, rowAt(Math.max(tops[0], visible.top)));
        for (int i = first; i < document.lines.size() && i + 1 < tops.length && tops[i] <= visible.bottom; i++) {
            float emphasis = timeline.emphasis(i, position);
            if (emphasis > 0f && emphasis < 1f || timeline.upcoming(i, position)) return true;
        }
        return false;
    }

    public int lineCenter(int index) {
        return index >= 0 && index + 1 < tops.length ? (tops[index] + tops[index + 1]) / 2 : -1;
    }

    public boolean hasMovingFill(long position) {
        if (document == null || timeline == null || layoutWidth <= 0 || !getLocalVisibleRect(visible)) return false;
        int first = Math.max(0, rowAt(Math.max(tops[0], visible.top)));
        for (int i = first; i < document.lines.size() && i + 1 < tops.length && tops[i] <= visible.bottom; i++) {
            if (!timeline.isActive(i, position)) continue;
            LyricsDocument.Line line = document.lines.get(i);
            Row row = row(i);
            for (int w = 0; w < line.words.size(); w++) {
                LyricsDocument.Word word = line.words.get(w);
                if (word.startMs < 0 || word.startMs > position || position >= word.endMs) continue;
                Token token = row.tokens.get(w);
                int ordinal = (int) (token.graphemeCount * LyricsTimeline.fill(word, position));
                for (Fragment fragment : token.fragments) {
                    if (fragment.ordinal == ordinal && fragment.bounds.bottom + tops[i] > visible.top
                            && fragment.bounds.top + tops[i] < visible.bottom) return true;
                }
            }
        }
        return false;
    }

    public int playbackAnchor(int index) {
        if (document == null || index < 0 || index + 1 >= tops.length || layoutWidth <= 0) return -1;
        Row row = row(index);
        LyricsDocument.Line line = document.lines.get(index);
        int tokenIndex = -1;
        for (int w = 0; w < line.words.size(); w++) {
            if (line.words.get(w).startMs <= positionMs) tokenIndex = w;
        }
        if (tokenIndex < 0 && !row.tokens.isEmpty()) tokenIndex = 0;
        if (tokenIndex >= 0) {
            Token token = row.tokens.get(tokenIndex);
            int ordinal = Math.min(token.graphemeCount - 1,
                    (int) (token.graphemeCount * LyricsTimeline.fill(line.words.get(tokenIndex), positionMs)));
            for (Fragment fragment : token.fragments) {
                if (fragment.ordinal == ordinal) return tops[index] + Math.round(fragment.bounds.centerY());
            }
        }
        return tops[index] + (row.layout.getLineTop(0) + row.layout.getLineBottom(0)) / 2;
    }

    private int gap() { return Math.round(20 * getResources().getDisplayMetrics().density); }

    private int gapAfter(int index) {
        if (document != null && index + 1 < document.lines.size() && document.lines.get(index + 1).background) {
            return Math.round(4 * getResources().getDisplayMetrics().density);
        }
        return gap();
    }

    private int lineWidth() {
        return document != null && document.duet ? Math.max(1, Math.round(layoutWidth * 0.86f)) : Math.max(1, layoutWidth);
    }

    private StaticLayout layout(LyricsDocument.Line line) {
        String text = line.text.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2007', ' ');
        return StaticLayout.Builder.obtain(text, 0, text.length(), line.background ? smallPaint : paint, lineWidth())
                .setAlignment(line.opposite ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .setIncludePad(true).setLineSpacing(4 * getResources().getDisplayMetrics().density, 1.12f)
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float fontScale = getResources().getConfiguration().fontScale;
        int available = Math.max(1, width - getPaddingLeft() - getPaddingRight());
        if (layoutWidth != available || knownFontScale != fontScale) {
            layoutWidth = available;
            knownFontScale = fontScale;
            paint.setTextSize(22 * getResources().getDisplayMetrics().scaledDensity);
            smallPaint.setTextSize(16 * getResources().getDisplayMetrics().scaledDensity);
            cache.clear();
            tops = new int[(document == null ? 0 : document.lines.size()) + 1];
            tops[0] = getPaddingTop();
            if (document != null) {
                for (int i = 0; i < document.lines.size(); i++) tops[i + 1] = tops[i] + layout(document.lines.get(i)).getHeight() + gapAfter(i);
            }
        }
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(tops[tops.length - 1] + getPaddingBottom(), heightSpec));
    }

    private static boolean joins(String text, int offset) {
        if (offset <= 0 || offset >= text.length()) return false;
        int after = text.codePointAt(offset), before = text.codePointBefore(offset), type = Character.getType(after);
        if (before == 0x200d || after == 0x200d || type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK
                || after >= 0xfe00 && after <= 0xfe0f || after >= 0x1f3fb && after <= 0x1f3ff
                || after >= 0xe0020 && after <= 0xe007f) return true;
        if (after >= 0x1f1e6 && after <= 0x1f1ff && before >= 0x1f1e6 && before <= 0x1f1ff) {
            int count = 0, p = offset;
            while (p > 0) {
                int cp = text.codePointBefore(p);
                if (cp < 0x1f1e6 || cp > 0x1f1ff) break;
                count++;
                p -= Character.charCount(cp);
            }
            return (count & 1) != 0;
        }
        return Character.isLowSurrogate(text.charAt(offset));
    }

    static int[] boundaries(String text) {
        BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(text);
        ArrayList<Integer> result = new ArrayList<>();
        for (int p = iterator.first(); p != BreakIterator.DONE; p = iterator.next()) if (!joins(text, p)) result.add(p);
        int[] values = new int[result.size()];
        for (int i = 0; i < values.length; i++) values[i] = result.get(i);
        return values;
    }

    private Row row(int index) {
        Row existing = cache.get(index);
        if (existing != null) return existing;
        LyricsDocument.Line line = document.lines.get(index);
        Row value = new Row(layout(line), document.duet && line.opposite ? layoutWidth - lineWidth() : 0, line.opposite);
        int[] breaks = boundaries(line.text);
        Path selection = new Path();
        for (LyricsDocument.Word word : line.words) {
            Token token = new Token();
            int first = Arrays.binarySearch(breaks, word.startChar);
            if (first < 0) first = Math.max(0, -first - 2);
            for (int c = first; c + 1 < breaks.length && breaks[c] < word.endChar; c++) {
                int start = breaks[c], end = breaks[c + 1];
                if (end <= word.startChar || start >= word.endChar) continue;
                selection.rewind();
                value.layout.getSelectionPath(start, end, selection);
                RectF bounds = new RectF();
                selection.computeBounds(bounds, true);
                if (bounds.width() > 0 && bounds.height() > 0) {
                    bounds.bottom += (line.background ? smallPaint : paint).getTextSize() * 0.12f;
                    int cp = line.text.codePointAt(start);
                    int ordinal = Character.isWhitespace(cp) || Character.isSpaceChar(cp) ? -1 : token.graphemeCount++;
                    token.fragments.add(new Fragment(bounds, value.layout.isRtlCharAt(start), ordinal));
                    value.covered.addRect(bounds, Path.Direction.CW);
                }
            }
            value.tokens.add(token);
        }
        cache.put(index, value);
        return value;
    }

    private int rowAt(int y) {
        if (document == null || document.lines.isEmpty() || y < tops[0] || y >= tops[tops.length - 1]) return -1;
        int lo = 0, hi = tops.length - 1;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (tops[mid] <= y) lo = mid; else hi = mid;
        }
        return lo;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (document == null || timeline == null || !getLocalVisibleRect(visible)) return;
        float density = getResources().getDisplayMetrics().density;
        canvas.save();
        canvas.clipRect(visible);
        int first = Math.max(0, rowAt(Math.max(tops[0], visible.top)));
        for (int i = first; i < document.lines.size() && tops[i] <= visible.bottom; i++) {
            LyricsDocument.Line line = document.lines.get(i);
            Row value = row(i);
            TextPaint pen = line.background ? smallPaint : paint;
            boolean active = timeline.isActive(i, positionMs);
            float emphasis = fade ? timeline.emphasis(i, positionMs) : active ? 1f : 0f;
            int dim = line.background ? 96 : 120, lit = line.background ? 170 : 215;
            int inkAlpha = Math.round(dim + (lit - dim) * emphasis);
            canvas.save();
            canvas.translate(getPaddingLeft() + value.x, tops[i]);
            if (fade) {
                float scale = 0.95f + 0.05f * emphasis;
                canvas.scale(scale, scale, value.right ? value.layout.getWidth() : 0, value.layout.getHeight() / 2f);
            }
            if (emphasis > 0f && !line.words.isEmpty()) {
                canvas.save();
                if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(value.covered);
                else canvas.clipPath(value.covered, Region.Op.DIFFERENCE);
                pen.setColor(ink);
                pen.setAlpha(inkAlpha);
                value.layout.draw(canvas);
                canvas.restore();
                float lift = (line.background ? 1.5f : 2.5f) * density;
                for (int w = 0; w < line.words.size(); w++) {
                    LyricsDocument.Word word = line.words.get(w);
                    Token token = value.tokens.get(w);
                    boolean stretch = fade && !line.background && word.endMs - word.startMs >= 1000
                            && token.graphemeCount > 0 && token.graphemeCount <= 12;
                    for (Fragment fragment : token.fragments) {
                        RectF bounds = fragment.bounds;
                        if (bounds.bottom + tops[i] <= visible.top || bounds.top + tops[i] >= visible.bottom) continue;
                        float fill = fragment.ordinal < 0 ? 0f : continuous
                                ? LyricsTimeline.graphemeFill(word, positionMs, fragment.ordinal, token.graphemeCount)
                                : word.startMs >= 0 && word.endMs > word.startMs && positionMs >= word.startMs ? 1f : 0f;
                        float eased = fill * fill * (3 - 2 * fill);
                        canvas.save();
                        if (fade) {
                            float bump = stretch ? (float) Math.sin(Math.PI * fill) : 0f;
                            canvas.translate(0, -(lift * eased + lift * 0.8f * bump) * emphasis);
                            if (bump > 0f) {
                                float grow = 1f + 0.1f * bump * emphasis;
                                canvas.scale(grow, grow, bounds.centerX(), bounds.bottom);
                            }
                        }
                        canvas.clipRect(bounds);
                        pen.setColor(ink);
                        pen.setAlpha(inkAlpha);
                        value.layout.draw(canvas);
                        if (fill > 0f) {
                            pen.setColor(accent);
                            if (fill < 1f) {
                                pen.setAlpha(Math.round(255 * eased * emphasis));
                                value.layout.draw(canvas);
                                float part = bounds.width() * fill;
                                canvas.clipRect(fragment.rtl ? bounds.right - part : bounds.left, bounds.top,
                                        fragment.rtl ? bounds.right : bounds.left + part, bounds.bottom);
                            }
                            pen.setAlpha(Math.round(255 * emphasis));
                            value.layout.draw(canvas);
                        }
                        canvas.restore();
                    }
                }
            } else {
                pen.setColor(ink);
                pen.setAlpha(inkAlpha);
                value.layout.draw(canvas);
                if (emphasis > 0f) {
                    pen.setColor(accent);
                    pen.setAlpha(Math.round(255 * emphasis));
                    value.layout.draw(canvas);
                }
            }
            pen.setAlpha(255);
            canvas.restore();
        }
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent event) { return gestures.onTouchEvent(event) || super.onTouchEvent(event); }
    @Override public boolean performClick() { super.performClick(); return true; }

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain(LyricsTextView.this);
                    onInitializeAccessibilityNodeInfo(root);
                    if (document != null && getLocalVisibleRect(visible)) {
                        int first = Math.max(0, rowAt(Math.max(tops[0], visible.top)));
                        for (int i = first; i < document.lines.size() && tops[i] <= visible.bottom; i++) root.addChild(LyricsTextView.this, i);
                    }
                    return root;
                }
                if (document == null || id < 0 || id >= document.lines.size() || id + 1 >= tops.length) return null;
                AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
                node.setSource(LyricsTextView.this, id);
                node.setParent(LyricsTextView.this);
                node.setPackageName(getContext().getPackageName());
                node.setClassName("android.widget.TextView");
                node.setText(document.lines.get(id).text);
                node.setEnabled(isEnabled());
                node.setFocusable(true);
                node.setVisibleToUser(isShown());
                Rect bounds = new Rect(getPaddingLeft(), tops[id], getWidth() - getPaddingRight(), tops[id + 1] - gapAfter(id));
                node.setBoundsInParent(bounds);
                int[] location = new int[2];
                getLocationOnScreen(location);
                bounds.offset(location[0], location[1]);
                node.setBoundsInScreen(bounds);
                node.addAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);
                if (timeline.seekAt(id, -1) >= 0) node.addAction(AccessibilityNodeInfo.ACTION_CLICK);
                return node;
            }
            @Override public boolean performAction(int id, int action, Bundle arguments) {
                if (document == null || actions == null || id < 0 || id >= document.lines.size()) return false;
                if (action == AccessibilityNodeInfo.ACTION_LONG_CLICK) { actions.copy(document.lines.get(id).text); return true; }
                if (action == AccessibilityNodeInfo.ACTION_CLICK && timeline.seekAt(id, -1) >= 0) { actions.seek(timeline.seekAt(id, -1)); return true; }
                return false;
            }
        };
    }

    @Override protected void onDetachedFromWindow() { cache.clear(); super.onDetachedFromWindow(); }
}
