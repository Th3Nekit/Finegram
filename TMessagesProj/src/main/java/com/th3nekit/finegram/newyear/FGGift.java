/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.view.MotionEvent;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.TextStyleSpan;

import java.util.HashMap;
import java.util.HashSet;

public final class FGGift {

    public static final String MARK = "🎁⁠⁣\n";
    private static final long OPEN_MS = 650;
    private static final HashSet<String> openedCache = new HashSet<>();
    private static final HashMap<String, Long> openingAt = new HashMap<>();
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private static final TextPaint hint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF rect = new RectF();
    private static final RectF area = new RectF();
    private static final Path path = new Path();
    private static final Path band = new Path();
    private static final RectF gradientArea = new RectF();
    private static LinearGradient gradient;
    private static ChatMessageCell pressed;

    private FGGift() {
    }

    public static CharSequence wrap(CharSequence text) {
        final SpannableStringBuilder result = new SpannableStringBuilder(text);
        result.insert(0, MARK);
        final TextStyleSpan.TextStyleRun run = new TextStyleSpan.TextStyleRun();
        run.flags |= TextStyleSpan.FLAG_STYLE_SPOILER;
        result.setSpan(new TextStyleSpan(run), MARK.length(), result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("fg_gifts", Activity.MODE_PRIVATE);
    }

    private static String key(MessageObject message) {
        return message.currentAccount + "_" + message.getDialogId() + "_" + message.getId();
    }

    public static boolean isGift(MessageObject message) {
        return message != null && message.messageOwner != null && message.messageOwner.message != null
                && message.messageOwner.message.startsWith(MARK) && !message.isSponsored() && message.getId() != 0;
    }

    private static boolean opened(MessageObject message) {
        String key = key(message);
        if (openedCache.contains(key)) return true;
        if (prefs().getBoolean(key, false)) {
            openedCache.add(key);
            return true;
        }
        return false;
    }

    public static boolean closed(MessageObject message) {
        return NewYear.giftBox() && isGift(message) && message.getId() > 0 && !opened(message);
    }

    private static float radius;

    private static boolean area(ChatMessageCell cell) {
        float inset = AndroidUtilities.dp(4);
        boolean out = cell.getMessageObject().isOutOwner();
        float tail = AndroidUtilities.dp(6);
        float top = cell.getBackgroundDrawableTop() + inset;
        if (cell.textY > 0) top = Math.max(top, cell.textY - AndroidUtilities.dp(6));
        area.set(cell.getBackgroundDrawableLeft() + inset + (out ? 0 : tail),
                top,
                cell.getBackgroundDrawableRight() - inset - (out ? tail : 0),
                cell.getBackgroundDrawableBottom() - inset);
        radius = Math.max(AndroidUtilities.dp(6), AndroidUtilities.dp(org.telegram.messenger.SharedConfig.bubbleRadius) - inset);
        radius = Math.min(radius, Math.min(area.width(), area.height()) / 2f);
        return area.width() > AndroidUtilities.dp(40) && area.height() > AndroidUtilities.dp(24);
    }

    public static boolean drawInsteadOfText(ChatMessageCell cell, Canvas canvas) {
        MessageObject message = cell.getMessageObject();
        if (!isGift(message) || !NewYear.giftBox()) return false;
        if (closed(message)) {
            if (area(cell)) drawBox(canvas, 0f, cell == pressed);
            return true;
        }
        Long started = openingAt.get(key(message));
        if (started != null) {
            float p = (SystemClock.uptimeMillis() - started) / (float) OPEN_MS;
            if (p >= 1f) {
                openingAt.remove(key(message));
            } else if (area(cell)) {
                drawBox(canvas, p, false);
                cell.invalidate();
            }
        }
        return false;
    }

    private static void drawBox(Canvas canvas, float open, boolean down) {
        float alpha = 1f - open;
        canvas.save();
        if (down) canvas.scale(0.97f, 0.97f, area.centerX(), area.centerY());
        float shrink = 1f - 0.1f * open;
        canvas.scale(shrink, shrink, area.centerX(), area.centerY());
        path.rewind();
        path.addRoundRect(area, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        if (gradient == null || !gradientArea.equals(area)) {
            gradientArea.set(area);
            gradient = new LinearGradient(area.left, area.top, area.right, area.bottom, 0xFFE53935, 0xFFB71C1C, Shader.TileMode.CLAMP);
        }
        paint.setShader(gradient);
        paint.setAlpha((int) (255 * alpha));
        canvas.drawRect(area, paint);
        paint.setShader(null);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha((int) (22 * alpha));
        float stripe = AndroidUtilities.dp(12);
        for (float x = area.left - area.height(); x < area.right; x += stripe * 2) {
            band.rewind();
            band.moveTo(x, area.bottom);
            band.lineTo(x + stripe, area.bottom);
            band.lineTo(x + stripe + area.height(), area.top);
            band.lineTo(x + area.height(), area.top);
            band.close();
            canvas.drawPath(band, paint);
        }
        float ribbon = AndroidUtilities.dp(6);
        float crossX = area.left + Math.min(AndroidUtilities.dp(28), area.width() * 0.3f);
        float crossY = area.centerY();
        float stub = Math.min(area.right, crossX + AndroidUtilities.dp(18));
        paint.setColor(0xFFFFC542);
        paint.setAlpha((int) (255 * alpha));
        canvas.drawRect(crossX - ribbon / 2f, area.top, crossX + ribbon / 2f, area.bottom, paint);
        canvas.drawRect(area.left, crossY - ribbon / 2f, stub, crossY + ribbon / 2f, paint);
        canvas.restore();

        float lift = AndroidUtilities.dp(22) * open * open;
        canvas.save();
        canvas.translate(0, -lift);
        canvas.rotate(-18 * open, crossX, crossY);
        float bow = AndroidUtilities.dp(7.5f);
        paint.setColor(0xFFFFB300);
        paint.setAlpha((int) (255 * alpha));
        rect.set(crossX - bow * 1.9f, crossY - bow * 0.85f, crossX - bow * 0.15f, crossY + bow * 0.55f);
        canvas.drawOval(rect, paint);
        rect.set(crossX + bow * 0.15f, crossY - bow * 0.85f, crossX + bow * 1.9f, crossY + bow * 0.55f);
        canvas.drawOval(rect, paint);
        paint.setColor(0xFFFFD54F);
        paint.setAlpha((int) (255 * alpha));
        canvas.drawCircle(crossX, crossY - bow * 0.15f, bow * 0.5f, paint);
        canvas.restore();

        float textX = crossX + bow * 1.9f + AndroidUtilities.dp(10);
        float available = area.right - textX - AndroidUtilities.dp(10);
        if (available < AndroidUtilities.dp(36) || alpha <= 0f) return;
        title.setColor(0xFFFFFFFF);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextSize(AndroidUtilities.dp(14));
        title.setAlpha((int) (255 * alpha));
        hint.setColor(0xFFFFFFFF);
        hint.setTextSize(AndroidUtilities.dp(12));
        hint.setAlpha((int) (210 * alpha));
        String head = LocaleController.getString(R.string.FG_NY_Gift_Title);
        String sub = LocaleController.getString(R.string.FG_NY_Gift_Tap);
        if (hint.measureText(sub) > available) sub = LocaleController.getString(R.string.FG_NY_Gift_Open);
        boolean twoLines = area.height() >= AndroidUtilities.dp(40) && hint.measureText(sub) <= available;
        if (title.measureText(head) > available) return;
        Paint.FontMetrics titleMetrics = title.getFontMetrics();
        Paint.FontMetrics hintMetrics = hint.getFontMetrics();
        float titleHeight = titleMetrics.descent - titleMetrics.ascent;
        float hintHeight = hintMetrics.descent - hintMetrics.ascent;
        float gap = AndroidUtilities.dp(2);
        float block = twoLines ? titleHeight + gap + hintHeight : titleHeight;
        float top = area.centerY() - block / 2f;
        canvas.drawText(head, textX, top - titleMetrics.ascent, title);
        if (twoLines) canvas.drawText(sub, textX, top + titleHeight + gap - hintMetrics.ascent, hint);
    }

    public static boolean onTouch(ChatMessageCell cell, MotionEvent event) {
        MessageObject message = cell.getMessageObject();
        if (!closed(message) || !area(cell)) {
            if (pressed == cell) pressed = null;
            return false;
        }
        boolean inside = area.contains(event.getX(), event.getY());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!inside) return false;
                pressed = cell;
                cell.invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                return pressed == cell;
            case MotionEvent.ACTION_UP:
                if (pressed == cell) {
                    pressed = null;
                    if (inside) open(cell);
                    cell.invalidate();
                    return true;
                }
                return false;
            case MotionEvent.ACTION_CANCEL:
                if (pressed == cell) {
                    pressed = null;
                    cell.invalidate();
                }
                return false;
        }
        return false;
    }

    private static void open(ChatMessageCell cell) {
        MessageObject message = cell.getMessageObject();
        String key = key(message);
        openedCache.add(key);
        prefs().edit().putBoolean(key, true).apply();
        openingAt.put(key, SystemClock.uptimeMillis());
        message.isSpoilersRevealed = true;
        if (message.textLayoutBlocks != null) {
            for (MessageObject.TextLayoutBlock block : message.textLayoutBlocks) block.spoilers.clear();
        }
        try {
            cell.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        } catch (Exception ignored) {
        }
        Activity activity = activity(cell.getContext());
        if (activity != null && NewYear.motion()) FGFireworksView.confetti(activity, cell, new RectF(area));
        cell.invalidate();
    }

    private static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    public static Activity findActivity(Context context) {
        return activity(context);
    }
}
