/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.BidiFormatter;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.core.configs.FinegramPlayerConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;

public final class MusicLyricsView extends LinearLayout implements NotificationCenter.NotificationCenterDelegate {
    private static final ThreadPoolExecutor workers = (ThreadPoolExecutor) Executors.newFixedThreadPool(2,
            task -> new Thread(task, "music-lyrics"));
    private static final int[] events = {NotificationCenter.messagePlayingDidStart,
            NotificationCenter.messagePlayingDidReset, NotificationCenter.messagePlayingPlayStateChanged,
            NotificationCenter.messagePlayingProgressDidChanged, NotificationCenter.messagePlayingDidSeek,
            NotificationCenter.appDidLogout};

    private final Theme.ResourcesProvider resources;
    private final TextView source, attribution, status, plain, retry, follow, copy, timing;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final LyricsTextView text;
    private final Rect visibleRect = new Rect();
    private final Handler deliveries = new Handler(Looper.getMainLooper());
    private final Object deliveryLock = new Object();
    private final Handler motionUpdates = new Handler(Looper.getMainLooper());
    private boolean systemMotion = true;
    private final ContentObserver systemMotionObserver = new ContentObserver(motionUpdates) {
        @Override public void onChange(boolean selfChange) {
            if (active) {
                systemMotion = Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
                refreshPlayback(true);
            }
        }
    };
    private final FinegramPlayerConfig.Observer settingsObserver = new FinegramPlayerConfig.Observer("FG_PlayerLyrics", this::settingsChanged);
    private final Utilities.Callback<Boolean> powerListener = value -> refreshPlayback(true);
    private final ViewTreeObserver.OnScrollChangedListener visibilityListener = this::refreshPlayback;
    private final Choreographer.FrameCallback frame = this::onFrame;
    private MessageObject track;
    private AudioInfo metadata;
    private LyricsDocument document;
    private LyricsTimeline timeline;
    private boolean fileReady, allowLookup, active, framePosted, needsLoad;
    private boolean following = true;
    private boolean userDragging;
    private float touchY;
    private volatile long generation;
    private long lastFrame = Long.MIN_VALUE;
    private boolean sampledPlaying, sampledContinuous;
    private long sampledPosition = -1;
    private boolean seekPending;
    private int observedAccount = -1;
    private int focusedLine = -1;
    private int followAnchor = -1;
    private int surface = Color.TRANSPARENT;
    private int accent;
    private int metadataHash;
    private boolean knownLookup = FinegramPlayerConfig.INSTANCE.getLyricsLookup();
    private boolean knownFollow = FinegramPlayerConfig.INSTANCE.getLyricsFollow();
    private Future<?> pending;
    private MusicLyrics.Request lookupRequest;
    private AlertDialog controlsDialog;

