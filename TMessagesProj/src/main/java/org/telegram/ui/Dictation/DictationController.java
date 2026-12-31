

package org.telegram.ui.Dictation;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.chat.ChatInputViewsContainer;
import org.telegram.ui.Gifts.GiftMarketMorphMenu;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;

public class DictationController implements DictationRecognizer.Listener, DictationControlsView.Delegate, DictationOverlay.Delegate {

    private static final int MENU_MAX_HEIGHT = 316;

    public interface Host {
        EditText getEditText();
        View getCancelAnchor();
        View getRightAnchor();
        boolean getSendRestInWindow(float[] out);
        View getChatList();
        void setNativeButtonsHidden(float t);
        void setEmojiShown(float t);
        void setEmojiTint(int color, float k);
        void openAiEditor(CharSequence text, org.telegram.messenger.Utilities.Callback<CharSequence> onUse);
        View getEmojiButton();
        void setListeningHint(CharSequence hint);
        default void setListeningHint(CharSequence hint, CharSequence counter) {
            setListeningHint(TextUtils.concat(hint, counter));
        }
        void onActiveChanged();
        void setTopFade(boolean on);
        void send();
        ViewGroup getRoot();
        ChatInputViewsContainer getInputContainer();
        BlurredBackgroundDrawableViewFactory getGlassFactory();
        void drawBackdrop(Canvas canvas);
        int getCurrentAccount();
        long getDialogId();
        Theme.ResourcesProvider getResourcesProvider();
        void setLineAnimation(long startUptime, long endUptime, android.view.animation.Interpolator curve);
        void presentFragment(org.telegram.ui.ActionBar.BaseFragment fragment);
        default void onEmbeddedLevel(float level) {}
    }

    private static int measureLines(EditText et, CharSequence text) {
        final int w = et.getWidth() - et.getTotalPaddingLeft() - et.getTotalPaddingRight();
        if (w <= 0) return 1;
        final android.text.StaticLayout sl = android.text.StaticLayout.Builder.obtain(text, 0, text.length(), et.getPaint(), w)
            .setLineSpacing(et.getLineSpacingExtra(), et.getLineSpacingMultiplier()).setIncludePad(et.getIncludeFontPadding()).build();
        return sl.getLineCount();
    }

    private DictationRebuild rebuild;
    private long applyFadeStart;
    private static final long APPLY_FADE_MS = 580;
    private static final CubicBezierInterpolator APPLY_FADE_CURVE = new CubicBezierInterpolator(.3, 0, .2, 1);
    private float setReflectionPending;

    private void setReflection(float glowK, float boost) {
        if (controls != null && (controls.reflectK != glowK || controls.reflectBoost != boost)) {
            controls.reflectK = glowK;
            controls.reflectBoost = boost;
            controls.invalidate();
        }
        if (overlay != null && (overlay.reflectK != glowK || overlay.reflectBoost != boost)) {
            overlay.reflectK = glowK;
            overlay.reflectBoost = boost;
            overlay.invalidate();
        }
    }
    private boolean glowTail;
    private AnimatedFloat glowMulT;

    public DictationRebuild getRebuild() {
        return rebuild;
    }

    private static final int IDLE = 0, LISTENING = 1, FINISHING = 2, READY = 3, BUSY = 4;

    private final Host host;
    private final Context context;
    private final Theme.ResourcesProvider rp;
    private int state = IDLE;

    private DictationControlsView controls;
    private DictationOverlay overlay;
    private final DictationGlow glow = new DictationGlow();
    private final android.graphics.RectF borderRectTmp = new android.graphics.RectF();
    private final int[] bubbleLoc = new int[2];
    private DictationTextAnimator textAnimator;
    private DictationRecognizer recognizer;
    private DictationAi ai;

    private int regionStart;
    private String original;
    private DictationAi.Style lastStyle = DictationAi.ENHANCE;
    private boolean typedSource;
    private String translateLang;
    private boolean selfEdit;
    private String lastFull = "";
    private int fullConsumed;
    private boolean needSpace;

    private String regionPart(String full) {
        if (full == null) full = "";
        lastFull = full;
        if (fullConsumed <= 0) return full;
        String tail = full.length() > fullConsumed ? full.substring(fullConsumed) : "";
        int i = 0;
        while (i < tail.length() && Character.isWhitespace(tail.charAt(i))) i++;
        tail = tail.substring(i);
        return tail.isEmpty() ? "" : (needSpace ? " " : "") + tail;
    }

    private float level, levelSmooth;
    private long lastLevelMs, pulseStart = -100000;
    private float pulseAng;
    private static final long PULSE_MS = 1200, PULSE_COOLDOWN = 1000;
    private long lastLoudTime, busyStart, formingGlowUntil;
    private boolean glowOn;
    private AnimatedFloat glowT;
    private final RectF bubble = new RectF();
    private final Rect tmp = new Rect();
    private ChatInputViewsContainer container;

    private float hiddenT;
    private android.animation.ValueAnimator hideAnimator;

    public DictationController(Context context, Host host) {
        this.context = context;
        this.host = host;
        this.rp = host.getResourcesProvider();
    }

    private Host host() {
        return host;
    }

    public boolean isActive() {
        return state != IDLE;
    }

    public boolean isListening() {
        return state == LISTENING || state == FINISHING;
    }

    private void setState(int newState) {
        state = newState;
        final EditText et = host.getEditText();
        if (et instanceof org.telegram.ui.Components.EditTextBoldCursor) {
            ((org.telegram.ui.Components.EditTextBoldCursor) et).smoothCursorEnabled = isListening();
        }
    }

    private void ensureViews() {
        final ViewGroup root = host.getRoot();
        if (controls == null) {
            controls = new DictationControlsView(context, this);
            controls.setBorderColorSource((x, y) -> getBubbleRectInWindow(borderRectTmp) ? glow.borderColorAt(x, y, borderRectTmp) : 0);
            controls.setVisibility(View.GONE);
        }
        if (controls.getParent() != root) {
            AndroidUtilities.removeFromParent(controls);
            root.addView(controls, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.BOTTOM));
        } else {
            controls.bringToFront();
        }
        controls.setAnchors(host.getCancelAnchor(), host.getRightAnchor());
        controls.setBubbleProvider(new DictationControlsView.BubbleProvider() {
            @Override public boolean getBubbleRectInWindow(RectF out) { return DictationController.this.getBubbleRectInWindow(out); }
            @Override public boolean getSendRestInWindow(float[] out) { return host.getSendRestInWindow(out); }
        });

