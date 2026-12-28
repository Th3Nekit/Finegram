/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import android.content.Context;
import android.animation.ValueAnimator;
import android.widget.PopupMenu;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowManager;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

final class FloatingChatWindow {
    private final Context context;
    private final FloatingChatData data;
    private final Runnable close;
    private final IntConsumer open;
    private final Runnable visibilityChanged;
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final FloatingChatGeometry geometry;
    private final Root root;
    private final LinearLayout expanded;
    private final LinearLayout compact;
    private final TextView title, preview, reply, status;
    private final ImageView send;
    private final View resizeGrip;
    private final EditText input;
    private final RecyclerView list;
    private final LinearLayoutManager layout;
    private final MessagesAdapter adapter;
    private final ArrayList<TLRPC.Message> rows = new ArrayList<>();
    private boolean attached, destroyed, internalTextChange;
    private boolean multiTouch;
    private boolean awaitingLayout;
    private int renderedRevision = -1;
    private int desiredWidth, desiredHeight, restoreY;
    private int screenWidth, screenHeight, safeLeft, safeTop, safeRight, safeBottom, imeBottom;
    private int inputTicket;
    private SpringAnimation snap;
    private ValueAnimator sizeAnimation;
    private float snapVelocity;
    private Runnable snapTimeout, showIme, releaseTask;
    private final Runnable readTask = this::updateRead;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener;
    private final ScaleGestureDetector scale;