    public MusicLyricsView(Context context, Theme.ResourcesProvider resources) {
        super(context);
        this.resources = resources;
        setOrientation(VERTICAL);
        setLayoutDirection(org.telegram.messenger.LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(16), dp(12), dp(16), dp(8));
        source = new TextView(context);
        source.setTextSize(13);
        source.setGravity(Gravity.START);
        source.setSingleLine(true);
        source.setEllipsize(TextUtils.TruncateAt.END);
        source.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(source, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        scroll = new ScrollView(context) {
            @Override public boolean onInterceptTouchEvent(MotionEvent event) {
                observeTouch(event);
                return super.onInterceptTouchEvent(event);
            }
            @Override public boolean onTouchEvent(MotionEvent event) {
                observeTouch(event);
                return super.onTouchEvent(event);
            }
        };
        scroll.setNestedScrollingEnabled(true);
        scroll.setFillViewport(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(40));
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        content = new LinearLayout(context);
        content.setOrientation(VERTICAL);
        attribution = new TextView(context);
        attribution.setTextSize(13);
        attribution.setGravity(Gravity.START);
        attribution.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        attribution.setMovementMethod(LinkMovementMethod.getInstance());
        attribution.setPadding(0, dp(4), 0, dp(8));
        attribution.setVisibility(GONE);
        content.addView(attribution, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        status = new TextView(context);
        status.setTextSize(16);
        status.setGravity(Gravity.START);
        status.setPadding(0, dp(12), 0, dp(16));
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        retry = action(getString(R.string.FG_Player_LyricsRetry));
        retry.setOnClickListener(v -> {
            if (!active || !ownSource() || !allowLookup || protectedSource()) return;
            if (!FinegramPlayerConfig.INSTANCE.getLyricsLookup()) {
                FinegramPlayerConfig.INSTANCE.setLyricsLookup(true);
                knownLookup = true;
            }
            needsLoad = true;
            load();
        });
        content.addView(retry, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        text = new LyricsTextView(context);
        text.setPadding(0, dp(8), 0, dp(24));
        text.setActions(new LyricsTextView.Actions() {
            @Override public void seek(long positionMs) { seekTo(positionMs); }
            @Override public void copy(String value) { copyText(value); }
        });
        content.addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        plain = new TextView(context);
        plain.setTextSize(22);
        plain.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        plain.setGravity(Gravity.START);
        plain.setLineSpacing(dp(6), 1.12f);
        plain.setPadding(0, dp(8), 0, dp(24));
        content.addView(plain, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scroll.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        follow = action(getString(R.string.FG_Player_LyricsFollow));
        follow.setOnClickListener(v -> { setFollowing(true); focusedLine = -1; refreshPlayback(true); });
        copy = action(getString(R.string.FG_Player_LyricsCopy));
        copy.setOnClickListener(v -> showCopy());
        timing = action(getString(R.string.FG_Player_LyricsTiming));
        timing.setOnClickListener(v -> showTiming());
        for (TextView action : new TextView[]{follow, copy, timing}) {
            action.setSingleLine(true);
            action.setEllipsize(TextUtils.TruncateAt.END);
            action.setTextSize(13);
            action.setPadding(dp(4), dp(8), dp(4), dp(8));
            actions.addView(action, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        }
        addView(actions, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        renderState(R.string.FG_Player_LyricsReading, false);
        updateColors();
        setVisibility(GONE);
    }

    private void observeTouch(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchY = event.getY();
            userDragging = false;
            stopFollowAnimation();
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                && Math.abs(event.getY() - touchY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
            userDragging = true;
            setFollowing(false);
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            userDragging = false;
        }
    }

    private TextView action(String label) {
        TextView button = new TextView(getContext());
        button.setText(label);
        button.setContentDescription(label);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resources), 1));
        return button;
    }

    public void setSurfaceColor(int color) {
        if (surface != color) {
            surface = color;
            setBackground(Theme.createRoundRectDrawable(dp(22), color));
        }
        updateColors();
    }

    public void setAccentColor(int color) { accent = color; updateColors(); }

    private int contrastColor(int color, int background, double ratio) {
        color = ColorUtils.setAlphaComponent(color, 255);
        int endpoint = ColorUtils.calculateLuminance(background) > .179 ? Color.BLACK : Color.WHITE;
        for (int i = 0; i < 12 && ColorUtils.calculateContrast(color, background) < ratio; i++) color = ColorUtils.blendARGB(color, endpoint, .2f);
        return color;
    }

    private void updateColors() {
        int background = Color.alpha(surface) == 255 ? surface : Theme.getColor(Theme.key_player_background, resources);
        background = ColorUtils.setAlphaComponent(background, 255);
        int ink = contrastColor(Theme.getColor(Theme.key_player_actionBarTitle, resources), background, 7);
        int highlight = contrastColor(accent == 0 ? Theme.getColor(Theme.key_player_buttonActive, resources) : accent, background, 4.5);
        source.setTextColor(contrastColor(Theme.getColor(Theme.key_player_actionBarSubtitle, resources), background, 4.5));
        attribution.setTextColor(ink);
        attribution.setLinkTextColor(highlight);
        status.setTextColor(ink);
        plain.setTextColor(ink);
        text.setColors(ink, highlight);
        for (TextView control : new TextView[]{retry, follow, copy, timing}) control.setTextColor(ink);
    }

    public void setTrack(MessageObject message, AudioInfo info, boolean ready, boolean lookup) {
        int fingerprint = metadataHash(message, info);
        boolean changed = !sameSource(track, message);
        boolean metadataChanged = fingerprint != metadataHash;
        boolean invalidSource = document != null && !isSpicy(document);
        if (!changed && !metadataChanged && !invalidSource && message == track && ready == fileReady
                && lookup == allowLookup && info == metadata) return;
        cancelRequest();
        stopFrame();
        stopFollowAnimation();
        if (changed) {
            stopObserving();
            active = false;
            dismissControls();
            following = FinegramPlayerConfig.INSTANCE.getLyricsFollow();
        }
        if (changed || metadataChanged || invalidSource) {
            clearDocument();
            scroll.scrollTo(0, 0);
        }
        track = message;
        metadata = info;
        metadataHash = fingerprint;
        fileReady = ready;
        allowLookup = lookup;
        needsLoad = message != null;
        if (message == null) {
            clearDocument();
            renderState(0, false);
            return;
        }
        renderState(R.string.FG_Player_LyricsMissing, true);
        refreshActivity();
        if (active && needsLoad) load();
    }

    private static int metadataHash(MessageObject message, AudioInfo info) {
        int value = 17;
        if (info != null) for (String part : new String[]{info.getTitle(), info.getArtist()}) {
            value = 31 * value + (part == null ? 0 : part.hashCode());
        }
        if (message != null) {
            value = 31 * value + Double.hashCode(message.getDuration());
            TLRPC.Document audio = message.getDocument();
            if (audio != null) for (TLRPC.DocumentAttribute attribute : audio.attributes) {
                if (attribute instanceof TLRPC.TL_documentAttributeAudio && !attribute.voice) {
                    value = 31 * value + (attribute.title == null ? 0 : attribute.title.hashCode());
                    value = 31 * value + (attribute.performer == null ? 0 : attribute.performer.hashCode());
                    break;
                }
            }
        }
        return value;
    }

    private static boolean isSpicy(LyricsDocument value) {
        return value != null && "Spicy Lyrics".equals(value.sourceName);
    }

    private void clearDocument() {
        stopFrame();
        lastFrame = Long.MIN_VALUE;
        document = null;
        timeline = null;
        focusedLine = followAnchor = -1;
        text.setDocument(null, null);
        plain.setText(null);
        attribution.setText(null);
        attribution.setVisibility(GONE);
    }

    private static boolean sameSource(MessageObject a, MessageObject b) {
        if (a == b) return true;
        return a != null && b != null && a.currentAccount == b.currentAccount && a.getId() == b.getId()
                && a.getDialogId() == b.getDialogId() && a.eventId == b.eventId
                && a.getDocument() != null && b.getDocument() != null && a.getDocument().id == b.getDocument().id;
    }

    private boolean ownSource() {
        return track != null && track.isMusic() && track.currentAccount == UserConfig.selectedAccount
                && UserConfig.getInstance(track.currentAccount).isClientActivated()
                && sameSource(track, MediaController.getInstance().getPlayingMessageObject());
    }

    private boolean protectedSource() {
        return track == null || DialogObject.isEncryptedDialog(track.getDialogId()) || track.hasProtectedContent()
                || MessagesController.getInstance(track.currentAccount).isPeerNoForwards(track.getDialogId());
    }

    private boolean mayLookup() {
        return allowLookup && FinegramPlayerConfig.INSTANCE.getLyricsLookup() && ownSource() && !protectedSource();
    }

    private boolean motion() {
        return systemMotion && SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    private void load() {
        if (!active || !ownSource()) return;
        cancelRequest();
        needsLoad = false;
        long request = generation;
        if (!mayLookup()) {
            clearDocument();
            renderState(R.string.FG_Player_LyricsMissing, true);
            return;
        }
        if (document != null && !isSpicy(document)) clearDocument();
        if (document != null && document.sync == LyricsDocument.Sync.WORD) { renderState(0, false); return; }
        MessageObject message = track;
        AudioInfo info = metadata;
        String title = null, artist = null;
        TLRPC.Document audio = message.getDocument();
        if (audio != null) for (TLRPC.DocumentAttribute attribute : audio.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeAudio && !attribute.voice) {
                title = attribute.title;
                artist = attribute.performer;
                break;
            }
        }
        final String metaTitle = info != null && !TextUtils.isEmpty(info.getTitle()) ? info.getTitle() : title;
        final String metaArtist = info != null && !TextUtils.isEmpty(info.getArtist()) ? info.getArtist() : artist;
        final String[] guessed = LyricsMatch.guess(metaTitle, metaArtist, audio == null ? null : FileLoader.getDocumentFileName(audio));
        final String searchTitle = guessed[0];
        final String searchArtist = guessed[1];
        final String album = null;
        if (TextUtils.isEmpty(searchTitle) || TextUtils.isEmpty(searchArtist)) {
            renderState(R.string.FG_Player_LyricsNoMetadata, true);
            return;
        }
        final int duration = (int) Math.round(message.getDuration());
        final MusicLyrics.Request lyricsRequest = new MusicLyrics.Request();
        lookupRequest = lyricsRequest;
        renderState(R.string.FG_Player_LyricsSearching, false);
        pending = workers.submit(() -> {
            if (request != generation || !mayLookup() || Thread.currentThread().isInterrupted()) return;
            try {
                LyricsDocument lyrics = lyricsRequest.fetchDocument(searchTitle, searchArtist, album, duration);
                boolean valid = isSpicy(lyrics) && !TextUtils.isEmpty(lyrics.text);
                deliver(request, valid ? lyrics : null, valid ? 0 : R.string.FG_Player_LyricsMissing, !valid);
            } catch (IOException | RuntimeException error) {
                if (!Thread.currentThread().isInterrupted()) deliver(request, null, R.string.FG_Player_LyricsError, true);
            }
        });
    }

    private void cancelRequest() {
        synchronized (deliveryLock) {
            generation++;
            deliveries.removeCallbacksAndMessages(null);
        }
        if (pending != null) { pending.cancel(true); pending = null; workers.purge(); }
        if (lookupRequest != null) { lookupRequest.cancel(); lookupRequest = null; }
    }

    private void deliver(long request, LyricsDocument lyrics, int label, boolean canRetry) {
        synchronized (deliveryLock) {
            if (request != generation) return;
            deliveries.post(() -> {
                if (request != generation || !active || !ownSource()) return;
                accept(lyrics);
                renderState(label, canRetry);
                refreshPlayback(true);
            });
        }
    }

    private void accept(LyricsDocument value) {
        if (!isSpicy(value) || TextUtils.isEmpty(value.text)) return;
        if (document != null && !isSpicy(document)) clearDocument();
        if (document != null && value.sync.ordinal() <= document.sync.ordinal()) return;
        document = value;
        updateAttribution(value);
        timeline = new LyricsTimeline(value, track == null ? 0 : Math.round(track.getDuration() * 1000));
        focusedLine = -1;
        if (value.sync == LyricsDocument.Sync.PLAIN) {
            plain.setText(value.text);
            plain.setTextIsSelectable(!protectedSource());
            text.setDocument(null, null);
        } else {
            plain.setText(null);
            text.setDocument(value, timeline);
        }
        renderState(0, false);
        if (active && motion()) {
            content.animate().cancel();
            content.setAlpha(.6f);
            content.animate().alpha(1).setDuration(180).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        }
    }

    private void updateAttribution(LyricsDocument value) {
        SpicyLyricsProvider.Attribution credit = MusicLyrics.getAttribution(value);
        SpannableStringBuilder label = new SpannableStringBuilder();
        if (credit != null) {
            appendAttribution(label, value, getString(R.string.FG_Player_LyricsUploader), credit.uploaderName, credit.uploaderUrl);
            appendAttribution(label, value, getString(R.string.FG_Player_LyricsMaker), credit.makerName, credit.makerUrl);
        }
        attribution.setText(label);
        attribution.setVisibility(label.length() == 0 ? GONE : VISIBLE);
    }

    private void appendAttribution(SpannableStringBuilder label, LyricsDocument value, String role, String name, String url) {
        if (TextUtils.isEmpty(name)) return;
        if (label.length() > 0) label.append('\n');
        label.append(role).append(": ");
        int start = label.length();
        label.append(BidiFormatter.getInstance().unicodeWrap(name));
        if (url != null && url.startsWith("https://")) label.setSpan(new ClickableSpan() {
            @Override public void onClick(View widget) {
                if (active && document == value && ownSource() && !protectedSource()) Browser.openUrl(getContext(), url);
            }
        }, start, label.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void renderState(int label, boolean canRetry) {
        if (document != null && !isSpicy(document)) clearDocument();
        source.setText("Spicy Lyrics");
        int message = label;
        if (track != null && protectedSource()) message = R.string.FG_Player_LyricsProtected;
        else if (track != null && (!allowLookup || !FinegramPlayerConfig.INSTANCE.getLyricsLookup())) message = R.string.FG_Player_LyricsDisabled;
        if (document == null) {
            status.setText(message == 0 ? "" : getString(message));
            status.setVisibility(message == 0 ? GONE : VISIBLE);
        } else {
            int type = document.sync == LyricsDocument.Sync.WORD ? R.string.FG_Player_LyricsWord
                    : document.sync == LyricsDocument.Sync.LINE ? R.string.FG_Player_LyricsLine : R.string.FG_Player_LyricsPlain;
            source.setText(getString(type) + " · Spicy Lyrics");
            status.setText(label == R.string.FG_Player_LyricsSearching ? getString(R.string.FG_Player_LyricsImproving)
                    : canRetry ? getString(R.string.FG_Player_LyricsKeepFallback) : "");
            status.setVisibility(TextUtils.isEmpty(status.getText()) ? GONE : VISIBLE);
        }
        source.setContentDescription(source.getText());
        boolean enabled = FinegramPlayerConfig.INSTANCE.getLyricsLookup();
        retry.setText(getString(enabled ? R.string.FG_Player_LyricsRetry : R.string.FG_Player_LyricsEnable));
        retry.setVisibility(canRetry && track != null && allowLookup && !protectedSource() ? VISIBLE : GONE);
        plain.setTextIsSelectable(document != null && document.sync == LyricsDocument.Sync.PLAIN && !protectedSource());
        plain.setVisibility(document != null && document.sync == LyricsDocument.Sync.PLAIN ? VISIBLE : GONE);
        text.setVisibility(document != null && document.sync != LyricsDocument.Sync.PLAIN ? VISIBLE : GONE);
        follow.setVisibility(document != null && document.sync != LyricsDocument.Sync.PLAIN ? VISIBLE : GONE);
        timing.setVisibility(follow.getVisibility());
        copy.setEnabled(document != null && !protectedSource());
        copy.setAlpha(copy.isEnabled() ? 1 : .45f);
        updateFollowLabel();
    }

    private void setFollowing(boolean value) {
        following = value;
        if (!value) stopFollowAnimation();
        updateFollowLabel();
    }

    private void updateFollowLabel() {
        follow.setText(getString(following ? R.string.FG_Player_LyricsFollowing : R.string.FG_Player_LyricsFollow));
        follow.setContentDescription(follow.getText());
        follow.setSelected(following);
    }

    private ValueAnimator followAnimator;

    private void stopFollowAnimation() {
        if (content == null || scroll == null) return;
        if (followAnimator != null) {
            followAnimator.cancel();
            followAnimator = null;
        }
        int actual = scroll.getScrollY() - Math.round(content.getTranslationY());
        content.animate().cancel();
        content.setTranslationY(0);
        content.setAlpha(1);
        scroll.scrollTo(0, Math.max(0, actual));
    }

    private void followCurrent(boolean animated) {
        if (!following || userDragging || focusedLine < 0 || scroll.getHeight() <= 0) return;
        int center = text.playbackAnchor(focusedLine);
        if (center < 0) return;
        int target = Math.max(0, Math.min(Math.max(0, content.getHeight() - scroll.getHeight()),
                text.getTop() + center - Math.round(scroll.getHeight() * .38f)));
        int from = scroll.getScrollY() - Math.round(content.getTranslationY());
        content.animate().cancel();
        content.setTranslationY(0);
        content.setAlpha(1);
        if (followAnimator != null) {
            followAnimator.cancel();
            followAnimator = null;
        }
        if (animated && motion() && Math.abs(target - from) > dp(2)) {
            scroll.scrollTo(0, from);
            final ValueAnimator animator = ValueAnimator.ofInt(from, target);
            animator.setDuration(380);
            animator.setInterpolator(CubicBezierInterpolator.EASE_OUT);
            animator.addUpdateListener(a -> scroll.scrollTo(0, (int) a.getAnimatedValue()));
            followAnimator = animator;
            animator.start();
        } else {
            scroll.scrollTo(0, target);
        }
    }

    private void seekTo(long target) {
        MediaController controller = MediaController.getInstance();
        if (!active || !ownSource() || !controller.isPlayingMessage(track)) return;
        long position = Math.max(0, target - offset());
        long duration = controller.getDuration();
        if (duration <= 0 || position >= duration) return;
        if (controller.seekToProgressMs(track, position)) { focusedLine = -1; seekPending = true; refreshPlayback(true); }
    }

    private int offset() { return Math.max(-10000, Math.min(10000, FinegramPlayerConfig.INSTANCE.getLyricsOffsetMs())); }

    private void copyText(String value) {
        if (!active || !ownSource() || protectedSource() || TextUtils.isEmpty(value)) return;
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.FG_Player_Lyrics), value));
    }

    private void showCopy() {
        if (document == null || protectedSource() || !ownSource()) return;
        final LyricsDocument snapshot = document;
        long progress = MediaController.getInstance().getProgressMs(track);
        long position = progress < 0 ? -1 : progress + offset();
        int activeLine = timeline == null || position < 0 ? -1 : timeline.focusAt(position);
        boolean phrase = activeLine >= 0 && timeline.isActive(activeLine, position);
        final int line = activeLine;
        String[] labels = phrase ? new String[]{getString(R.string.FG_Player_LyricsCopyAll), getString(R.string.FG_Player_LyricsCopyPhrase)}
                : new String[]{getString(R.string.FG_Player_LyricsCopyAll)};
        dismissControls();
        controlsDialog = new AlertDialog.Builder(getContext(), resources).setTitle(getString(R.string.FG_Player_LyricsCopy))
                .setItems(labels, (dialog, which) -> {
                    if (snapshot == document) copyText(which == 1 ? snapshot.lines.get(line).text : snapshot.text);
                }).create();
        controlsDialog.show();
    }

    private void showTiming() {
        if (!ownSource()) return;
        dismissControls();
        controlsDialog = new AlertDialog.Builder(getContext(), resources).setTitle(org.telegram.messenger.LocaleController.formatString(R.string.FG_Player_LyricsOffset, offset() / 1000f))
                .setItems(new String[]{getString(R.string.FG_Player_LyricsAdvance), getString(R.string.FG_Player_LyricsDelay),
                        getString(R.string.FG_Player_LyricsResetTiming)}, (dialog, which) -> {
                    if (!active || !ownSource()) return;
                    FinegramPlayerConfig.INSTANCE.setLyricsOffsetMs(which == 2 ? 0 : Math.max(-10000, Math.min(10000, offset() + (which == 0 ? 250 : -250))));
                    focusedLine = -1;
                    refreshPlayback(true);
                }).create();
        controlsDialog.show();
    }

    private void dismissControls() {
        if (controlsDialog != null) { controlsDialog.dismiss(); controlsDialog = null; }
    }

    private void settingsChanged() {
        boolean lookup = FinegramPlayerConfig.INSTANCE.getLyricsLookup();
        boolean followConfig = FinegramPlayerConfig.INSTANCE.getLyricsFollow();
        if (knownFollow != followConfig) { knownFollow = followConfig; setFollowing(followConfig); }
        if (knownLookup != lookup) {
            knownLookup = lookup;
            cancelRequest();
            needsLoad = true;
            if (active) load();
        }
        focusedLine = -1;
        refreshPlayback(true);
    }

    private void refreshActivity() {
        boolean next = isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE && ownSource();
        if (next != active) {
            active = next;
            if (active) { startObserving(); if (needsLoad) load(); }
            else {
                needsLoad |= pending != null && !pending.isDone();
                cancelRequest();
                stopFrame();
                stopFollowAnimation();
                stopObserving();
                dismissControls();
            }
        }
        if (active) refreshPlayback(true);
    }

    private void startObserving() {
        if (track == null || observedAccount >= 0) return;
        observedAccount = track.currentAccount;
        for (int event : events) NotificationCenter.getInstance(observedAccount).addObserver(this, event);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.activeAccountChanged);
        systemMotion = Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
        getContext().getContentResolver().registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, systemMotionObserver);
        settingsObserver.start();
        LiteMode.addOnPowerSaverAppliedListener(powerListener);
        getViewTreeObserver().addOnScrollChangedListener(visibilityListener);
    }