        if (overlay == null) {
            overlay = new DictationOverlay(context, rp, this);
        }
        if (overlay.getParent() != root) {
            AndroidUtilities.removeFromParent(overlay);
            root.addView(overlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.BOTTOM));
        } else {
            overlay.bringToFront();
        }
        final ChatInputViewsContainer c = host.getInputContainer();
        if (c != container) {
            if (container != null) container.dictationDrawer = null;
            container = c;
            glowT = c != null ? new AnimatedFloat(c, 0, 380, new CubicBezierInterpolator(.22, .61, .36, 1)) : null;
            glowMulT = c != null ? new AnimatedFloat(c, 1, 300, CubicBezierInterpolator.EASE_OUT) : null;
        }
        if (container != null) {
            container.dictationDrawer = this::drawGlow;
            final BlurredBackgroundDrawableViewFactory f = host.getGlassFactory();
            if (f != null && container.blurredBackgroundDrawable != null && container.blurredBackgroundDrawable.getColorProvider() != null) {
                final BlurredBackgroundDrawable a = f.create(overlay, container.blurredBackgroundDrawable.getColorProvider());
                final BlurredBackgroundDrawable b = f.create(overlay, container.blurredBackgroundDrawable.getColorProvider());
                overlay.setGlass(a, b, f.create(overlay, container.blurredBackgroundDrawable.getColorProvider()));
                overlay.setGearGlass(f.create(overlay, container.blurredBackgroundDrawable.getColorProvider()));
                if (controls != null) controls.setStopGlass(f.create(controls, new org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider() {
                    @Override public int getShadowColor() { return 0; }
                    @Override public int getBackgroundColor() { return 0; }
                    @Override public int getStrokeColorTop() { return 0; }
                    @Override public int getStrokeColorBottom() { return 0; }
                }));
            }
        }
        final EditText et = host.getEditText();
        if (textAnimator == null) {
            textAnimator = new DictationTextAnimator(et);
            textAnimator.setWordListener(this::onWordBorn);
            rebuild = new DictationRebuild(et);
            et.addTextChangedListener(watcher);
        }
        if (ai == null) {
            ai = new DictationAi(host.getCurrentAccount());
        }
        updateColors();
    }

    public void updateColors() {
        if (!glowConfigListening) {
            glowConfigListening = true;
            DictationGlowConfig.addListener(glowConfigListener);
        }
        measureWallpaper();
        final int white = Theme.getColor(Theme.key_windowBackgroundWhite, rp);
        final boolean dark = DictationGlow.isDark(white);
        glow.setDark(dark);
        DictationGlow.setNightAccent(Theme.getColor(Theme.key_chat_messagePanelSend, rp));
        resolveDayPalette();
        if (controls != null) {
            controls.setColors(Theme.getColor(Theme.key_glass_defaultIcon, rp), Theme.getColor(Theme.key_chat_messagePanelSend, rp));
            controls.setPalette(dark, Theme.getColor(Theme.key_glass_defaultIcon, rp));
            controls.setSendIconColor(Theme.getColor(Theme.key_chat_messagePanelVoicePressed, rp));
        }
        if (textAnimator != null) {
            textAnimator.setColors(readableTone(Theme.getColor(Theme.key_chat_messagePanelSend, rp), white, dark), Theme.getColor(Theme.key_chat_messagePanelText, rp), dark);
        }
        if (overlay != null) overlay.updateColors();
    }

    private int wallpaperAvg = 0xFF9DB88A;
    private final DictationGlowConfig.Listener glowConfigListener = this::resolveDayPalette;
    private boolean glowConfigListening;

    public static int measureWallpaperAverage(View any) {
        View v = any;
        while (v != null && !(v instanceof org.telegram.ui.Components.SizeNotifierFrameLayout)) {
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        if (v == null) return 0;
        final android.graphics.drawable.Drawable bg = ((org.telegram.ui.Components.SizeNotifierFrameLayout) v).getBackgroundImage();
        if (bg == null) return 0;
        try {
            final android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
            final Canvas c = new Canvas(b);
            final Rect old = new Rect(bg.getBounds());
            bg.setBounds(0, 0, 8, 8);
            bg.draw(c);
            bg.setBounds(old);
            long r = 0, g = 0, bl = 0;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                final int p = b.getPixel(x, y);
                r += android.graphics.Color.red(p); g += android.graphics.Color.green(p); bl += android.graphics.Color.blue(p);
            }
            b.recycle();
            return android.graphics.Color.rgb((int) (r / 64), (int) (g / 64), (int) (bl / 64));
        } catch (Throwable ignore) {
            return 0;
        }
    }

    private void measureWallpaper() {
        try {
            final ViewGroup root = host.getRoot();
            if (!(root instanceof org.telegram.ui.Components.SizeNotifierFrameLayout)) return;
            final android.graphics.drawable.Drawable bg = ((org.telegram.ui.Components.SizeNotifierFrameLayout) root).getBackgroundImage();
            if (bg == null) return;
            final android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
            final Canvas c = new Canvas(b);
            final Rect old = new Rect(bg.getBounds());
            bg.setBounds(0, 0, 8, 8);
            bg.draw(c);
            bg.setBounds(old);
            long r = 0, g = 0, bl = 0;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                final int p = b.getPixel(x, y);
                r += android.graphics.Color.red(p); g += android.graphics.Color.green(p); bl += android.graphics.Color.blue(p);
            }
            b.recycle();
            wallpaperAvg = android.graphics.Color.rgb((int) (r / 64), (int) (g / 64), (int) (bl / 64));
        } catch (Throwable ignore) {}
    }

    private void resolveDayPalette() {
        glow.setDayPalette(wallpaperAvg, Theme.getColor(Theme.key_chat_messagePanelSend, rp));
        final int[] pal = glow.getDayPalette();
        GlassLight.setLightColors(pal[0], pal[1]);
        if (controls != null) {
            final int stock = Theme.getColor(Theme.key_chat_messagePanelSend, rp) | 0xFF000000;
            controls.setDayColors(stock, androidx.core.graphics.ColorUtils.blendARGB(stock, pal[6], .10f), pal[4]);
            controls.setDayIconBase(Theme.getColor(Theme.key_glass_defaultIcon, rp));
        }
        hintGrad = null;
        if (container != null) container.invalidate();
    }

    public int getWallpaperAverage() {
        return wallpaperAvg;
    }

    private final TextWatcher watcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override
        public void afterTextChanged(Editable s) {
            if (selfEdit) return;
            if (state == LISTENING) {
                fullConsumed = lastFull.length();
                regionStart = s.length();
                needSpace = s.length() > 0 && !Character.isWhitespace(s.charAt(s.length() - 1));
                return;
            }
            if ((state == READY) && TextUtils.isEmpty(s)) {
                finishAll();
            }
        }
    };

    private float[] morphDot, morphCircle;
    private int morphCircleColor;

    public void setMorphCircle(float[] circle, int color) {
        morphCircle = circle;
        morphCircleColor = color;
    }

    private final Runnable listeningHint = () -> {
        if (state == LISTENING) updateListeningHint(true);
    };

    private String lastCounter;

    private void updateListeningHint(boolean force) {
        final long[] p = new long[2];
        final String counter = !DictationAsr.missingProgress(p) ? null
            : " " + LocaleController.formatString(R.string.SpeechToTextDownloadProgress, Math.round(p[0] / 1048576.0), Math.max(1, Math.round(p[1] / 1048576.0)));
        if (!force && TextUtils.equals(counter, lastCounter)) return;
        lastCounter = counter;
        if (counter == null) {
            host().setListeningHint(LocaleController.getString(R.string.SpeechToTextListening));
        } else {
            host().setListeningHint(LocaleController.getString(R.string.SpeechToTextDownloadingModel), counter);
        }
    }

    private final Runnable downloadsChanged = () -> {
        if (state == LISTENING) updateListeningHint(false);
    };
    private int morphColor;

    public void setMorphFrom(float[] dot, int color) {
        morphDot = dot;
        morphColor = color;
    }

    public void start() {
        start(false);
    }

    private boolean embedded;

    public void startEmbedded() {
        start(true);
    }

    public boolean isEmbedded() {
        return embedded && state != IDLE;
    }

    public boolean isFinishing() {
        return state == FINISHING;
    }

    public void stopEmbedded() {
        if (!embedded || state != LISTENING) return;
        onStop();
    }

    public void cancelEmbedded() {
        if (!embedded || !isListening()) return;
        onCancel();
    }

    public void sendEmbedded() {
        if (!embedded || !isListening()) return;
        final Editable e = host.getEditText().getText();
        if (e != null && e.toString().trim().length() > 0) {
            sendNow();
        } else {
            onCancel();
        }
    }

    private void start(boolean embedded) {
        if (state == LISTENING || state == FINISHING) return;
        this.embedded = embedded;
        if (state == BUSY && ai != null) ai.cancel();
        ensureViews();
        resetEmoji();
        final EditText et = host.getEditText();
        final Editable e = et.getText();
        if (state == READY || state == BUSY) {
            overlay.closeMenu();
            overlay.setIsland(false);
            overlay.setRevert(false);
            overlay.setSettings(false);
            setListReserve(false);
            if (textAnimator != null) textAnimator.setShimmer(false);
        }
        original = null;
        lastStyle = DictationAi.ENHANCE;
        int len = e == null ? 0 : e.length();
        if (len > 0 && !Character.isWhitespace(e.charAt(len - 1))) {
            selfEdit = true;
            e.append(' ');
            selfEdit = false;
            len++;
        }
        regionStart = len;
        lastFull = "";
        fullConsumed = 0;
        needSpace = false;
        setState(LISTENING);
        host.onActiveChanged();
        lastLoudTime = SystemClock.uptimeMillis();
        AndroidUtilities.cancelRunOnUIThread(listeningHint);
        DictationAsr.removeListener(downloadsChanged);
        DictationAsr.addListener(downloadsChanged);
        updateListeningHint(true);
        if (!embedded) animateHidden(1f);
        AndroidUtilities.cancelRunOnUIThread(handOff);
        controls.setMorphFrom(morphDot, morphColor);
        controls.setCircleMorph(morphCircle, morphCircleColor);
        FileLog.d("Dictation: commit morph from circle " + (morphCircle == null ? "null" : (int) morphCircle[0] + "," + (int) morphCircle[1] + " r" + (int) morphCircle[2]));
        morphCircle = null;
        morphDot = null;
        if (!embedded) {
            controls.setShown(true);
            controls.setRightMode(DictationControlsView.RIGHT_STOP);
        }
        glow.resetParticles();
        setGlow(true);
        setFadingEdge(true);
        if (!embedded) controls.setStopIsland(true);
        final String single = DictationAsr.singleLanguage();
        overlay.setLanguage(single != null ? shownName(single) : null);
        overlay.setDetected(DictationAsr.isShowDetected() ? NO_VERDICT : null);
        overlay.setSettings(true);
        lastLoudTime = lastTextTime = modeSince = SystemClock.uptimeMillis();
        loudSince = 0;
        if (!embedded) AndroidUtilities.runOnUIThread(quietChecker, 300);
        final boolean simulated = Dictation.isSimulated();
        recognizer = new DictationRecognizer(context, host.getCurrentAccount(), host.getDialogId(), simulated, this);
        recognizer.setForceDownload(true);
        FileLog.d("Dictation: start simulated=" + simulated);
        final DictationRecognizer r = recognizer;
        r.prepareCapture();
        AndroidUtilities.runOnUIThread(() -> {
            if (recognizer == r && state == LISTENING) r.start();
        }, simulated || embedded ? 120 : 420);
    }

    public static int readableTone(int accent, int bg, boolean dark) {
        accent |= 0xFF000000;
        bg |= 0xFF000000;
        int c = accent;
        for (int i = 1; i <= 20 && androidx.core.graphics.ColorUtils.calculateContrast(c, bg) < 4.5; i++) {
            c = androidx.core.graphics.ColorUtils.blendARGB(accent, dark ? 0xFFFFFFFF : 0xFF000000, i * 0.04f);
        }
        return c;
    }

    private int regionLength() {
        final Editable e = host.getEditText().getText();
        if (e == null) return 0;
        return Math.max(0, e.length() - Math.min(regionStart, e.length()));
    }

    @Override
    public void onLevel(float l) {
        level = l;
        final long now = SystemClock.uptimeMillis();
        if (l > .38f) {
            if (loudSince == 0) loudSince = now;
            if (now - loudSince >= 150) lastLoudTime = now;
        } else {
            loudSince = 0;
        }
        if (controls != null) controls.setLevel(l);
        if (embedded) host.onEmbeddedLevel(l);
    }

    private long loudSince, lastTextTime, modeSince;

    private final Runnable quietChecker = new Runnable() {
        @Override
        public void run() {
            AndroidUtilities.cancelRunOnUIThread(this);
            if (state != LISTENING || controls == null) return;
            final Editable e = host.getEditText().getText();
            final boolean hasText = e != null && e.toString().trim().length() > 0;
            final long now = SystemClock.uptimeMillis();
            final boolean plane = controls.getRightMode() == DictationControlsView.RIGHT_SEND;
            if (now - modeSince >= 300) {
                if (!plane) {
                    if (hasText && now - lastLoudTime > 1200 && now - lastTextTime > 1200) {
                        controls.setRightMode(DictationControlsView.RIGHT_SEND);
                        modeSince = now;
                    }
                } else if (!hasText || lastLoudTime > modeSince) {
                    controls.setRightMode(DictationControlsView.RIGHT_STOP);
                    modeSince = now;
                }
            }
            AndroidUtilities.runOnUIThread(this, 50);
        }
    };

    @Override
    public void onText(String full) {
        onText(full, -1);
    }

    @Override
    public void onText(String full, int stable) {
        if (!isListening()) return;
        lastTextTime = SystemClock.uptimeMillis();
        if (full == null) full = "";
        final String part = regionPart(full);
        final int regionStable = stable < 0 ? -1 : Math.max(0, Math.min(part.length(), stable - (full.length() - part.length())));
        selfEdit = true;
        textAnimator.setRegionText(regionStart, part, regionStable);
        selfEdit = false;
    }

    @Override
    public void onStopped(String full, String error) {
        if (!isListening()) return;
        if (!TextUtils.isEmpty(full)) {
            final String part = regionPart(full);
            if (fullConsumed <= 0 || !part.isEmpty()) {
                selfEdit = true;
                textAnimator.setRegionText(regionStart, part);
                selfEdit = false;
            }
        }
        textAnimator.settleDraft();
        final EditText etR = host.getEditText();
        final android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && etR != null) imm.restartInput(etR);
        recognizer = null;
        if (error != null) {
            FileLog.d("Dictation: stopped with error: " + error);
        }
        if (regionLength() > 0 || fullConsumed > 0 && host.getEditText().getText().toString().trim().length() > 0) {
            setState(READY);
            host.onActiveChanged();
            regionStart = 0;
            controls.setCancelShown(false);
            if (!embedded) emojiIn();
            controls.setHandOff(true);
            controls.setRightMode(DictationControlsView.RIGHT_SEND);
            host.setListeningHint(null);
            setGlow(false);
            level = 0;
            AndroidUtilities.runOnUIThread(handOff, 460);
            overlay.setStopMode(false);
            overlay.setLabel(DictationAi.ENHANCE.title(), false);
            final EditText et = host.getEditText();
            et.setSelection(et.length());
            if (!embedded) {
                et.requestFocus();
                AndroidUtilities.runOnUIThread(() -> AndroidUtilities.showKeyboard(et), 120);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if ((state == READY || state == BUSY) && aiAllowed()) overlay.setIsland(true);
            }, 90);
        } else {
            endListening();
            trimTrailingSpace();
            overlay.setIsland(false);
            overlay.setSettings(false);
            overlay.setStopMode(false);
            setListReserve(false);
            setState(IDLE);
            host.onActiveChanged();
        }
    }

    private final Runnable handOff = () -> {
        animateHidden(0f);
        AndroidUtilities.runOnUIThread(() -> {
            if (!isListening() && controls != null) controls.hideInstantly();
        }, 360);
    };

    private void endListening() {
        AndroidUtilities.cancelRunOnUIThread(quietChecker);
        if (controls != null) controls.setStopIsland(false);
        AndroidUtilities.cancelRunOnUIThread(handOff);
        AndroidUtilities.cancelRunOnUIThread(listeningHint);
        AndroidUtilities.cancelRunOnUIThread(exitStep2);
        AndroidUtilities.cancelRunOnUIThread(exitStep3);
        controls.beginExit();
        if (!embedded) emojiIn();
        setGlow(false);
        level = 0;
        AndroidUtilities.runOnUIThread(exitStep2, 30);
        AndroidUtilities.runOnUIThread(exitStep3, 30 + 280);
    }

    private final Runnable exitStep2 = () -> {
        if (isListening()) return;
        host().setListeningHint(null);
        animateHidden(0f, 240, CubicBezierInterpolator.EASE_OUT);
    };

    private final Runnable exitStep3 = () -> {
        if (isListening() || controls == null) return;
        controls.setShown(false);
    };

    @Override
    public void onCancel() {
        if (!isListening()) return;
        if (recognizer != null) recognizer.cancel();
        recognizer = null;
        final Editable e = host.getEditText().getText();
        if (e != null && regionStart <= e.length()) {
            selfEdit = true;
            textAnimator.clear();
            e.delete(regionStart, e.length());
            selfEdit = false;
        }
        trimTrailingSpace();
        endListening();
        setFadingEdge(false);
        overlay.setIsland(false);
        overlay.setSettings(false);
        overlay.setStopMode(false);
        setListReserve(false);
        setState(IDLE);
        host.onActiveChanged();
    }

    private void trimTrailingSpace() {
        final Editable e = host.getEditText().getText();
        if (e != null && e.length() > 0 && e.length() == regionStart && Character.isWhitespace(e.charAt(e.length() - 1))) {
            selfEdit = true;
            e.delete(e.length() - 1, e.length());
            selfEdit = false;
        }
    }

    @Override
    public void onStop() {
        if (state != LISTENING) return;
        AndroidUtilities.cancelRunOnUIThread(quietChecker);
        setState(FINISHING);
        controls.setStopIsland(false);
        controls.setRightMode(DictationControlsView.RIGHT_DOTS);
        controls.setCancelShown(false);
        if (recognizer != null) recognizer.stop();
    }

    @Override
    public void onRightButton() {
        if (state == LISTENING) {
            final Editable e = host.getEditText().getText();
            if (controls.getRightMode() == DictationControlsView.RIGHT_SEND || e != null && (regionLength() > 0 || fullConsumed > 0) && e.toString().trim().length() > 0) {
                sendNow();
            }
        } else if (state == READY) {
            host.send();
        }
    }

    private void sendNow() {
        FileLog.d("Dictation: send from listening (" + regionLength() + " chars)");
        if (recognizer != null) recognizer.cancel();
        recognizer = null;
        AndroidUtilities.cancelRunOnUIThread(quietChecker);
        textAnimator.clear();
        controls.setStopIsland(false);
        host.setListeningHint(null);
        setGlow(false);
        level = 0;
        overlay.setIsland(false);
        overlay.setSettings(false);
        overlay.setStopMode(false);
        setListReserve(false);
        setFadingEdge(false);
        setState(IDLE);
        hiddenT = 0f;
        if (hideAnimator != null) hideAnimator.cancel();
        host.setNativeButtonsHidden(0f);
        controls.hideInstantly();
        host.onActiveChanged();
        host.send();
    }

    private void showAiError(TLRPC.TL_error error) {
        final BulletinFactory f = BulletinFactory.global();
        if (f == null) return;
        if (error != null && ("AICOMPOSE_FLOOD_PREMIUM".equalsIgnoreCase(error.text) || "SUMMARY_FLOOD_PREMIUM".equalsIgnoreCase(error.text))) {
            f.createSimpleBulletin(R.raw.star_premium_2, LocaleController.getString(R.string.AIEditorLimitTitle), AndroidUtilities.replaceTags(LocaleController.getString(R.string.AIEditorLimitText))).show();
        } else if (error != null) {
            f.showForError(error);
        } else {
            FileLog.d("Dictation: style request failed (no error from the server)");
        }
    }

    private void setGlow(boolean on) {
        if (on) applyFadeStart = 0;
        glowOn = on;
        if (container != null) container.invalidate();
    }

    private void drawGlow(Canvas canvas, Rect island) {
        if (overlay != null) overlay.tick();
        if (glowT == null) return;
        final boolean busy = state == BUSY;
        final boolean rebuilding = rebuild != null && rebuild.isActive();
        final boolean forming = SystemClock.uptimeMillis() < formingGlowUntil;
        float t;
        final long nowF = SystemClock.uptimeMillis();
        if (applyFadeStart > 0 && nowF >= applyFadeStart && !glowOn && !busy) {
            final float k = Math.min(1f, (nowF - applyFadeStart) / (float) APPLY_FADE_MS);
            if (k >= 1f) {
                applyFadeStart = 0;
                glowT.force(0);
                t = 0f;
            } else {
                glowT.force(1);
                t = 1f - APPLY_FADE_CURVE.getInterpolation(k);
            }
        } else {
            t = glowT.set(glowOn || busy || forming || rebuilding || applyFadeStart > 0);
        }
        if (t <= 0f) {
            glowTail = false;
            setReflection(0f, 0f);
            host.setEmojiTint(0, 0f);
            return;
        }
        final long nowL = SystemClock.uptimeMillis();
        final float dtL = lastLevelMs == 0 ? .016f : Math.min(.05f, (nowL - lastLevelMs) / 1000f);
        lastLevelMs = nowL;
        final float targetL = busy ? .55f : level;
        final float tau = targetL > levelSmooth ? .12f : .40f;
        levelSmooth += (targetL - levelSmooth) * (1f - (float) Math.exp(-dtL / tau));
        if (glowOn && !busy && level > .3f && level > levelSmooth * 1.5f + .08f && nowL - pulseStart > PULSE_COOLDOWN) {
            pulseStart = nowL;
            pulseAng = (float) (Math.random() * Math.PI * 2 - Math.PI);
        }
        final float pp = (nowL - pulseStart) / (float) PULSE_MS;
        glow.setPulse(pp >= 0f && pp < 1f && !busy ? CubicBezierInterpolator.EASE_OUT.getInterpolation(pp) : -1f, pulseAng);
        final float boost = pp >= 0f && pp < 1f ? (float) Math.sin(pp * Math.PI) : 0f;
        setReflectionPending = boost;
        bubble.set(island);
        float sweep = -1f;
        if (busy) {
            textAnimator.setOrganic((SystemClock.uptimeMillis() - busyStart) / 1000f);
        } else if (rebuilding) {
            sweep = rebuild.sweep();
            glowTail = true;
        } else if (glowTail) {
            sweep = 1f;
        }
        final float mul = glowMulT.set(glowOn ? 1f : busy || rebuilding || glowTail ? .85f : .7f);
        glow.draw(canvas, bubble, Math.min(dp(ChatInputViewsContainer.INPUT_BUBBLE_RADIUS), bubble.height() / 2f),
            t * mul, sweep, levelSmooth);
        setReflection(t * mul, setReflectionPending);
        final View em = host.getEmojiButton();
        if (em != null && em.getVisibility() == View.VISIBLE && em.getAlpha() > 0.01f && getBubbleRectInWindow(borderRectTmp)) {
            em.getLocationInWindow(bubbleLoc);
            final int c = glow.borderColorAt(bubbleLoc[0] + em.getWidth() / 2f, bubbleLoc[1] + em.getHeight() / 2f, borderRectTmp);
            final boolean dk = DictationGlow.isDark(Theme.getColor(Theme.key_windowBackgroundWhite, rp));
            host.setEmojiTint(dk ? androidx.core.graphics.ColorUtils.blendARGB(c, 0xFFFFFFFF, .40f) : androidx.core.graphics.ColorUtils.blendARGB(c, glow.getDayPalette()[4], .5f),
                t * mul * (dk ? 1f : DictationGlowConfig.get(DictationGlowConfig.ICON_TINT)));
        } else {
            host.setEmojiTint(0, 0f);
        }
        updateListeningHint();
        container.postInvalidateOnAnimation();
    }

    private android.graphics.LinearGradient hintGrad;
    private boolean hintGradDark;
    private float hintGradHue;
    private final android.graphics.Matrix hintMatrix = new android.graphics.Matrix();

    private void updateListeningHint() {
        final EditText et = host.getEditText();
        if (!(et instanceof org.telegram.ui.Components.EditTextBoldCursor)) return;
        final org.telegram.ui.Components.EditTextBoldCursor e = (org.telegram.ui.Components.EditTextBoldCursor) et;
        if (state != LISTENING) {
            if (e.hintShaderOverride != null) {
                e.hintShaderOverride = null;
                e.invalidate();
            }
            return;
        }
        final boolean dark = DictationGlow.isDark(Theme.getColor(Theme.key_windowBackgroundWhite, rp));
        if (hintGrad == null || hintGradDark != dark || hintGradHue != DictationGlow.nightHueKey()) {
            hintGradDark = dark;
            hintGradHue = DictationGlow.nightHueKey();
            final int base = (dark ? DictationGlow.nightHued(Theme.getColor(Theme.key_chat_messagePanelHint, rp)) : Theme.getColor(Theme.key_chat_messagePanelHint, rp)) | 0xFF000000;
            final int[] pal = glow.getDayPalette();
            final int a = dark ? DictationGlow.nightTint(0xFF8FB4FF) : androidx.core.graphics.ColorUtils.blendARGB(pal[0], pal[4], .55f),
                b = dark ? DictationGlow.nightTint(0xFF8EE6F2) : androidx.core.graphics.ColorUtils.blendARGB(pal[1], pal[4], .55f),
                c = dark ? DictationGlow.nightTint(0xFFB49CFF) : androidx.core.graphics.ColorUtils.blendARGB(pal[2], pal[4], .55f);
            final float k = dark ? .92f : .9f;
            if (dark) {
                hintGrad = new android.graphics.LinearGradient(0, 0, 1, 0,
                    new int[]{androidx.core.graphics.ColorUtils.blendARGB(base, a, k), androidx.core.graphics.ColorUtils.blendARGB(base, b, k), androidx.core.graphics.ColorUtils.blendARGB(base, c, k), androidx.core.graphics.ColorUtils.blendARGB(base, a, k)},
                    null, android.graphics.Shader.TileMode.MIRROR);
            } else {
                final int hint = Theme.getColor(Theme.key_chat_messagePanelHint, rp);
                final int ha = android.graphics.Color.alpha(hint);
                final float lk = .12f;
                final int[] cs = new int[]{a, b, c, a};
                for (int i = 0; i < 4; i++) {
                    cs[i] = androidx.core.graphics.ColorUtils.setAlphaComponent(androidx.core.graphics.ColorUtils.blendARGB(hint | 0xFF000000, cs[i], lk), ha);
                }
                hintGrad = new android.graphics.LinearGradient(0, 0, 1, 0, cs, null, android.graphics.Shader.TileMode.MIRROR);
            }
        }
        final float w = AndroidUtilities.dp(160);
        hintMatrix.setScale(w, 1);
        hintMatrix.postTranslate((SystemClock.uptimeMillis() % 6000L) / 6000f * 2f * w, 0);
        hintGrad.setLocalMatrix(hintMatrix);
        e.hintShaderOverride = hintGrad;
        e.invalidate();
    }

    private android.animation.ValueAnimator emojiAnimator;

    private void emojiIn() {
        if (emojiAnimator != null) emojiAnimator.cancel();
        emojiAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        emojiAnimator.addUpdateListener(a -> host.setEmojiShown((float) a.getAnimatedValue()));
        emojiAnimator.setDuration(220);
        emojiAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT);
        emojiAnimator.start();
    }

    private void resetEmoji() {
        if (emojiAnimator != null) emojiAnimator.cancel();
        emojiAnimator = null;
        host.setEmojiShown(0f);
    }

    private void animateHidden(float to) {
        animateHidden(to, to > 0 ? 220 : 320, CubicBezierInterpolator.EASE_OUT_QUINT);
    }

    private void animateHidden(float to, long duration, android.animation.TimeInterpolator interpolator) {
        if (hideAnimator != null) hideAnimator.cancel();
        hideAnimator = android.animation.ValueAnimator.ofFloat(hiddenT, to);
        hideAnimator.addUpdateListener(a -> {
            hiddenT = (float) a.getAnimatedValue();
            host.setNativeButtonsHidden(hiddenT);
        });
        hideAnimator.setDuration(duration);
        hideAnimator.setInterpolator(interpolator);
        hideAnimator.start();
    }

    @Override
    public void onIslandSettings() {
        if (state == LISTENING) onStop();
        host.presentFragment(new SpeechSettingsActivity());
    }

    @Override
    public void onIslandLanguage(View anchor) {
        overlay.closeMenu();
        final GiftMarketMorphMenu menu = new GiftMarketMorphMenu(context, anchor, rp, c -> {
            final int[] a = new int[2], b = new int[2];
            host.getRoot().getLocationInWindow(a);
            overlay.getLocationInWindow(b);
            c.save();
            c.translate(a[0] - b[0], a[1] - b[1]);
            host.drawBackdrop(c);
            c.restore();
        });
        menu.setGrowUp(true).setMaxHeight(MENU_MAX_HEIGHT).setMinWidth(200).setKeepAnchorBackground(true).setAnchorFill(0);
        final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        final boolean auto = DictationAsr.isAutoDetect();
        menu.addRow(new CheckRow(context, LocaleController.getString(R.string.SpeechToTextAutoDetect), textColor, auto), 44, this::selectAutoDetect);
        for (String lang : DictationAsr.languages()) {
            final boolean on = !auto && DictationAsr.isLanguageEnabled(lang);
            final DictationAsr.Model m = DictationAsr.modelOf(lang);
            final String[] variants = m != null ? m.variants(lang) : new String[0];
            if (variants.length < 2) {
                menu.addRow(new CheckRow(context, languageName(lang), textColor, on), 44, () -> selectLanguage(lang));
                continue;
            }
            final CheckRow row = new CheckRow(context, languageName(lang), variantName(DictationAsr.variant(m, lang)), textColor, on);
            menu.addRow(row, SUBTITLE_ROW_DP, null);
            row.setOnClickListener(v -> {
                final java.util.ArrayList<View> rows = new java.util.ArrayList<>();
                final java.util.ArrayList<Runnable> actions = new java.util.ArrayList<>();
                final String current = DictationAsr.variant(m, lang);
                for (String tag : variants) {
                    rows.add(new CheckRow(context, variantFullName(tag), textColor, on && tag.equals(current)));
                    actions.add(() -> {
                        DictationAsr.setVariant(lang, tag);
                        selectLanguage(lang);
                    });
                }
                menu.openPage(rows, actions, 44);
            });
        }
        overlay.addMenu(menu);
        menu.setFocusableInTouchMode(true);
        menu.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP && !menu.closePage()) menu.close(null);
            return true;
        });
        menu.requestFocus();
        menu.setOnClosed(() -> {
            final EditText et = host.getEditText();
            if (et != null) et.requestFocus();
        });
        menu.open();
    }

    private void selectAutoDetect() {
        DictationAsr.setAutoDetect(true);
        if (state == LISTENING && recognizer != null) {
            overlay.setLanguage(null);
            recognizer.setAutoDetect();
        }
    }

    private void selectLanguage(String lang) {
        DictationAsr.selectLanguage(lang);
        DictationAsr.download(DictationAsr.modelOf(lang), lang);
        overlay.setLanguage(shownName(lang));
        if (state == LISTENING && recognizer != null) recognizer.setLanguage(lang);
    }

    public static String languageName(String tag) {
        final String lang = java.util.Locale.forLanguageTag(tag.replace('_', '-')).getLanguage();
        final java.util.Locale ui = LocaleController.getInstance().getCurrentLocale();
        final String own = ui != null ? new java.util.Locale(lang).getDisplayLanguage(ui) : null;
        if (own != null && !own.isEmpty() && !own.equalsIgnoreCase(lang)) return own.substring(0, 1).toUpperCase(ui) + own.substring(1);
        final String name = org.telegram.ui.Components.TranslateAlert2.languageNameCapital(lang);
        return name != null ? name : lang;
    }

    public static String variantName(String tag) {
        final String[] p = tag.split("-");
        if (p.length < 2) return null;
        final StringBuilder key = new StringBuilder("Language");
        for (String s : p) key.append(capital(s));
        final String server = LocaleController.getServerString(key.toString());
        if (!android.text.TextUtils.isEmpty(server)) return server;
        final java.util.Locale ui = LocaleController.getInstance().getCurrentLocale();
        final StringBuilder system = new StringBuilder(), raw = new StringBuilder();
        boolean known = true;
        for (int i = 1; i < p.length; i++) {
            String name = null;
            try {
                if (p[i].matches("[A-Za-z]{4}")) {
                    name = scriptName(p[0], p[i], ui);
                } else if (p[i].matches("[A-Za-z]{2}|[0-9]{3}")) {
                    name = new java.util.Locale.Builder().setRegion(p[i]).build().getDisplayCountry(ui);
                }
            } catch (Exception ignore) {
            }
            if (android.text.TextUtils.isEmpty(name) || name.equalsIgnoreCase(p[i])) known = false;
            if (i > 1) {
                system.append(", ");
                raw.append(", ");
            }
            if (name != null && !name.isEmpty()) system.append(name.substring(0, 1).toUpperCase(ui)).append(name.substring(1));
            raw.append(capital(p[i]));
        }
        return known ? system.toString() : raw.toString();
    }

    private static String scriptName(String language, String script, java.util.Locale ui) {
        final java.util.Locale locale = new java.util.Locale.Builder().setLanguage(language).setScript(script).build();
        String full = null;
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            try {
                full = android.icu.util.ULocale.forLocale(locale).getDisplayName(android.icu.util.ULocale.forLocale(ui));
            } catch (Exception ignore) {
            }
        }
        if (full != null) {
            final int open = Math.max(full.lastIndexOf('('), full.lastIndexOf('（'));
            final int close = Math.max(full.lastIndexOf(')'), full.lastIndexOf('）'));
            if (open >= 0 && close > open + 1) {
                final String inner = full.substring(open + 1, close).trim();
                if (!inner.isEmpty()) return inner;
            }
        }
        return locale.getDisplayScript(ui);
    }

    public static String shownName(String lang) {
        final String base = java.util.Locale.forLanguageTag(lang.replace('_', '-')).getLanguage();
        final DictationAsr.Model m = DictationAsr.modelOf(base);
        if (m == null || m.variants(base).length < 2) return languageName(lang);
        return variantFullName(DictationAsr.variant(m, base));
    }

    public static String variantFullName(String tag) {
        final String v = variantName(tag);
        return v == null ? languageName(tag) : languageName(tag) + " (" + v + ")";
    }

    private static final java.util.HashMap<String, String> LANGUAGE_COUNTRY = new java.util.HashMap<>();
    static {
        final String[] pairs = {
            "en", "US", "ru", "RU", "uk", "UA", "be", "BY", "uz", "UZ", "kk", "KZ", "ky", "KG", "tg", "TJ", "tk", "TM",
            "az", "AZ", "hy", "AM", "ka", "GE", "ar", "SA", "fa", "IR", "he", "IL", "iw", "IL", "tr", "TR", "de", "DE",
            "fr", "FR", "es", "ES", "pt", "PT", "it", "IT", "nl", "NL", "pl", "PL", "cs", "CZ", "sk", "SK", "sl", "SI",
            "hr", "HR", "sr", "RS", "bs", "BA", "mk", "MK", "bg", "BG", "ro", "RO", "hu", "HU", "el", "GR", "sq", "AL",
            "da", "DK", "sv", "SE", "no", "NO", "nb", "NO", "nn", "NO", "fi", "FI", "et", "EE", "lv", "LV", "lt", "LT",
            "is", "IS", "ga", "IE", "cy", "GB", "ca", "ES", "eu", "ES", "gl", "ES", "mt", "MT", "lb", "LU",
            "zh", "CN", "yue", "HK", "wuu", "CN", "nan", "TW", "ja", "JP", "ko", "KR", "vi", "VN", "th", "TH", "id", "ID", "ms", "MY", "tl", "PH", "fil", "PH",
            "km", "KH", "lo", "LA", "my", "MM", "mn", "MN", "hi", "IN", "bn", "BD", "ur", "PK", "pa", "IN", "gu", "IN",
            "mr", "IN", "ta", "IN", "te", "IN", "kn", "IN", "ml", "IN", "or", "IN", "as", "IN", "ne", "NP", "si", "LK",
            "ps", "AF", "ku", "IQ", "sw", "KE", "am", "ET", "so", "SO", "ha", "NG", "yo", "NG", "ig", "NG", "zu", "ZA",
            "xh", "ZA", "af", "ZA", "mg", "MG", "rw", "RW", "tt", "RU", "ba", "RU", "ce", "RU", "cv", "RU",
        };
        for (int i = 0; i + 1 < pairs.length; i += 2) LANGUAGE_COUNTRY.put(pairs[i], pairs[i + 1]);
    }

    public static String languageFlag(String tag) {
        if (tag == null) return null;
        final String[] p = tag.replace('_', '-').split("-");
        String country = null;
        for (int i = 1; i < p.length && country == null; i++) {
            final String s = p[i];
            if (s.length() == 2 && Character.isLetter(s.charAt(0)) && Character.isLetter(s.charAt(1))) country = s.toUpperCase(java.util.Locale.ROOT);
            else if ("gulf".equalsIgnoreCase(s)) country = "AE";
            else if ("levantine".equalsIgnoreCase(s)) country = "LB";
        }
        if (country == null) country = LANGUAGE_COUNTRY.get(p[0].toLowerCase(java.util.Locale.ROOT));
        return country != null ? LocaleController.getLanguageFlag(country) : null;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    @Override
    public void onDetected(String[] langs, float[] probs, int speechMs) {
        if (overlay != null) overlay.setDetected(detectedLines(langs, probs, speechMs));
    }

    public static final String[] NO_VERDICT = {"tinylid: no verdict yet"};

    public static String[] detectedLines(String[] langs, float[] probs, int speechMs) {
        if (langs == null || probs == null || langs.length != probs.length) return NO_VERDICT;
        final Integer[] order = new Integer[probs.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (x, y) -> Float.compare(probs[y], probs[x]));
        int n = 0;
        while (n < 5 && n < order.length && probs[order[n]] > 0f) n++;
        final String[] lines = new String[n + 1];
        lines[0] = "tinylid: " + (speechMs < 1000 ? speechMs + " ms" : String.format(java.util.Locale.US, "%.1f s", speechMs / 1000f)) + " of speech";
        for (int i = 0; i < n; i++) {
            lines[i + 1] = String.format(java.util.Locale.US, "%-6s %5.1f%%", langs[order[i]], probs[order[i]] * 100f);
        }
        return lines;
    }

    @Override
    public void onLanguage(String lang) {
        if (overlay != null) overlay.setLanguage(lang == null ? null : shownName(lang));
    }

    @Override
    public void onIslandMain() {
        if (state == LISTENING) {
            onStop();
            return;
        }
        if (state != READY) return;
        apply(lastStyle);
    }

    @Override
    public void onIslandMenu(View anchor) {
        if (state != READY && state != BUSY) return;
        final GiftMarketMorphMenu menu = new GiftMarketMorphMenu(context, anchor, rp, c -> {
            final int[] a = new int[2], b = new int[2];
            host.getRoot().getLocationInWindow(a);
            overlay.getLocationInWindow(b);
            c.save();
            c.translate(a[0] - b[0], a[1] - b[1]);
            host.drawBackdrop(c);
            c.restore();
        });
        menu.setGrowUp(true).setMaxHeight(MENU_MAX_HEIGHT).setMinWidth(220).setKeepAnchorBackground(true).setAnchorFill(0);
        final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        menu.addRow(new AllStylesRow(context, textColor, Theme.getColor(Theme.key_actionBarDefaultSubmenuItemIcon, rp)), 44,
            () -> host.openAiEditor(regionText(), this::applyExternal));
        addTranslateRow(menu, textColor);
        final ArrayList<DictationAi.Style> list = ai.styles();
        list.add(DictationAi.ENHANCE);
        for (DictationAi.Style st : list) {
            menu.addRow(new StyleRow(context, st, textColor, host.getCurrentAccount(), st == lastStyle && original != null), 44, () -> apply(st));
        }
        overlay.addMenu(menu);
        menu.setFocusableInTouchMode(true);
        menu.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP && !menu.closePage()) menu.close(null);
            return true;
        });
        menu.requestFocus();
        menu.setOnClosed(() -> {
            final EditText et = host.getEditText();
            if (et != null) et.requestFocus();
        });
        menu.open();
    }

    private void addTranslateRow(GiftMarketMorphMenu menu, int textColor) {
        String current = translateLang;
        if (current == null) current = org.telegram.ui.Components.TranslateAlert2.getToLanguage();
        if (current == null) current = org.telegram.messenger.TranslateController.currentLanguage();
        final String cur = current;
        final DictationAi.Style rowStyle = DictationAi.Style.translate(cur);
        final StyleRow row = new StyleRow(context, rowStyle, textColor, host.getCurrentAccount(), false);
        row.setTitle(LocaleController.getString(R.string.AIEditorTabTranslate), rowStyle.title());
        menu.addRow(row, 44, null);
        row.setOnClickListener(v -> {
            final java.util.ArrayList<View> rows = new java.util.ArrayList<>();
            final java.util.ArrayList<Runnable> actions = new java.util.ArrayList<>();
            final java.util.HashSet<String> seen = new java.util.HashSet<>();
            final java.util.ArrayList<String> codes = new java.util.ArrayList<>();
            final java.util.ArrayList<String> names = new java.util.ArrayList<>();
            if (!TextUtils.isEmpty(cur)) {
                seen.add(cur);
                codes.add(cur);
                names.add(rowStyle.title());
            }
            for (org.telegram.messenger.TranslateController.Language l : org.telegram.messenger.TranslateController.getSuggestedLanguages(null)) {
                if (l != null && seen.add(l.code)) { codes.add(l.code); names.add(l.displayName); }
            }
            for (org.telegram.messenger.TranslateController.Language l : org.telegram.messenger.TranslateController.getLanguages()) {
                if (l != null && seen.add(l.code)) { codes.add(l.code); names.add(l.displayName); }
            }
            final boolean applied = lastStyle != null && lastStyle.translateLang != null && original != null;
            for (int i = 0; i < codes.size(); i++) {
                final String code = codes.get(i);
                rows.add(new CheckRow(context, names.get(i), textColor, applied && code.equals(lastStyle.translateLang)));
                actions.add(() -> {
                    translateLang = code;
                    apply(DictationAi.Style.translate(code));
                });
            }
            menu.openPage(rows, actions, 44);
        });
    }

    public ArrayList<DictationAi.Style> styleList() {
        ensureViews();
        final ArrayList<DictationAi.Style> list = new ArrayList<>();
        list.add(DictationAi.ENHANCE);
        list.addAll(ai.styles());
        return list;
    }

    public void showStylesMenu(ViewGroup container, View anchor, org.telegram.ui.Gifts.GiftMarketMorphMenu.Backdrop backdrop,
                               org.telegram.messenger.Utilities.Callback<DictationAi.Style> onPick, Runnable onClosed) {
        ensureViews();
        final GiftMarketMorphMenu menu = new GiftMarketMorphMenu(context, anchor, rp, backdrop);
        final int[] a = new int[2];
        anchor.getLocationInWindow(a);
        menu.setGrowUp(a[1] > AndroidUtilities.displaySize.y / 2).setGrowFromAnchor(true).setMinWidth(220)
            .setAnchorFill(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhite, rp), .74f))
            .setMaxHeight(6 + 286);
        final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        for (DictationAi.Style st : styleList()) {
            menu.addRow(new StyleRow(context, st, textColor, host.getCurrentAccount(), false), 44, () -> onPick.run(st));
        }
        menu.setFocusableInTouchMode(true);
        menu.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) menu.close(null);
            return true;
        });
        menu.setOnClosed(onClosed);
        container.addView(menu, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        menu.requestFocus();
        menu.open();
    }

    public void runStyle(DictationAi.Style style, String src, org.telegram.messenger.Utilities.Callback<String> done) {
        ensureViews();
        final long started = SystemClock.uptimeMillis();
        ai.apply(style, src, (text, error) -> {
            if (text == null) showAiError(error);
            final long wait = Math.max(0, started + MIN_THINK - SystemClock.uptimeMillis());
            AndroidUtilities.runOnUIThread(() -> done.run(text), wait);
        });
    }

    private boolean aiAllowed() {
        return !org.telegram.messenger.DialogObject.isEncryptedDialog(host.getDialogId());
    }

    public void adopt(DictationAi.Style style) {
        if (state == LISTENING || state == FINISHING || !aiAllowed()) return;
        if (state == BUSY && ai != null) ai.cancel();
        ensureViews();
        original = null;
        lastStyle = DictationAi.ENHANCE;
        regionStart = 0;
        setState(READY);
        host.onActiveChanged();
        overlay.setStopMode(false);
        overlay.setLabel(DictationAi.ENHANCE.title(), false);
        overlay.setIsland(true);
        if (style != null) apply(style);
    }

    public void adoptTyped() {
        if (state == LISTENING || state == FINISHING) return;
        adopt(null);
        typedSource = true;
    }

    private void applyExternal(CharSequence styled) {
        if (styled == null || state != READY) return;
        final String text = styled.toString();
        if (text.equals(regionText())) return;
        if (original == null) original = regionText();
        setGlow(false);
        rebuildTo(text);
        overlay.setRevert(true);
    }

    @Override
    public void onIslandReset() {
        if (original == null || state != READY) return;
        final String text = original;
        original = null;
        rebuildTo(text);
        lastStyle = DictationAi.ENHANCE;
        overlay.setRevert(false);
        overlay.setLabel(DictationAi.ENHANCE.title(), false);
    }

    private String regionText() {
        final Editable e = host.getEditText().getText();
        if (e == null) return "";
        return e.subSequence(Math.min(regionStart, e.length()), e.length()).toString();
    }

    private void apply(DictationAi.Style style) {
        if (state != READY) return;
        if (regionStart > host.getEditText().length()) regionStart = 0;
        final boolean hadOriginal = original != null;
        if (original == null) original = regionText();
        final String src = original;
        if (TextUtils.isEmpty(src.trim())) {
            if (!hadOriginal) original = null;
            return;
        }
        setState(BUSY);
        applyFadeStart = 0;
        busyStart = SystemClock.uptimeMillis();
        overlay.setLabel(style.enhance ? LocaleController.getString(R.string.SpeechToTextEnhancing) : LocaleController.formatString(R.string.SpeechToTextApplyingStyle, style.title()), true);
        textAnimator.clear();
        textAnimator.setShimmer(true);
        glow.resetParticles();
        if (controls != null) controls.showBusy();
        if (container != null) container.invalidate();
        final DictationAi.Style previousStyle = lastStyle;
        lastStyle = style;
        ai.apply(typedSource && style.enhance ? DictationAi.ENHANCE_TEXT : style, src, (text, error) -> {
            if (state != BUSY) return;
            if (text == null) {
                setState(READY);
                lastStyle = previousStyle;
                textAnimator.setShimmer(false);
                endBusyButton(0, 240);
                if (!hadOriginal) original = null;
                overlay.setLabel(previousStyle.title(), false);
                overlay.setRevert(original != null);
                setGlow(false);
                showAiError(error);
                return;
            }
            final long wait = Math.max(0, busyStart + MIN_THINK - SystemClock.uptimeMillis());
            AndroidUtilities.runOnUIThread(() -> {
                if (state != BUSY) return;
                setState(READY);
                rebuildTo(text);
                overlay.setLabel(style.title(), false);
                overlay.setRevert(true);
            }, wait);
        });
    }

    private final int[] locA = new int[2], locB = new int[2];

    private boolean layoutOffset(float[] out) {
        final EditText et = host.getEditText();
        if (container == null || et == null || et.getLayout() == null) return false;
        container.getLocationInWindow(locA);
        et.getLocationInWindow(locB);
        out[0] = locB[0] - locA[0] + et.getTotalPaddingLeft() - et.getScrollX();
        out[1] = locB[1] - locA[1] + et.getTotalPaddingTop() - et.getScrollY();
        return true;
    }

    private final float[] off = new float[2];

    private void onWordBorn(int start, int end) {
        if (glowT == null || glowT.get() < .2f || !layoutOffset(off)) return;
        final android.text.Layout l = host.getEditText().getLayout();
        if (l == null || end > l.getText().length()) return;
        final int line = l.getLineForOffset(start);
        final float x0 = l.getPrimaryHorizontal(start);
        final float x1 = l.getLineForOffset(end) == line ? l.getPrimaryHorizontal(end) : l.getLineRight(line);
        glow.emitWord(x0 + off[0], l.getLineTop(line) + off[1], Math.max(x0, x1) + off[0], l.getLineBottom(line) + off[1], levelSmooth);
    }

    private boolean fadingEdgeWas;
    private boolean fadingEdgeSet;

    private void setFadingEdge(boolean on) {
        final EditText et = host.getEditText();
        if (et == null || fadingEdgeSet == on) return;
        on = false;
        host.setTopFade(on);
        fadingEdgeSet = on;
    }

    private androidx.recyclerview.widget.RecyclerView reserveList;
    private float reserve;
    private android.animation.ValueAnimator reserveAnimator;
    private final androidx.recyclerview.widget.RecyclerView.ItemDecoration reserveDecoration = new androidx.recyclerview.widget.RecyclerView.ItemDecoration() {
        @Override
        public void getItemOffsets(@androidx.annotation.NonNull Rect outRect, @androidx.annotation.NonNull View view, @androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView parent, @androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView.State state) {
            if (reserve > 0 && parent.getChildAdapterPosition(view) == 0) {
                outRect.bottom += (int) reserve;
            }
        }
    };

    private void setListReserve(boolean on) {
        setListReserve(on, 44);
    }

    private void setListReserve(boolean on, int heightDp) {
        final View v = host.getChatList();
        if (!(v instanceof androidx.recyclerview.widget.RecyclerView)) return;
        final androidx.recyclerview.widget.RecyclerView list = (androidx.recyclerview.widget.RecyclerView) v;
        if (!on && reserveList == null) return;
        if (reserveList != list) {
            if (reserveList != null) reserveList.removeItemDecoration(reserveDecoration);
            reserveList = list;
            list.addItemDecoration(reserveDecoration);
        }
        final float to = on ? dp(heightDp) : 0;
        if (reserveAnimator != null) reserveAnimator.cancel();
        reserveAnimator = android.animation.ValueAnimator.ofFloat(reserve, to);
        reserveAnimator.addUpdateListener(a -> {
            reserve = (float) a.getAnimatedValue();
            if (reserveList != null && !reserveList.isComputingLayout()) reserveList.invalidateItemDecorations();
        });
        reserveAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (reserve <= 0 && reserveList != null && reserveAnimator == animation) {
                    reserveList.removeItemDecoration(reserveDecoration);
                    reserveList = null;
                }
            }
        });
        reserveAnimator.setDuration(on ? 420 : 300);
        reserveAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        reserveAnimator.start();
    }

    private static final long MIN_THINK = 1200;

    public boolean isBusy() {
        return state == BUSY;
    }

    private void rebuildTo(String text) {
        final boolean dark = DictationGlow.isDark(Theme.getColor(Theme.key_windowBackgroundWhite, rp));
        boolean ok = false;
        if (rebuild != null && container != null && layoutOffset(off) && container.blurredBackgroundDrawable != null) {
            final Rect r = container.blurredBackgroundDrawable.getPaddedBounds();
            if (!r.isEmpty()) {
                final float cy = r.centerY() - off[1];
                final float b0 = r.left + -0.35f * r.width() - off[0] + 0.9f * cy;
                final float b1 = r.left + 1.35f * r.width() - off[0] + 0.9f * cy;
                ok = rebuild.begin(b0, b1, dark, DictationGlow.nightTint(dark ? 0xFF8FB6FF : 0xFF1593A8));
            }
        }
        textAnimator.setShimmer(false);
        if (!ok) {
            endBusyButton(0, 240);
            replaceRegion(text, 45);
            return;
        }
        final EditText et = host.getEditText();
        final Editable e = et.getText();
        if (e == null) return;
        final android.text.Layout ol = et.getLayout();
        final int oldLines = ol != null ? ol.getLineCount() : 1;
        final int newLines = measureLines(et, text);
        final long dur = DictationRebuild.durationFor(oldLines, newLines);
        final long t0 = SystemClock.uptimeMillis();
        host.setLineAnimation(t0, t0 + dur, DictationRebuild.CURVE);
        final int st = Math.min(regionStart, e.length());
        selfEdit = true;
        textAnimator.clear();
        android.view.inputmethod.BaseInputConnection.removeComposingSpans(e);
        e.replace(st, e.length(), text);
        et.setSelection(e.length());
        selfEdit = false;
        restartIme(et);
        rebuild.afterReplace(dur);
        applyFadeStart = t0 + (long) (dur * .87f);
        final long textStart = Math.min(rebuild.textStartMs(), dur), textEnd = Math.min(rebuild.textEndMs(), dur);
        rebuild.setOnStart(() -> endBusyButton(textStart, Math.max(120, textEnd - textStart)));
        if (container != null) container.invalidate();
        AndroidUtilities.runOnUIThread(() -> host.setLineAnimation(0, 0, null), dur + 32);
    }

    private void endBusyButton(long delayMs, long durationMs) {
        if (controls == null) return;
        controls.endBusy(delayMs, durationMs);
        AndroidUtilities.runOnUIThread(() -> {
            if (state == READY && controls != null) controls.hideInstantly();
        }, delayMs + durationMs + 60);
    }

    private void restartIme(EditText et) {
        final android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && et != null) imm.restartInput(et);
    }

    private void replaceRegion(String text, long stagger) {
        final EditText et = host.getEditText();
        final Editable e = et.getText();
        if (e == null) return;
        final int st = Math.min(regionStart, e.length());
        selfEdit = true;
        textAnimator.clear();
        e.replace(st, e.length(), text);
        textAnimator.formRange(st, st + text.length(), stagger);
        formingGlowUntil = SystemClock.uptimeMillis() + stagger * text.split("\\s+").length + DictationTextAnimator.WORD_DURATION / 2;
        if (container != null) container.invalidate();
        et.setSelection(e.length());
        selfEdit = false;
    }

    @Override
    public boolean getBubbleRectInWindow(RectF out) {
        if (container == null || container.blurredBackgroundDrawable == null) return false;
        final Rect r = container.blurredBackgroundDrawable.getPaddedBounds();
        if (r.isEmpty()) return false;
        container.getLocationInWindow(bubbleLoc);
        out.set(r);
        out.offset(bubbleLoc[0], bubbleLoc[1]);
        return true;
    }

    public void finishAll() {
        if (recognizer != null) recognizer.cancel();
        recognizer = null;
        if (ai != null) ai.cancel();
        if (isListening()) endListening();
        if (overlay != null) {
            overlay.closeMenu();
            overlay.setIsland(false);
            overlay.setRevert(false);
            overlay.setSettings(false);
        }
        original = null;
        typedSource = false;
        setState(IDLE);
        setGlow(false);
        if (rebuild != null) rebuild.cancel();
        host.setLineAnimation(0, 0, null);
        if (controls != null && controls.getRightMode() == DictationControlsView.RIGHT_BUSY) controls.hideInstantly();
        if (textAnimator != null) textAnimator.setShimmer(false);
        setFadingEdge(false);
        setListReserve(false);
        host.onActiveChanged();
    }

    public void onDestroy() {
        DictationAsr.removeListener(downloadsChanged);
        finishAll();
        if (textAnimator != null) textAnimator.clear();
        if (container != null) container.dictationDrawer = null;
        AndroidUtilities.removeFromParent(controls);
        AndroidUtilities.removeFromParent(overlay);
    }

    private static class AllStylesRow extends FrameLayout {
        private final android.graphics.Paint stroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        AllStylesRow(Context context, int textColor, int iconColor) {
            super(context);
            setWillNotDraw(false);
            final TextView title = new TextView(context);
            title.setText(LocaleController.getString(R.string.SpeechToTextAllStyles));
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTextColor(textColor);
            title.setSingleLine(true);
            title.setGravity(Gravity.CENTER_VERTICAL);
            addView(title, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT, 54, 0, 40, 0));
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
            stroke.setStrokeWidth(dpf2(1.66f));
            stroke.setColor(iconColor);
            fill.setColor(iconColor);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            final float cx = dp(28), cy = getHeight() / 2f;
            canvas.drawCircle(cx, cy, dpf2(9.2f), stroke);
            for (int i = -1; i <= 1; i++) canvas.drawCircle(cx + i * dpf2(4f), cy, dpf2(1.35f), fill);
        }
    }

    public static final class ChevronSpan extends android.text.style.ReplacementSpan {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final float half;

        public ChevronSpan() {
            this(4.5f, 1.6f);
        }

        public ChevronSpan(float half, float stroke) {
            this.half = half;
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(dpf2(stroke));
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        }

        @Override
        public int getSize(@androidx.annotation.NonNull android.graphics.Paint paint, CharSequence text, int start, int end, android.graphics.Paint.FontMetricsInt fm) {
            return dp(3 + half + 1);
        }

        @Override
        public void draw(@androidx.annotation.NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @androidx.annotation.NonNull android.graphics.Paint paint) {
            draw(canvas, x + dp(3), y - paint.getTextSize() * .36f, paint.getColor());
        }

        public void draw(Canvas canvas, float x, float cy, int color) {
            p.setColor(color);
            path.rewind();
            path.moveTo(x, cy - dp(half));
            path.lineTo(x + dp(half), cy);
            path.lineTo(x, cy + dp(half));
            canvas.drawPath(path, p);
        }
    }

    public static final int SUBTITLE_ROW_DP = 54;

    private static class CheckRow extends FrameLayout {
        private final boolean checked;
        private final android.graphics.Paint checkPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        CheckRow(Context context, CharSequence text, int textColor, boolean checked) {
            this(context, text, null, textColor, checked);
        }

        CheckRow(Context context, CharSequence text, CharSequence subtitle, int textColor, boolean checked) {
            super(context);
            this.checked = checked;
            setWillNotDraw(false);
            final TextView title = new TextView(context);
            title.setText(text);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTextColor(textColor);
            title.setSingleLine(true);
            title.setGravity(Gravity.CENTER_VERTICAL);
            if (subtitle != null) {
                final android.widget.LinearLayout lines = new android.widget.LinearLayout(context);
                lines.setOrientation(android.widget.LinearLayout.VERTICAL);
                lines.setGravity(Gravity.CENTER_VERTICAL);
                lines.addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                final TextView sub = new TextView(context);
                final android.text.SpannableStringBuilder st = new android.text.SpannableStringBuilder(subtitle).append("\u00A0>");
                st.setSpan(new ChevronSpan(3.25f, 1.25f), st.length() - 1, st.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sub.setText(st);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                sub.setTextColor(Theme.multAlpha(textColor, .55f));
                sub.setSingleLine(true);
                lines.addView(sub, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
                addView(lines, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT, 18, 0, 44, 0));
            } else {
                addView(title, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT, 18, 0, 44, 0));
            }
            checkPaint.setStyle(android.graphics.Paint.Style.STROKE);
            checkPaint.setStrokeWidth(dpf2(1.75f));
            checkPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            checkPaint.setColor(textColor);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setCheckable(true);
            info.setChecked(checked);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            final float cy = getHeight() / 2f;
            if (checked) {
                final float x = getWidth() - dp(26);
                canvas.drawLine(x - dp(5), cy, x - dp(1.5f), cy + dp(3.5f), checkPaint);
                canvas.drawLine(x - dp(1.5f), cy + dp(3.5f), x + dp(5.5f), cy - dp(4), checkPaint);
            }
        }
    }

    public static View makeCheckRow(Context context, CharSequence text, int textColor, boolean checked) {
        return new CheckRow(context, text, textColor, checked);
    }

    public static View makeCheckRow(Context context, CharSequence text, CharSequence subtitle, int textColor, boolean checked) {
        return new CheckRow(context, text, subtitle, textColor, checked);
    }

    public static View makeStyleRow(Context context, DictationAi.Style st, int textColor, int account) {
        return new StyleRow(context, st, textColor, account, false);
    }

    private static class StyleRow extends FrameLayout {
        private final TextView title;
        private AnimatedEmojiDrawable emoji;
        private android.graphics.drawable.Drawable aiIcon;
        private final TextView plainEmoji;
        private final boolean checked;
        private final android.graphics.Paint checkPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint placeholderPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private android.graphics.drawable.Drawable silhouette;
        private long readyAt;
        private boolean loggedSil;
        private long emojiDocId;
        private int emojiAccount;

        StyleRow(Context context, DictationAi.Style st, int textColor, int account, boolean checked) {
            super(context);
            this.checked = checked;
            setWillNotDraw(false);
            plainEmoji = new TextView(context);
            plainEmoji.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
            plainEmoji.setGravity(Gravity.CENTER);
            addView(plainEmoji, LayoutHelper.createFrame(28, 28, Gravity.LEFT | Gravity.CENTER_VERTICAL, 14, 0, 0, 0));
            if (st.emojiId != 0) {
                emoji = AnimatedEmojiDrawable.make(account, AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD, st.emojiId);
                emojiDocId = st.emojiId;
                emojiAccount = account;
            } else if (st.iconRes != 0) {
                aiIcon = context.getResources().getDrawable(st.iconRes).mutate();
                aiIcon.setColorFilter(new android.graphics.PorterDuffColorFilter(Theme.getColor(Theme.key_actionBarDefaultSubmenuItemIcon), android.graphics.PorterDuff.Mode.SRC_IN));
            } else if (st.enhance) {
                aiIcon = new org.telegram.ui.Components.AiButtonDrawable(context);
                aiIcon.setColorFilter(new android.graphics.PorterDuffColorFilter(textColor, android.graphics.PorterDuff.Mode.SRC_IN));
            }
            title = new TextView(context);
            title.setText(st.title());
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTextColor(textColor);
            title.setSingleLine(true);
            title.setGravity(Gravity.CENTER_VERTICAL);
            addView(title, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT, 54, 0, 40, 0));
            checkPaint.setStyle(android.graphics.Paint.Style.STROKE);
            checkPaint.setStrokeWidth(dpf2(1.75f));
            checkPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            checkPaint.setColor(textColor);
        }

        void setTitle(CharSequence main, CharSequence value) {
            final android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(main);
            if (!TextUtils.isEmpty(value)) {
                b.append("  ");
                final int st = b.length();
                b.append(value);
                b.setSpan(new android.text.style.ForegroundColorSpan(Theme.multAlpha(title.getCurrentTextColor(), .5f)), st, b.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            title.setText(b);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (emoji != null) emoji.addView(this);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (emoji != null) emoji.removeView(this);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            final float cy = getHeight() / 2f;
            if (emoji != null) {
                final int s = dp(24);
                final int x = dp(16);
                final org.telegram.messenger.ImageReceiver ir = emoji.getImageReceiver();
                final boolean ready = ir != null && ir.hasImageLoaded();
                if (ready && readyAt == 0) readyAt = android.os.SystemClock.uptimeMillis();
                final float in = readyAt == 0 ? 0f : Math.min(1f, (android.os.SystemClock.uptimeMillis() - readyAt) / 260f);
                if (in < 1f) {
                    placeholderPaint.setColor(Theme.multAlpha(title.getCurrentTextColor(), .08f * (1f - in)));
                    canvas.drawRoundRect(x + dp(1), cy - dp(11), x + s - dp(1), cy + dp(11), dp(7), dp(7), placeholderPaint);
                    invalidate();
                }
                emoji.setAlpha((int) (255 * in));
                emoji.setBounds(x, (int) (cy - s / 2f), x + s, (int) (cy + s / 2f));
                emoji.draw(canvas);
            } else if (aiIcon != null) {
                final int s = dp(24), x = dp(16);
                aiIcon.setBounds(x, (int) (cy - s / 2f), x + s, (int) (cy + s / 2f));
                aiIcon.draw(canvas);
            }
            if (checked) {
                final float x = getWidth() - dp(26);
                canvas.drawLine(x - dp(5), cy, x - dp(1.5f), cy + dp(3.5f), checkPaint);
                canvas.drawLine(x - dp(1.5f), cy + dp(3.5f), x + dp(5.5f), cy - dp(4), checkPaint);
            }
        }
    }
}
