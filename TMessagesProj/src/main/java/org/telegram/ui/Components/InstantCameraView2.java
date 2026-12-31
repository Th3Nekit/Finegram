package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.messenger.utils.Choreographer60FpsContent;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Stories.recorder.FlashViews;
import org.telegram.utils.recorder.round.RoundVideoSession;
import org.telegram.utils.roundvideo.RoundVideoDualLayout;
import org.telegram.utils.roundvideo.RoundVideoShapes;
import org.telegram.utils.settings.SharedSettings;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;

public final class InstantCameraView2 extends InstantCameraViewBase {

    private static final long MINIMUM_DURATION_MS = 800L;
    private static final float ZOOM_GESTURE_EFFORT = 1.5f;
    private static final int SWITCH_PREVIEW_BITMAP_SIZE = 180;
    private static final long UI_FRAME_FALLBACK_DELAY_NS = 70_000_000L;
    private static final long CAMERA_FLIP_MINIMUM_DURATION_MS = 580L;

    private final Delegate delegate;
    private final Theme.ResourcesProvider resourcesProvider;
    private final int currentAccount = UserConfig.selectedAccount;
    private final int recordingGuid;
    private final boolean secretChat;
    private boolean plainRound;
    private final View parentView;
    private final CameraContainer cameraContainer;
    private final RoundVideoProgressView progressView;
    private final FrameLayout previewContainer;
    private final TextureView textureView;
    private final BackupImageView textureOverlayView;
    private final LinearLayout buttonsLayout;
    private final FlashViews.ImageViewInvertable switchCameraButton;
    private final FlashViews.ImageViewInvertable flashButton;
    private final ImageView muteImageView;
    private final int[] screenPosition = new int[2];
    private final Matrix previewBitmapMatrix = new Matrix();
    private final float[] previewBitmapMatrixValues = new float[9];
    private final Paint previewBitmapPaint = new Paint(
            Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
    );

    private final int[] anchorLoc = new int[2];
    private final VideoMessageGlyph flipGlyph, flashGlyph;

    private RoundVideoSession session;
    private RoundVideoSession.OutputResolution activeOutputResolution;
    private RoundVideoSession.StateInfo stateInfo;
    private RoundVideoSession.CameraCapabilities capabilities;
    private TelegramRoundVideoUpload upload;
    private VideoEditedInfo videoEditedInfo;
    private SendOptions pendingSend;
    private boolean finishRequested;
    private boolean sendDetached;
    private AnimatorSet visibilityAnimator;
    private ValueAnimator zoomResetAnimator;
    private ValueAnimator cameraFlipAnimator;
    private boolean startedNotificationSent;
    private boolean stopNotificationSent;
    private boolean muted;
    private boolean sent;
    private boolean opened;
    private int decidedSize, decidedTop;
    private boolean setVisibilityFromPause;
    private boolean drawInitialPlaceholder;
    private boolean cameraFlipInProgress;
    private boolean cameraFlipSessionReady;
    private boolean cameraFlipFirstFrameReady;
    private boolean cameraFlipAnimationCompleted;
    private long cameraFlipStartedRealtimeMs;
    private int cameraFlipGeneration;
    private Bitmap lastBitmap;
    private long lastVisibleDurationMs;
    private float panTranslationY;
    private float animationTranslationY;
    private float pinchStartDistance;
    private float zoomProgress;
    private int zoomPointerId1 = -1;
    private int zoomPointerId2 = -1;

    private boolean pinchZoomActive;
    private boolean heavyOperationsStopped;
    private float previousWindowBrightness = Float.NaN;
    private int textureViewSize;
    private long lastPreviewUiFrameRealtimeNs;
    private boolean recordingUiFallbackRegistered;
    private boolean handlingPreviewTextureInvalidate;

    private final Runnable recordingUiFallback = () -> {
        if (!isRecordingState()) return;
        long nowNs = SystemClock.elapsedRealtimeNanos();
        if (lastPreviewUiFrameRealtimeNs == 0L
                || nowNs - lastPreviewUiFrameRealtimeNs >= UI_FRAME_FALLBACK_DELAY_NS) {
            updateRecordingUiFrame();
        }
    };