    private void stopObserving() {
        if (observedAccount < 0) return;
        for (int event : events) NotificationCenter.getInstance(observedAccount).removeObserver(this, event);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.activeAccountChanged);
        observedAccount = -1;
        getContext().getContentResolver().unregisterContentObserver(systemMotionObserver);
        motionUpdates.removeCallbacksAndMessages(null);
        settingsObserver.stop();
        LiteMode.removeOnPowerSaverAppliedListener(powerListener);
        if (getViewTreeObserver().isAlive()) getViewTreeObserver().removeOnScrollChangedListener(visibilityListener);
    }

    private void refreshPlayback() { refreshPlayback(false); }

    private void refreshPlayback(boolean immediate) {
        if (!active) return;
        if (!ownSource()) { refreshActivity(); return; }
        MediaController controller = MediaController.getInstance();
        long progress = controller.getProgressMs(track);
        long position = progress < 0 ? -1 : progress + offset();
        boolean continuous = motion() && FinegramPlayerConfig.INSTANCE.getLyricsWordFill();
        boolean play = !controller.isMessagePaused() && controller.isPlayingMessage(track)
                && progress >= 0 && controller.getDuration() > progress;
        if (play && sampledPlaying && !seekPending && position >= 0 && sampledPosition >= 0
                && position < sampledPosition && sampledPosition - position < 400) {
            position = sampledPosition;
        }
        seekPending = false;
        long now = SystemClock.elapsedRealtimeNanos();
        if (immediate || lastFrame == Long.MIN_VALUE || sampledPlaying != play || sampledContinuous != continuous
                || position < sampledPosition || now - lastFrame >= 16666666L) {
            lastFrame = now;
            sampledPlaying = play;
            sampledContinuous = continuous;
            sampledPosition = position;
            text.setFadeEnabled(motion());
            int line = text.setPosition(position, continuous);
            int anchor = following ? text.playbackAnchor(line) : -1;
            if (line != focusedLine || anchor != followAnchor) { focusedLine = line; followAnchor = anchor; followCurrent(true); }
        }
        boolean frames = play && motion() && document != null && document.sync != LyricsDocument.Sync.PLAIN
                && text.getVisibility() == VISIBLE && getGlobalVisibleRect(visibleRect)
                && (continuous && document.sync == LyricsDocument.Sync.WORD && text.hasMovingFill(position) || text.hasAnimation(position));
        if (frames && !framePosted) { framePosted = true; Choreographer.getInstance().postFrameCallback(frame); }
        else if (!frames) stopFrame();
    }

    private void onFrame(long nanos) {
        framePosted = false;
        if (!active || !ownSource() || !getGlobalVisibleRect(visibleRect)) { stopFrame(); return; }
        refreshPlayback();
    }

    private void stopFrame() {
        if (framePosted) Choreographer.getInstance().removeFrameCallback(frame);
        framePosted = false;
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.appDidLogout || id == NotificationCenter.activeAccountChanged) {
            if (!ownSource()) { setTrack(null, null, false, false); refreshActivity(); return; }
        }
        if (!ownSource()) { refreshActivity(); return; }
        if (id == NotificationCenter.messagePlayingDidSeek) {
            focusedLine = -1;
            seekPending = true;
        }
        refreshPlayback(id != NotificationCenter.messagePlayingProgressDidChanged);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); refreshActivity(); }
    @Override protected void onDetachedFromWindow() {
        active = false;
        needsLoad |= pending != null && !pending.isDone();
        cancelRequest();
        stopFrame();
        stopFollowAnimation();
        stopObserving();
        dismissControls();
        super.onDetachedFromWindow();
    }
    @Override protected void onVisibilityChanged(View changedView, int visibility) { super.onVisibilityChanged(changedView, visibility); if (source != null) refreshActivity(); }
    @Override protected void onWindowVisibilityChanged(int visibility) { super.onWindowVisibilityChanged(visibility); if (source != null) refreshActivity(); }
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) { super.onSizeChanged(w, h, oldw, oldh); focusedLine = -1; }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed || document != null && followAnchor < 0) { focusedLine = -1; refreshPlayback(true); followCurrent(false); }
    }
}
