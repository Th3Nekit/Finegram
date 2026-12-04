package org.telegram.ui.Stories.recorder;

import static org.telegram.messenger.LocaleController.getString;

import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.Layout;
import android.text.TextPaint;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Paint.Views.CaptionsView;
import org.telegram.ui.Components.Paint.Views.EditTextOutline;
import org.telegram.ui.Components.Paint.Views.EntityView;
import org.telegram.ui.Dictation.DictationAsr;

import java.io.File;
import java.util.ArrayList;


public class CaptionsController {


    public static final float MIN_SIZE = .3f, DEFAULT_SIZE = .5f, MAX_SIZE = 1.1f;

    public interface Host {

        FrameLayout getEditorView();

        FrameLayout getBulletinContainer();
        Theme.ResourcesProvider getResourcesProvider();

        CaptionsView createCaptionsView();

        CaptionsView findCaptionsView();
        void removeEntity(EntityView view);
        void appearAnimation(View view);

        long getVideoPosition();

        void seekVideo(long ms);

        void pauseVideo(boolean pause);

        long getTrimStart();
        long getTrimEnd();
    }

    private final Host host;
    private final StoryCaptions captions;
    private CaptionsDownloadToast downloadToast;
    private Runnable onAvailable;


    public static CaptionsController create(int account, File video, Host host) {
        if (video == null || !video.exists() || !DictationAsr.isLocalTranscriptionAvailable(account)) return null;
        return new CaptionsController(video, host);
    }

    private CaptionsController(File video, Host host) {
        this.host = host;
        captions = new StoryCaptions(video, host.getTrimStart(), host.getTrimEnd(), () -> {
            if (onAvailable != null) onAvailable.run();
        });
    }


    public void setOnAvailable(Runnable listener) {
        onAvailable = listener;
    }


    public boolean canAdd() {
        return captions.isAvailable() && host.findCaptionsView() == null;
    }


    public void attach(CaptionsView view) {
        view.setPositionProvider(host::getVideoPosition);
        view.setOnEditing(editing -> {
            host.pauseVideo(editing);
            showNavigation(editing ? view : null);
        });
        view.setOnSeek(host::seekVideo);
        view.setRangeProvider(new CaptionsView.RangeProvider() {
            @Override
            public long getStart() {
                return host.getTrimStart();
            }

            @Override
            public long getEnd() {
                return host.getTrimEnd();
            }
        });
    }


    public void add() {
        if (!canAdd()) return;
        final CaptionsView view = host.createCaptionsView();
        view.setLoading(true);

        view.setPendingProvider(captions::isPendingAt);
        host.appearAnimation(view);
        captions.stop();
        captions.setPosition(host::getVideoPosition);

        final TextPaint linePaint = new TextPaint(view.getEditText().getPaint());
        captions.setLine(text -> linePaint.measureText(text, 0, text.length()), view.getLineWidth() * .96f);
        hideBulletin();
        final CaptionsDownloadToast toast = downloadToast = new CaptionsDownloadToast(view.getContext(), host.getBulletinContainer(), host.getResourcesProvider(), captions.languageName(), () -> {
            captions.stop();
            if (view.getParent() != null) {
                host.removeEntity(view);
            }
        });
        captions.start(host.getTrimStart(), host.getTrimEnd(), new StoryCaptions.Listener() {
            @Override
            public void onDownload(boolean downloading, long read, long total) {
                toast.update(downloading, read, total);
            }

            @Override
            public void onSegments(ArrayList<StoryCaptions.Segment> segments, boolean done) {
                if (view.getParent() == null) {
                    captions.stop();
                    return;
                }
                view.setSegments(segments);
            }

            @Override
            public void onFailed() {
                hideBulletin();
                if (view.getParent() != null) {
                    host.removeEntity(view);
                }
                BulletinFactory.of(host.getBulletinContainer(), host.getResourcesProvider()).createSimpleBulletin(R.raw.error, getString(R.string.StoryCaptionsFailed)).show(true);
            }
        });
    }

    private void hideBulletin() {
        if (downloadToast != null) {
            downloadToast.hide();
            downloadToast = null;
        }
    }


    public void onDetached() {
        showNavigation(null);
        hideBulletin();
        host.pauseVideo(false);
    }


    public void destroy() {
        captions.destroy();
        hideBulletin();
    }


    private CaptionSwitcher switcher;
    private CaptionsView navigationView;
    private final float[] point = new float[2];
    private final float[] textOrigin = new float[3];
    private float switchFromWidth;
    private final Runnable navigationTick = new Runnable() {
        @Override
        public void run() {
            if (navigationView == null || switcher == null) return;
            updateNavigation();
            switcher.postOnAnimation(this);
        }
    };