    public InstantCameraView2(
            Context context,
            Delegate delegate,
            Theme.ResourcesProvider resourcesProvider,
            boolean isNewDesign
    ) {
        super(context);
        this.delegate = delegate;
        this.resourcesProvider = resourcesProvider;
        recordingGuid = delegate.getClassGuid();
        secretChat = delegate.isSecretChat();
        updatePlainRound();
        parentView = delegate.getFragmentView();
        setWillNotDraw(false);

        frontLight = new View(context);
        frontLight.setBackgroundColor(0xFFFFF9ED);
        frontLight.setAlpha(0f);
        ChatActivityEnterView.vmIslandFlashK = 0f;
        addView(frontLight, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        cameraContainer = new CameraContainer(context);
        progressView = new RoundVideoProgressView(context);
        previewContainer = new FrameLayout(context) {
            @Override
            protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                drawPipExit(canvas);
            }

            @Override
            protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
                final float[] radii = shownShapeRadii;
                if (child == textureView && child.getWidth() > 0) {
                    final boolean live = !textureShowsFile();
                    if (!live && session != null && session.isPreviewComposed()) return super.drawChild(canvas, child, drawingTime);
                    if (live && session != null && session.isShapeTurning()) return super.drawChild(canvas, child, drawingTime);
                    if (live && glCutsAll()) return super.drawChild(canvas, child, drawingTime);
                    final float w = child.getWidth(), h = child.getHeight(), l = child.getLeft(), t = child.getTop();
                    final float[] clipRadii = live ? radii : null;
                    shapeClip.rewind();
                    if (clipRadii != null) RoundVideoShapes.outline(shapeClip, clipRadii, l + w / 2f, t + h / 2f, w / 2f);
                    else shapeClip.addCircle(l + w / 2f, t + h / 2f, w / 2f, Path.Direction.CW);
                    if (live && (pipK > 0.001f || swapK > 0.001f) && pipShownR > 0f) {
                        pipClip.rewind();
                        pipClip.addCircle(l + pipShownX * w, t + (pipShownY + pipShownR * 0.06f) * h, pipShownR * 1.10f * w, Path.Direction.CW);
                        pipClip.addCircle(l + pipShownX * w, t + pipShownY * h, pipShownR * w + 1f, Path.Direction.CW);
                        shapeClip.op(pipClip, Path.Op.UNION);
                    }
                    canvas.save();
                    canvas.clipPath(shapeClip);
                    final boolean r = super.drawChild(canvas, child, drawingTime);
                    canvas.restore();
                    return r;
                }
                if (radii == null || child.getWidth() == 0 || child != textureOverlayView) {
                    return super.drawChild(canvas, child, drawingTime);
                }
                RoundVideoShapes.outline(shapeClip, radii,
                        child.getLeft() + child.getWidth() / 2f, child.getTop() + child.getHeight() / 2f, child.getWidth() / 2f);
                canvas.save();
                canvas.clipPath(shapeClip);
                final boolean r = super.drawChild(canvas, child, drawingTime);
                canvas.restore();
                return r;
            }
        };
        textureView = createTextureView(context);
        previewContainer.addView(textureView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT,
                Gravity.FILL
        ));
        Paint placeholderDimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        placeholderDimPaint.setColor(Color.argb(40, 0, 0, 0));
        textureOverlayView = new BackupImageView(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (!drawInitialPlaceholder) return;
                final float radius = shownShapeRadii != null ? 0f : Math.min(getWidth(), getHeight()) * 0.5f;
                AndroidUtilities.rectTmp.set(0, 0, getWidth(), getHeight());
                canvas.drawRoundRect(AndroidUtilities.rectTmp, radius, radius, placeholderDimPaint);
            }
        };
        textureOverlayView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View target, Outline outline) {
                if (shownShapeRadii != null) {
                    outline.setRect(0, 0, target.getWidth(), target.getHeight());
                    return;
                }
                outline.setOval(0, 0, target.getWidth(), target.getHeight());
            }
        });
        textureOverlayView.setClipToOutline(true);
        previewContainer.addView(textureOverlayView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT,
                Gravity.FILL
        ));
        zoomDial = new VideoMessageZoomDial(context);
        zoomDial.setListener(this::zoomTo);
        previewContainer.addView(zoomDial, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        progressView.addView(previewContainer, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT,
                Gravity.FILL,
                CONTAINER_INSET,
                CONTAINER_INSET,
                CONTAINER_INSET,
                CONTAINER_INSET
        ));
        progressView.setArcInset(dp(CONTAINER_INSET));
        progressView.setDayTheme(resourcesProvider == null || !resourcesProvider.isDark());
        cameraContainer.addView(progressView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT,
                Gravity.FILL
        ));
        addView(cameraContainer, new LayoutParams(
                AndroidUtilities.roundPlayingMessageSize,
                AndroidUtilities.roundPlayingMessageSize,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL
        ));
        genieView = new VideoMessageGenieView(context);
        genieView.mouthShift = () -> !Float.isNaN(closeMouthShift) ? closeMouthShift : delegate != null ? delegate.getRecordButtonSlide() : 0f;
        addView(genieView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        buttonsLayout = new LinearLayout(context) {
            @Override
            public void setAlpha(float alpha) {
                super.setAlpha(alpha);
                if (shapeIsland != null) shapeIsland.setAlpha(alpha * lockGateK);
            }
        };
        buttonsLayout.setOrientation(LinearLayout.HORIZONTAL);
        buttonsLayout.setClipChildren(false);
        buttonsLayout.setClipToPadding(false);
        addView(buttonsLayout, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT,
                ISLAND + 6,
                Gravity.LEFT | Gravity.TOP
        ));

        switchCameraButton = new FlashViews.ImageViewInvertable(context);
        switchCameraButton.setScaleType(ImageView.ScaleType.CENTER);
        switchCameraButton.setContentDescription(
                LocaleController.getString(R.string.AccDescrSwitchCamera)
        );
        switchCameraButton.setOnClickListener(view -> switchCamera());

        flashButton = new FlashViews.ImageViewInvertable(context);
        flashButton.setScaleType(ImageView.ScaleType.CENTER);
        flashButton.setOnClickListener(view -> toggleFlash());
        flashButton.setOnLongClickListener(v -> startFlashLevel());
        flashButton.setOnTouchListener((v, e) -> handleFlashLevelTouch(e));
        final int island = ISLAND + 6;
        buttonsLayout.addView(flashButton, LayoutHelper.createLinear(island, island));
        buttonsLayout.addView(switchCameraButton, LayoutHelper.createLinear(island, island, ROW_GAP - 6, 0, 0, 0));
        ScaleStateListAnimator.apply(flashButton, .08f, 1.4f);
        ScaleStateListAnimator.apply(switchCameraButton, .08f, 1.4f);
        dualIcon = new VideoMessageDualIcon();
        dualIcon.setIslandRadius(dp(ISLAND / 2f));
        if (resourcesProvider != null && resourcesProvider.isDark()) dualIcon.setColors(0xFFD0D0D0, 0xFF2C9BF0);
        dualButton = new ImageView(context) {
            @Override
            public boolean hasOverlappingRendering() {
                return isEnabled();
            }
        };
        dualButton.setScaleType(ImageView.ScaleType.CENTER);
        dualButton.setImageDrawable(dualIcon);
        dualButton.setContentDescription("Dual camera");
        setDualEnabled(false, false);
        dualButton.setOnClickListener(v -> toggleDual());
        buttonsLayout.addView(dualButton, LayoutHelper.createLinear(island, island, ROW_GAP - 6, 0, 0, 0));
        ScaleStateListAnimator.apply(dualButton, .08f, 1.4f);
        shapeIsland = new VideoMessageShapeIsland(context);
        if (resourcesProvider != null && resourcesProvider.isDark()) shapeIsland.setColors(0xFFD0D0D0, 0xFFF2F2F2);
        currentShape = MessagesController.getGlobalMainSettings().getInt("vm_last_shape", 0);
        shapeIsland.setSelected(currentShape);
        shapeIsland.setListener(new VideoMessageShapeIsland.Listener() {
            @Override
            public void onShapeSelected(int shape) {
                currentShape = shape;
                if (session != null) session.setDisplayShape(shape);
                MessagesController.getGlobalMainSettings().edit().putInt("vm_last_shape", shape).apply();
                startShapeMorph();
            }

            @Override
            public void onOpenChanged(float openWidthPx, boolean open) {
                final float shift = open ? -(openWidthPx - dp(VideoMessageShapeIsland.CLOSED_DP)) : 0f;
                buttonsLayout.animate().translationXBy(0).cancel();
                buttonsLayout.animate().translationX(rowBaseX + shift).setDuration(380)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK).start();
            }
        });
        addView(shapeIsland, LayoutHelper.createFrame(VideoMessageShapeIsland.OPEN_DP + 6, ISLAND + 6, Gravity.LEFT | Gravity.TOP));

        flipGlyph = new VideoMessageGlyph(VideoMessageGlyph.FLIP);
        flipGlyph.setFrameDriven(true);
        switchCameraButton.setImageDrawable(flipGlyph);
        flashGlyph = new VideoMessageGlyph(VideoMessageGlyph.FLASH);
        flashGlyph.setOff(true, false);
        flashButton.setImageDrawable(flashGlyph);
        updateFlashIcon();

        if (isNewDesign && resourcesProvider != null && !resourcesProvider.isDark()) {
            switchCameraButton.setInvert(0.75f);
            flashButton.setInvert(0.75f);
        }

        muteImageView = new ImageView(context);
        muteImageView.setScaleType(ImageView.ScaleType.CENTER);
        muteImageView.setImageResource(R.drawable.video_mute);
        muteImageView.setAlpha(0f);
        addView(muteImageView, LayoutHelper.createFrame(48, 48, Gravity.CENTER));

        textureView.setOnTouchListener(this::handleZoomTouch);
        super.setVisibility(INVISIBLE);
    }

    @Override
    public void setButtonsBackground(
            BlurredBackgroundDrawableViewFactory factory,
            BlurredBackgroundColorProvider colorProvider
    ) {
        final boolean dark = resourcesProvider != null && resourcesProvider.isDark();
        final BlurredBackgroundColorProvider base = colorProvider;
        colorProvider = new BlurredBackgroundColorProvider() {
            @Override public int getShadowColor() { return base.getShadowColor(); }
            @Override public int getBackgroundColor() {
                return ColorUtils.blendARGB(ChatActivityEnterView.vmIslandSurface(base.getBackgroundColor(), dark), dark ? ChatActivityEnterView.VM_FLASH_NIGHT : ChatActivityEnterView.VM_FLASH_DAY, frontLight.getAlpha());
            }
            @Override public int getStrokeColorTop() { final int c = base.getStrokeColorTop(); return Color.alpha(c) != 0 ? c : dark ? 0x1FFFFFFF : 0x4DFFFFFF; }
            @Override public int getStrokeColorBottom() { final int c = base.getStrokeColorBottom(); return Color.alpha(c) != 0 ? c : dark ? 0x12FFFFFF : 0x2EFFFFFF; }
            @Override public int getOutlineColor() { return dark ? 0x24FFFFFF : 0x17000000; }
            @Override public float getOutlineWidth() { return Math.max(1f, AndroidUtilities.dpf2(.5f)); }
        };
        shapeGlass = factory.create(shapeIsland, colorProvider);
        shapeGlass.setPadding(0);
        shapeIsland.setGlass(shapeGlass);
        for (View button : new View[]{flashButton, switchCameraButton, dualButton}) {
            BlurredBackgroundDrawable island = factory.create(button, colorProvider);
            island.setPadding(dp(3));
            island.setRadius(dp(ISLAND / 2f));
            button.setBackground(island);
        }
    }

    @Override
    public void setInternalPadding(int padding) {
        setPadding(0, 0, 0, padding);
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        buttonsLayout.setAlpha(0f);
        ChatActivityEnterView.vmCameraRow = new WeakReference<>(buttonsLayout);
        cameraContainer.setAlpha(0f);
        cameraContainer.setScaleX(setVisibilityFromPause ? 1f : 0.1f);
        cameraContainer.setScaleY(setVisibilityFromPause ? 1f : 0.1f);
        cameraContainer.setTranslationX(0f);
        muteImageView.setAlpha(0f);
        muteImageView.setScaleX(1f);
        muteImageView.setScaleY(1f);
        progressView.getPaint().setAlpha(0);
        try {
            Activity activity = (Activity) getContext();
            if (visibility == VISIBLE) {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void restoreWindow() {
        setDisplayRate(false);
        watchWindowFrames(false);
        final Activity activity = AndroidUtilities.findActivity(getContext());
        if (activity != null) {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    @Override
    public void destroy(boolean async) {
        restoreWindow();
        setRecordingUiFrameClockActive(false);
        cancelCameraFlipAnimation();
        if (zoomResetAnimator != null) zoomResetAnimator.cancel();
        if (zoomDialAnimator != null) zoomDialAnimator.cancel();
        if (session != null && isSendFinishing()) {
            sendDetached = true;
            session.release();
        } else if (session != null) {
            session.release();
            session = null;
        }
        if (upload != null && !sendDetached) {
            upload.release(!sent);
            upload = null;
        }
        setScreenFlashEnabled(false);
        MediaController.getInstance().requestRecordAudioFocus(false);
        startHeavyOperations();
    }

    @Override
    public void togglePause() {
        if (session == null || stateInfo == null) return;
        final RoundVideoSession.State state = stateInfo.getState();
        if (state == RoundVideoSession.State.RECORDING) {
            pauseForPreview();
        } else if (resumingFromPreview && (state == RoundVideoSession.State.STARTING || state == RoundVideoSession.State.RESUMING)) {
            if (session.pauseWhenRecordingStarts()) postRecordStopped(2);
        } else if (state == RoundVideoSession.State.PREVIEWING) {
            Bitmap frozen = null;
            if (textureView.isAvailable()) {
                try {
                    final int side = Math.min(textureView.getWidth(), dp(240));
                    if (side > 0) frozen = textureView.getBitmap(side, side);
                } catch (Throwable ignore) {
                }
            }
            if (!session.resumeRecording()) return;
            if (frozen != null) {
                textureOverlayView.animate().cancel();
                textureOverlayView.setImageBitmap(frozen);
                textureOverlayView.setAlpha(1f);
                resumeBridgeVisible = true;
            }
            videoEditedInfo = null;
            stopNotificationSent = false;
            resumingFromPreview = true;
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.recordResumed);
            dispatchRecordingUiFrameClockActive(true);
            dispatchRecordingUiFrame(stateInfo.getRecordedDurationMs());
        }
    }

    private boolean resumingFromPreview;
    private boolean resumeBridgeVisible;

    private void hideResumeBridge(boolean animated) {
        if (!resumeBridgeVisible) return;
        resumeBridgeVisible = false;
        textureOverlayView.animate().cancel();
        if (animated) {
            textureOverlayView.animate().alpha(0f).setStartDelay(0).setDuration(100L).setInterpolator(CubicBezierInterpolator.EASE_BOTH).start();
        } else {
            textureOverlayView.setAlpha(0f);
        }
    }

    private boolean textureShowsFile() {
        if (stateInfo == null) return false;
        final RoundVideoSession.State state = stateInfo.getState();
        return state == RoundVideoSession.State.PREVIEWING && previewFrameShown || resumingFromPreview
                && (state == RoundVideoSession.State.RESUMING || state == RoundVideoSession.State.STARTING);
    }

    private boolean previewFrameShown;
    private boolean previewFrameReported, previewTextureUpdated;

    private void onPreviewFrame(boolean reported) {
        if (previewFrameShown || stateInfo == null || stateInfo.getState() != RoundVideoSession.State.PREVIEWING) return;
        if (reported) previewFrameReported = true;
        else previewTextureUpdated = true;
        if (previewFrameReported && previewTextureUpdated) {
            previewFrameShown = true;
            previewContainer.invalidate();
        }
    }

    @Override
    public boolean isPaused() {
        return stateInfo != null && (
                stateInfo.getState() == RoundVideoSession.State.PAUSING
                        || stateInfo.getState() == RoundVideoSession.State.PREVIEWING
                        || stateInfo.getState() == RoundVideoSession.State.RESUMING
        );
    }

    private static RoundVideoSession.CameraFacing initialFacing() {
        final com.th3nekit.finegram.core.configs.FinegramCameraConfig config = com.th3nekit.finegram.core.configs.FinegramCameraConfig.INSTANCE;
        final Boolean pickedRear = config.takePendingRoundRear();
        final int start = config.getRoundStartCamera();
        if (pickedRear != null) {
            return pickedRear ? RoundVideoSession.CameraFacing.BACK : RoundVideoSession.CameraFacing.FRONT;
        } else if (start == com.th3nekit.finegram.core.configs.FinegramCameraConfig.ROUND_CAMERA_REAR) {
            return RoundVideoSession.CameraFacing.BACK;
        } else if (start == com.th3nekit.finegram.core.configs.FinegramCameraConfig.ROUND_CAMERA_FRONT) {
            return RoundVideoSession.CameraFacing.FRONT;
        }
        return SharedSettings.roundVideoLastCamera.get();
    }

    @Override
    public void showCamera(boolean fromPaused) {
        setDisplayRate(true);
        watchWindowFrames(true);
        if (session != null) {
            if (!closing) return;
            closeGen++;
            if (genieView != null) genieView.stop();
            dust = null;
            if (visibilityAnimator != null) {
                visibilityAnimator.removeAllListeners();
                visibilityAnimator.cancel();
            }
            hideCamera(true);
            if (session != null) return;
        }
        closing = false;
        decidedSize = 0;
        genieLayoutWaited = false;
        closeMouthShift = Float.NaN;
        setVisibilityFromPause = fromPaused;
        setVisibility(VISIBLE);
        progressView.getPaint().setAlpha(255);
        sent = false;
        muted = false;
        pendingSend = null;
        finishRequested = false;
        startedNotificationSent = false;
        stopNotificationSent = false;
        lastVisibleDurationMs = 0L;
        progressView.setProgress(0f);
        showInitialPlaceholder();
        updatePlainRound();
        upload = new TelegramRoundVideoUpload(currentAccount, secretChat);
        activeOutputResolution = SharedSettings.roundVideoOutputResolution.get();
        session = new RoundVideoSession.Builder(getContext(), textureView)
                .setOutputDirectory(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE))
                .setInitialFacing(initialFacing())
                .setOutputResolution(activeOutputResolution)
                .setVideoBitrate(SharedSettings.roundVideoVideoBitrate.get())
                .setCameraResolution(SharedSettings.roundVideoCameraResolution.get())
                .setFrameRate(SharedSettings.roundVideoFrameRate.get())
                .setCompositionEnabled(SharedSettings.roundVideoComposition.get())
                .setAppendOnlyOutput(secretChat)
                .setDisplayMetadataEnabled(!plainRound)
                .setListener(sessionListener)
                .setOutputListener(upload)
                .setScreenFlashController(this::setScreenFlashEnabled)
                .build();
        MediaController.getInstance().requestRecordAudioFocus(true);
        session.start();
        cameraContainer.setRotation(0f);
        cameraContainer.setTranslationZ(0f);
        cameraContainer.setTranslationX(0f);
        cameraContainer.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        resetDual();
        zoomRatioShown = 1f;
        zoomDial.setShown(false);
        zoomDial.setRatio(1f);
        if (plainRound) {
            currentShape = RoundVideoShapes.CIRCLE;
        }
        session.setDisplayShape(currentShape);
        shapeIsland.setVisibility(plainRound ? GONE : VISIBLE);
        shapeIsland.setOpen(false);
        shapeIsland.setSelected(currentShape);
        shapeIsland.animate().cancel();
        shapeIsland.setAlpha(1f);
        shapeIsland.setScaleX(1f);
        shapeIsland.setScaleY(1f);
        shapeMorphByView = false;
        shapeClipUntil = 0;
        if (currentShape != 0) {
            final float[] p = RoundVideoShapes.profile(currentShape);
            System.arraycopy(p, 0, shapeR, 0, shapeR.length);
            Arrays.fill(shapeV, 0f);
            shapeInit = true;
            session.setShapeRadii(p.clone());
            setShownShape(p.clone());
            setShapeMorphByView(shapeMorphByViewAllowed());
        } else {
            setShownShape(null);
            Arrays.fill(shapeR, 1f);
            Arrays.fill(shapeV, 0f);
            shapeInit = true;
        }
        placeRow();
        rowShown = true;
        sentHidden = false;
        for (int i = 0; i < buttonsLayout.getChildCount(); i++) {
            View child = buttonsLayout.getChildAt(i);
            child.animate().cancel();
            child.setAlpha(1f);
            child.setScaleX(1f);
            child.setScaleY(1f);
            child.setTranslationX(0f);
            child.setTranslationY(0f);
            if (child instanceof ImageView) ((ImageView) child).setImageAlpha(255);
        }
        if (!fromPaused) {
            lockGateK = 1f;
            setLockGate(false, false);
        }
        startAnimation(true, fromPaused);
    }

    @Override
    public void startAnimation(boolean open, boolean fromPaused) {
        if (!open && !fromPaused && cancelledFromPreview) {
            final int gen = closeGen;
            postDelayed(() -> {
                if (gen == closeGen) dispatchAnimationState(false, false);
            }, 260);
        } else {
            dispatchAnimationState(open, fromPaused);
        }
        if (visibilityAnimator != null) {
            visibilityAnimator.removeAllListeners();
            visibilityAnimator.cancel();
        }
        MediaController.getInstance().setRoundPipHidden(open);
        if (!fromPaused && startGenie(open)) return;
        if (open && !opened) {
            cameraContainer.setTranslationX(0f);
            animationTranslationY = fromPaused ? 0f : getMeasuredHeight() * 0.5f;
            updateTranslationY();
        }
        opened = open;
        if (parentView != null) parentView.invalidate();
        float targetTranslationX = !open
                && Math.max(getCurrentDurationMs(), lastVisibleDurationMs) > 300L
                ? dp(24) - getMeasuredWidth() * 0.5f
                : 0f;
        ValueAnimator translationYAnimator = ValueAnimator.ofFloat(
                open ? 1f : 0f,
                open ? 0f : 1f
        );
        translationYAnimator.addUpdateListener(animation -> {
            animationTranslationY = fromPaused
                    ? 0f
                    : getMeasuredHeight() * 0.5f * (float) animation.getAnimatedValue();
            updateTranslationY();
        });
        visibilityAnimator = new AnimatorSet();
        visibilityAnimator.playTogether(
                ObjectAnimator.ofFloat(buttonsLayout, View.ALPHA, open ? 1f : 0f),
                ObjectAnimator.ofFloat(cameraContainer, View.ALPHA, open ? 1f : 0f),
                ObjectAnimator.ofFloat(cameraContainer, View.SCALE_X, open ? 1f : 0.1f),
                ObjectAnimator.ofFloat(cameraContainer, View.SCALE_Y, open ? 1f : 0.1f),
                ObjectAnimator.ofFloat(cameraContainer, View.TRANSLATION_X, targetTranslationX),
                ObjectAnimator.ofFloat(muteImageView, View.ALPHA, muted && open ? 1f : 0f),
                translationYAnimator
        );
        visibilityAnimator.setDuration(180L);
        visibilityAnimator.setInterpolator(new DecelerateInterpolator());
        animateArcReveal(open);
        if (!open) {
            visibilityAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (animation == visibilityAnimator) {
                        hideCamera(true);
                        setVisibilityFromPause = false;
                        setVisibility(INVISIBLE);
                    }
                }
            });
        } else {
            setTranslationX(0f);
        }
        visibilityAnimator.start();
    }

    @Override
    public RectF getCameraRect() {
        textureView.getLocationOnScreen(screenPosition);
        return new RectF(
                screenPosition[0],
                screenPosition[1],
                screenPosition[0] + textureView.getWidth(),
                screenPosition[1] + textureView.getHeight()
        );
    }

    @Override
    public void changeVideoPreviewState(int state, float progress) {
        if (session == null || stateInfo == null
                || stateInfo.getState() != RoundVideoSession.State.PREVIEWING) {
            return;
        }
        applyExternalTrim();
        if (state == 0) {
            session.playPreview();
        } else if (state == 1) {
            session.pausePreview();
        } else if (state == 2) {
            session.seekPreview((long) (progress * stateInfo.getRecordedDurationMs()));
        }
    }

    @Override
    public void send(
            int state,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            int ttl,
            long effectId,
            long stars
    ) {
        if (session == null || stateInfo == null) return;
        if (state == 3) {
            pauseForPreview();
            return;
        }
        if (state != 1 && state != 4 || pendingSend != null) return;
        long duration = getCurrentDurationMs();
        if (duration < MINIMUM_DURATION_MS) {
            NotificationCenter.getInstance(currentAccount).postNotificationName(
                    NotificationCenter.audioRecordTooShort,
                    recordingGuid,
                    true,
                    (int) duration
            );
            cancel(false);
            return;
        }
        if (stateInfo.getState() == RoundVideoSession.State.RECORDING) {
            postRecordStopped(5);
        }
        pendingSend = new SendOptions(
                notify,
                scheduleDate,
                scheduleRepeatPeriod,
                ttl,
                effectId,
                stars
        );
        sentHidden = true;
        rowShown = false;
        zoomDial.setShown(false);
        buttonsLayout.animate().cancel();
        for (int i = 0; i < buttonsLayout.getChildCount(); i++) {
            final View child = buttonsLayout.getChildAt(i);
            child.animate().cancel();
            child.animate().alpha(0f).setStartDelay(0).setDuration(120L).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        }
        shapeIsland.setOpen(false);
        shapeIsland.animate().cancel();
        shapeIsland.animate().alpha(0f).setStartDelay(0).setDuration(120L).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        ObjectAnimator fade = ObjectAnimator.ofFloat(buttonsLayout, View.ALPHA, 0f);
        fade.setDuration(120L);
        fade.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        fade.start();
        finishPendingSend();
    }

    private boolean isSendFinishing() {
        return pendingSend != null
                && finishRequested
                && session != null
                && session.getStateInfo().getState() == RoundVideoSession.State.FINISHING;
    }

    private void finishPendingSend() {
        if (pendingSend == null || finishRequested || session == null || stateInfo == null) return;
        RoundVideoSession.State state = stateInfo.getState();
        if (state == RoundVideoSession.State.PREVIEWING) {
            applyExternalTrim();
        } else if (state != RoundVideoSession.State.RECORDING) {
            return;
        }
        finishRequested = session.finish(!muted);
    }

    @Override
    public void cancel(boolean byGesture) {
        if (isSendFinishing()) return;
        final boolean fromPreview = isPaused();
        if (session == null || !session.cancel()) return;
        closing = true;
        cancelledFromPreview = fromPreview;
        cancelledBySlide = byGesture && !fromPreview;
        closeMouthShift = cancelledBySlide ? Math.min(0f, delegate.getRecordButtonSlide()) : Float.NaN;
        pendingSend = null;
        postRecordStopped(byGesture ? 0 : 6);
        if (upload != null) upload.release(true);
        upload = null;
        MediaController.getInstance().requestRecordAudioFocus(false);
        startAnimation(false, false);
    }

    @Override
    public View getButtonsLayout() {
        return buttonsLayout;
    }

    @Override
    public View getMuteImageView() {
        return muteImageView;
    }

    @Override
    public Paint getPaint() {
        return progressView.getPaint();
    }

    @Override
    public void hideCamera(boolean async) {
        destroy(async);
        cameraContainer.setTranslationX(0f);
        animationTranslationY = 0f;
        updateTranslationY();
        cameraContainer.setImageReceiver(null);
        MediaController.getInstance().resumeByRewind();
    }

    @Override
    public TextureView getTextureView() {
        return textureView;
    }

    @Override
    public InstantCameraViewBase.InstantViewCameraContainer getCameraContainer() {
        return cameraContainer;
    }

    @Override
    public void setIsMessageTransition(boolean messageTransition) {
        cameraContainer.messageTransition = messageTransition;
    }

    @Override
    public void resetCameraFile() {
    }

    @Override
    public void onPanTranslationUpdate(float translationY) {
        panTranslationY = translationY * 0.5f;
        updateTranslationY();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN
                && event.getY() > getMeasuredHeight() - getPaddingBottom()) {
            return false;
        }
        vmAnywhereZoom(event);
        return true;
    }

    private boolean anywhereZoom, shapeCloseGesture;

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && shapeIsland.isOpen()) {
            shapeIsland.getHitRect(shapeHit);
            final float x = event.getX() - (shapeIsland.getParent() == this ? 0 : ((View) shapeIsland.getParent()).getLeft());
            final float y = event.getY() - (shapeIsland.getParent() == this ? 0 : ((View) shapeIsland.getParent()).getTop());
            if (!shapeHit.contains((int) x, (int) y)) {
                shapeIsland.setOpen(false);
                if (!hitsChild(buttonsLayout, event.getX(), event.getY())) {
                    shapeCloseGesture = true;
                    return true;
                }
            }
        }
        if (shapeCloseGesture) {
            final int am = event.getActionMasked();
            if (am == MotionEvent.ACTION_UP || am == MotionEvent.ACTION_CANCEL) shapeCloseGesture = false;
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private final Rect shapeHit = new Rect();

    private static boolean hitsChild(ViewGroup g, float x, float y) {
        if (g == null || g.getVisibility() != VISIBLE || g.getAlpha() <= 0.01f) return false;
        final float gx = x - g.getLeft() - g.getTranslationX(), gy = y - g.getTop() - g.getTranslationY();
        for (int i = 0; i < g.getChildCount(); i++) {
            final View c = g.getChildAt(i);
            if (c.getVisibility() != VISIBLE || c.getAlpha() <= 0.01f) continue;
            if (gx >= c.getLeft() + c.getTranslationX() && gx < c.getRight() + c.getTranslationX()
                    && gy >= c.getTop() + c.getTranslationY() && gy < c.getBottom() + c.getTranslationY()) return true;
        }
        return false;
    }

    private void vmAnywhereZoom(MotionEvent event) {
        final int am = event.getActionMasked();
        if (am == MotionEvent.ACTION_DOWN) {
            anywhereZoom = session != null && stateInfo != null && stateInfo.canControlCamera() && !dualOn && event.getPointerCount() == 1;
        }
        if (!anywhereZoom) return;
        if (event.getPointerCount() > 1) {
            final MotionEvent c = MotionEvent.obtain(event);
            c.setAction(MotionEvent.ACTION_CANCEL);
            zoomDial.handleTouch(c);
            c.recycle();
            anywhereZoom = false;
            return;
        }
        if (am == MotionEvent.ACTION_UP && !zoomDial.isDragging()) {
            final MotionEvent c = MotionEvent.obtain(event);
            c.setAction(MotionEvent.ACTION_CANCEL);
            zoomDial.handleTouch(c);
            c.recycle();
        } else {
            zoomDial.handleTouch(event);
        }
        if (am == MotionEvent.ACTION_UP || am == MotionEvent.ACTION_CANCEL) anywhereZoom = false;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        return super.onInterceptTouchEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        setScreenFlashEnabled(false);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) pauseForHiddenWindow();
    }

    private void pauseForHiddenWindow() {
        if (session == null || stateInfo == null) return;
        final RoundVideoSession.State state = stateInfo.getState();
        if (state == RoundVideoSession.State.RECORDING) {
            pauseForPreview();
        } else if (resumingFromPreview && (state == RoundVideoSession.State.STARTING || state == RoundVideoSession.State.RESUMING)) {
            if (session.pauseWhenRecordingStarts()) postRecordStopped(2);
        } else if (stateInfo.isPreviewPlaying()) {
            session.pausePreview();
        }
    }

    private int circleTop;

    private int measureCircle(int width, int height) {
        final int roomTop = AndroidUtilities.statusBarHeight + dp(24);
        int controlsTop = height - dp(CONTROLS_ROOM);
        int rowTop = 0, columnLeft = 0;
        final boolean anchored = delegate.getRecordControlsAnchor(anchorLoc);
        if (anchored) {
            final int lockCx = anchorLoc[0], lockCy = anchorLoc[1];
            getLocationInWindow(anchorLoc);
            controlsTop = lockCy - anchorLoc[1] - (int) (dp(ISLAND) * 1.5f) - dp(ROW_GAP);
            rowTop = lockCy - anchorLoc[1] - dp(ISLAND) / 2;
            columnLeft = lockCx - anchorLoc[0] - dp(ISLAND) / 2;
        }
        int roomBottom = controlsTop - dp(16);
        int newSize = Math.max(dp(160), Math.min(dp(370), Math.min(width - dp(32), roomBottom - roomTop)));
        int top = Math.min(Math.max(roomTop, (int) (height * 0.4f) - newSize / 2), Math.max(roomTop, roomBottom - newSize));
        if (anchored) {
            final int rowRoomBottom = rowTop - dp(16);
            final int narrowSize = Math.min(Math.min(dp(370), width - dp(32)), Math.min(2 * (columnLeft - dp(16)) - width, rowRoomBottom - roomTop));
            if (narrowSize > newSize) {
                newSize = narrowSize;
                top = roomTop + (rowRoomBottom - roomTop - newSize) / 2;
            }
        }
        circleTop = top;
        return newSize;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final boolean anchored = delegate.getRecordControlsAnchor(anchorLoc);
        int newSize = measureCircle(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
        int top = circleTop;
        if (session == null) {
            decidedSize = 0;
        } else if (decidedSize > 0) {
            newSize = decidedSize;
            top = decidedTop;
        } else if (anchored) {
            decidedSize = newSize;
            decidedTop = top;
        }
        final int inset = dp(CONTAINER_INSET);
        ((LayoutParams) cameraContainer.getLayoutParams()).topMargin = top - inset;
        ((LayoutParams) muteImageView.getLayoutParams()).gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        ((LayoutParams) muteImageView.getLayoutParams()).topMargin = top + newSize / 2 - dp(24);
        if (textureViewSize != newSize) {
            textureViewSize = newSize;
            cameraContainer.getLayoutParams().width = newSize + inset * 2;
            cameraContainer.getLayoutParams().height = newSize + inset * 2;
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        frontLight.layout(0, 0, right - left, bottom - top);
        placeRow();
        if (pendingGenieOpen) {
            pendingGenieOpen = false;
            post(() -> {
                if (!opened || getVisibility() != VISIBLE) return;
                if (!startGenie(true)) {
                    cameraContainer.setAlpha(1f);
                    cameraContainer.setScaleX(1f);
                    cameraContainer.setScaleY(1f);
                    buttonsLayout.setAlpha(1f);
                }
            });
        }
    }

    private ImageView dualButton;
    private VideoMessageDualIcon dualIcon;
    private boolean dualOn, dualSwapped;
    private int pipCorner;
    private float pipK, pipKVel;
    private float pipX = 0.71f, pipY = 0.29f, pipVX, pipVY;
    private float swapK, swapVel;
    private boolean pipDragging, pipDown;
    private float pipDownX, pipDownY, pipGrabDX, pipGrabDY;
    private long pipDownTime, pipLastTickMs;
    private VelocityTracker pipVelocity;
    private boolean pipLoopPosted;
    private static final float PIP_R = RoundVideoDualLayout.PIP_RADIUS, PIP_HIDDEN_R = RoundVideoDualLayout.PIP_HIDDEN_RADIUS,
            PIP_DIST = RoundVideoDualLayout.PIP_DISTANCE, PIP_HIDDEN_DIST = RoundVideoDualLayout.PIP_HIDDEN_DISTANCE;

    private void updateMainFacing() {
        if (session == null) return;
        final RoundVideoSession.CameraFacing active = capabilities != null ? capabilities.getActiveFacing() : null;
        session.setMainFacing(dualSwapped && active != null
                ? (active == RoundVideoSession.CameraFacing.FRONT ? RoundVideoSession.CameraFacing.BACK : RoundVideoSession.CameraFacing.FRONT)
                : null);
    }

    private void resetDual() {
        dualOn = false;
        dualSwapped = false;
        pipK = pipKVel = swapK = swapVel = 0f;
        swapStartMs = 0;
        if (pipExitSnap != null) { pipExitSnap.recycle(); pipExitSnap = null; pipExitPaint.setShader(null); }
        pipShownOn = false;
        clipMode = -1;
        pipCorner = 0;
        pipX = cornerX(0, PIP_DIST);
        pipY = cornerY(0, PIP_DIST);
        pipVX = pipVY = 0f;
        pipDragging = pipDown = false;
        if (dualIcon != null) {
            dualIcon.setActive(false);
            dualIcon.setCorner(0);
        }
        if (dualButton != null) setDualEnabled(false, false);
    }

    private static final float DUAL_DISABLED_ALPHA = 0.45f;

    private float islandAlpha(View child) {
        return child == dualButton && !dualButton.isEnabled() ? DUAL_DISABLED_ALPHA : 1f;
    }

    private void setDualEnabled(boolean enabled, boolean animated) {
        dualButton.setVisibility(plainRound || isDualRuledOut() ? GONE : VISIBLE);
        dualButton.setEnabled(enabled);
        dualButton.setClickable(enabled);
        dualButton.animate().cancel();
        final boolean shown = rowShown && lockGateK > 0f;
        final float to = (enabled ? 1f : DUAL_DISABLED_ALPHA) * (shown ? 1f : 0f), sc = shown ? 1f : 0.6f;
        if (animated) {
            dualButton.animate().alpha(to).scaleX(sc).scaleY(sc).setStartDelay(0).setDuration(220).setInterpolator(CubicBezierInterpolator.EASE_OUT).start();
        } else {
            dualButton.setAlpha(to);
            dualButton.setScaleX(sc);
            dualButton.setScaleY(sc);
        }
    }

    private void updatePlainRound() {
        plainRound = secretChat || !MessagesController.getInstance(currentAccount).config.roundVideoEffectsEnabled.get()
                && !com.th3nekit.finegram.core.configs.FinegramCameraConfig.INSTANCE.getRoundTelegramCamera();
    }

    private boolean isDualRuledOut() {
        return RoundVideoSession.isDualRuledOutByDevice(getContext()) || session != null && session.isDualRuledOut();
    }

    private void updateDualAvailability() {
        if (dualButton == null || session == null) return;
        final boolean available = !plainRound && session.isDualPipAvailable();
        if (available == dualButton.isEnabled()) {
            if (!available && dualButton.getVisibility() == VISIBLE && isDualRuledOut()) setDualEnabled(false, false);
            return;
        }
        if (!available) {
            dualOn = false;
            if (dualIcon != null) dualIcon.setActive(false);
            syncShapeCut();
            startPipLoop();
        }
        setDualEnabled(available, true);
    }

    private static float cornerX(int corner, float dist) {
        return RoundVideoDualLayout.cornerX(corner, dist);
    }

    private static float cornerY(int corner, float dist) {
        return RoundVideoDualLayout.cornerY(corner, dist);
    }

    private void toggleDual() {
        if (session == null || stateInfo == null || !stateInfo.canControlCamera()) return;
        dualOn = !dualOn;
        if (!dualOn && !dualSwapped && pipK > 0.95f && swapK < 0.001f) startPipExit();
        if (!dualOn && dualSwapped) startSwap();
        syncShapeCut();
        if (dualIcon != null) dualIcon.setActive(dualOn);
        try {
            dualButton.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        } catch (Exception ignore) {}
        startPipLoop();
    }

    private void startPipLoop() {
        pipLastTickMs = 0;
        if (pipLoopPosted) return;
        pipLoopPosted = true;
        postOnAnimation(pipTick);
    }

    private static float[] springStep(float x, float v, float t, float response, float damping, float dt) {
        final float w = (float) (2 * Math.PI / response);
        final float a = w * w * (t - x) - 2f * damping * w * v;
        v += a * dt;
        x += v * dt;
        return new float[]{x, v};
    }

    private final Runnable pipTick = new Runnable() {
        @Override
        public void run() {
            pipLoopPosted = false;
            final long now = SystemClock.uptimeMillis();
            final float dt = pipLastTickMs == 0 ? 1f / 60f : Math.min(0.033f, (now - pipLastTickMs) / 1000f);
            pipLastTickMs = now;
            boolean moving = false;
            float[] r = springStep(pipK, pipKVel, dualOn ? 1f : 0f, dualOn ? 0.24f : 0.18f, dualOn ? 0.8f : 1f, dt);
            pipK = r[0]; pipKVel = r[1];
            if (Math.abs(pipK - (dualOn ? 1f : 0f)) > 0.002f || Math.abs(pipKVel) > 0.01f) moving = true;
            else pipK = dualOn ? 1f : 0f;
            if (!pipDragging) {
                final float tx = cornerX(pipCorner, PIP_DIST), ty = cornerY(pipCorner, PIP_DIST);
                r = springStep(pipX, pipVX, tx, 0.42f, 0.86f, dt);
                pipX = r[0]; pipVX = r[1];
                r = springStep(pipY, pipVY, ty, 0.42f, 0.86f, dt);
                pipY = r[0]; pipVY = r[1];
                pipX = Math.max(PIP_MIN_X, Math.min(1f - PIP_MIN_X, pipX));
                pipY = Math.max(PIP_MIN_TOP, Math.min(1f - PIP_MIN_BOTTOM, pipY));
                if (Math.abs(pipX - tx) + Math.abs(pipY - ty) > 0.001f || Math.abs(pipVX) + Math.abs(pipVY) > 0.01f) moving = true;
                else { pipX = tx; pipY = ty; }
            }
            final float swapTarget = dualSwapped ? 1f : 0f;
            if (swapStartMs != 0) {
                final float s = Math.min(1f, (AnimationUtils.currentAnimationTimeMillis() - swapStartMs) / (float) RoundVideoDualLayout.SWAP_DURATION_MS);
                swapK = swapFrom + (swapTarget - swapFrom) * RoundVideoDualLayout.swapEase(s);
                if (s >= 1f) {
                    swapK = swapTarget;
                    swapStartMs = 0;
                } else {
                    moving = true;
                }
            } else if (swapK != swapTarget) {
                swapK = swapTarget;
            }
            pushPip();
            syncShapeCut();
            syncClipMode();
            if (moving || pipDragging) {
                pipLoopPosted = true;
                postOnAnimation(this);
            }
        }
    };

    private static final float PIP_MIN_X = PIP_R * 1.10f, PIP_MIN_TOP = PIP_R * 1.04f, PIP_MIN_BOTTOM = PIP_R * 1.16f;

    private static float rubber(float v, float lo, float hi) {
        final float m = 0.02f;
        if (v > hi - m) return hi - m + m * (float) Math.tanh((v - (hi - m)) / m);
        if (v < lo + m) return lo + m - m * (float) Math.tanh(((lo + m) - v) / m);
        return v;
    }

    private long swapStartMs;
    private float swapFrom;

    private void startSwap() {
        dualSwapped = !dualSwapped;
        updateMainFacing();
        swapFrom = swapK;
        swapStartMs = AnimationUtils.currentAnimationTimeMillis();
        if (session != null) session.setDualSwapTimeline(swapFrom, dualSwapped ? 1f : 0f, swapStartMs);
        startPipLoop();
    }

    private Bitmap pipExitSnap;
    private long pipExitStartMs;
    private float pipExitCx, pipExitCy, pipExitHalf, pipExitPx, pipExitPy, pipExitR;
    private final RectF pipExitSrc = new RectF();
    private final RectF pipExitDst = new RectF();
    private final Matrix pipExitMatrix = new Matrix();
    private final Paint pipExitPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final float PIP_EXIT_MS = 170f;

    private void startPipExit() {
        final int w = textureView.getWidth(), h = textureView.getHeight();
        if (w <= 0 || h <= 0 || !textureView.isAvailable()) return;
        try {
            final int bw = w / 2, bh = h / 2;
            final Bitmap frame = textureView.getBitmap(bw, bh);
            if (frame == null) return;
            final float half = PIP_R * 1.24f;
            final int l = Math.max(0, Math.round((pipX - half) * bw)), t = Math.max(0, Math.round((pipY - half) * bh));
            final int r = Math.min(bw, Math.round((pipX + half) * bw)), b = Math.min(bh, Math.round((pipY + half) * bh));
            if (r - l < 4 || b - t < 4) { frame.recycle(); return; }
            if (pipExitSnap != null) pipExitSnap.recycle();
            pipExitSnap = Bitmap.createBitmap(frame, l, t, r - l, b - t);
            frame.recycle();
            pipExitSrc.set(0, 0, pipExitSnap.getWidth(), pipExitSnap.getHeight());
            pipExitCx = (l + r) / 2f / bw;
            pipExitCy = (t + b) / 2f / bh;
            pipExitHalf = (r - l) / 2f / bw;
            pipExitPx = pipShownX;
            pipExitPy = pipShownY;
            pipExitR = pipShownR;
            pipExitPaint.setShader(new BitmapShader(pipExitSnap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        } catch (Throwable e) {
            pipExitSnap = null;
            return;
        }
        pipExitStartMs = AnimationUtils.currentAnimationTimeMillis();
        pipK = pipKVel = 0f;
        pushPip();
        if (previewContainer != null) previewContainer.invalidate();
    }

    private void drawPipExit(Canvas canvas) {
        final Bitmap snap = pipExitSnap;
        if (snap == null || textureView == null) return;
        final float t = Math.min(1f, (AnimationUtils.currentAnimationTimeMillis() - pipExitStartMs) / PIP_EXIT_MS);
        if (t >= 1f) {
            pipExitSnap = null;
            pipExitPaint.setShader(null);
            snap.recycle();
            return;
        }
        final float e = t * t, s = 1f - 0.4f * e;
        final float w = textureView.getWidth(), h = textureView.getHeight();
        final float cx = textureView.getLeft() + pipExitCx * w, cy = textureView.getTop() + pipExitCy * h, half = pipExitHalf * w * s;
        pipExitDst.set(cx - half, cy - half, cx + half, cy + half);
        pipExitPaint.setAlpha((int) (255 * (1f - e)));
        pipExitMatrix.setRectToRect(pipExitSrc, pipExitDst, Matrix.ScaleToFit.FILL);
        pipExitPaint.getShader().setLocalMatrix(pipExitMatrix);
        final float px = cx + (pipExitPx - pipExitCx) * w * s, py = cy + (pipExitPy - pipExitCy) * h * s;
        canvas.drawCircle(px, py, pipExitR * w * s + 0.5f, pipExitPaint);
        previewContainer.postInvalidateOnAnimation();
    }

    private void pushPip() {
        if (session == null) return;
        final float k = Math.max(0f, pipK);
        final int c = pipCorner;
        final float hx = cornerX(c, PIP_HIDDEN_DIST), hy = cornerY(c, PIP_HIDDEN_DIST);
        final float cx = hx + (pipX - hx) * k, cy = hy + (pipY - hy) * k;
        final float rad = PIP_HIDDEN_R + (PIP_R - PIP_HIDDEN_R) * k;
        final boolean out = k > 0.001f || swapK > 0.001f;
        if (out && !pipWasOut) {
            pipHandoffUntil = SystemClock.uptimeMillis() + SHAPE_GL_HANDOFF_MS;
            if (previewContainer != null) previewContainer.postInvalidateDelayed(SHAPE_GL_HANDOFF_MS + 16);
        }
        pipWasOut = out;
        session.setDualPip(out, cx, cy, rad, 1f, swapK);
        pipShownOn = k > 0.001f && (swapK < 0.001f || swapK > 0.999f);
        session.setDisplayDual(dualOn, dualSwapped);
        session.setDisplayPipCorner(pipCorner);
        session.setDisplayPipDrag(pipDragging, pipX, pipY);
        pipShownX = cx;
        pipShownY = cy;
        pipShownR = rad;
        if (previewContainer != null) previewContainer.invalidate();
    }

    private boolean pipShownOn;
    private boolean pipWasOut;
    private boolean closing;
    private int closeGen;

    private boolean glCutsAll() {
        return (pipK > 0.001f || swapK > 0.001f) && !shapeClipByView();
    }
    private final Path pipClip = new Path();
    private float pipShownX, pipShownY, pipShownR;
    private boolean shapeMorphByView;
    private long shapeClipUntil;

    private boolean shapeClipByView() {
        final long now = SystemClock.uptimeMillis();
        if (now < pipHandoffUntil && (session == null || !session.isPipCutShown())) return true;
        return shapeMorphByView || now < shapeClipUntil;
    }

    private long pipHandoffUntil;

    private boolean shapeMorphByViewAllowed() {
        return !dualOn && pipK <= 0.001f;
    }

    private void setShapeMorphByView(boolean on) {
        if (shapeMorphByView == on) return;
        shapeMorphByView = on;
        if (on) {
            if (session != null) session.setPreviewShapeByView(true);
        } else {
            shapeClipUntil = SystemClock.uptimeMillis() + SHAPE_GL_HANDOFF_MS;
            if (session != null) session.setPreviewShapeByView(false);
            if (previewContainer != null) previewContainer.postInvalidateDelayed(SHAPE_GL_HANDOFF_MS + 16);
        }
        if (previewContainer != null) previewContainer.invalidate();
    }

    private static final long SHAPE_GL_HANDOFF_MS = 150;

    private void syncShapeCut() {
        if (shapeLoopPosted) return;
        setShapeMorphByView(shownShapeRadii != null && shapeMorphByViewAllowed());
    }

    private boolean handlePipTouch(View view, MotionEvent event) {
        if (!dualOn || pipK < 0.95f || view.getWidth() == 0) {
            pipDown = false;
            return false;
        }
        final float w = view.getWidth(), h = view.getHeight();
        final float nx = event.getX() / w, ny = event.getY() / h;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                final float d = (float) Math.hypot(nx - pipX, ny - pipY);
                if (d > PIP_R * 1.25f) return false;
                pipDown = true;
                pipDragging = false;
                pipDownX = nx;
                pipDownY = ny;
                pipGrabDX = pipX - nx;
                pipGrabDY = pipY - ny;
                pipDownTime = event.getEventTime();
                if (pipVelocity != null) pipVelocity.recycle();
                pipVelocity = VelocityTracker.obtain();
                pipVelocity.addMovement(event);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!pipDown) return false;
                if (pipVelocity != null) pipVelocity.addMovement(event);
                if (!pipDragging && Math.hypot((nx - pipDownX) * w, (ny - pipDownY) * h) > dp(8)) {
                    pipDragging = true;
                    startPipLoop();
                }
                if (pipDragging) {
                    float x = nx + pipGrabDX, y = ny + pipGrabDY;
                    x = rubber(x, PIP_MIN_X, 1f - PIP_MIN_X);
                    y = rubber(y, PIP_MIN_TOP, 1f - PIP_MIN_BOTTOM);
                    pipX = x;
                    pipY = y;
                    pushPip();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!pipDown) return false;
                pipDown = false;
                if (pipVelocity != null) {
                    pipVelocity.addMovement(event);
                    pipVelocity.computeCurrentVelocity(1000);
                }
                if (pipDragging) {
                    final float vx = pipVelocity != null ? pipVelocity.getXVelocity() / w : 0f;
                    final float vy = pipVelocity != null ? pipVelocity.getYVelocity() / h : 0f;
                    final float px = pipX + vx * 0.12f, py = pipY + vy * 0.12f;
                    final boolean right = px >= 0.5f, bottom = py >= 0.5f;
                    final int corner = right ? (bottom ? 1 : 0) : (bottom ? 2 : 3);
                    final float sp = (float) Math.hypot(vx, vy), cap = 1.2f;
                    pipVX = sp > cap ? vx * cap / sp : vx;
                    pipVY = sp > cap ? vy * cap / sp : vy;
                    pipDragging = false;
                    if (corner != pipCorner) {
                        pipCorner = corner;
                        if (dualIcon != null) dualIcon.setCorner(corner);
                    }
                    try {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    } catch (Exception ignore) {}
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    startSwap();
                    try {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    } catch (Exception ignore) {}
                }
                if (pipVelocity != null) {
                    pipVelocity.recycle();
                    pipVelocity = null;
                }
                startPipLoop();
                return true;
            }
        }
        return pipDown;
    }

    private VideoMessageShapeIsland shapeIsland;
    private float rowBaseX;
    private int currentShape;
    private final float[] shapeR = new float[RoundVideoShapes.SAMPLES];
    private final float[] shapeV = new float[RoundVideoShapes.SAMPLES];
    private boolean shapeLoopPosted, shapeInit;
    private volatile float[] shownShapeRadii;
    private final Path shapeClip = new Path();

    private void setShownShape(float[] radii) {
        final boolean outlineChanged = (shownShapeRadii == null) != (radii == null);
        shownShapeRadii = radii;
        if (outlineChanged && textureOverlayView != null) textureOverlayView.invalidateOutline();
        if (previewContainer != null) previewContainer.invalidate();
        if (genieView != null) genieView.setShape(radii);
        if (progressView != null) progressView.setShapeRadii(radii);
        if (zoomDial != null) zoomDial.setShape(radii);
    }
    private long shapeLastMs;

    private void startShapeMorph() {
        if (!shapeInit) {
            Arrays.fill(shapeR, 1f);
            shapeInit = true;
        }
        shapeLastMs = 0;
        if (!shapeLoopPosted) {
            shapeLoopPosted = true;
            postOnAnimation(shapeTick);
        }
    }

    private final Runnable shapeTick = new Runnable() {
        @Override
        public void run() {
            shapeLoopPosted = false;
            if (session == null) return;
            final long now = SystemClock.uptimeMillis();
            final float dt = shapeLastMs == 0 ? 1f / 60f : Math.min(0.033f, (now - shapeLastMs) / 1000f);
            shapeLastMs = now;
            final float[] target = RoundVideoShapes.profile(currentShape);
            final float w0 = (float) (2 * Math.PI / 0.46f), z = 1f;
            boolean moving = false;
            final float[] out = new float[shapeR.length];
            for (int i = 0; i < shapeR.length; i++) {
                shapeV[i] += (w0 * w0 * (target[i] - shapeR[i]) - 2f * z * w0 * shapeV[i]) * dt;
                shapeR[i] += shapeV[i] * dt;
                if (Math.abs(target[i] - shapeR[i]) > 0.0015f || Math.abs(shapeV[i]) > 0.01f) moving = true;
                out[i] = Math.min(1f, shapeR[i]);
            }
            if (!moving) {
                System.arraycopy(target, 0, shapeR, 0, shapeR.length);
                Arrays.fill(shapeV, 0f);
                final float[] still = currentShape == RoundVideoShapes.CIRCLE ? null : target.clone();
                session.setShapeRadii(still);
                setShownShape(still);
                setShapeMorphByView(still != null && shapeMorphByViewAllowed());
                return;
            }
            setShapeMorphByView(shapeMorphByViewAllowed());
            session.setShapeRadii(out);
            setShownShape(out);
            shapeLoopPosted = true;
            postOnAnimation(this);
        }
    };

    private VideoMessageZoomDial zoomDial;
    private float zoomRatioShown = 1f;
    private ValueAnimator zoomDialAnimator;

    private void zoomTo(float ratio) {
        if (session == null || capabilities == null) return;
        final float max = Math.max(1.01f, Math.min(10f, capabilities.getMaximumZoomRatio()));
        if (zoomDialAnimator != null) zoomDialAnimator.cancel();
        if (zoomDial != null && zoomDial.isDragging()) {
            zoomRatioShown = Math.max(1f, Math.min(max, ratio));
            zoomProgress = (zoomRatioShown - 1f) / (max - 1f);
            session.setZoom(zoomProgress);
            return;
        }
        final float from = (float) Math.log(zoomRatioShown), to = (float) Math.log(Math.max(1f, Math.min(max, ratio)));
        zoomDialAnimator = ValueAnimator.ofFloat(from, to);
        zoomDialAnimator.addUpdateListener(a -> {
            zoomRatioShown = (float) Math.exp((float) a.getAnimatedValue());
            zoomProgress = (zoomRatioShown - 1f) / (max - 1f);
            session.setZoom(zoomProgress);
        });
        zoomDialAnimator.setDuration(260);
        zoomDialAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                postDelayed(InstantCameraView2.this::updateDualAvailability, 1500);
            }
        });
        zoomDialAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        zoomDialAnimator.start();
    }

    public void vmHoldZoom(float k) {
        if (session == null || capabilities == null || stateInfo == null || !stateInfo.canControlCamera()) return;
        final float max = Math.max(1.01f, Math.min(10f, capabilities.getMaximumZoomRatio()));
        if (zoomDialAnimator != null) zoomDialAnimator.cancel();
        zoomRatioShown = (float) Math.exp(k * Math.log(max));
        zoomProgress = (zoomRatioShown - 1f) / (max - 1f);
        session.setZoom(zoomProgress);
        if (!dualOn) zoomDial.holdDial(zoomRatioShown);
    }

    public float vmVideoBottomInWindow() {
        if (cameraContainer == null || cameraContainer.getHeight() == 0) return Float.NaN;
        cameraContainer.getLocationInWindow(vmTmpLoc);
        return vmTmpLoc[1] + (cameraContainer.getHeight() - dp(CONTAINER_INSET)) * cameraContainer.getScaleY();
    }

    private final int[] vmTmpLoc = new int[2];

    public void vmHoldZoomEnd() {
        zoomDial.endHoldDial();
    }

    private final VideoMessageGenieView genieView;
    private final RectF genieCircle = new RectF(), genieMouth = new RectF();
    private boolean pendingGenieOpen, genieLayoutWaited;

    private boolean laidOutForOtherRoom() {
        if (getMeasuredWidth() == 0) return false;
        final int size = measureCircle(getMeasuredWidth(), getMeasuredHeight());
        return size != textureViewSize || circleTop - dp(CONTAINER_INSET) != ((LayoutParams) cameraContainer.getLayoutParams()).topMargin;
    }
    private boolean cancelledFromPreview, cancelledBySlide;
    private float closeMouthShift = Float.NaN;
    private VideoMessageDust dust;

    private Bitmap cutToShape(Bitmap source) {
        final float[] radii = shownShapeRadii;
        if (radii == null) return source;
        final Bitmap out = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(out);
        final Path path = new Path();
        RoundVideoShapes.outline(path, radii, out.getWidth() / 2f, out.getHeight() / 2f, out.getWidth() / 2f);
        c.clipPath(path);
        c.drawBitmap(source, 0, 0, null);
        return out;
    }

    private Bitmap recentReadback;
    private long recentReadbackMs;

    private Bitmap takeRecentReadback() {
        final Bitmap b = recentReadback;
        recentReadback = null;
        if (b == null || b.isRecycled()) return null;
        if (SystemClock.uptimeMillis() - recentReadbackMs > 150) {
            b.recycle();
            return null;
        }
        return b;
    }

    private float savedRefreshRate = Float.NaN;

    private Object windowFrameListener;
    private float windowFrameCostMs;
    private static final int WINDOW_FRAMES_TO_SKIP = 8;
    private int windowFramesSeen;

    private void watchWindowFrames(boolean watch) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || watch == (windowFrameListener != null)) return;
        Activity activity = delegate.getParentActivity();
        if (activity == null) activity = AndroidUtilities.findActivity(getContext());
        if (activity == null) return;
        if (watch) {
            windowFrameCostMs = 0f;
            windowFramesSeen = 0;
            windowFrameListener = WindowFrames.watch(activity.getWindow(), this::onWindowFrame);
        } else {
            WindowFrames.unwatch(activity.getWindow(), windowFrameListener);
            windowFrameListener = null;
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.N)
    private static final class WindowFrames {
        static Object watch(Window window, Utilities.Callback<Long> onFrame) {
            final Window.OnFrameMetricsAvailableListener listener = (w, metrics, dropped) ->
                    onFrame.run(metrics.getMetric(FrameMetrics.TOTAL_DURATION));
            window.addOnFrameMetricsAvailableListener(listener, new Handler(Looper.getMainLooper()));
            return listener;
        }

        static void unwatch(Window window, Object listener) {
            window.removeOnFrameMetricsAvailableListener((Window.OnFrameMetricsAvailableListener) listener);
        }
    }

    private void onWindowFrame(Long costNs) {
        if (session == null || stateInfo == null || stateInfo.getState() != RoundVideoSession.State.RECORDING
                || cameraFlipInProgress || session.isShapeTurning() || ++windowFramesSeen <= WINDOW_FRAMES_TO_SKIP) return;
        final float costMs = costNs / 1_000_000f;
        windowFrameCostMs = windowFrameCostMs == 0f ? costMs : windowFrameCostMs + (costMs - windowFrameCostMs) * 0.1f;
        session.setWindowFrameCost((long) (windowFrameCostMs * 1_000_000f));
    }

    private void setDisplayRate(boolean camera) {
        Activity activity = delegate.getParentActivity();
        if (activity == null) activity = AndroidUtilities.findActivity(getContext());
        if (activity == null) return;
        final WindowManager.LayoutParams at = activity.getWindow().getAttributes();
        if (camera) {
            if (Float.isNaN(savedRefreshRate)) savedRefreshRate = at.preferredRefreshRate;
            if (at.preferredRefreshRate == 60f) return;
            at.preferredRefreshRate = 60f;
        } else {
            if (Float.isNaN(savedRefreshRate)) return;
            at.preferredRefreshRate = savedRefreshRate;
            savedRefreshRate = Float.NaN;
        }
        activity.getWindow().setAttributes(at);
    }

    private static Bitmap mutableCopy(Bitmap b) {
        if (b == null || b.isMutable()) return b;
        try {
            return b.copy(Bitmap.Config.ARGB_8888, true);
        } catch (Throwable e) {
            return b;
        }
    }

    private Bitmap cutOutPip(Bitmap source, Bitmap picture, RectF outRect, float px, float py, float pr) {
        if (picture == null || !picture.isMutable() || genieCircle.width() <= 0) return null;
        try {
            final float w = picture.getWidth(), h = picture.getHeight();
            final float r = pr * w * 1.03f, cx = px * w, cy = py * h;
            final int side = Math.max(2, Math.round(2 * r));
            final Bitmap snap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            final Canvas sc = new Canvas(snap);
            final Path clip = new Path();
            clip.addCircle(side / 2f, side / 2f, side / 2f, Path.Direction.CW);
            sc.clipPath(clip);
            sc.drawBitmap(source, side / 2f - cx, side / 2f - cy, null);
            final Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
            clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            new Canvas(picture).drawCircle(cx, cy, r, clear);
            final float k = genieCircle.width() / w;
            outRect.set(genieCircle.left + (cx - r) * k, genieCircle.top + (cy - r) * k, genieCircle.left + (cx + r) * k, genieCircle.top + (cy + r) * k);
            return snap;
        } catch (Throwable e) {
            return null;
        }
    }

    private boolean startGenie(boolean open) {
        if (open && (getMeasuredWidth() == 0 || textureViewSize == 0 || !genieLayoutWaited && laidOutForOtherRoom())) {
            genieLayoutWaited = true;
            pendingGenieOpen = true;
            cameraContainer.setAlpha(0f);
            buttonsLayout.setAlpha(0f);
            opened = true;
            requestLayout();
            return true;
        }
        pendingGenieOpen = false;
        if (getMeasuredWidth() == 0 || textureViewSize == 0) return false;
        final float inset = dp(CONTAINER_INSET);
        final float left = (getMeasuredWidth() - textureViewSize) / 2f;
        final float top = ((LayoutParams) cameraContainer.getLayoutParams()).topMargin + inset + panTranslationY;
        genieCircle.set(left, top, left + textureViewSize, top + textureViewSize);

        Bitmap picture = lastBitmap;
        Bitmap rawLive = null;
        if (!open) {
            try {
                Bitmap live = takeRecentReadback();
                if (live == null) live = textureView.getBitmap(Math.min(textureViewSize, dp(240)), Math.min(textureViewSize, dp(240)));
                if (live != null) picture = cutToShape(rawLive = live);
            } catch (Throwable ignore) {
            }
            final boolean bySlide = cancelledBySlide;
            cancelledBySlide = false;
            if ((cancelledFromPreview || bySlide) && picture != null && delegate.getRecordTrashAnchor(pourLoc)) {
                cancelledFromPreview = false;
                final int trashX = pourLoc[0], trashY = pourLoc[1];
                getLocationInWindow(anchorLoc);
                final RectF windowCircle = new RectF(genieCircle);
                windowCircle.offset(anchorLoc[0], anchorLoc[1]);
                if (delegate.dustRecordCircle(picture, windowCircle, null)) {
                    final RectF pipRect = new RectF();
                    final boolean file = textureShowsFile();
                    final boolean pipShown = !file && dualOn && pipK > 0.95f;
                    final Bitmap pipSnap = pipShown && rawLive != null ? cutOutPip(rawLive, picture = mutableCopy(picture), pipRect,
                            pipShownX, pipShownY, pipShownR) : null;
                    dust = new VideoMessageDust(picture, new RectF(genieCircle), trashX - anchorLoc[0], trashY - anchorLoc[1], null, bySlide ? 1.6f : 1f);
                    final int gen = closeGen;
                    genieView.startDust(dust, () -> {
                        if (gen != closeGen) return;
                        dust = null;
                        hideCamera(true);
                        setVisibilityFromPause = false;
                        setVisibility(INVISIBLE);
                    });
                    if (pipSnap != null) genieView.setDustFadeSnap(pipSnap, pipRect);
                    opened = false;
                    if (parentView != null) parentView.invalidate();
                    cameraContainer.animate().cancel();
                    cameraContainer.setAlpha(0f);
                    buttonsLayout.animate().alpha(0f).setDuration(160L).start();
                    shapeIsland.animate().alpha(0f).setStartDelay(0).setDuration(160L).start();
                    muteImageView.setAlpha(0f);
                    return true;
                }
            }
            cancelledFromPreview = false;
        }
        if (!delegate.getRecordControlsAnchor(anchorLoc)) return false;
        final int lockCx = anchorLoc[0], lockCy = anchorLoc[1];
        getLocationInWindow(anchorLoc);
        final float buttonCx = lockCx - anchorLoc[0] + dp(ChatActivityEnterView.VM_COLUMN_SHIFT);
        final float buttonCy = lockCy - anchorLoc[1] + dp(97);
        final float mouthR = dp(20);
        genieMouth.set(buttonCx - mouthR, buttonCy - mouthR, buttonCx + mouthR, buttonCy + mouthR);
        opened = open;
        if (parentView != null) parentView.invalidate();
        cameraContainer.animate().cancel();
        cameraContainer.setScaleX(1f);
        cameraContainer.setScaleY(1f);
        cameraContainer.setTranslationX(0f);
        animationTranslationY = 0f;
        updateTranslationY();
        cameraContainer.setAlpha(0f);
        final int gen = closeGen;
        genieView.start(open, picture, genieCircle, genieMouth, open && drawInitialPlaceholder ? 40 / 255f : 0f, wasOpen -> {
            if (gen != closeGen) return;
            if (wasOpen) {
                cameraContainer.setAlpha(1f);
            } else {
                hideCamera(true);
                setVisibilityFromPause = false;
                setVisibility(INVISIBLE);
            }
        });

        visibilityAnimator = new AnimatorSet();
        visibilityAnimator.playTogether(
                ObjectAnimator.ofFloat(buttonsLayout, View.ALPHA, open ? 1f : 0f),
                ObjectAnimator.ofFloat(muteImageView, View.ALPHA, muted && open ? 1f : 0f)
        );
        visibilityAnimator.setStartDelay(open ? 120L : 0L);
        visibilityAnimator.setDuration(open ? 260L : 180L);
        visibilityAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        visibilityAnimator.start();
        if (open) {
            setTranslationX(0f);
            for (int i = 0; i < buttonsLayout.getChildCount(); i++) {
                View child = buttonsLayout.getChildAt(i);
                child.setScaleX(0.7f);
                child.setScaleY(0.7f);
                child.animate().scaleX(1f).scaleY(1f)
                        .setStartDelay(120L + 50L * (buttonsLayout.getChildCount() - 1 - i))
                        .setDuration(360L).setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK).start();
            }
            resetArcFade();
            progressView.setArcReveal(0f);
            if (arcRevealAnimator != null) arcRevealAnimator.cancel();
            arcRevealAnimator = ValueAnimator.ofFloat(0f, 1f);
            arcRevealAnimator.addUpdateListener(a -> progressView.setArcReveal((float) a.getAnimatedValue()));
            arcRevealAnimator.setStartDelay(420L);
            arcRevealAnimator.setDuration(380L);
            arcRevealAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            arcRevealAnimator.start();
        }
        return true;
    }

    private ValueAnimator arcRevealAnimator, arcFadeAnimator;
    private boolean rowShown = true, sentHidden;
    private float arcFadeK = 1f;

    private void animateArcFade(boolean show) {
        if (arcFadeAnimator != null) arcFadeAnimator.cancel();
        if (arcRevealAnimator != null) arcRevealAnimator.cancel();
        arcFadeAnimator = ValueAnimator.ofFloat(arcFadeK, show ? 1f : 0f);
        arcFadeAnimator.addUpdateListener(a -> {
            arcFadeK = (float) a.getAnimatedValue();
            progressView.setArcFade(arcFadeK);
            progressView.setArcReveal(0.7f + 0.3f * arcFadeK);
        });
        arcFadeAnimator.setDuration(show ? 320L : 240L);
        arcFadeAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        arcFadeAnimator.start();
    }

    private void resetArcFade() {
        if (arcFadeAnimator != null) arcFadeAnimator.cancel();
        arcFadeK = 1f;
        progressView.setArcFade(1f);
    }

    private void animateArcReveal(boolean open) {
        if (arcRevealAnimator != null) arcRevealAnimator.cancel();
        if (!open) return;
        resetArcFade();
        progressView.setArcReveal(0f);
        arcRevealAnimator = ValueAnimator.ofFloat(0f, 1f);
        arcRevealAnimator.addUpdateListener(a -> progressView.setArcReveal((float) a.getAnimatedValue()));
        arcRevealAnimator.setStartDelay(140L);
        arcRevealAnimator.setDuration(380L);
        arcRevealAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        arcRevealAnimator.start();
    }

    private final int[] pourLoc = new int[2];

    private void updateRow(RoundVideoSession.State state) {
        final boolean show = state == RoundVideoSession.State.IDLE
                || state == RoundVideoSession.State.STARTING
                || state == RoundVideoSession.State.RECORDING;
        if (sentHidden) return;
        if (show == rowShown) return;
        rowShown = show;
        if (!show) zoomDial.setShown(false);
        animateArcFade(show);
        if (!show && lastBitmap != null && !lastBitmap.isRecycled()) {
            try {
                delegate.setRecordPlaceholderFrame(Bitmap.createScaledBitmap(lastBitmap, dp(64), dp(64), true));
            } catch (Throwable ignore) {
            }
        }
        if (!show && session != null) {
            final ArrayList<Bitmap> keyframes = session.getPreviewKeyframes(Math.max(1L, getCurrentDurationMs()));
            if (!keyframes.isEmpty()) delegate.setRecordPlaceholderKeyframes(keyframes);
        }
        final float to = show ? lockGateK : 0f;
        for (int i = 0; i < buttonsLayout.getChildCount(); i++) {
            View child = buttonsLayout.getChildAt(i);
            child.animate().cancel();
            child.setTranslationX(0f);
            child.setTranslationY(0f);
            if (child instanceof ImageView) ((ImageView) child).setImageAlpha(255);
            child.animate().alpha(to * islandAlpha(child)).scaleX(show ? 1f : 0.6f).scaleY(show ? 1f : 0.6f).setStartDelay(0)
                    .setDuration(show ? 320L : 200L).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        }
        if (shapeIsland.getVisibility() == VISIBLE) {
            shapeIsland.setOpen(false);
            shapeIsland.animate().cancel();
            shapeIsland.animate().alpha(show ? buttonsLayout.getAlpha() * lockGateK : 0f).scaleX(show ? 1f : 0.6f).scaleY(show ? 1f : 0.6f).setStartDelay(0)
                    .setDuration(show ? 320L : 200L).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        }
    }

    private float lockGateK = 1f;
    private static final Interpolator LOCK_CASCADE_CURVE = new OvershootInterpolator(1.1f);

    private void setLockGate(boolean on, boolean animated) {
        final float to = on ? 1f : 0f;
        if (lockGateK == to) return;
        lockGateK = to;
        if (!rowShown) return;
        final int n = buttonsLayout.getChildCount();
        for (int i = 0; i < n; i++) {
            View child = buttonsLayout.getChildAt(i);
            child.animate().cancel();
            if (!animated) {
                child.setAlpha(to * islandAlpha(child));
                child.setScaleX(on ? 1f : 0.6f);
                child.setScaleY(on ? 1f : 0.6f);
                continue;
            }
            if (on) {
                child.setScaleX(0.8f);
                child.setScaleY(0.8f);
            }
            child.animate().alpha(to * islandAlpha(child)).scaleX(on ? 1f : 0.6f).scaleY(on ? 1f : 0.6f)
                    .setStartDelay(on ? 72L + 22L * (n - 1 - i) : 0)
                    .setDuration(on ? 240L : 160L).setInterpolator(on ? LOCK_CASCADE_CURVE : CubicBezierInterpolator.EASE_OUT_QUINT).start();
        }
        if (shapeIsland.getVisibility() == VISIBLE) {
            shapeIsland.animate().cancel();
            if (animated) {
                shapeIsland.animate().alpha(buttonsLayout.getAlpha() * to).setStartDelay(on ? 50L : 0).setDuration(on ? 240L : 160L)
                        .setInterpolator(on ? CubicBezierInterpolator.EASE_OUT : CubicBezierInterpolator.EASE_OUT_QUINT).start();
            } else {
                shapeIsland.setAlpha(buttonsLayout.getAlpha() * to);
            }
        }
    }

    private void placeRow() {
        if (!delegate.getRecordControlsAnchor(anchorLoc)) {
            buttonsLayout.setTranslationX(dp(16) - dp(3));
            buttonsLayout.setTranslationY(getMeasuredHeight() - getPaddingBottom() - dp(ISLAND + 3 + 40));
            shapeIsland.setVisibility(GONE);
            return;
        }
        final int lockCx = anchorLoc[0], lockCy = anchorLoc[1];
        getLocationInWindow(anchorLoc);
        final int y = lockCy - anchorLoc[1] - dp(ISLAND / 2f + 3);
        final int rowLeft = dp(16);
        rowBaseX = rowLeft - dp(3);
        buttonsLayout.setTranslationX(rowBaseX + (shapeIsland.isOpen() ? -(dp(VideoMessageShapeIsland.OPEN_DP) - dp(VideoMessageShapeIsland.CLOSED_DP)) : 0));
        buttonsLayout.setTranslationY(y);
        final int lockLeft = lockCx - anchorLoc[0] - dp(ISLAND / 2f);
        int n = 0;
        for (int i = 0; i < buttonsLayout.getChildCount(); i++) {
            if (buttonsLayout.getChildAt(i).getVisibility() != GONE) n++;
        }
        final int gap = shapeIsland.getVisibility() == VISIBLE
                ? Math.max(dp(12), (lockLeft - rowLeft - (n + 1) * dp(ISLAND)) / Math.max(1, n + 1)) : dp(ROW_GAP);
        shapeIsland.setTranslationX(lockLeft - gap - shapeIsland.getLayoutParams().width + dp(3));
        shapeIsland.setTranslationY(buttonsLayout.getTranslationY());
        for (int i = 1; i < buttonsLayout.getChildCount(); i++) {
            final View child = buttonsLayout.getChildAt(i);
            final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
            if (lp.leftMargin != gap - dp(6)) {
                lp.leftMargin = gap - dp(6);
                child.setLayoutParams(lp);
            }
        }
    }

    private boolean isRecordingState() {
        return stateInfo != null
                && stateInfo.getState() == RoundVideoSession.State.RECORDING;
    }

    private void setRecordingUiFrameClockActive(boolean active) {
        if (active == recordingUiFallbackRegistered) return;
        recordingUiFallbackRegistered = active;
        lastPreviewUiFrameRealtimeNs = 0L;
        if (active) {
            Choreographer60FpsContent.getInstance().addFrameCallback(
                    recordingUiFallback,
                    30
            );
        } else {
            Choreographer60FpsContent.getInstance().removeFrameCallback(recordingUiFallback);
        }
        dispatchRecordingUiFrameClockActive(active);
    }

    private void updateRecordingUiFrame() {
        RoundVideoSession.StateInfo info = stateInfo;
        if (info == null || info.getState() != RoundVideoSession.State.RECORDING) return;
        long duration = Math.min(
                info.getMaximumDurationMs(),
                info.getRecordedDurationMs()
                        + SystemClock.elapsedRealtime()
                        - info.getRecordingStartedAtRealtimeMs()
        );
        lastVisibleDurationMs = duration;
        progressView.setProgress(duration / (float) info.getMaximumDurationMs());
        if (lockGateK < 1f && delegate.isRecordLocked()) setLockGate(true, true);
        dispatchRecordingUiFrame(duration);
    }

    private final RoundVideoSession.Listener sessionListener = new RoundVideoSession.Listener() {
        @Override
        public void onStateChanged(@NonNull RoundVideoSession.StateInfo info) {
            RoundVideoSession.State previous = stateInfo == null ? null : stateInfo.getState();
            stateInfo = info;
            if (previous == RoundVideoSession.State.RECORDING
                    && info.getState() != RoundVideoSession.State.RECORDING) {
                saveLastCameraBitmap();
                cancelCameraFlipAnimation();
            }
            lastVisibleDurationMs = Math.max(lastVisibleDurationMs, info.getRecordedDurationMs());
            if (info.getState() != RoundVideoSession.State.RESUMING && info.getState() != RoundVideoSession.State.STARTING) {
                resumingFromPreview = false;
                hideResumeBridge(info.getState() == RoundVideoSession.State.RECORDING);
            }
            if (info.getState() == RoundVideoSession.State.RECORDING) {
                stopHeavyOperations();
                hideInitialPlaceholder();
                setRecordingUiFrameClockActive(true);
                updateRecordingUiFrame();
                if (!startedNotificationSent) {
                    startedNotificationSent = true;
                    NotificationCenter.getInstance(currentAccount).postNotificationName(
                            NotificationCenter.recordStarted,
                            recordingGuid,
                            false
                    );
                }
            } else {
                setRecordingUiFrameClockActive(false);
                if (!resumingFromPreview) dispatchRecordingUiFrameClockActive(false);
                progressView.setProgress(
                        info.getRecordedDurationMs() / (float) info.getMaximumDurationMs()
                );
            }
            if (info.getState() == RoundVideoSession.State.COMPLETED
                    || info.getState() == RoundVideoSession.State.ERROR
                    || info.getState() == RoundVideoSession.State.RELEASED) {
                cancelCameraFlipAnimation();
                startHeavyOperations();
            }
            if ((previous == RoundVideoSession.State.RECORDING || previous == RoundVideoSession.State.STARTING)
                    && info.getState() == RoundVideoSession.State.PAUSING) {
                postRecordStopped(2);
            }
            updateButtons();
            updateRow(info.getState());
            if (info.getState() == RoundVideoSession.State.RECORDING) {
                updateDualAvailability();
                if (currentShape != 0 && !shapeLoopPosted) {
                    session.setShapeRadii(RoundVideoShapes.profile(currentShape).clone());
                    setShownShape(currentShape == 0 ? null : RoundVideoShapes.profile(currentShape).clone());
                }
                pipWasOut = false;
                pushPip();
            }
            if (pendingSend != null && !finishRequested) {
                AndroidUtilities.runOnUIThread(InstantCameraView2.this::finishPendingSend);
            }
            if (info.isPreviewPlaying() && getWindowVisibility() != VISIBLE) {
                AndroidUtilities.runOnUIThread(InstantCameraView2.this::pauseForHiddenWindow);
            }
        }

        @Override
        public void onCameraCapabilitiesChanged(
                @NonNull RoundVideoSession.CameraCapabilities cameraCapabilities
        ) {
            capabilities = cameraCapabilities;
            zoomDial.setMaxRatio(Math.min(10f, cameraCapabilities.getMaximumZoomRatio()));
            if (cameraCapabilities.getActiveFacing() != null) {
                SharedSettings.roundVideoLastCamera.set(cameraCapabilities.getActiveFacing());
            }
            if (isDualRuledOut()) updateDualAvailability();
            updateButtons();
        }

        @Override
        public void onCameraSwitchStarted(@NonNull RoundVideoSession.CameraFacing facing) {
            startCameraFlipAnimation(facing);
        }

        @Override
        public void onCameraSwitchCompleted(@NonNull RoundVideoSession.CameraFacing facing) {
            cameraFlipSessionReady = true;
            FileLog.d("RoundVideo camera flip session ready: facing=" + facing
                    + ", elapsedMs=" + getCameraFlipElapsedMs());
            maybeFinishCameraFlip();
        }

        @Override
        public void onLivePreviewFirstFrame() {
            hideInitialPlaceholder();
            hideResumeBridge(true);
        }

        @Override
        public void onCameraSwitchFirstFrame() {
            cameraFlipFirstFrameReady = true;
            FileLog.d("RoundVideo camera flip first frame: elapsedMs="
                    + getCameraFlipElapsedMs());
            maybeFinishCameraFlip();
        }

        @Override
        public void onPreviewReady(long durationMs, long trimStartMs, long trimEndMs) {
            previewFrameShown = previewFrameReported = previewTextureUpdated = false;
            progressView.setProgress(durationMs / 60_000f);
            muted = false;
            muteImageView.setAlpha(0f);
            if (pendingSend != null) return;
            File previewFile = session == null ? null : session.getPreviewFile();
            if (previewFile == null) return;
            videoEditedInfo = createVideoEditedInfo(previewFile, durationMs, null);
            videoEditedInfo.startTime = trimStartMs > 0 ? trimStartMs : -1;
            videoEditedInfo.endTime = trimEndMs < durationMs ? trimEndMs : -1;
            NotificationCenter.getInstance(currentAccount).postNotificationName(
                    NotificationCenter.audioDidSent,
                    recordingGuid,
                    videoEditedInfo,
                    previewFile.getAbsolutePath(),
                    session.getPreviewKeyframes(durationMs)
            );
            float duration = Math.max(1L, durationMs);
            dispatchTrimRange(trimStartMs / duration, trimEndMs / duration);
        }

        @Override
        public void onPreviewFirstFrame() {
            onPreviewFrame(true);
            hideInitialPlaceholder();
        }

        @Override
        public void onCompleted(@NonNull RoundVideoSession.Result result) {
            completeSend(result);
        }

        @Override
        public void onError(@NonNull Exception error) {
            startHeavyOperations();
            FileLog.e(error);
            if (upload != null) upload.release(true);
            upload = null;
            if (sendDetached) {
                sendDetached = false;
                session = null;
                return;
            }
            MediaController.getInstance().requestRecordAudioFocus(false);
            if (startedNotificationSent) {
                postRecordStopped(6);
            } else {
                NotificationCenter.getInstance(currentAccount).postNotificationName(
                    NotificationCenter.recordStartError,
                    recordingGuid
                );
            }
            startAnimation(false, false);
        }
    };

    private void stopHeavyOperations() {
        if (heavyOperationsStopped) return;
        heavyOperationsStopped = true;
        NotificationCenter.getGlobalInstance().postNotificationName(
                NotificationCenter.stopAllHeavyOperations,
                512
        );
    }

    private void startHeavyOperations() {
        if (!heavyOperationsStopped) return;
        heavyOperationsStopped = false;
        NotificationCenter.getGlobalInstance().postNotificationName(
                NotificationCenter.startAllHeavyOperations,
                512
        );
    }

    private void pauseForPreview() {
        if (session == null || stateInfo == null
                || stateInfo.getState() != RoundVideoSession.State.RECORDING) {
            return;
        }
        postRecordStopped(2);
        session.pauseRecording();
    }

    private void postRecordStopped(int reason) {
        if (stopNotificationSent && reason == 2) return;
        stopNotificationSent = true;
        NotificationCenter.getInstance(currentAccount).postNotificationName(
                NotificationCenter.recordStopped,
                recordingGuid,
                reason
        );
    }

    private long getCurrentDurationMs() {
        if (session == null || stateInfo == null) return 0L;
        if (stateInfo.getState() == RoundVideoSession.State.RECORDING) {
            return session.getRecordedDurationMs();
        }
        return stateInfo.getRecordedDurationMs();
    }

    private void applyExternalTrim() {
        if (session == null || stateInfo == null || videoEditedInfo == null) return;
        long duration = stateInfo.getRecordedDurationMs();
        long start = Math.max(0L, videoEditedInfo.startTime);
        long end = videoEditedInfo.endTime < 0
                ? duration
                : Math.min(duration, videoEditedInfo.endTime);
        session.setTrimRange(start, end);
    }

    private void completeSend(@NonNull RoundVideoSession.Result result) {
        SendOptions options = pendingSend;
        if (options == null) return;
        pendingSend = null;
        sent = true;
        TelegramRoundVideoUpload.UploadInfo uploadInfo = upload == null
                ? null
                : upload.getUploadInfo(result.getOutputId(), result.getFile());
        VideoEditedInfo info = createVideoEditedInfo(
                result.getFile(),
                result.getDurationMs(),
                uploadInfo
        );
        info.muted = !result.hasAudio();
        info.resultWidth = info.originalWidth = result.getFrameWidth();
        info.resultHeight = info.originalHeight = result.getFrameHeight();
        info.displayMetadata = result.getDisplayMetadata();
        MediaController.PhotoEntry entry = new MediaController.PhotoEntry(
                0,
                0,
                0,
                result.getFile().getAbsolutePath(),
                0,
                true,
                0,
                0,
                0
        );
        entry.ttl = options.ttl;
        entry.effectId = options.effectId;
        delegate.sendMedia(
                entry,
                info,
                options.notify,
                options.scheduleDate,
                options.scheduleRepeatPeriod,
                false,
                options.stars
        );
        if (upload != null) upload.release(false);
        upload = null;
        MediaController.getInstance().requestRecordAudioFocus(false);
        if (sendDetached) {
            sendDetached = false;
            session = null;
        }
    }

    private VideoEditedInfo createVideoEditedInfo(
            @NonNull File file,
            long durationMs,
            TelegramRoundVideoUpload.UploadInfo uploadInfo
    ) {
        VideoEditedInfo info = new VideoEditedInfo();
        info.startTime = -1;
        info.endTime = -1;
        info.estimatedDuration = durationMs;
        info.estimatedSize = Math.max(1L, uploadInfo == null ? file.length() : uploadInfo.size);
        info.roundVideo = true;
        info.framerate = session == null || session.getActiveFrameRate() == null
                ? RoundVideoSession.FrameRate.FPS_30.getValue()
                : session.getActiveFrameRate().getValue();
        int outputSize = activeOutputResolution == null
                ? RoundVideoSession.OutputResolution.P480.getSize()
                : activeOutputResolution.getSize();
        info.resultWidth = info.originalWidth = outputSize;
        info.resultHeight = info.originalHeight = outputSize;
        info.originalPath = file.getAbsolutePath();
        if (uploadInfo != null) {
            info.file = uploadInfo.inputFile;
            info.encryptedFile = uploadInfo.encryptedFile;
            info.key = uploadInfo.key;
            info.iv = uploadInfo.iv;
        }
        return info;
    }

    private void switchCamera() {
        if (session == null || stateInfo == null || capabilities == null
                || !stateInfo.canControlCamera() || cameraFlipInProgress) {
            return;
        }
        RoundVideoSession.CameraFacing facing =
                capabilities.getRequestedFacing() == RoundVideoSession.CameraFacing.FRONT
                        ? RoundVideoSession.CameraFacing.BACK
                        : RoundVideoSession.CameraFacing.FRONT;
        if (dualOn && pipK > 0.95f) {
            startSwap();
            flipGlyph.spin();
            return;
        }
        session.armFlip();
        if (session.setCameraFacing(facing)) {
            flipGlyph.spin();
        }
    }

    private void toggleFlash() {
        if (session == null || stateInfo == null || capabilities == null) return;
        if (session.setFlashEnabled(!stateInfo.isFlashEnabled())) {
            updateFlashIcon();
        }
    }

    private float flashTintK;
    private ValueAnimator flashTintAnimator;
    private GradientDrawable flashTint;
    private View flashLevelView;
    private boolean flashLevelActive;
    private float flashLevel = MessagesController.getGlobalMainSettings().getFloat("vm_flash_level", 1f);
    private float flashLevelStretchK, flashLevelDownY, flashLevelDownLevel;
    private int flashLevelLastTick = -1;

    private final Paint flashTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void animateFlashTint(boolean on) {
        if (flashTint == null) {
            flashTint = new GradientDrawable();
            flashTint.setShape(GradientDrawable.OVAL);
            flashTint.setColor(0xE6FFD60A);
            if (Build.VERSION.SDK_INT >= 23) flashButton.setForeground(new Drawable() {
                private final PorterDuffColorFilter boltFilter = new PorterDuffColorFilter(0xFF2A2A2A, PorterDuff.Mode.SRC_IN);
                private final Rect oldBounds = new Rect();

                @Override
                public void draw(@NonNull Canvas canvas) {
                    if (flashTintK <= 0.001f) return;
                    flashTintPaint.setColor(0xE6FFD60A);
                    final float dayLight = resourcesProvider != null && resourcesProvider.isDark() ? 0f : frontLight.getAlpha();
                    flashTintPaint.setAlpha((int) (0xE6 * flashTintK * (1f - dayLight)));
                    canvas.drawCircle(flashButton.getWidth() / 2f, flashButton.getHeight() / 2f,
                            Math.min(flashButton.getWidth(), flashButton.getHeight()) / 2f - AndroidUtilities.dpf2(3) + AndroidUtilities.dpf2(.5f), flashTintPaint);
                    final Drawable icon = flashButton.getDrawable();
                    if (icon == null) return;
                    final int iw = icon.getIntrinsicWidth(), ih = icon.getIntrinsicHeight();
                    oldBounds.set(icon.getBounds());
                    icon.setBounds((flashButton.getWidth() - iw) / 2, (flashButton.getHeight() - ih) / 2, (flashButton.getWidth() + iw) / 2, (flashButton.getHeight() + ih) / 2);
                    icon.setColorFilter(boltFilter);
                    icon.setAlpha((int) (255 * flashTintK));
                    icon.draw(canvas);
                    icon.setAlpha(255);
                    icon.setColorFilter(flashButton.getColorFilter());
                    icon.setBounds(oldBounds);
                }

                @Override public void setAlpha(int alpha) {}
                @Override public void setColorFilter(ColorFilter cf) {}
                @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
            });
        }
        if (flashTintAnimator != null) flashTintAnimator.cancel();
        flashTintAnimator = ValueAnimator.ofFloat(flashTintK, on ? 1f : 0f);
        flashTintAnimator.addUpdateListener(a -> {
            flashTintK = (float) a.getAnimatedValue();
            final int inset = dp(3);
            flashTint.setBounds(inset, inset, flashButton.getWidth() - inset, flashButton.getHeight() - inset);
            flashTint.setAlpha((int) (255 * flashTintK));
            flashButton.invalidate();
        });
        flashTintAnimator.setDuration(220);
        flashTintAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        flashTintAnimator.start();
    }

    private boolean startFlashLevel() {
        if (session == null || stateInfo == null || !stateInfo.canControlCamera() || capabilities == null
                || capabilities.getFlashType() == RoundVideoSession.FlashType.NONE) return false;
        if (!stateInfo.isFlashEnabled()) toggleFlash();
        shapeIsland.setOpen(false);
        flashLevelActive = true;
        flashLevelLastTick = Math.round(flashLevel * 10);
        try {
            flashButton.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        } catch (Exception ignore) {}
        if (flashLevelView == null) {
            flashLevelView = new View(getContext()) {
                private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final RectF r = new RectF();
                private final Path clip = new Path(), level = new Path();

                @Override
                protected void onDraw(@NonNull Canvas canvas) {
                    if (flashLevelStretchK <= 0.001f) return;
                    flashButton.getLocationInWindow(pourLoc);
                    final int bx = pourLoc[0], by = pourLoc[1];
                    getLocationInWindow(pourLoc);
                    final float cx = bx - pourLoc[0] + flashButton.getWidth() / 2f;
                    final float bottom = by - pourLoc[1] + flashButton.getHeight() - dp(3);
                    final float w = dp(ISLAND);
                    final float h = w + (dp(160) - w) * flashLevelStretchK;
                    r.set(cx - w / 2f, bottom - h, cx + w / 2f, bottom);
                    glass.setColor(0xF2F2F2F0);
                    glass.setShadowLayer(dp(8), 0, dp(2), 0x29000000);
                    canvas.drawRoundRect(r, w / 2f, w / 2f, glass);
                    clip.rewind();
                    clip.addRoundRect(r, w / 2f, w / 2f, Path.Direction.CW);
                    level.rewind();
                    level.addRect(r.left - 1, r.bottom - r.height() * flashLevel, r.right + 1, r.bottom + 1, Path.Direction.CW);
                    clip.op(level, Path.Op.INTERSECT);
                    fill.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xF5FFFFF7, 0xF5FFF2C7, Shader.TileMode.CLAMP));
                    canvas.drawPath(clip, fill);
                    final Drawable icon = flashButton.getDrawable();
                    if (icon != null) {
                        final int iw = icon.getIntrinsicWidth(), ih = icon.getIntrinsicHeight();
                        canvas.save();
                        canvas.translate(cx - iw / 2f, bottom - w / 2f - ih / 2f);
                        icon.draw(canvas);
                        canvas.restore();
                    }
                }
            };
            addView(flashLevelView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        }
        animateFlashStretch(1f);
        return true;
    }

    private ValueAnimator flashStretchAnimator;

    private void animateFlashStretch(float to) {
        if (flashStretchAnimator != null) flashStretchAnimator.cancel();
        flashStretchAnimator = ValueAnimator.ofFloat(flashLevelStretchK, to);
        flashStretchAnimator.addUpdateListener(a -> {
            flashLevelStretchK = (float) a.getAnimatedValue();
            flashButton.setAlpha(flashLevelStretchK > 0.01f ? 0f : 1f);
            if (flashLevelView != null) flashLevelView.invalidate();
        });
        flashStretchAnimator.setDuration(to > 0 ? 380 : 300);
        flashStretchAnimator.setInterpolator(to > 0 ? CubicBezierInterpolator.EASE_OUT_BACK : CubicBezierInterpolator.EASE_OUT_QUINT);
        flashStretchAnimator.start();
    }

    private boolean handleFlashLevelTouch(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            flashLevelDownY = e.getRawY();
            flashLevelDownLevel = flashLevel;
            return false;
        }
        if (!flashLevelActive) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            final float lv = Utilities.clamp(flashLevelDownLevel + (flashLevelDownY - e.getRawY()) / dp(160 - ISLAND / 2f), 1f, 0.1f);
            flashLevel = lv;
            final int tickNow = Math.round(lv * 10);
            if (tickNow != flashLevelLastTick) {
                flashLevelLastTick = tickNow;
                try {
                    flashButton.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } catch (Exception ignore) {}
            }
            applyScreenBrightness(lv);
            if (flashLevelView != null) flashLevelView.invalidate();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            flashLevelActive = false;
            MessagesController.getGlobalMainSettings().edit().putFloat("vm_flash_level", flashLevel).apply();
            animateFlashStretch(0f);
            return true;
        }
        return false;
    }

    private final View frontLight;
    private BlurredBackgroundDrawable shapeGlass;
    private ValueAnimator frontLightAnimator;

    private void frontLightTo(float alpha, float fromBrightness, float toBrightness) {
        if (frontLightAnimator != null) frontLightAnimator.cancel();
        final float a0 = frontLight.getAlpha();
        frontLightAnimator = ValueAnimator.ofFloat(0f, 1f);
        frontLightAnimator.addUpdateListener(an -> {
            final float t = (float) an.getAnimatedValue();
            frontLight.setAlpha(a0 + (alpha - a0) * t);
            progressView.setFlashK(frontLight.getAlpha());
            ChatActivityEnterView.vmIslandFlashK = frontLight.getAlpha();
            ChatActivityEnterView.vmOnFlashChanged();
            for (int i = 0; i < buttonsLayout.getChildCount(); i++) {
                final View b = buttonsLayout.getChildAt(i);
                if (b.getBackground() instanceof BlurredBackgroundDrawable) ((BlurredBackgroundDrawable) b.getBackground()).updateColors();
                b.invalidate();
            }
            if (shapeGlass != null) shapeGlass.updateColors();
            shapeIsland.invalidate();
            Activity activity = delegate.getParentActivity();
            if (activity == null) return;
            WindowManager.LayoutParams at = activity.getWindow().getAttributes();
            at.screenBrightness = toBrightness < 0 && t >= 1f ? -1f : Math.max(0.01f, fromBrightness + ((toBrightness < 0 ? fromBrightness : toBrightness) - fromBrightness) * t);
            activity.getWindow().setAttributes(at);
        });
        frontLightAnimator.setDuration(250);
        frontLightAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        frontLightAnimator.start();
    }

    private void applyScreenBrightness(float level) {
        Activity activity = delegate.getParentActivity();
        if (activity == null || Float.isNaN(previousWindowBrightness)) return;
        WindowManager.LayoutParams attributes = activity.getWindow().getAttributes();
        attributes.screenBrightness = Math.max(0.1f, level);
        activity.getWindow().setAttributes(attributes);
    }

    private void updateFlashIcon() {
        boolean enabled = stateInfo != null && stateInfo.isFlashEnabled();
        if ((flashTintK > 0.5f) != enabled) animateFlashTint(enabled);
        flashGlyph.setOff(!enabled, true);
        if (flashButton.getDrawable() != flashGlyph) flashButton.setImageDrawable(flashGlyph);
    }

    private void updateButtons() {
        boolean cameraControls = stateInfo != null
                && stateInfo.canControlCamera()
                && !cameraFlipInProgress;
        switchCameraButton.setEnabled(cameraControls);
        flashButton.setEnabled(cameraControls
                && capabilities != null
                && capabilities.getFlashType() != RoundVideoSession.FlashType.NONE);
        updateFlashIcon();
    }

    private void togglePreviewMuted() {
        if (session == null || stateInfo == null
                || stateInfo.getState() != RoundVideoSession.State.PREVIEWING) {
            return;
        }
        muted = !muted;
        session.setPreviewMuted(muted);
        if (videoEditedInfo != null) videoEditedInfo.muted = muted;
        muteImageView.animate().cancel();
        muteImageView.animate().alpha(muted ? 1f : 0f).setDuration(180L).start();
    }

    private boolean handleZoomTouch(View view, MotionEvent event) {
        if (session == null || stateInfo == null) {
            return false;
        }
        if (handlePipTouch(view, event)) {
            return true;
        }
        if (event.getPointerCount() == 1 && !pinchZoomActive && !dualOn
                && stateInfo.canControlCamera() && zoomDial.handleTouch(event)) {
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (zoomResetAnimator != null) zoomResetAnimator.cancel();
            pinchZoomActive = false;
            zoomPointerId1 = event.getPointerId(0);
            zoomPointerId2 = -1;
            if (stateInfo.getState() == RoundVideoSession.State.PREVIEWING) {
                togglePreviewMuted();
            }
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN
                && event.getPointerCount() == 2
                && stateInfo.canControlCamera()) {
            zoomPointerId1 = event.getPointerId(0);
            zoomPointerId2 = event.getPointerId(1);
            pinchStartDistance = pointerDistance(event, 0, 1);
            pinchZoomActive = pinchStartDistance > 0f;
            zoomProgress = 0f;
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE && pinchZoomActive) {
            int index1 = event.findPointerIndex(zoomPointerId1);
            int index2 = event.findPointerIndex(zoomPointerId2);
            if (index1 < 0 || index2 < 0) {
                finishZoomGesture();
                return true;
            }
            float scale = pointerDistance(event, index1, index2) / pinchStartDistance;
            float maximumZoomRatio = capabilities == null
                    ? 1f
                    : capabilities.getMaximumZoomRatio();
            float requestedZoomRatio = 1f
                    + Math.max(0f, scale - 1f) / ZOOM_GESTURE_EFFORT;
            zoomProgress = maximumZoomRatio <= 1f
                    ? 0f
                    : clamp(
                            (requestedZoomRatio - 1f) / (maximumZoomRatio - 1f),
                            0f,
                            1f
                    );
            session.setZoom(zoomProgress);
            if (!dualOn) zoomDial.holdDial(1f + zoomProgress * (Math.max(1.01f, maximumZoomRatio) - 1f));
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_POINTER_UP && pinchZoomActive) {
            int pointerId = event.getPointerId(event.getActionIndex());
            if (pointerId == zoomPointerId1 || pointerId == zoomPointerId2) {
                finishZoomGesture();
            }
            return true;
        }
        if ((event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) && pinchZoomActive) {
            finishZoomGesture();
            return true;
        }
        return true;
    }

    private static float pointerDistance(MotionEvent event, int index1, int index2) {
        return (float) Math.hypot(
                event.getX(index2) - event.getX(index1),
                event.getY(index2) - event.getY(index1)
        );
    }

    private void finishZoomGesture() {
        if (!pinchZoomActive) return;
        zoomDial.endHoldDial();
        pinchZoomActive = false;
        zoomPointerId1 = -1;
        zoomPointerId2 = -1;
        animateZoomReset();
    }

    private void animateZoomReset() {
        if (session == null) return;
        if (zoomResetAnimator != null) zoomResetAnimator.cancel();
        zoomResetAnimator = ValueAnimator.ofFloat(zoomProgress, 0f);
        zoomResetAnimator.setDuration(350L);
        zoomResetAnimator.addUpdateListener(animation -> {
            zoomProgress = (float) animation.getAnimatedValue();
            if (session != null) session.setZoom(zoomProgress);
        });
        zoomResetAnimator.start();
    }

    private void setScreenFlashEnabled(boolean enabled) {
        Activity activity = delegate.getParentActivity();
        if (activity == null) activity = AndroidUtilities.findActivity(getContext());
        if (activity == null) return;
        WindowManager.LayoutParams attributes = activity.getWindow().getAttributes();
        if (enabled) {
            if (Float.isNaN(previousWindowBrightness)) {
                previousWindowBrightness = attributes.screenBrightness;
            }
            frontLightTo(1f, attributes.screenBrightness < 0 ? 0.5f : attributes.screenBrightness, Math.max(0.1f, flashLevel));
        } else if (!Float.isNaN(previousWindowBrightness)) {
            final float back = previousWindowBrightness;
            previousWindowBrightness = Float.NaN;
            frontLightTo(0f, attributes.screenBrightness, back);
        }
    }

    private void updateTranslationY() {
        cameraContainer.setTranslationY(animationTranslationY + panTranslationY);
    }

    private void showInitialPlaceholder() {
        if (drawInitialPlaceholder) return;
        if (lastBitmap == null) {
            try {
                File file = new File(ApplicationLoader.getFilesDirFixed(), "icthumb.jpg");
                lastBitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            } catch (Throwable ignore) {
            }
        }
        if (lastBitmap != null) {
            textureOverlayView.setImageBitmap(lastBitmap);
        } else {
            textureOverlayView.setImageResource(R.drawable.icplaceholder);
        }
        drawInitialPlaceholder = true;
        textureOverlayView.animate().cancel();
        textureOverlayView.setAlpha(1f);
        textureOverlayView.invalidate();
    }

    private void hideInitialPlaceholder() {
        if (!drawInitialPlaceholder) return;
        drawInitialPlaceholder = false;
        textureOverlayView.invalidate();
        textureOverlayView.animate().cancel();
        textureOverlayView.animate()
                .alpha(0f)
                .setDuration(110L)
                .setInterpolator(CubicBezierInterpolator.EASE_BOTH)
                .start();
    }

    private void startCameraFlipAnimation(
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        cameraFlipGeneration++;
        if (cameraFlipAnimator != null) {
            cameraFlipAnimator.removeAllListeners();
            cameraFlipAnimator.cancel();
            cameraFlipAnimator = null;
        }
        cameraFlipInProgress = true;
        cameraFlipSessionReady = false;
        cameraFlipFirstFrameReady = false;
        cameraFlipAnimationCompleted = false;
        cameraFlipStartedRealtimeMs = SystemClock.elapsedRealtime();
        int generation = cameraFlipGeneration;
        cameraFlipAnimator = ValueAnimator.ofFloat(0f, 1f);
        cameraFlipAnimator.setDuration(CAMERA_FLIP_MINIMUM_DURATION_MS);
        cameraFlipAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (generation != cameraFlipGeneration) return;
                cameraFlipAnimationCompleted = true;
                cameraFlipAnimator = null;
                FileLog.d("RoundVideo camera flip visual animation completed: elapsedMs="
                        + getCameraFlipElapsedMs());
                maybeFinishCameraFlip();
            }
        });
        cameraFlipAnimator.start();
        FileLog.d("RoundVideo camera flip started: facing=" + facing
                + ", minimumDurationMs=" + CAMERA_FLIP_MINIMUM_DURATION_MS);
        updateButtons();
    }

    private void maybeFinishCameraFlip() {
        if (!cameraFlipInProgress
                || !cameraFlipAnimationCompleted
                || !cameraFlipSessionReady
                || !cameraFlipFirstFrameReady) {
            return;
        }
        cameraFlipInProgress = false;
        FileLog.d("RoundVideo camera flip completed: elapsedMs="
                + getCameraFlipElapsedMs());
        updateButtons();
    }

    private void cancelCameraFlipAnimation() {
        if (!cameraFlipInProgress && cameraFlipAnimator == null) return;
        cameraFlipGeneration++;
        if (cameraFlipAnimator != null) {
            cameraFlipAnimator.removeAllListeners();
            cameraFlipAnimator.cancel();
            cameraFlipAnimator = null;
        }
        cameraFlipInProgress = false;
        cameraFlipSessionReady = false;
        cameraFlipFirstFrameReady = false;
        cameraFlipAnimationCompleted = false;
    }

    private long getCameraFlipElapsedMs() {
        return cameraFlipStartedRealtimeMs == 0L
                ? 0L
                : Math.max(0L, SystemClock.elapsedRealtime() - cameraFlipStartedRealtimeMs);
    }

    private void saveLastCameraBitmap() {
        if (!textureView.isAvailable()) return;
        Bitmap bitmap;
        if (textureViewSize > 0) {
            final int side = Math.min(textureViewSize, dp(240));
            final Bitmap raw = textureView.getBitmap(side, side);
            if (raw == null) return;
            if (recentReadback != null && !recentReadback.isRecycled()) recentReadback.recycle();
            recentReadback = raw;
            recentReadbackMs = SystemClock.uptimeMillis();
            bitmap = Bitmap.createScaledBitmap(raw, SWITCH_PREVIEW_BITMAP_SIZE, SWITCH_PREVIEW_BITMAP_SIZE, true);
        } else {
            bitmap = textureView.getBitmap(
                    SWITCH_PREVIEW_BITMAP_SIZE,
                    SWITCH_PREVIEW_BITMAP_SIZE
            );
        }
        if (bitmap == null) return;
        try {
            if (bitmap.getWidth() == 0
                    || bitmap.getHeight() == 0
                    || bitmap.getPixel(bitmap.getWidth() / 2, bitmap.getHeight() / 2) == 0) {
                return;
            }
            bitmap = applyPreviewBitmapTransform(bitmap);
            final Bitmap filled = fillAroundShape(bitmap);
            if (filled != bitmap) {
                bitmap.recycle();
                bitmap = filled;
            }
            Utilities.stackBlurBitmap(bitmap, 15);
            Bitmap previous = lastBitmap;
            lastBitmap = bitmap;
            if (previous != null && previous != bitmap && !previous.isRecycled()) {
                previous.recycle();
            }
            final Bitmap copy = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (copy != null) Utilities.globalQueue.postRunnable(() -> {
                try (FileOutputStream stream = new FileOutputStream(
                        new File(ApplicationLoader.getFilesDirFixed(), "icthumb.jpg")
                )) {
                    copy.compress(Bitmap.CompressFormat.JPEG, 87, stream);
                } catch (Throwable ignore) {
                } finally {
                    copy.recycle();
                }
            });
        } finally {
            if (bitmap != lastBitmap) bitmap.recycle();
        }
    }

    private Bitmap fillAroundShape(@NonNull Bitmap source) {
        final int w = source.getWidth(), h = source.getHeight();
        final Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(out);
        final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawColor(Color.BLACK);
        c.save();
        c.scale(1.4f, 1.4f, w / 2f, h / 2f);
        c.drawBitmap(source, 0, 0, p);
        c.restore();
        c.drawBitmap(source, 0, 0, p);
        return out;
    }

    private Bitmap applyPreviewBitmapTransform(@NonNull Bitmap source) {
        if (textureView.getWidth() <= 0 || textureView.getHeight() <= 0) return source;
        textureView.getTransform(previewBitmapMatrix);
        if (previewBitmapMatrix.isIdentity()) return source;

        previewBitmapMatrix.getValues(previewBitmapMatrixValues);
        float scaleX = source.getWidth() / (float) textureView.getWidth();
        float scaleY = source.getHeight() / (float) textureView.getHeight();
        previewBitmapMatrixValues[Matrix.MSKEW_X] *= scaleX / scaleY;
        previewBitmapMatrixValues[Matrix.MTRANS_X] *= scaleX;
        previewBitmapMatrixValues[Matrix.MSKEW_Y] *= scaleY / scaleX;
        previewBitmapMatrixValues[Matrix.MTRANS_Y] *= scaleY;
        previewBitmapMatrixValues[Matrix.MPERSP_0] /= scaleX;
        previewBitmapMatrixValues[Matrix.MPERSP_1] /= scaleY;
        previewBitmapMatrix.setValues(previewBitmapMatrixValues);

        Bitmap transformed = Bitmap.createBitmap(
                source.getWidth(),
                source.getHeight(),
                Bitmap.Config.ARGB_8888
        );
        Canvas canvas = new Canvas(transformed);
        canvas.drawBitmap(source, previewBitmapMatrix, previewBitmapPaint);
        source.recycle();
        return transformed;
    }

    private TextureView createTextureView(Context context) {
        TextureView view = new TextureView(context) {
            @Override
            public void invalidate() {
                onPreviewTextureInvalidated();
                super.invalidate();
            }
        };
        view.setOpaque(false);
        view.setClickable(true);
        view.setCameraDistance(dp(8000));
        return view;
    }

    private int clipMode = -1;

    private void syncClipMode() {
        if (previewContainer == null) return;
        final int mode = (session != null && session.isShapeTurning() ? 1 : 0) | (glCutsAll() ? 2 : 0);
        if (mode != clipMode) {
            clipMode = mode;
            previewContainer.invalidate();
        }
    }

    private void onPreviewTextureInvalidated() {
        flipGlyph.onFrame();
        syncClipMode();
        onPreviewFrame(false);
        if (handlingPreviewTextureInvalidate || !isRecordingState()) return;
        handlingPreviewTextureInvalidate = true;
        try {
            lastPreviewUiFrameRealtimeNs = SystemClock.elapsedRealtimeNanos();
            updateRecordingUiFrame();
        } finally {
            handlingPreviewTextureInvalidate = false;
        }
    }

    private static final int ISLAND = 44;
    private static final int ROW_GAP = 20;
    private static final int CONTAINER_INSET = 32;
    private static final int CONTROLS_ROOM = 250;

    private static float clamp(float value, float minimum, float maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private final class CameraContainer extends InstantCameraViewBase.InstantViewCameraContainer {
        private ImageReceiver imageReceiver;
        private float imageProgress;
        private boolean messageTransition;

        CameraContainer(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        public void setImageReceiver(ImageReceiver imageReceiver) {
            if (this.imageReceiver == null) imageProgress = 0f;
            this.imageReceiver = imageReceiver;
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (imageReceiver == null) return;
            if (imageProgress < 1f) {
                imageProgress = Math.min(1f, imageProgress + 16f / 250f);
                invalidate();
            }
            canvas.save();
            canvas.translate(
                    progressView.getLeft() + previewContainer.getLeft() + textureView.getLeft(),
                    progressView.getTop() + previewContainer.getTop() + textureView.getTop()
            );
            if (imageReceiver.getImageWidth() != textureView.getWidth()) {
                float scale = textureView.getWidth() / imageReceiver.getImageWidth();
                canvas.scale(scale, scale);
            }
            canvas.translate(-imageReceiver.getImageX(), -imageReceiver.getImageY());
            float oldAlpha = imageReceiver.getAlpha();
            imageReceiver.setAlpha(imageProgress);
            imageReceiver.draw(canvas);
            imageReceiver.setAlpha(oldAlpha);
            canvas.restore();
        }
    }

    private static final class SendOptions {
        final boolean notify;
        final int scheduleDate;
        final int scheduleRepeatPeriod;
        final int ttl;
        final long effectId;
        final long stars;

        SendOptions(
                boolean notify,
                int scheduleDate,
                int scheduleRepeatPeriod,
                int ttl,
                long effectId,
                long stars
        ) {
            this.notify = notify;
            this.scheduleDate = scheduleDate;
            this.scheduleRepeatPeriod = scheduleRepeatPeriod;
            this.ttl = ttl;
            this.effectId = effectId;
            this.stars = stars;
        }
    }
}
