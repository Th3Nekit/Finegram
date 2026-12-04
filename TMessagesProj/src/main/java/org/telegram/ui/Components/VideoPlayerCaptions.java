package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Color;
import android.os.Build;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Paint.Views.EditTextOutline;
import org.telegram.ui.Dictation.DictationAsr;
import org.telegram.ui.Stories.recorder.CaptionsDownloadToast;
import org.telegram.ui.Stories.recorder.StoryCaptions;

import java.io.File;
import java.util.ArrayList;


public class VideoPlayerCaptions {

    public interface Host {

        FrameLayout getContainer();
        Theme.ResourcesProvider getResourcesProvider();

        long getVideoPosition();

        float getCaptionsBottom();

        int getCaptionsViewIndex();

        void onCaptionsStateChanged();
    }

    private static final String PREF = "asr_video_captions";
    private static final float TEXT_DP = 16;


    public static boolean isWanted() {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF, false);
    }

    private static void setWanted(boolean wanted) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF, wanted).apply();
    }

    private final Host host;
    private StoryCaptions captions;
    private String video;
    private boolean active;
    private CaptionsDownloadToast toast;
    private EditTextOutline textView;
    private ArrayList<StoryCaptions.Segment> segments;
    private StoryCaptions.Segment current;
    private boolean shown;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!active || textView == null || !textView.isAttachedToWindow()) return;
            update();
            textView.postOnAnimation(this);
        }
    };

    public VideoPlayerCaptions(Host host) {
        this.host = host;
    }


    private static final int LOOKAHEAD_CHUNKS = 1;


    public void setVideo(int account, StoryCaptions.Source source) {
        if (source != null && !DictationAsr.isLocalTranscriptionAvailable(account)) source = null;
        final String key = source == null ? null : source.key();
        if (TextUtils.equals(key, video)) return;
        stop();
        if (captions != null) {
            captions.destroy();
            captions = null;
        }
        video = key;
        if (source != null) {
            final StoryCaptions[] self = new StoryCaptions[1];
            self[0] = captions = new StoryCaptions(source, 0, 0, () -> {
                if (captions != self[0]) return;

                if (isWanted() && captions.isModelReady()) start();
                host.onCaptionsStateChanged();
            });
            if (captions.isAvailable() && isWanted() && captions.isModelReady()) start();
        }
        host.onCaptionsStateChanged();
    }


    public boolean isAvailable() {
        return captions != null && captions.isAvailable();
    }


    public boolean isActive() {
        return active;
    }


    public void toggle() {
        if (!isAvailable()) return;
        if (active) {
            setWanted(false);
            stop();
        } else {
            setWanted(true);
            start();
        }
        host.onCaptionsStateChanged();
    }

    private void start() {
        if (active || captions == null || !captions.isAvailable()) return;
        active = true;
        createView();
        final StoryCaptions engine = captions;
        engine.setPosition(host::getVideoPosition);
        engine.setLookahead(LOOKAHEAD_CHUNKS);
        final TextPaint linePaint = new TextPaint(textView.getPaint());
        final float lineWidth = (host.getContainer().getWidth() > 0 ? host.getContainer().getWidth() : AndroidUtilities.displaySize.x) - dp(32) - textView.getPaddingLeft() - textView.getPaddingRight();
        engine.setLine(text -> linePaint.measureText(text, 0, text.length()), lineWidth * .96f);
        toast = new CaptionsDownloadToast(textView.getContext(), host.getContainer(), host.getResourcesProvider(), engine.languageName(), () -> {

            if (captions == engine && active) toggle();
        });
        final CaptionsDownloadToast thisToast = toast;
        engine.start(0, 0, new StoryCaptions.Listener() {
            @Override
            public void onDownload(boolean downloading, long read, long total) {
                thisToast.update(downloading, read, total);
            }

            @Override
            public void onSegments(ArrayList<StoryCaptions.Segment> list, boolean done) {
                if (captions == engine) segments = list;
            }

            @Override
            public void onFailed() {
                if (captions != engine) return;
                stop();
                host.onCaptionsStateChanged();
            }
        });
        textView.removeCallbacks(tick);
        textView.postOnAnimation(tick);
    }

    private void stop() {
        if (captions != null) captions.stop();
        if (toast != null) {
            toast.hide();
            toast = null;
        }
        active = false;
        segments = null;
        current = null;
        if (textView != null) {
            textView.removeCallbacks(tick);
            textView.animate().cancel();
            textView.setAlpha(0f);
            shown = false;
        }
    }


    public void destroy() {
        setVideoNull();
        if (textView != null) {
            AndroidUtilities.removeFromParent(textView);
            textView = null;
        }
    }

    private void setVideoNull() {
        stop();
        if (captions != null) {
            captions.destroy();
            captions = null;
        }
        video = null;
    }

    private void createView() {
        if (textView != null) {
            if (textView.getParent() == null) host.getContainer().addView(textView, host.getCaptionsViewIndex(), LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 16, 0, 16, 0));
            return;
        }

        textView = new EditTextOutline(host.getContainer().getContext()) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                return false;
            }
        };
        textView.setEnabled(false);
        textView.setFocusable(false);
        textView.setClickable(false);
        textView.setBackgroundColor(Color.TRANSPARENT);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, TEXT_DP);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setGravity(Gravity.CENTER);
        textView.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        textView.setHorizontallyScrolling(false);
        textView.setMaxLines(3);
        if (Build.VERSION.SDK_INT >= 23) textView.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        textView.setPadding(dp(7), dp(7), dp(7), dp(7));
        textView.setFrameColor(0x7f000000);
        textView.setTextColor(Color.WHITE);
        textView.setTallFrame(true);
        textView.setAlpha(0f);
        textView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.getContainer().addView(textView, host.getCaptionsViewIndex(), LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 16, 0, 16, 0));
    }


    private void update() {
        final long ms = host.getVideoPosition();
        if (captions != null) captions.isPendingAt(ms);
        StoryCaptions.Segment now = null;
        if (segments != null) {
            for (int i = 0; i < segments.size(); ++i) {
                final StoryCaptions.Segment s = segments.get(i);
                if (ms >= s.start && ms < s.end) {
                    now = s;
                    break;
                }
            }
        }
        final boolean show = now != null && !TextUtils.isEmpty(now.text);
        if (show) {
            if (now != current || !TextUtils.equals(now.text, textView.getText())) {
                current = now;
                textView.setText(now.text);
            }
            textView.setSpokenWords(now.words);
            textView.setSpokenTime(ms);
        }
        if (show != shown) {
            shown = show;
            textView.animate().cancel();
            textView.animate().alpha(show ? 1f : 0f).setDuration(show ? 120 : 180).start();
        }
        final float y = host.getCaptionsBottom() - dp(8) - textView.getHeight();
        if (textView.getTranslationY() != y) textView.setTranslationY(y);
    }
}