    public void measure(int width, int height) {
        if (switcher != null) {
            switcher.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        }
    }

    private void showNavigation(CaptionsView view) {
        if (switcher != null) {
            switcher.finishSwitch();
            switcher.removeCallbacks(navigationTick);
        }
        navigationView = view;
        if (view == null) {
            if (switcher != null) {
                switcher.setTexts(null, null);
                switcher.setVisibility(View.GONE);
            }
            return;
        }
        if (switcher == null) {
            switcher = new CaptionSwitcher(view.getContext());
            switcher.setOnClick(this::switchCaption);
            switcher.setOnSwitchProgress(t -> {
                final CaptionsView v = navigationView;
                if (v == null) return;
                if (t >= 1f) {

                    v.getEditText().setAlpha(1f);
                    v.setSelectionWidth(-1);
                } else {


                    v.setSelectionWidth(AndroidUtilities.lerp(switchFromWidth, v.getMeasuredWidth(), t));
                }
            });
            host.getEditorView().addView(switcher, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
        switcher.setVisibility(View.VISIBLE);
        navigationTick.run();
    }


    private static void mapToWindow(View view, float[] point) {
        while (view != null) {
            view.getMatrix().mapPoints(point);
            point[0] += view.getLeft();
            point[1] += view.getTop();
            if (!(view.getParent() instanceof View)) break;
            view = (View) view.getParent();
            point[0] -= view.getScrollX();
            point[1] -= view.getScrollY();
        }
    }


    private float map(CaptionsView view, float x, float y) {
        point[0] = point[1] = 0;
        mapToWindow(switcher, point);
        final float ox = point[0], oy = point[1];
        point[0] = x;
        point[1] = y;
        mapToWindow(view, point);
        point[1] -= oy;
        return point[0] -= ox;
    }


    private static void textOrigin(CaptionsView view, float[] out) {
        final EditTextOutline editText = view.getEditText();
        final Layout layout = editText.getLayout();
        final float top = layout != null && layout.getLineCount() > 0 ? editText.getBaseline() - layout.getLineBaseline(0) : editText.getExtendedPaddingTop();
        out[0] = editText.getLeft() + editText.getCompoundPaddingLeft() - editText.getScrollX() - view.getWidth() / 2f;
        out[1] = editText.getTop() + top - view.getHeight() / 2f;
        out[2] = editText.getWidth() - editText.getCompoundPaddingLeft() - editText.getCompoundPaddingRight();
    }


    private void updateNavigation() {
        final CaptionsView view = navigationView;
        if (view == null || switcher == null) return;
        final float w = view.getWidth(), h = view.getHeight();

        float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < 4; ++i) {
            map(view, i % 2 == 0 ? 0 : w, i < 2 ? 0 : h);
            top = Math.min(top, point[1]);
            bottom = Math.max(bottom, point[1]);
        }
        final float cx = map(view, w / 2f, h / 2f), cy = point[1];
        final float rx = map(view, w, h / 2f) - cx, ry = point[1] - cy;
        final float scale = w <= 0 ? 1f : (float) Math.hypot(rx, ry) / (w / 2f);
        textOrigin(view, textOrigin);
        switcher.setCaption(
            cx, cy, top, bottom, (float) Math.toDegrees(Math.atan2(ry, rx)), scale,
            view.getEditText().getPaint(), view.getEditText().getCurrentTextColor(),
            textOrigin[0], textOrigin[1], textOrigin[2],
            view.getEditText().getLayout() != null ? view.getEditText().getLayout().getAlignment() : null
        );
        if (view.getParent() == null) {
            switcher.setTexts(null, null);
        } else {
            switcher.setTexts(view.neighbourText(-1), view.neighbourText(+1));
        }
    }


    private void switchCaption(int delta) {
        final CaptionsView view = navigationView;
        if (view == null || switcher == null || view.neighbourText(delta) == null) return;
        switcher.finishSwitch();
        final String was = view.getText().toString();
        switchFromWidth = view.getMeasuredWidth();
        final float[] wasOrigin = new float[3];
        textOrigin(view, wasOrigin);
        if (!view.editNeighbour(delta)) return;


        switcher.startSwitch(delta, was, wasOrigin[0], wasOrigin[1], wasOrigin[2], view.neighbourText(-1), view.neighbourText(+1));
        view.getEditText().setAlpha(0f);
        view.setSelectionWidth(switchFromWidth);
    }
}
