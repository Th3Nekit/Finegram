/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.Cells;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.spoilers.SpoilersTextView;

public class TextDetailCell extends FrameLayout implements Theme.Colorable {

    public final SpoilersTextView textView;
    public final LinkSpanDrawable.LinksTextView valueTextView;
    public final LinkSpanDrawable.LinksTextView rightValueTextView;
    private final TextView showMoreTextView = null;
    private final ImageView imageView;
    private boolean needDivider;
    private boolean contentDescriptionValueFirst;
    private boolean multiline;

    private Theme.ResourcesProvider resourcesProvider;

    public TextDetailCell(Context context) {
        this(context, null);
    }

    public TextDetailCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, resourcesProvider, false, false);
    }

    public TextDetailCell(Context context, Theme.ResourcesProvider resourcesProvider, boolean textMultiline, boolean valueMultiline) {
        this(context, 23, resourcesProvider, textMultiline, valueMultiline);
    }

    public TextDetailCell(Context context, int horizPadding, Theme.ResourcesProvider resourcesProvider, boolean textMultiline, boolean valueMultiline) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        this.multiline = textMultiline || valueMultiline;

        textView = new SpoilersTextView(context, resourcesProvider);
        textView.setOnLinkLongPressListener(span -> {
            if (span != null) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                } catch (Exception ignore) {};
                span.onClick(textView);
            }
        });
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        textView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        if (textMultiline) {
            setMinimumHeight(dp(60));
        } else {
            textView.setLines(1);
            textView.setMaxLines(1);
            textView.setSingleLine(true);
        }
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        textView.setPadding(dp(6), dp(2), dp(6), dp(5));
        addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT, horizPadding - 6, 8 - 2, horizPadding - 6, textMultiline ? 27 : 0));

        valueTextView = new LinkSpanDrawable.LinksTextView(context, resourcesProvider) {
            @Override
            protected int processColor(int color) {
                return TextDetailCell.this.processColor(color);
            }
            @Override
            public int overrideColor() {
                return processColor(super.overrideColor());
            }
        };
        valueTextView.setOnLinkLongPressListener(span -> {
            if (span != null) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                } catch (Exception ignore) {};
                span.onClick(valueTextView);
            }
        });
        if (valueMultiline) {
            setMinimumHeight(dp(60));
        } else {
            valueTextView.setLines(1);
            valueTextView.setSingleLine(true);
        }
        valueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        valueTextView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        valueTextView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        valueTextView.setEllipsize(TextUtils.TruncateAt.END);
        valueTextView.setPadding(0, dp(1), 0, dp(6));
        if (textMultiline) {
            addView(valueTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT), horizPadding, 33 - 1, horizPadding, 10 - 6));
        } else {
            addView(valueTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT, horizPadding, 33 - 1, horizPadding, 10 - 6));
        }

        rightValueTextView = new LinkSpanDrawable.LinksTextView(context, resourcesProvider) {
            @Override
            protected int processColor(int color) {
                return TextDetailCell.this.processColor(color);
            }
            @Override
            public int overrideColor() {
                return processColor(super.overrideColor());
            }
        };
        rightValueTextView.setOnLinkLongPressListener(span -> {
            if (span != null) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                } catch (Exception ignore) {};
                span.onClick(valueTextView);
            }
        });
        if (this.multiline = multiline) {
            setMinimumHeight(dp(60));
        } else {
            rightValueTextView.setLines(1);
            rightValueTextView.setSingleLine(true);
        }
        rightValueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        rightValueTextView.setGravity(LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT);
        rightValueTextView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        rightValueTextView.setEllipsize(TextUtils.TruncateAt.END);
        rightValueTextView.setPadding(0, dp(1), 0, dp(6));
        if (textMultiline) {
            addView(rightValueTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT), horizPadding, 33 - 1, horizPadding, 10 - 6));
        } else {
            addView(rightValueTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT, horizPadding, 33 - 1, horizPadding, 10 - 6));
        }

        updateColors();

        imageView = new ImageView(context);
        imageView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        imageView.setScaleType(ImageView.ScaleType.CENTER);
        addView(imageView, LayoutHelper.createFrameRelatively(48, 48, Gravity.END | Gravity.CENTER_VERTICAL, 0, 0, 12, 0));
    }

    protected int processColor(int color) {
        return color;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        boolean hit = valueTextView.hit((int) ev.getX() - valueTextView.getLeft(), (int) ev.getY() - valueTextView.getTop()) != null;
        if (!hit) {
            hit = textView.hit((int) ev.getX() - textView.getLeft(), (int) ev.getY() - textView.getTop()) != null;
        }
        if (hit) {
            return true;
        }
        return super.onTouchEvent(ev);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (labelOnTop) {
            final LayoutParams label = (LayoutParams) valueTextView.getLayoutParams();
            final int width = MeasureSpec.getSize(widthMeasureSpec) - label.leftMargin - label.rightMargin;
            valueTextView.measure(MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            final LayoutParams text = (LayoutParams) textView.getLayoutParams();
            text.topMargin = label.topMargin + Math.max(dp(18), valueTextView.getMeasuredHeight()) + dp(3) - textView.getPaddingTop();
            if (multiline) {
                super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                setMeasuredDimension(getMeasuredWidth(), Math.max(dp(64), getMeasuredHeight()) + (needDivider ? 1 : 0));
                return;
            }
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
            multiline ? heightMeasureSpec : MeasureSpec.makeMeasureSpec(dp(labelOnTop ? 64 : 60) + (needDivider ? 1 : 0), MeasureSpec.EXACTLY)
        );
    }

    private int modernLabel, modernValue, modernSeparator;
    private Paint modernSeparatorPaint;

    public void setModernColors(int label, int value, int separator) {
        if (modernLabel == label && modernValue == value && modernSeparator == separator) return;
        modernLabel = label;
        modernValue = value;
        modernSeparator = separator;
        updateColors();
        invalidate();
    }

    public void setModernDivider(boolean divider) {
        if (needDivider == divider) return;
        needDivider = divider;
        setWillNotDraw(!divider);
        requestLayout();
        invalidate();
    }

    private boolean labelOnTop;
    private int labelInset = -1;
    private int textInset = -1;

    public void setLabelOnTop(boolean onTop) {
        if (labelOnTop == onTop) return;
        labelOnTop = onTop;
        final int side = LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT;
        final LayoutParams label = (LayoutParams) valueTextView.getLayoutParams();
        final LayoutParams right = (LayoutParams) rightValueTextView.getLayoutParams();
        final LayoutParams text = (LayoutParams) textView.getLayoutParams();
        if (onTop) {
            if (labelInset < 0) {
                labelInset = label.leftMargin;
                textInset = text.leftMargin;
            }
            label.gravity = Gravity.TOP | side;
            label.topMargin = dp(11);
            label.bottomMargin = 0;
            label.leftMargin = label.rightMargin = dp(16);
            right.gravity = Gravity.TOP | side;
            right.topMargin = dp(11);
            right.bottomMargin = 0;
            right.leftMargin = right.rightMargin = dp(16);
            text.topMargin = dp(30);
            text.bottomMargin = multiline ? dp(10) - textView.getPaddingBottom() : 0;
            text.leftMargin = text.rightMargin = dp(16) - textView.getPaddingLeft();
            valueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            rightValueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
            valueTextView.setPadding(0, 0, 0, 0);
            rightValueTextView.setPadding(0, 0, 0, 0);
            valueTextView.setIncludeFontPadding(false);
            rightValueTextView.setIncludeFontPadding(false);
            textView.setIncludeFontPadding(false);
            if (multiline) {
                textView.setSingleLine(false);
                textView.setMaxLines(Integer.MAX_VALUE);
                textView.setEllipsize(null);
            }
            final LayoutParams image = (LayoutParams) imageView.getLayoutParams();
            image.gravity = Gravity.END | Gravity.TOP;
            image.topMargin = dp(6);
            image.setMarginEnd(dp(3));
            imageView.setLayoutParams(image);
        } else {
            if (labelInset >= 0) {
                label.leftMargin = label.rightMargin = labelInset;
                right.leftMargin = right.rightMargin = labelInset;
                text.leftMargin = text.rightMargin = textInset;
            }
            valueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            rightValueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            valueTextView.setPadding(0, dp(1), 0, dp(6));
            rightValueTextView.setPadding(0, dp(1), 0, dp(6));
            label.gravity = (multiline ? Gravity.BOTTOM : 0) | side;
            label.topMargin = dp(32);
            label.bottomMargin = dp(4);
            right.gravity = label.gravity;
            right.topMargin = dp(32);
            right.bottomMargin = dp(4);
            text.topMargin = dp(6);
            text.bottomMargin = multiline ? dp(27) : 0;
        }
        valueTextView.setLayoutParams(label);
        rightValueTextView.setLayoutParams(right);
        textView.setLayoutParams(text);
    }

    public void setTextAndValue(CharSequence text, CharSequence value, boolean divider) {
        textView.setText(text);
        valueTextView.setText(value);
        rightValueTextView.setVisibility(View.GONE);
        needDivider = divider;
        setWillNotDraw(!needDivider);
    }

    public void setTextAndValue(CharSequence text, CharSequence value, CharSequence value2, boolean divider) {
        textView.setText(text);
        valueTextView.setText(value);
        rightValueTextView.setVisibility(View.VISIBLE);
        rightValueTextView.setText(value2);
        needDivider = divider;
        setWillNotDraw(!needDivider);
    }

    public void setImage(Drawable drawable) {
        setImage(drawable, null);
    }

    public void setImage(Drawable drawable, CharSequence imageContentDescription) {
        if (labelOnTop) {
            ((MarginLayoutParams) valueTextView.getLayoutParams()).rightMargin = dp(16);
        } else {
            ((MarginLayoutParams) valueTextView.getLayoutParams()).rightMargin = !LocaleController.isRTL && drawable != null ? dp(28 + 12 + 12 + 6) : dp(23);
        }
        imageView.setImageDrawable(drawable);
        imageView.setFocusable(drawable != null);
        imageView.setContentDescription(imageContentDescription);
        if (drawable == null) {
            imageView.setBackground(null);
            imageView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        } else {
            ThemeBind.selectorBackground(imageView, Theme.createSimpleSelectorCircleDrawable(dp(48), Color.TRANSPARENT, Theme.getColor(Theme.key_listSelector, resourcesProvider)), null, ThemeBind.of(Theme.key_listSelector), resourcesProvider);
            imageView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        int margin = labelOnTop ? dp(drawable == null ? 16 : 50) - textView.getPaddingRight() : dp(23) + (drawable == null ? 0 : dp(48));
        if (LocaleController.isRTL) {
            ((MarginLayoutParams) textView.getLayoutParams()).leftMargin = margin;
        } else {
            ((MarginLayoutParams) textView.getLayoutParams()).rightMargin = margin;
        }
        textView.requestLayout();
    }

    public boolean hasImage() {
        return imageView.getDrawable() != null;
    }

    public ImageView getImageView() {
        return imageView;
    }

    public void setImageClickListener(View.OnClickListener clickListener) {
        imageView.setOnClickListener(clickListener);
        if (clickListener == null) {
            imageView.setClickable(false);
        }
    }

    public void setTextWithEmojiAndValue(CharSequence text, CharSequence value, boolean divider) {
        textView.setText(Emoji.replaceEmoji(text, textView.getPaint().getFontMetricsInt(), false));
        valueTextView.setText(value);
        needDivider = divider;
        setWillNotDraw(!divider);
    }

    public void setContentDescriptionValueFirst(boolean contentDescriptionValueFirst) {
        this.contentDescriptionValueFirst = contentDescriptionValueFirst;
    }

    @Override
    public void invalidate() {
        super.invalidate();
        textView.invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (needDivider && com.th3nekit.finegram.core.configs.FinegramAppearanceConfig.INSTANCE.getDisableDividers()) {
            return;
        }
        if (needDivider && labelOnTop) {
            if (modernSeparatorPaint == null) modernSeparatorPaint = new Paint();
            modernSeparatorPaint.setColor(modernSeparator != 0 ? modernSeparator : Theme.getColor(Theme.key_divider, resourcesProvider));
            canvas.drawRect(dp(16), getMeasuredHeight() - 1, getMeasuredWidth() - dp(16), getMeasuredHeight(), modernSeparatorPaint);
            return;
        }
        if (needDivider) {
            Paint paint = resourcesProvider != null ? resourcesProvider.getPaint(Theme.key_paint_divider) : Theme.dividerPaint;
            if (paint == null) paint = Theme.dividerPaint;
            canvas.drawLine(
                LocaleController.isRTL ? 0 : dp(20),
                getMeasuredHeight() - 1,
                getMeasuredWidth() - (LocaleController.isRTL ? dp(20) : 0),
                getMeasuredHeight() - 1,
                paint
            );
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        final CharSequence text = textView.getText();
        final CharSequence valueText = valueTextView.getText();
        if (!TextUtils.isEmpty(text) && !TextUtils.isEmpty(valueText)) {
            info.setText((contentDescriptionValueFirst ? valueText : text) + ": " + (contentDescriptionValueFirst ? text : valueText));
        }
    }

    @Override
    public void updateColors() {
        textView.setLinkTextColor(processColor(Theme.getColor(Theme.key_chat_messageLinkIn, resourcesProvider)));
        textView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        textView.invalidate();
        valueTextView.setLinkTextColor(processColor(Theme.getColor(Theme.key_chat_messageLinkIn, resourcesProvider)));
        valueTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider));
        rightValueTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider));
        if (labelOnTop) {
            final int value = modernValue != 0 ? modernValue : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            textView.setTextColor(value);
            textView.setLinkTextColor(value);
            if (modernLabel != 0) {
                valueTextView.setTextColor(modernLabel);
                rightValueTextView.setTextColor(modernLabel);
            }
            if (imageView != null) imageView.setColorFilter(new android.graphics.PorterDuffColorFilter(value, android.graphics.PorterDuff.Mode.SRC_IN));
        }
        valueTextView.invalidate();
    }

    public static final class Factory extends UItem.UItemFactory<TextDetailCell> {
        static { setup(new Factory()); }

        @Override
        public TextDetailCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
            return new TextDetailCell(context, 18, resourcesProvider, false, false);
        }

        @Override
        public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
            view.setId(item.id);
            ((TextDetailCell) view).setTextAndValue(item.text, item.subtext, divider);
        }

        public static UItem of(int id, CharSequence title, CharSequence value) {
            final UItem item = UItem.ofFactory(Factory.class);
            item.id = id;
            item.text = title;
            item.subtext = value;
            return item;
        }
    }

    public String getText() {
        return textView.getText() == null ? null : textView.getText().toString();
    }
}