    FloatingChatWindow(Context context, FloatingChatData data, Runnable close, IntConsumer open, Runnable visibilityChanged) {
        this.context = context;
        this.data = data;
        this.close = close;
        this.open = open;
        this.visibilityChanged = visibilityChanged;
        manager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        geometry = new FloatingChatGeometry(context.getResources().getDisplayMetrics().density);
        desiredWidth = dp(360);
        desiredHeight = dp(480);
        params = new WindowManager.LayoutParams(desiredWidth, desiredHeight,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, passiveFlags(), PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        params.setTitle(LocaleController.getString(R.string.FG_Floating_Title));
        root = new Root(context);
        root.setElevation(dp(12));
        root.setBackground(background(Theme.getColor(Theme.key_windowBackgroundWhite), 20));
        root.setClipToOutline(true);
        root.setFocusableInTouchMode(true);
        expanded = new LinearLayout(context);
        expanded.setOrientation(LinearLayout.VERTICAL);
        root.addView(expanded, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), 0, dp(4), 0);
        header.setBackgroundColor(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), .04f));
        title = text(15, Theme.key_windowBackgroundWhiteBlackText);
        title.setTypeface(AndroidUtilities.bold());
        title.setSingleLine();
        title.setMinHeight(dp(48));
        title.setContentDescription(LocaleController.getString(R.string.FG_Floating_Move));
        title.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(iconButton(R.drawable.msg_openin, R.string.FG_Floating_Open, () -> open.accept(0)), new LinearLayout.LayoutParams(dp(40), dp(48)));
        header.addView(iconButton(R.drawable.arrow_more, R.string.FG_Floating_Compact, () -> setExpanded(false)), new LinearLayout.LayoutParams(dp(40), dp(48)));
        header.addView(iconButton(R.drawable.ic_close_white, R.string.FG_Floating_Close, close), new LinearLayout.LayoutParams(dp(40), dp(48)));
        expanded.addView(header, new LinearLayout.LayoutParams(-1, -2));
        bindDrag(title, false);
        title.setOnClickListener(view -> showActions(title));
        list = new RecyclerView(context);
        layout = new LinearLayoutManager(context);
        layout.setStackFromEnd(true);
        list.setLayoutManager(layout);
        list.setItemAnimator(null);
        adapter = new MessagesAdapter();
        adapter.setHasStableIds(true);
        list.setAdapter(adapter);
        layoutListener = () -> {
            if (!list.hasPendingAdapterUpdates()) {
                awaitingLayout = false;
                updateRead();
            }
        };
        root.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
        list.setPadding(dp(6), dp(6), dp(6), dp(6));
        list.setClipToPadding(false);
        expanded.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                updateRead();
            }
        });
        list.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                data.state.engage();
                updateRead();
            }
            return false;
        });
        status = text(12, Theme.key_windowBackgroundWhiteGrayText);
        status.setMaxLines(3);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(12), dp(4), dp(12), dp(4));
        status.setOnClickListener(v -> open.accept(0));
        status.setVisibility(View.GONE);
        expanded.addView(status, new LinearLayout.LayoutParams(-1, -2));
        reply = text(12, Theme.key_windowBackgroundWhiteBlueText);
        reply.setSingleLine();
        reply.setEllipsize(TextUtils.TruncateAt.END);
        reply.setOnClickListener(v -> {
            data.replyId = 0;
            saveDraft();
            refresh();
        });
        reply.setMinHeight(dp(36));
        reply.setPadding(dp(14), 0, dp(14), 0);
        reply.setContentDescription(LocaleController.getString(R.string.FG_Floating_ReplyCancel));
        expanded.addView(reply, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout composer = new LinearLayout(context);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(context) {
            @Override
            public boolean onKeyPreIme(int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && data.state.ownsInput()) {
                    if (event.getAction() == KeyEvent.ACTION_UP) {
                        releaseInput();
                    }
                    return true;
                }
                return super.onKeyPreIme(keyCode, event);
            }
        };
        input.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        input.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        input.setTextSize(16);
        input.setMinHeight(dp(44));
        input.setHint(LocaleController.getString(R.string.FG_Floating_Reply));
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_ACTION_NONE);
        input.setMaxLines(4);
        input.setBackground(background(Theme.getColor(Theme.key_windowBackgroundWhiteInputField), 22));
        input.setPadding(dp(14), dp(8), dp(14), dp(8));
        input.setText(data.draft);
        input.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !data.state.sending()) {
                beginEdit();
            }
            return false;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!internalTextChange && !destroyed) {
                    data.saveDraft(s.toString());
                }
            }
            @Override
            public void afterTextChanged(Editable s) { }
        });
        composer.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        send = iconButton(R.drawable.attach_send, R.string.FG_Floating_Send, () -> {
            if (data.target.valid() && FloatingChatService.unlocked()) {
                data.send(input.getText().toString());
            } else {
                close.run();
            }
        });
        send.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_chat_messagePanelSend), PorterDuff.Mode.SRC_IN));
        composer.addView(send, new LinearLayout.LayoutParams(dp(44), dp(44)));
        composer.setPadding(dp(8), dp(4), dp(16), dp(8));
        expanded.addView(composer, new LinearLayout.LayoutParams(-1, -2));
        resizeGrip = new ResizeGrip(context);
        resizeGrip.setContentDescription(LocaleController.getString(R.string.FG_Floating_Resize));
        resizeGrip.setOnClickListener(view -> showSizeMenu(resizeGrip));
        bindResize(resizeGrip);
        root.addView(resizeGrip, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.BOTTOM | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)));
        compact = new LinearLayout(context);
        compact.setGravity(Gravity.CENTER_VERTICAL);
        compact.setPadding(dp(14), 0, dp(4), 0);
        preview = text(13, Theme.key_windowBackgroundWhiteBlackText);
        preview.setPadding(0, 0, dp(4), 0);
        preview.setSingleLine();
        preview.setEllipsize(TextUtils.TruncateAt.END);
        compact.addView(preview, new LinearLayout.LayoutParams(0, -1, 1));
        ImageView expandIcon = iconButton(R.drawable.arrow_more, R.string.FG_Floating_Expand, () -> setExpanded(true));
        expandIcon.setRotation(180);
        compact.addView(expandIcon, new LinearLayout.LayoutParams(dp(40), -1));
        compact.addView(iconButton(R.drawable.ic_close_white, R.string.FG_Floating_Close, close), new LinearLayout.LayoutParams(dp(40), -1));
        root.addView(compact, new FrameLayout.LayoutParams(-1, -1));
        compact.setVisibility(View.GONE);
        bindDrag(preview, true);
        scale = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                cancelSnap();
                return data.state.expanded();
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                desiredWidth = Math.round(desiredWidth * detector.getScaleFactor());
                desiredHeight = Math.round(desiredHeight * detector.getScaleFactor());
                resize();
                desiredWidth = geometry.width;
                desiredHeight = geometry.height;
                return true;
            }
        });
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            applyImeInsets(insets);
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            root.setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                @Override
                public WindowInsets onProgress(WindowInsets insets, List<WindowInsetsAnimation> runningAnimations) {
                    applyImeInsets(insets);
                    return insets;
                }
            });
        }
        bounds();
        geometry.place(screenWidth - dp(336), dp(80), desiredWidth, desiredHeight);
        restoreY = geometry.y;
        refresh();
    }

    private int passiveFlags() {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!SharedConfig.passcodeHash.isEmpty() && !SharedConfig.allowScreenCapture) {
            flags |= WindowManager.LayoutParams.FLAG_SECURE;
        }
        return flags;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private TextView text(int size, int color) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(Theme.getColor(color));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(10), 0, dp(4), 0);
        return view;
    }

    private ImageView iconButton(int icon, int label, Runnable action) {
        ImageView view = new ImageView(context);
        view.setImageResource(icon);
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.SRC_IN));
        view.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_CIRCLE_20DP));
        view.setContentDescription(LocaleController.getString(label));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private final class ResizeGrip extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ResizeGrip(Context context) {
            super(context);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon), .7f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), p = dp(6);
            for (int i = 1; i <= 2; i++) {
                float o = dp(5) * i;
                if (LocaleController.isRTL) canvas.drawLine(p, h - p - o, p + o, h - p, paint);
                else canvas.drawLine(w - p - o, h - p, w - p, h - p - o, paint);
            }
        }
    }

    void show() {
        params.x = geometry.x;
        params.y = geometry.y;
        params.width = geometry.width;
        params.height = geometry.height;
        manager.addView(root, params);
        attached = true;
        root.requestApplyInsets();
    }

    private void bounds() {
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics metrics = manager.getMaximumWindowMetrics();
            Rect rect = metrics.getBounds();
            Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            screenWidth = rect.width();
            screenHeight = rect.height();
            safeLeft = insets.left;
            safeTop = insets.top;
            safeRight = insets.right;
            safeBottom = insets.bottom;
        } else {
            android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            manager.getDefaultDisplay().getRealMetrics(metrics);
            screenWidth = metrics.widthPixels;
            screenHeight = metrics.heightPixels;
            safeLeft = safeRight = 0;
            safeTop = AndroidUtilities.statusBarHeight;
            int navigation = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            safeBottom = navigation == 0 ? 0 : context.getResources().getDimensionPixelSize(navigation);
        }
        geometry.setBounds(safeLeft + dp(8), safeTop + dp(8), screenWidth - safeRight - dp(8),
                screenHeight - Math.max(safeBottom, imeBottom) - dp(8));
    }

    private void applyImeInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30 && !destroyed) {
            int next = data.state.ownsInput() && insets.isVisible(WindowInsets.Type.ime())
                    ? insets.getInsets(WindowInsets.Type.ime()).bottom : 0;
            if (next != imeBottom) {
                imeBottom = next;
                bounds();
                resize();
            }
        }
    }

    private void update() {
        if (destroyed || !attached) {
            return;
        }
        params.x = geometry.x;
        params.y = geometry.y;
        params.width = geometry.width;
        params.height = geometry.height;
        try {
            manager.updateViewLayout(root, params);
        } catch (RuntimeException e) {
            close.run();
        }
    }

    private void resize() {
        cancelSnap();
        cancelSizeAnimation();
        if (data.state.expanded()) {
            geometry.place(geometry.x, imeBottom == 0 ? restoreY : geometry.y, desiredWidth, desiredHeight);
        } else {
            geometry.compact(dp(320), Math.max(dp(56), Math.round(dp(40) * context.getResources().getConfiguration().fontScale)));
        }
        update();
    }

    private void setExpanded(boolean value) {
        if (destroyed || data.state.expanded() == value) return;
        expanded.animate().cancel(); compact.animate().cancel();
        expanded.setAlpha(1); compact.setAlpha(1);
        releaseInput();
        data.state.setExpanded(value);
        expanded.setVisibility(value ? View.VISIBLE : View.GONE);
        resizeGrip.setVisibility(value ? View.VISIBLE : View.GONE);
        compact.setVisibility(value ? View.GONE : View.VISIBLE);
        resize();
        View shown = value ? expanded : compact;
        if (motionEnabled() && attached) {
            shown.setAlpha(0);
            shown.animate().alpha(1).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        visibilityChanged.run();
        if (value) {
            refresh();
        }
    }

    void refresh() {
        if (destroyed) {
            return;
        }
        title.setText(data.target.title());
        String last = data.messages.isEmpty() ? data.target.title() : data.text(data.messages.get(data.messages.size() - 1));
        preview.setText((data.unread == 0 ? "" : data.unread + " · ") + last.replace('\n', ' '));
        if (renderedRevision != data.revision) {
            renderedRevision = data.revision;
            awaitingLayout = true;
            data.state.setAtLatest(false);
            int anchorPosition = layout.findFirstVisibleItemPosition();
            long anchorId = anchorPosition >= 0 && anchorPosition < rows.size() ? data.stableId(rows.get(anchorPosition).id) : 0;
            View anchor = anchorPosition < 0 ? null : layout.findViewByPosition(anchorPosition);
            int offset = anchor == null ? 0 : anchor.getTop();
            boolean latest = !list.canScrollVertically(1);
            rows.clear();
            rows.addAll(data.messages);
            adapter.notifyDataSetChanged();
            if (latest && !rows.isEmpty()) {
                list.scrollToPosition(rows.size() - 1);
            } else if (anchorId != 0) {
                for (int i = 0; i < rows.size(); i++) {
                    if (data.stableId(rows.get(i).id) == anchorId) {
                        layout.scrollToPositionWithOffset(i, offset);
                        break;
                    }
                }
            }
        }
        TLRPC.Message replying = data.find(data.replyId);
        reply.setVisibility(data.replyId == 0 ? View.GONE : View.VISIBLE);
        reply.setText("✕  " + LocaleController.getString(R.string.FG_Floating_ReplyTo)
                + " " + (replying == null ? "…" : data.text(replying).replace('\n', ' ')));
        status.setText(!data.status.isEmpty() ? data.status : !data.target.canSend()
                ? LocaleController.getString(R.string.FG_Floating_FullApp) : data.messages.isEmpty()
                ? LocaleController.getString(data.loading ? R.string.FG_Floating_Loading : R.string.FG_Floating_Empty) : "");
        status.setVisibility(status.getText().length() == 0 ? View.GONE : View.VISIBLE);
        send.setEnabled(!data.state.sending());
        send.setAlpha(data.state.sending() ? .5f : 1f);
        input.setEnabled(!data.state.sending());
        root.removeCallbacks(readTask);
        root.post(readTask);
    }

    private void updateRead() {
        if (destroyed) {
            return;
        }
        data.state.setAtLatest(!awaitingLayout && !list.hasPendingAdapterUpdates()
                && !list.canScrollVertically(1) && list.getHeight() > 0 && !rows.isEmpty());
        if (data.state.canRead()) {
            data.markRead();
        }
        visibilityChanged.run();
    }

    private void beginEdit() {
        if (destroyed || !data.target.valid() || !FloatingChatService.unlocked() || !data.state.expanded()) {
            close.run();
            return;
        }
        cancelDeferredInput();
        inputTicket = data.state.beginEdit();
        params.flags = passiveFlags() & ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        update();
        if (destroyed) {
            return;
        }
        input.requestFocus();
        visibilityChanged.run();
        final int ticket = inputTicket;
        showIme = () -> {
            showIme = null;
            if (!destroyed && data.state.acceptIme(ticket, data.target.account, data.target.currentOwner())
                    && FloatingChatService.unlocked() && root.hasWindowFocus() && input.hasFocus()) {
                ((InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE))
                        .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        };
        root.postDelayed(showIme, 100);
    }

    private void cancelDeferredInput() {
        if (showIme != null) {
            root.removeCallbacks(showIme);
            showIme = null;
        }
        if (releaseTask != null) {
            root.removeCallbacks(releaseTask);
            releaseTask = null;
        }
    }

    private void releaseInput() {
        cancelDeferredInput();
        saveDraft();
        boolean editing = data.state.ownsInput();
        data.state.releaseInput();
        if (editing) {
            ((InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
        input.clearFocus();
        params.flags = passiveFlags();
        imeBottom = 0;
        bounds();
        resize();
        visibilityChanged.run();
    }

    void saveDraft() {
        if (!destroyed && !data.state.sending()) {
            data.saveDraft(input.getText().toString());
        }
    }

    void queued() {
        internalTextChange = true;
        input.setText("");
        internalTextChange = false;
        refresh();
    }

    void sendFinished(boolean success, String value) {
        if (!success && input.length() == 0) {
            input.setText(value);
            data.saveDraft(value);
        }
        refresh();
    }

    private boolean motionEnabled() {
        return SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
                && Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1) != 0;
    }

    private void cancelSizeAnimation() {
        if (sizeAnimation != null) { sizeAnimation.cancel(); sizeAnimation = null; }
    }

    private void showActions(View anchor) {
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(0, 1, 0, LocaleController.getString(R.string.FG_Floating_Open));
        menu.getMenu().add(0, 2, 1, LocaleController.getString(R.string.FG_Floating_Compact));
        menu.getMenu().add(0, 3, 2, LocaleController.getString(R.string.FG_Floating_Close));
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) open.accept(0);
            else if (item.getItemId() == 2) setExpanded(false);
            else close.run();
            return true;
        });
        menu.show();
    }

    private void showSizeMenu(View anchor) {
        if (destroyed || anchor == null) return;
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(0, 1, 0, LocaleController.getString(R.string.FG_Floating_SizeSmall));
        menu.getMenu().add(0, 2, 1, LocaleController.getString(R.string.FG_Floating_SizeDefault));
        menu.getMenu().add(0, 3, 2, LocaleController.getString(R.string.FG_Floating_SizeLarge));
        menu.setOnMenuItemClickListener(item -> {
            int factor = item.getItemId();
            setWindowSize(dp(factor == 1 ? 280 : factor == 2 ? 360 : 440), dp(factor == 1 ? 360 : factor == 2 ? 480 : 600));
            return true;
        });
        menu.show();
    }

    private void setWindowSize(int width, int height) {
        releaseInput(); cancelSizeAnimation();
        int startWidth = geometry.width, startHeight = geometry.height;
        desiredWidth = width; desiredHeight = height;
        if (!motionEnabled()) { resize(); return; }
        sizeAnimation = ValueAnimator.ofFloat(0, 1);
        sizeAnimation.setDuration(200);
        sizeAnimation.setInterpolator(new android.view.animation.DecelerateInterpolator());
        sizeAnimation.addUpdateListener(animation -> {
            float progress = (float)animation.getAnimatedValue();
            geometry.place(geometry.x, geometry.y, Math.round(startWidth + (width - startWidth) * progress), Math.round(startHeight + (height - startHeight) * progress));
            restoreY = geometry.y; update();
        });
        sizeAnimation.start();
    }

    private void bindResize(View view) {
        view.setOnTouchListener(new View.OnTouchListener() {
            float startX, startY;
            int startWidth, startHeight, windowX, windowY;
            boolean moved;
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    cancelSnap(); cancelSizeAnimation();
                    startX = event.getRawX(); startY = event.getRawY();
                    startWidth = geometry.width; startHeight = geometry.height; windowX = geometry.x; windowY = geometry.y; moved = false;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getRawX() - startX, dy = event.getRawY() - startY;
                    moved |= Math.abs(dx) + Math.abs(dy) > ViewConfiguration.get(context).getScaledTouchSlop();
                    if (moved) {
                        desiredWidth = Math.round(startWidth + (LocaleController.isRTL ? -dx : dx));
                        desiredHeight = Math.round(startHeight + dy);
                        resize();
                        if (LocaleController.isRTL) { geometry.move(Math.round(windowX + dx) - geometry.x, 0); update(); }
                        desiredWidth = geometry.width; desiredHeight = geometry.height;
                    }
                } else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    desiredWidth = startWidth; desiredHeight = startHeight; restoreY = windowY;
                    resize(); geometry.move(windowX - geometry.x, windowY - geometry.y); update();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP && !moved) v.performClick();
                return true;
            }
        });
    }

    private void bindDrag(View view, boolean pill) {
        view.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            boolean moved;
            VelocityTracker velocity;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    cancelSnap(); cancelSizeAnimation(); snapVelocity = 0;
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startX = geometry.x;
                    startY = geometry.y;
                    moved = false;
                    velocity = VelocityTracker.obtain();
                }
                if (velocity != null) {
                    velocity.addMovement(event);
                }
                if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    int dx = Math.round(event.getRawX() - downX), dy = Math.round(event.getRawY() - downY);
                    moved |= Math.abs(dx) + Math.abs(dy) > ViewConfiguration.get(context).getScaledTouchSlop();
                    if (moved) {
                        geometry.move(startX + dx - geometry.x, startY + dy - geometry.y);
                        restoreY = geometry.y;
                        update();
                    }
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    float vx = 0;
                    if (velocity != null) {
                        velocity.computeCurrentVelocity(1000, dp(3000));
                        vx = velocity.getXVelocity();
                        velocity.recycle();
                        velocity = null;
                    }
                    if (moved && event.getActionMasked() == MotionEvent.ACTION_UP) {
                        snap(vx);
                    } else if (pill && event.getActionMasked() == MotionEvent.ACTION_UP) {
                        setExpanded(true);
                    } else if (!moved && event.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                }
                return true;
            }
        });
    }

    private void cancelSnap() {
        if (snap != null) {
            snap.cancel();
            snap = null;
        }
        if (snapTimeout != null) {
            root.removeCallbacks(snapTimeout);
            snapTimeout = null;
        }
    }

    private void snap(float velocity) {
        int edge = geometry.edgeX();
        if (!motionEnabled() || !LiteMode.isEnabled(LiteMode.FLAG_CHAT_SCALE)) {
            geometry.move(edge - geometry.x, 0);
            update();
            return;
        }
        float initialVelocity = velocity == 0 ? snapVelocity : velocity;
        cancelSnap();
        snap = new SpringAnimation(new FloatValueHolder(geometry.x));
        snap.setSpring(new SpringForce(edge).setStiffness(900).setDampingRatio(0.9f));
        snap.setStartVelocity(initialVelocity);
        snap.addUpdateListener((animation, value, speed) -> {
            snapVelocity = speed;
            geometry.move(Math.round(value) - geometry.x, 0);
            update();
        });
        snap.addEndListener((animation, canceled, value, speed) -> {
            if (!canceled) {
                snapVelocity = 0;
            }
        });
        snap.start();
        snapTimeout = () -> {
            cancelSnap();
            snapVelocity = 0;
            geometry.move(edge - geometry.x, 0);
            update();
        };
        root.postDelayed(snapTimeout, 280);
    }

    void destroy() {
        if (destroyed) {
            return;
        }
        saveDraft();
        destroyed = true;
        expanded.animate().cancel(); compact.animate().cancel();
        cancelSizeAnimation();
        cancelDeferredInput();
        if (data.state.ownsInput()) {
            ((InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
        data.state.releaseInput();
        cancelSnap();
        if (Build.VERSION.SDK_INT >= 30) {
            root.setWindowInsetsAnimationCallback(null);
        }
        root.setOnApplyWindowInsetsListener(null);
        root.removeCallbacks(readTask);
        root.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
        list.setAdapter(null);
        rows.clear();
        input.setText("");
        title.setText("");
        preview.setText("");
        reply.setText("");
        status.setText("");
        if (attached) {
            attached = false;
            try {
                manager.removeViewImmediate(root);
            } catch (RuntimeException e) {
            }
        }
        root.removeAllViews();
    }

    private final class Root extends FrameLayout {
        Root(Context context) {
            super(context);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (!data.target.valid() || !FloatingChatService.unlocked()) {
                close.run();
                return false;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                releaseInput();
                return false;
            }
            scale.onTouchEvent(event);
            if (event.getPointerCount() > 1 && !multiTouch) {
                multiTouch = true;
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
            }
            if (multiTouch) {
                if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    multiTouch = false;
                }
                return true;
            }
            return super.dispatchTouchEvent(event);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    releaseInput();
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        @Override
        public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            if (!hasWindowFocus && data.state.ownsInput() && !destroyed) {
                releaseTask = () -> {
                    releaseTask = null;
                    if (!hasWindowFocus() && data.state.ownsInput()) {
                        releaseInput();
                    }
                };
                postDelayed(releaseTask, 100);
            }
        }

        @Override
        protected void onConfigurationChanged(Configuration configuration) {
            super.onConfigurationChanged(configuration);
            bounds();
            resize();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (Build.VERSION.SDK_INT < 30 && attached && data.state.ownsInput()) {
                Rect visible = new Rect();
                getWindowVisibleDisplayFrame(visible);
                int next = screenHeight - visible.bottom > dp(100) ? screenHeight - visible.bottom : 0;
                if (next != imeBottom) {
                    imeBottom = next;
                    bounds();
                    resize();
                }
            }
        }
    }

    private final class MessagesAdapter extends RecyclerView.Adapter<MessageHolder> {
        @Override
        public long getItemId(int position) {
            return data.stableId(rows.get(position).id);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public MessageHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            FrameLayout row = new FrameLayout(context);
            row.setPadding(dp(2), dp(2), dp(2), dp(2));
            TextView body = text(14, Theme.key_windowBackgroundWhiteBlackText);
            body.setPadding(dp(10), dp(6), dp(10), dp(7));
            body.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.addView(body, new FrameLayout.LayoutParams(-2, -2));
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new MessageHolder(row, body);
        }

        @Override
        public void onBindViewHolder(MessageHolder holder, int position) {
            TLRPC.Message message = rows.get(position);
            String sender = message.out ? "" : data.sender(message);
            SpannableStringBuilder text = new SpannableStringBuilder();
            if (!sender.isEmpty()) {
                text.append(sender);
                text.setSpan(new StyleSpan(Typeface.BOLD), 0, sender.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setSpan(new ForegroundColorSpan(Theme.getColor(Theme.key_chat_inForwardedNameText)), 0, sender.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.append('\n');
            }
            text.append(data.text(message));
            holder.body.setText(text);
            holder.body.setTextColor(Theme.getColor(message.out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn));
            holder.body.setMaxWidth(Math.max(dp(120), Math.round(geometry.width * .8f)));
            holder.body.setBackground(background(Theme.getColor(message.out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble), 14));
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) holder.body.getLayoutParams();
            int side = message.out ? Gravity.END : Gravity.START;
            if (params.gravity != side) {
                params.gravity = side;
                holder.body.setLayoutParams(params);
            }
            boolean media = message.media != null && !(message.media instanceof TLRPC.TL_messageMediaEmpty)
                    && !(message.media instanceof TLRPC.TL_messageMediaWebPage);
            boolean openOnly = media || data.protectedMessage(message) || message.id <= 0;
            holder.body.setContentDescription(text + ". " + LocaleController.getString(openOnly ? R.string.FG_Floating_Open : R.string.FG_Floating_Reply));
            holder.body.setOnClickListener(v -> {
                if (openOnly) {
                    open.accept(message.id);
                } else {
                    data.replyId = message.id;
                    saveDraft();
                    beginEdit();
                    refresh();
                }
            });
            holder.body.setOnLongClickListener(v -> {
                open.accept(message.id);
                return true;
            });
        }
    }

    private static final class MessageHolder extends RecyclerView.ViewHolder {
        final TextView body;
        MessageHolder(View row, TextView body) {
            super(row);
            this.body = body;
        }
    }
}
