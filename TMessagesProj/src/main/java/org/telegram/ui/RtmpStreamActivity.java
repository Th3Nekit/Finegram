package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.OverScroller;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.collection.LongSparseArray;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.broadcast.RtmpStreamPlayer;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_phone;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.SimpleActionBar;
import org.telegram.ui.ActionBar.SimpleActionBarMenu;
import org.telegram.ui.ActionBar.SimpleActionBarMenuItem;
import org.telegram.ui.ActionBar.SimpleActionBarMenuOverlay;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.GroupCallPip;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RadialProgressView;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.UndoView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.GlassRim;
import org.telegram.ui.QrShare.QrGlass;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;
import org.telegram.ui.Components.voip.RtmpStreamPipContent;
import org.telegram.ui.Stories.DarkThemeResourceProvider;
import org.telegram.utils.glass.source.GlassSourceColor;


public class RtmpStreamActivity extends Dialog implements NotificationCenter.NotificationCenterDelegate, VoIPService.StateListener {

    public static RtmpStreamActivity instance;

    private static final int ITEM_PIP = 1;
    private static final int ITEM_MENU = 2;
    private static final int ITEM_INVITE_LINK = 9;
    private static final int ITEM_EDIT_TITLE = 10;
    private static final int ITEM_RECORD = 11;
    private static final int ITEM_END = 12;


    private static final long HIDE_CONTROLS_DELAY_MS = 3000;

    private static final long NO_STREAM_DELAY_MS = 15000;
    private static final long GLOW_INTERVAL_MS = 2000;
    private static final long GLOW_CHANGE_MS = 600;
    private static final int GLOW_RADIUS_DP = 36;
    private static final int GLOW_ALPHA = 0xb0;
    private static final int BUTTONS_HEIGHT_DP = 92;
    private static final int BUTTON_RIM_ROOM_DP = 3;
    private static final int SHEET_COLOR = 0xff1c2229;

    private static final int HEAVY_OPERATIONS_LAYER = 4;

    private static final int BUTTON_COLOR = 0x52000000;

    private static final int SHEET_BUTTON_COLOR = 0xb31c2229;
    private static final int LEAVE_BUTTON_ALPHA = 0xbf;
    private static final int LIVE_COLOR = 0xffee3e4c;
    private static final int LIVE_CONNECTING_COLOR = 0xff3d4657;

    private static final int CARD_MARGIN_DP = 7;
    private static final int CARD_RADIUS_DP = 12;
    private static final float DEFAULT_ASPECT = 16f / 9f;

    private static final float CARD_MAX_HEIGHT = 0.45f;
    private static final float MAX_ZOOM = 4f;
    private static final float MIN_ZOOM = 0.5f;

    private static final float SHEET_SETTLE_STIFFNESS = 180f;
    private static final float SHEET_EDGE_STIFFNESS = 380f;
    private static final float SHEET_OVERSCROLL_PART = 0.5f;

    private static final int SHEET_TOP_EDGE_VELOCITY_DP = 2400;
    private static final int SHEET_BOTTOM_EDGE_VELOCITY_DP = 1200;
    private static final int TITLE_MAX_LENGTH = 40;

    private final LaunchActivity parentActivity;
    private final AccountInstance accountInstance;
    private final ChatObject.Call call;
    private TLRPC.Chat chat;
    private final Theme.ResourcesProvider resourcesProvider = new DarkThemeResourceProvider();

    private final StreamLayout contentView;
    private final FrameLayout videoCard;
    private final TextureView videoView;
    private final GlassEngine glassEngine = new GlassEngine();
    private final BlurredBackgroundDrawableViewFactory buttonGlass;

    private Object screenGlassSource;
    private final RadialProgressView progressView;
    private final TextView noStreamView;
    private final View topScrim;
    private final View bottomScrim;
    private final SimpleActionBar actionBar;
    private final LinearLayout buttonsLayout;
    private final StreamButton shareButton;
    private final StreamButton rotateButton;
    private final UndoView undoView;

    private final SimpleActionBarMenuOverlay menuOverlay;
    private final LiveLabelDrawable liveLabel = new LiveLabelDrawable();
    private SimpleActionBarMenuItem menuItem;
    private ActionBarMenuSubItem inviteItem;
    private ActionBarMenuSubItem editTitleItem;
    private ActionBarMenuSubItem recordItem;
    private ActionBarMenuSubItem endItem;


    private Insets stableInsets = Insets.NONE;
    private boolean landscape;

    private boolean fullscreen;

    private float fullscreenProgress;
    private ValueAnimator fullscreenAnimator;

    private boolean fillWindow;
    private float fillProgress;
    private ValueAnimator fillAnimator;

    private final Runnable singleTapRunnable = this::onSingleTap;
    private boolean singleTapPending;

    private float fitVideoHeight;
    private float fillVideoHeight;

    private int sheetTop;
    private int collapsedSheetTop;

    private int headerTopOffset;
    private int sheetRadius;

    private int headerBottomInset = dp(5);

    private float sheetPosition;

    private float sheetOverscroll;
    private ValueAnimator sheetAnimator;
    private SpringAnimation sheetSpring;
    private boolean lightStatusBarUnderSheet;

    private boolean controlsVisible = true;
    private float controlsProgress = 1f;
    private ValueAnimator controlsAnimator;
    private final Runnable hideControlsRunnable = this::onHideControlsTimer;


    private Surface videoSurface;
    private boolean videoOutputAttached;
    private float videoAspect;
    private boolean firstFrameRendered;
    private boolean connected;
    private boolean recording;
    private float liveColorProgress;
    private ValueAnimator liveColorAnimator;

    private int glowTopColor;
    private int glowBottomColor;
    private int glowFromTop, glowFromBottom, glowToTop, glowToBottom;
    private long glowChangeStartMs = -1;

    private boolean underlyingHidden;
    private boolean closing;
    private boolean paused;
    private boolean dismissed;
    private ShareAlert shareAlert;
    private final Runnable onUserLeaveHintListener = this::onUserLeaveHint;
    private final Runnable noStreamRunnable = this::showNoStream;
    private final Runnable glowRunnable = this::updateGlow;
    private final Runnable recordTimeRunnable = this::updateRecordTime;

    private final RtmpStreamPlayer.VideoOutput videoOutput = new RtmpStreamPlayer.VideoOutput() {
        @Override
        public Surface getSurface() {
            return videoSurface;
        }

        @Override
        public boolean isWatched() {
            return true;
        }

        @Override
        public void onVideoSizeChanged(int width, int height, int unappliedRotationDegrees) {
            final boolean turned = unappliedRotationDegrees == 90 || unappliedRotationDegrees == 270;
            final float aspect = turned ? height / (float) width : width / (float) height;
            AndroidUtilities.runOnUIThread(() -> {
                if (videoAspect != aspect) {
                    videoAspect = aspect;
                    updateRotateButton();
                    contentView.requestLayout();
                }
            });
        }
    };


    public static void create(LaunchActivity activity, AccountInstance account, ChatObject.Call call) {
        if (instance != null || activity == null || call == null) {
            return;
        }
        final TLRPC.Chat chat = account.getMessagesController().getChat(call.chatId);
        instance = new RtmpStreamActivity(activity, account, call, chat);
        instance.show();
    }

    private RtmpStreamActivity(LaunchActivity activity, AccountInstance account, ChatObject.Call call, TLRPC.Chat chat) {
        super(activity, R.style.TransparentDialog);
        this.parentActivity = activity;
        this.accountInstance = account;
        this.call = call;
        this.chat = chat;
        final Context context = activity;
        if (!call.visibleVideoParticipants.isEmpty() && call.visibleVideoParticipants.get(0).aspectRatio > 0) {
            videoAspect = call.visibleVideoParticipants.get(0).aspectRatio;
        }

        contentView = new StreamLayout(context);

        videoCard = new FrameLayout(context);
        videoCard.setBackgroundColor(Color.BLACK);
        videoCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(CARD_RADIUS_DP) * (1f - fullscreenProgress));
            }
        });
        videoCard.setClipToOutline(true);


        videoCard.setOnClickListener(v -> {
            if (isExpanded()) {
                if (singleTapPending) {
                    cancelSingleTap();
                    setFillWindow(!fillWindow, true);
                } else {
                    singleTapPending = true;
                    AndroidUtilities.runOnUIThread(singleTapRunnable, ViewConfiguration.getDoubleTapTimeout());
                }
            } else if (fullscreen) {
                setControlsVisible(!controlsVisible, true);
            } else {
                setFullscreen(true, true);
            }
        });
        videoView = new TextureView(context);
        videoView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surfaceTexture, int width, int height) {
                videoSurface = new Surface(surfaceTexture);
                updateVideoOutput();
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surfaceTexture, int width, int height) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surfaceTexture) {

                final Surface surface = videoSurface;
                videoSurface = null;
                detachVideoOutput(() -> AndroidUtilities.runOnUIThread(() -> {
                    if (surface != null) {
                        surface.release();
                    }
                    surfaceTexture.release();
                }));
                return false;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surfaceTexture) {
                if (!firstFrameRendered) {
                    onFirstFrame();
                }
            }
        });
        videoCard.addView(videoView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));
        progressView = new RadialProgressView(context);
        progressView.setSize(dp(36));
        progressView.setProgressColor(Color.WHITE);
        videoCard.addView(progressView, LayoutHelper.createFrame(48, 48, Gravity.CENTER));
        noStreamView = new TextView(context);
        noStreamView.setTextColor(ColorUtils.setAlphaComponent(Color.WHITE, 0xcc));
        noStreamView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        noStreamView.setGravity(Gravity.CENTER);
        noStreamView.setVisibility(View.GONE);
        videoCard.addView(noStreamView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 24, 0, 24, 0));
        contentView.addView(videoCard);

        topScrim = new View(context);
        topScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ColorUtils.setAlphaComponent(Color.BLACK, 0xcc), ColorUtils.setAlphaComponent(Color.BLACK, 0x66), Color.TRANSPARENT}));
        contentView.addView(topScrim);

        bottomScrim = new View(context);
        bottomScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{ColorUtils.setAlphaComponent(Color.BLACK, 0xcc), ColorUtils.setAlphaComponent(Color.BLACK, 0x66), Color.TRANSPARENT}));
        contentView.addView(bottomScrim);

        actionBar = new SimpleActionBar(context, resourcesProvider);
        actionBar.setOccupyStatusBar(false);
        actionBar.setForceSkipTouches(true);
        actionBar.setTitleColor(Color.WHITE);
        actionBar.setSubtitleColor(ColorUtils.setAlphaComponent(Color.WHITE, 0xb3));
        actionBar.setItemsColor(Color.WHITE, false);
        actionBar.setItemsBackgroundColor(ColorUtils.setAlphaComponent(Color.WHITE, 0x2a), false);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);

        final GlassSourceColor glassSource = new GlassSourceColor();
        glassSource.setColor(SHEET_COLOR);


        final GlassSource buttonsSource;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            final ScreenGlassSource screenSource = new ScreenGlassSource(contentView::drawGlassBackdrop);
            screenGlassSource = screenSource;
            buttonsSource = screenSource;
        } else {
            buttonsSource = glassSource;
        }
        buttonGlass = new BlurredBackgroundDrawableViewFactory(buttonsSource) {
            @Override
            public BlurredBackgroundDrawable create(View view, BlurredBackgroundColorProvider provider, boolean multiwindow) {
                return super.create(view, provider, multiwindow).setRim(GlassRim.qrBig());
            }
        };


        glassEngine.setRoot(contentView);
        buttonGlass.setGlassEngine(glassEngine);

        buttonGlass.setLiquidGlassEffectAllowed(true);
        actionBar.setupGlass(buttonGlass, glassButtonColors());

        menuOverlay = new SimpleActionBarMenuOverlay(context);

        menuOverlay.setOnShownChanged(shown -> NotificationCenter.getGlobalInstance().postNotificationName(
            shown ? NotificationCenter.stopAllHeavyOperations : NotificationCenter.startAllHeavyOperations, HEAVY_OPERATIONS_LAYER));
        actionBar.setMenuOverlayProvider(() -> menuOverlay);
        final SimpleActionBarMenu menu = actionBar.createMenu();
        final SimpleActionBarMenuItem pipItem = menu.addItem(ITEM_PIP, R.drawable.msg_voice_pip);
        pipItem.setContentDescription(getString(R.string.AccDescrPipMode));
        final boolean channel = ChatObject.isChannelOrGiga(chat);
        menuItem = menu.addItem(ITEM_MENU, R.drawable.ic_ab_other);
        menuItem.setContentDescription(getString(R.string.AccDescrMoreOptions));
        inviteItem = menuItem.addSubItem(ITEM_INVITE_LINK, R.drawable.msg_link, getString(R.string.VoipGroupShareInviteLink));
        editTitleItem = menuItem.addSubItem(ITEM_EDIT_TITLE, R.drawable.msg_edit, getString(channel ? R.string.VoipChannelEditTitle : R.string.VoipGroupEditTitle));
        recordItem = menuItem.addSubItem(ITEM_RECORD, R.drawable.msg_voice_unmuted, getString(R.string.VoipGroupRecordCall));
        endItem = menuItem.addSubItem(ITEM_END, R.drawable.msg_cancel, getString(channel ? R.string.VoipChannelEndChat : R.string.VoipGroupEndChat));
        final int red = Theme.getColor(Theme.key_text_RedBold, resourcesProvider);
        endItem.setColors(red, red);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                onActionBarItemClick(id);
            }
        });
        contentView.addView(actionBar);


        buttonsLayout = new LinearLayout(context);
        buttonsLayout.setOrientation(LinearLayout.HORIZONTAL);
        buttonsLayout.setGravity(Gravity.CENTER);
        shareButton = new StreamButton(context, R.drawable.msg_voiceshare, buttonGlass, glassButtonColors(), getString(R.string.VoipChatShare));
        shareButton.setOnClickListener(v -> {
            scheduleHideControls();
            getLink();
        });
        rotateButton = new StreamButton(context, R.drawable.voice_expand, buttonGlass, glassButtonColors(), getString(R.string.VoipGroupExpandStream));
        rotateButton.setOnClickListener(v -> {
            scheduleHideControls();
            onExpandClick();
        });
        final StreamButton leaveButton = new StreamButton(context, R.drawable.msg_voiceclose, buttonGlass, buttonColors(leaveButtonColor()), getString(R.string.VoipGroupLeave));
        leaveButton.setOnClickListener(v -> {
            scheduleHideControls();
            GroupCallActivity.onLeaveClick(getContext(), this::dismiss, false);
        });
        buttonsLayout.addView(shareButton, LayoutHelper.createLinear(104, BUTTONS_HEIGHT_DP));
        buttonsLayout.addView(rotateButton, LayoutHelper.createLinear(104, BUTTONS_HEIGHT_DP));
        buttonsLayout.addView(leaveButton, LayoutHelper.createLinear(104, BUTTONS_HEIGHT_DP));
        contentView.addView(buttonsLayout);

        undoView = new UndoView(context);
        contentView.addView(undoView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentView.addView(menuOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ViewCompat.setOnApplyWindowInsetsListener(contentView, (v, insets) -> {

            stableInsets = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            contentView.requestLayout();
            return WindowInsetsCompat.CONSUMED;
        });
        final VoIPService service = VoIPService.getSharedInstance();
        connected = service != null && service.getCallState() == VoIPService.STATE_ESTABLISHED;
        liveColorProgress = connected ? 1f : 0f;
        updateState();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Window window = getWindow();
        window.setWindowAnimations(R.style.DialogNoAnimation);
        setContentView(contentView, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final WindowManager.LayoutParams params = window.getAttributes();
        params.width = ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = ViewGroup.LayoutParams.MATCH_PARENT;
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.dimAmount = 0;
        params.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
            | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON

            | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        if (!BuildVars.DEBUG_PRIVATE_VERSION) {
            params.flags |= WindowManager.LayoutParams.FLAG_SECURE;
            AndroidUtilities.logFlagSecure();
        }
        AndroidUtilities.applyEdgeToEdgeLayoutParams(params);
        if (Build.VERSION.SDK_INT >= 30) {

            params.setFitInsetsTypes(0);
        }
        window.setAttributes(params);
        contentView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setNavigationBarContrastEnforced(false);
            window.setStatusBarContrastEnforced(false);
        }
        WindowCompat.setDecorFitsSystemWindows(window, false);

        lightStatusBarUnderSheet = (parentActivity.getWindow().getDecorView().getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0;
        final WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightNavigationBars(false);
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        updateSystemBars();
    }

    @Override
    public void show() {
        super.show();
        accountInstance.getNotificationCenter().addObserver(this, NotificationCenter.groupCallUpdated);
        accountInstance.getNotificationCenter().addObserver(this, NotificationCenter.needShowAlert);
        accountInstance.getNotificationCenter().addObserver(this, NotificationCenter.chatInfoDidLoad);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didEndCall);
        final VoIPService service = VoIPService.getSharedInstance();
        if (service != null) {
            service.registerStateListener(this);
        }
        parentActivity.addOnUserLeaveHintListener(onUserLeaveHintListener);


        RtmpStreamPipContent.onSheetShown();
        GroupCallActivity.groupCallUiVisible = true;
        notifyVisibility();

        contentView.openWhenLaidOut = true;
        updateVideoOutput();
        updateState();
        AndroidUtilities.runOnUIThread(noStreamRunnable, NO_STREAM_DELAY_MS);
        AndroidUtilities.runOnUIThread(glowRunnable, GLOW_INTERVAL_MS);
    }

    @Override
    public void dismiss() {
        if (dismissed) {
            return;
        }
        dismissed = true;
        cancelTimers();
        if (shareAlert != null) {
            shareAlert.dismiss();
        }
        contentView.animateClose(this::dismissInternal);
    }

    private void cancelTimers() {
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable);
        cancelSingleTap();
        AndroidUtilities.cancelRunOnUIThread(noStreamRunnable);
        AndroidUtilities.cancelRunOnUIThread(glowRunnable);
        AndroidUtilities.cancelRunOnUIThread(recordTimeRunnable);
    }


    public void dismissInternal() {

        closeMenu(false);
        glassEngine.setRoot(null);
        dismissed = true;
        cancelTimers();
        if (instance == this) {
            instance = null;
        }
        updateVideoOutput();
        accountInstance.getNotificationCenter().removeObserver(this, NotificationCenter.groupCallUpdated);
        accountInstance.getNotificationCenter().removeObserver(this, NotificationCenter.needShowAlert);
        accountInstance.getNotificationCenter().removeObserver(this, NotificationCenter.chatInfoDidLoad);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didEndCall);
        final VoIPService service = VoIPService.getSharedInstance();
        if (service != null) {
            service.unregisterStateListener(this);
        }
        parentActivity.removeOnUserLeaveHintListener(onUserLeaveHintListener);
        parentActivity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        try {
            super.dismiss();
        } catch (Exception ignore) {
        }
        GroupCallActivity.groupCallUiVisible = false;
        notifyVisibility();
    }

    @Override
    public void onBackPressed() {
        if (isMenuOpen()) {
            closeMenu(true);
        } else if (fullscreen) {

            exitFullscreen();
        } else {
            dismiss();
        }
    }


    public FrameLayout getContainer() {
        return contentView;
    }

    public void onResume() {
        paused = false;
        updateVideoOutput();
    }

    public void onPause() {

        paused = true;
        updateVideoOutput();
    }

    private void notifyVisibility() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.groupCallVisibilityChanged);
        GroupCallPip.updateVisibility(parentActivity);
    }


    private void onUserLeaveHint() {
        if (AndroidUtilities.checkInlinePermissions(parentActivity) && !RtmpStreamPipContent.isFloating()) {
            RtmpStreamPipContent.openFloating(parentActivity);
        }
    }


    private void updateVideoOutput() {
        updateUnderlyingContent();
        final boolean attach = videoSurface != null && !paused && !dismissed && contentView.isShown();
        if (attach == videoOutputAttached) {
            return;
        }
        if (attach) {
            final VoIPService service = VoIPService.getSharedInstance();
            if (service != null) {
                videoOutputAttached = true;
                service.setRtmpStreamVideoOutput(videoOutput, null);
            }
        } else {
            detachVideoOutput(null);
        }
    }

    private void detachVideoOutput(Runnable onDetached) {
        final VoIPService service = VoIPService.getSharedInstance();
        if (!videoOutputAttached || service == null) {
            videoOutputAttached = false;
            if (onDetached != null) {
                onDetached.run();
            }
            return;
        }
        videoOutputAttached = false;
        service.setRtmpStreamVideoOutput(null, onDetached);
    }

    private float getVideoAspect() {
        return videoAspect > 0 ? videoAspect : DEFAULT_ASPECT;
    }

    private void onFirstFrame() {
        firstFrameRendered = true;
        AndroidUtilities.cancelRunOnUIThread(noStreamRunnable);
        progressView.setVisibility(View.GONE);
        noStreamView.setVisibility(View.GONE);
        updateConnected();
        scheduleHideControls();
    }


    private void showNoStream() {
        if (firstFrameRendered || dismissed) {
            return;
        }
        if (ChatObject.canManageCalls(chat)) {
            noStreamView.setText(AndroidUtilities.replaceTags(getString(R.string.NoRtmpStreamFromAppOwner)));
        } else {
            noStreamView.setText(LocaleController.formatString(R.string.NoRtmpStreamFromAppViewer, chat != null ? chat.title : ""));
        }
        progressView.setVisibility(View.GONE);
        noStreamView.setAlpha(0f);
        noStreamView.setVisibility(View.VISIBLE);
        noStreamView.animate().alpha(1f).setDuration(150).start();
    }


    private void updateGlow() {
        if (dismissed) {
            return;
        }
        AndroidUtilities.runOnUIThread(glowRunnable, GLOW_INTERVAL_MS);
        if (!firstFrameRendered || fullscreen || paused || !videoOutputAttached || !LiteMode.isEnabled(LiteMode.FLAG_CALLS_ANIMATIONS)) {
            return;
        }
        final Bitmap bitmap = videoView.getBitmap(4, 4);
        if (bitmap == null) {
            return;
        }
        final int toTop = averageColor(bitmap, 0);
        final int toBottom = averageColor(bitmap, 2);
        bitmap.recycle();
        final int fromTop = glowTopColor, fromBottom = glowBottomColor;
        if (fromTop == toTop && fromBottom == toBottom) {
            return;
        }

        glowFromTop = fromTop == 0 ? toTop & 0x00ffffff : fromTop;
        glowFromBottom = fromBottom == 0 ? toBottom & 0x00ffffff : fromBottom;
        glowToTop = toTop;
        glowToBottom = toBottom;
        glowChangeStartMs = SystemClock.uptimeMillis();
    }


    private boolean stepGlow() {
        if (glowChangeStartMs < 0) {
            return false;
        }
        final float linear = Math.min(1f, (SystemClock.uptimeMillis() - glowChangeStartMs) / (float) GLOW_CHANGE_MS);
        final float t = (float) (Math.cos((linear + 1) * Math.PI) / 2.0) + 0.5f;
        glowTopColor = ColorUtils.blendARGB(glowFromTop, glowToTop, t);
        glowBottomColor = ColorUtils.blendARGB(glowFromBottom, glowToBottom, t);
        if (linear >= 1f) {
            glowChangeStartMs = -1;
        }
        return true;
    }


    private static int averageColor(Bitmap bitmap, int fromRow) {
        int r = 0, g = 0, b = 0;
        for (int y = fromRow; y < fromRow + 2; y++) {
            for (int x = 0; x < 4; x++) {
                final int c = bitmap.getPixel(x, y);
                r += Color.red(c);
                g += Color.green(c);
                b += Color.blue(c);
            }
        }
        return Color.rgb(r / 8, g / 8, b / 8);
    }


    private boolean isVideoLandscape() {
        return getVideoAspect() >= 1f;
    }


    private boolean orientationMatchesVideo() {
        return AndroidUtilities.isTablet() || landscape == isVideoLandscape();
    }


    private boolean isExpanded() {
        return fullscreen && orientationMatchesVideo();
    }

    private void onExpandClick() {
        if (!connected) {
            return;
        }
        if (isExpanded()) {
            exitFullscreen();
        } else if (AndroidUtilities.isTablet()) {
            setFullscreen(true, true);
        } else {

            if (landscape == isVideoLandscape()) {
                setFullscreen(true, true);
            }
            parentActivity.setRequestedOrientation(isVideoLandscape() ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
    }

    private void exitFullscreen() {
        setFullscreen(false, true);
        parentActivity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private void onSingleTap() {
        singleTapPending = false;
        setControlsVisible(!controlsVisible, true);
    }

    private void cancelSingleTap() {
        singleTapPending = false;
        AndroidUtilities.cancelRunOnUIThread(singleTapRunnable);
    }

    private void setFillWindow(boolean value, boolean animated) {
        fillWindow = value;
        if (fillAnimator != null) {
            fillAnimator.cancel();
            fillAnimator = null;
        }
        final float to = value ? 1f : 0f;
        if (animated && fillProgress != to) {
            fillAnimator = ValueAnimator.ofFloat(fillProgress, to);
            fillAnimator.setDuration(250);
            fillAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
            fillAnimator.addUpdateListener(a -> {
                fillProgress = (float) a.getAnimatedValue();
                contentView.requestLayout();
            });
            fillAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    fillAnimator = null;
                }
            });
            fillAnimator.start();
        } else if (fillProgress != to) {
            fillProgress = to;
            contentView.requestLayout();
        }
    }

    private void setFullscreen(boolean value, boolean animated) {
        if (fullscreen == value) {
            return;
        }
        fullscreen = value;
        cancelSingleTap();
        if (!value) {

            setFillWindow(false, animated);
        }
        contentView.resetGestures();
        closeMenu(false);
        if (fullscreenAnimator != null) {
            fullscreenAnimator.cancel();
            fullscreenAnimator = null;
        }
        final float to = value ? 1f : 0f;
        if (animated && contentView.getWidth() > 0) {
            fullscreenAnimator = ValueAnimator.ofFloat(fullscreenProgress, to);
            fullscreenAnimator.setDuration(250);
            fullscreenAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
            fullscreenAnimator.addUpdateListener(a -> setFullscreenProgress((float) a.getAnimatedValue()));
            fullscreenAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    fullscreenAnimator = null;
                }
            });
            fullscreenAnimator.start();
        } else {
            setFullscreenProgress(to);
        }

        setControlsVisible(true, false);
        updateRotateButton();
        updateSystemBars();
    }

    private void setFullscreenProgress(float progress) {
        fullscreenProgress = progress;
        actionBar.updateButtonsGlassColors();
        shareButton.updateGlassColors();
        rotateButton.updateGlassColors();
        updateUnderlyingContent();
        applyControlsProgress(controlsProgress);
        contentView.requestLayout();
        contentView.invalidate();
    }

    private void updateRotateButton() {
        final boolean expanded = isExpanded();
        rotateButton.set(expanded ? R.drawable.voice_minimize : R.drawable.voice_expand, getString(!connected ? R.string.VoipGroupConnecting : expanded ? R.string.VoipGroupMinimizeStream : R.string.VoipGroupExpandStream));
        rotateButton.setButtonEnabled(connected);
    }


    private class StreamLayout extends FrameLayout {
        private static final int GESTURE_NONE = 0;
        private static final int GESTURE_SHEET = 1;
        private static final int GESTURE_LEAVE_FULLSCREEN = 2;
        private static final int GESTURE_ZOOM = 3;

        private final Paint sheetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private BlurMaskFilter glowBlur;
        private final RectF sheetRect = new RectF();
        private final Rect cardRect = new Rect();
        private final android.graphics.Point displaySize = new android.graphics.Point();
        private final int touchSlop;
        private VelocityTracker velocityTracker;

        private final OverScroller scroller;
        private final Runnable flingRunnable = this::onFlingFrame;
        private final int minFlingVelocity;
        private final int maxFlingVelocity;
        private float downX;
        private float downY;
        private int gesture;
        private boolean downOutside;
        private boolean orientationKnown;
        private int headerY;
        private float zoomStartDistance;
        private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean resetZoomOnLayout;
        private float zoomStartX;
        private float zoomStartY;
        boolean openWhenLaidOut;

        StreamLayout(Context context) {
            super(context);
            setWillNotDraw(false);
            sheetPaint.setColor(SHEET_COLOR);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            scroller = new OverScroller(context);
            minFlingVelocity = ViewConfiguration.get(context).getScaledMinimumFlingVelocity();
            maxFlingVelocity = ViewConfiguration.get(context).getScaledMaximumFlingVelocity();
        }

        @Override
        protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);

            if (videoView != null) {
                updateVideoOutput();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            final int height = MeasureSpec.getSize(heightMeasureSpec);
            setMeasuredDimension(width, height);

            parentActivity.getWindowManager().getDefaultDisplay().getRealSize(displaySize);
            final boolean nowLandscape = displaySize.x > displaySize.y;
            if (landscape != nowLandscape || !orientationKnown) {
                final boolean turned = orientationKnown;
                landscape = nowLandscape;
                orientationKnown = true;
                onOrientationChanged(turned);
            }
            final Insets insets = stableInsets;
            final int contentWidth = width - insets.left - insets.right;
            final float progress = fullscreenProgress;

            actionBar.measure(MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            buttonsLayout.measure(MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(BUTTONS_HEIGHT_DP), MeasureSpec.EXACTLY));
            undoView.measure(MeasureSpec.makeMeasureSpec(contentWidth - dp(16), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
            menuOverlay.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            topScrim.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(insets.top + actionBar.getMeasuredHeight() + dp(64), MeasureSpec.EXACTLY));
            bottomScrim.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(insets.bottom + dp(BUTTONS_HEIGHT_DP + 72), MeasureSpec.EXACTLY));

            final View backButton = actionBar.getBackButton();
            if (backButton != null && backButton.getHeight() > 0) {
                final int side = backButton.getLeft();
                final int buttonRadius = backButton.getHeight() / 2;
                final int offset = side - backButton.getTop();
                headerBottomInset = actionBar.getMeasuredHeight() - backButton.getBottom();
                if (headerTopOffset != offset || sheetRadius != buttonRadius + side) {
                    headerTopOffset = offset;
                    sheetRadius = buttonRadius + side;
                    invalidate();
                }
            } else if (sheetRadius == 0) {
                sheetRadius = dp(29);

                post(this::requestLayout);
            }


            final int sheetCardWidth = contentWidth - dp(CARD_MARGIN_DP) * 2;
            final int sheetCardHeight = Math.min(Math.round(sheetCardWidth / getVideoAspect()), (int) (height * CARD_MAX_HEIGHT));
            final int sheetHeight = headerTopOffset + actionBar.getMeasuredHeight() + dp(CARD_MARGIN_DP) - headerBottomInset + sheetCardHeight + dp(16) + dp(BUTTONS_HEIGHT_DP) + dp(8) + insets.bottom;
            collapsedSheetTop = Math.max(insets.top, height - sheetHeight);

            sheetTop = Math.max(getSheetEdge() + headerTopOffset, insets.top);


            headerY = Math.round(AndroidUtilities.lerp(sheetTop, insets.top, progress));
            final int sheetCardLeft = insets.left + dp(CARD_MARGIN_DP);
            final int sheetCardTop = sheetTop + actionBar.getMeasuredHeight() + dp(CARD_MARGIN_DP) - headerBottomInset;
            cardRect.set(
                Math.round(AndroidUtilities.lerp(sheetCardLeft, 0, progress)),
                Math.round(AndroidUtilities.lerp(sheetCardTop, 0, progress)),
                Math.round(AndroidUtilities.lerp(sheetCardLeft + sheetCardWidth, width, progress)),
                Math.round(AndroidUtilities.lerp(sheetCardTop + sheetCardHeight, height, progress))
            );


            final float aspect = getVideoAspect();
            final float fitScale = Math.min(cardRect.width() / aspect, cardRect.height());
            final float fillScale = Math.max(cardRect.width() / aspect, cardRect.height());
            fitVideoHeight = fitScale;
            fillVideoHeight = fillScale;
            final float scale = AndroidUtilities.lerp(fitScale, fillScale, fillProgress);
            final int videoHeight = Math.round(scale);
            final int videoWidth = Math.round(scale * aspect);
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoView.getLayoutParams();
            if (lp.width != videoWidth || lp.height != videoHeight) {
                lp.width = videoWidth;
                lp.height = videoHeight;

                videoCard.forceLayout();
            }
            videoCard.measure(MeasureSpec.makeMeasureSpec(cardRect.width(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cardRect.height(), MeasureSpec.EXACTLY));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            final int width = right - left;
            final int height = bottom - top;
            final Insets insets = stableInsets;
            videoCard.layout(cardRect.left, cardRect.top, cardRect.right, cardRect.bottom);
            if (resetZoomOnLayout) {
                resetZoomOnLayout = false;
                videoView.setScaleX(1f);
                videoView.setScaleY(1f);
            }
            topScrim.layout(0, 0, width, topScrim.getMeasuredHeight());
            bottomScrim.layout(0, height - bottomScrim.getMeasuredHeight(), width, height);
            actionBar.layout(insets.left, headerY, insets.left + actionBar.getMeasuredWidth(), headerY + actionBar.getMeasuredHeight());
            final int buttonsBottom = height - insets.bottom - dp(8);
            final int buttonsTop = buttonsBottom - buttonsLayout.getMeasuredHeight();
            buttonsLayout.layout(insets.left, buttonsTop, insets.left + buttonsLayout.getMeasuredWidth(), buttonsBottom);
            final int undoBottom = buttonsTop - dp(8);
            undoView.layout(insets.left + dp(8), undoBottom - undoView.getMeasuredHeight(), insets.left + dp(8) + undoView.getMeasuredWidth(), undoBottom);
            menuOverlay.layout(0, 0, width, height);
            videoCard.invalidateOutline();
            if (openWhenLaidOut) {
                openWhenLaidOut = false;
                animateOpen();
            }
        }

        @Override
        public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
            super.onDescendantInvalidated(child, target);
            if (target == videoView) {

                if (stepGlow()) {
                    invalidate();
                }
                updateScreenGlass();
            }
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {

            updateScreenGlass();
            super.dispatchDraw(canvas);
        }


        void drawGlassBackdrop(Canvas canvas) {
            drawSheet(canvas);
            if (videoCard.getVisibility() != VISIBLE || videoCard.getWidth() <= 0) {
                return;
            }
            canvas.save();
            canvas.translate(videoCard.getLeft(), videoCard.getTop());
            canvas.concat(videoCard.getMatrix());
            final float radius = dp(CARD_RADIUS_DP) * (1f - fullscreenProgress);
            sheetRect.set(0, 0, videoCard.getWidth(), videoCard.getHeight());
            canvas.clipRect(sheetRect);
            backdropPaint.setColor(Color.BLACK);
            canvas.drawRoundRect(sheetRect, radius, radius, backdropPaint);
            if (videoView.isAvailable() && videoView.isAttachedToWindow()) {
                canvas.translate(videoView.getLeft(), videoView.getTop());
                canvas.concat(videoView.getMatrix());
                videoView.draw(canvas);
            }
            canvas.restore();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            drawSheet(canvas);
        }

        private void drawSheet(Canvas canvas) {
            final float progress = fullscreenProgress;
            if (progress < 1f) {


                final int edge = getSheetEdge();
                final float radius = sheetRadius * Math.min(1f, edge / (float) Math.max(1, stableInsets.top));
                sheetRect.set(0, edge, getWidth(), getHeight() + sheetRadius);
                canvas.drawRoundRect(sheetRect, radius, radius, sheetPaint);
                if ((glowTopColor != 0 || glowBottomColor != 0) && Build.VERSION.SDK_INT >= 28) {


                    final float offset = sheetOverscroll * SHEET_OVERSCROLL_PART;
                    sheetRect.set(cardRect.left, cardRect.top + offset, cardRect.right, cardRect.bottom + offset);
                    if (glowBlur == null) {
                        glowBlur = new BlurMaskFilter(dp(GLOW_RADIUS_DP), BlurMaskFilter.Blur.NORMAL);
                        glowPaint.setMaskFilter(glowBlur);
                    }
                    glowPaint.setShader(new LinearGradient(0, sheetRect.top, 0, sheetRect.bottom, glowTopColor | 0xff000000, glowBottomColor | 0xff000000, Shader.TileMode.CLAMP));
                    glowPaint.setAlpha((int) (GLOW_ALPHA * (Color.alpha(glowTopColor) / 255f) * (1f - progress)));
                    canvas.drawRoundRect(sheetRect, dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP), glowPaint);
                }
            }
            if (progress > 0f) {
                canvas.drawColor(ColorUtils.setAlphaComponent(Color.BLACK, (int) (0xff * progress)));
            }
        }

        private void onOrientationChanged(boolean turned) {
            cancelSheetAnimation();
            resetGestures();
            sheetPosition = 0;
            setTranslationY(0);
            setAlpha(1f);
            closeMenu(false);

            if (turned && !AndroidUtilities.isTablet() && landscape == isVideoLandscape() && !fullscreen) {
                setFullscreen(true, false);
            }
            if (!isExpanded()) {
                cancelSingleTap();
                setFillWindow(false, false);
            }
            setControlsVisible(true, false);
            updateRotateButton();
            updateSystemBars();
            invalidate();
        }

        void resetGestures() {
            gesture = GESTURE_NONE;
            sheetOverscroll = 0;
            actionBar.setTranslationY(0);
            videoCard.animate().cancel();
            videoCard.setTranslationY(0);
            videoView.animate().cancel();
            videoView.setScaleX(1f);
            videoView.setScaleY(1f);
            videoView.setTranslationX(0);
            videoView.setTranslationY(0);
            resetZoomOnLayout = false;
            if (fillAnimator == null && fillProgress != (fillWindow ? 1f : 0f)) {

                fillProgress = fillWindow ? 1f : 0f;
                requestLayout();
            }
        }

        private float getExpandTravel() {
            return Math.max(1, collapsedSheetTop);
        }


        int getSheetEdge() {
            return Math.max(0, Math.round(collapsedSheetTop + Math.min(0, sheetPosition)));
        }

        float getExpandProgress() {
            return Math.max(0f, Math.min(1f, -sheetPosition / getExpandTravel()));
        }

        private void setSheetPosition(float position) {
            position = Math.max(-getExpandTravel(), position);
            if (sheetPosition == position) {
                return;
            }
            final float wasExpand = getExpandProgress();
            sheetPosition = position;
            setTranslationY(Math.max(0, position));
            updateUnderlyingContent();
            if (wasExpand != getExpandProgress()) {
                requestLayout();
                invalidate();
                updateSystemBars();
            }
        }


        private float getSheetValue() {
            return sheetPosition + sheetOverscroll;
        }

        private void setSheetValue(float value) {
            final float top = -getExpandTravel();
            final float overscroll = Math.min(0, value - top);
            setSheetPosition(Math.max(top, value));
            if (sheetOverscroll != overscroll) {
                sheetOverscroll = overscroll;
                applySheetOverscroll();
            }
        }

        private void applySheetOverscroll() {
            if (!fullscreen) {
                final float offset = sheetOverscroll * SHEET_OVERSCROLL_PART;
                actionBar.setTranslationY(offset);
                videoCard.setTranslationY(offset);
                invalidate();
            }
        }


        private void springSheetTo(float position, float velocity, float stiffness) {
            cancelSheetAnimation();
            final SpringAnimation spring = new SpringAnimation(new FloatValueHolder(getSheetValue()));
            spring.setSpring(new SpringForce(position).setStiffness(stiffness).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY));
            spring.setStartVelocity(velocity);
            spring.setMinimumVisibleChange(1f);
            spring.addUpdateListener((animation, value, v) -> setSheetValue(value));
            spring.addEndListener((animation, canceled, value, v) -> {
                if (sheetSpring == animation) {
                    sheetSpring = null;
                    if (!canceled) {
                        setSheetValue(position);
                    }
                }
            });
            sheetSpring = spring;
            spring.start();
        }

        private void cancelSheetAnimation() {
            if (sheetSpring != null) {
                final SpringAnimation spring = sheetSpring;
                sheetSpring = null;
                spring.cancel();
            }
            if (!scroller.isFinished()) {
                scroller.abortAnimation();
                removeCallbacks(flingRunnable);
            }
            if (sheetAnimator != null) {
                sheetAnimator.cancel();
                sheetAnimator = null;
            }
        }

        private void animateSheetTo(float position, long duration, Runnable onEnd) {
            position = Math.max(-getExpandTravel(), position);
            cancelSheetAnimation();
            sheetAnimator = ValueAnimator.ofFloat(getSheetValue(), position);
            sheetAnimator.setDuration(duration);
            sheetAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            sheetAnimator.addUpdateListener(a -> setSheetValue((float) a.getAnimatedValue()));
            sheetAnimator.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    sheetAnimator = null;
                    if (!cancelled && onEnd != null) {
                        onEnd.run();
                    }
                }
            });
            sheetAnimator.start();
        }

        void animateOpen() {
            if (fullscreen) {
                setAlpha(0f);
                animate().alpha(1f).setDuration(180).withEndAction(RtmpStreamActivity.this::updateUnderlyingContent).start();
            } else {
                setSheetPosition(getHeight() - collapsedSheetTop);
                animateSheetTo(0, 350, null);
            }
        }

        void animateClose(Runnable onEnd) {

            closing = true;
            updateUnderlyingContent();
            if (fullscreen || getHeight() == 0) {
                animate().alpha(0f).setDuration(150).withEndAction(onEnd).start();
            } else {
                animateSheetTo(getHeight() - collapsedSheetTop, 250, onEnd);
            }
        }

        private boolean isOutsideSheet(float y) {
            return !fullscreen && y < getSheetEdge();
        }

        private float distance(MotionEvent ev) {
            return (float) Math.hypot(ev.getX(1) - ev.getX(0), ev.getY(1) - ev.getY(0));
        }

        private void startGesture(int type, MotionEvent ev) {
            gesture = type;
            if (type == GESTURE_SHEET) {
                cancelSheetAnimation();

                downY = ev.getRawY() - getSheetValue();
                if (velocityTracker == null) {
                    velocityTracker = VelocityTracker.obtain();
                }
                velocityTracker.clear();
            } else if (type == GESTURE_LEAVE_FULLSCREEN) {
                downY = ev.getRawY();
            } else if (type == GESTURE_ZOOM) {

                zoomStartDistance = Math.max(1f, distance(ev));
                zoomStartX = (ev.getX(0) + ev.getX(1)) / 2f;
                zoomStartY = (ev.getY(0) + ev.getY(1)) / 2f;
                videoView.animate().cancel();
                videoView.setPivotX(zoomStartX - videoCard.getLeft() - videoView.getLeft());
                videoView.setPivotY(zoomStartY - videoCard.getTop() - videoView.getTop());
                videoCard.setTranslationY(0);
                AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable);
            }
        }


        private int detectGesture(MotionEvent ev) {
            if (fullscreen && ev.getPointerCount() >= 2) {
                return GESTURE_ZOOM;
            }
            final float dy = ev.getRawY() - downY;
            if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(ev.getX() - downX)) {
                return fullscreen ? GESTURE_LEAVE_FULLSCREEN : GESTURE_SHEET;
            }
            return GESTURE_NONE;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (dismissed || isMenuOpen() || fullscreenAnimator != null) {
                return false;
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getRawY();
                    gesture = GESTURE_NONE;
                    downOutside = isOutsideSheet(ev.getY());
                    if (!scroller.isFinished()) {

                        cancelSheetAnimation();
                        startGesture(GESTURE_SHEET, ev);
                        return true;
                    }
                    if (downOutside) {
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_MOVE:
                    if (gesture == GESTURE_NONE) {
                        final int detected = detectGesture(ev);
                        if (detected != GESTURE_NONE) {
                            startGesture(detected, ev);
                            return true;
                        }
                    }
                    break;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (dismissed) {
                return true;
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getRawY();
                    gesture = GESTURE_NONE;
                    downOutside = isOutsideSheet(ev.getY());
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_MOVE:
                    if (gesture == GESTURE_NONE && !downOutside) {
                        final int detected = detectGesture(ev);
                        if (detected != GESTURE_NONE) {
                            startGesture(detected, ev);
                        }
                    }
                    if (gesture == GESTURE_SHEET) {

                        final MotionEvent raw = MotionEvent.obtain(ev);
                        raw.setLocation(ev.getRawX(), ev.getRawY());
                        velocityTracker.addMovement(raw);
                        raw.recycle();
                        setSheetValue(ev.getRawY() - downY);
                    } else if (gesture == GESTURE_LEAVE_FULLSCREEN) {
                        videoCard.setTranslationY(ev.getRawY() - downY);
                    } else if (gesture == GESTURE_ZOOM && ev.getPointerCount() >= 2) {


                        final float base = isExpanded() && videoView.getHeight() > 0 ? fitVideoHeight / videoView.getHeight() : 1f;
                        final float minScale = base * MIN_ZOOM;
                        final float maxScale = base * MAX_ZOOM;
                        final float scale = Math.max(minScale, Math.min(maxScale, distance(ev) / zoomStartDistance));
                        videoView.setScaleX(scale);
                        videoView.setScaleY(scale);
                        videoView.setTranslationX((ev.getX(0) + ev.getX(1)) / 2f - zoomStartX);
                        videoView.setTranslationY((ev.getY(0) + ev.getY(1)) / 2f - zoomStartY);
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (gesture == GESTURE_ZOOM) {
                        finishZoom();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    final boolean up = ev.getActionMasked() == MotionEvent.ACTION_UP;
                    if (gesture == GESTURE_SHEET) {
                        finishSheetDrag(up);
                    } else if (gesture == GESTURE_LEAVE_FULLSCREEN) {

                        if (up && Math.abs(videoCard.getTranslationY()) > dp(120)) {
                            exitFullscreen();
                        } else {
                            videoCard.animate().translationY(0).setDuration(200).setInterpolator(CubicBezierInterpolator.DEFAULT).start();
                        }
                    } else if (gesture == GESTURE_ZOOM) {
                        finishZoom();
                    } else if (up && downOutside && isOutsideSheet(ev.getY())) {

                        RtmpStreamActivity.this.dismiss();
                    } else if (up && fullscreen) {
                        setControlsVisible(!controlsVisible, true);
                    }
                    gesture = GESTURE_NONE;
                    return true;
            }
            return true;
        }

        private boolean isAboveHeaderPlace(float position) {
            return collapsedSheetTop + position < stableInsets.top + ActionBar.getCurrentActionBarHeight();
        }

        private void onFlingFrame() {
            if (scroller.computeScrollOffset()) {
                final int y = scroller.getCurrY();
                final float top = -getExpandTravel();
                setSheetValue(y);
                if ((y <= top || y >= 0) && !scroller.isFinished()) {

                    final float velocity = y >= 0
                        ? Math.min(scroller.getCurrVelocity(), dp(SHEET_BOTTOM_EDGE_VELOCITY_DP))
                        : -Math.min(scroller.getCurrVelocity(), dp(SHEET_TOP_EDGE_VELOCITY_DP));
                    scroller.abortAnimation();
                    springSheetTo(y >= 0 ? 0 : top, velocity, SHEET_EDGE_STIFFNESS);
                    return;
                }
                postOnAnimation(flingRunnable);
            } else if (isAboveHeaderPlace(sheetPosition) && sheetPosition > -getExpandTravel()) {

                springSheetTo(-getExpandTravel(), 0, SHEET_SETTLE_STIFFNESS);
            }
        }


        private void finishZoom() {
            gesture = GESTURE_NONE;
            final int height = videoView.getHeight();
            if (!isExpanded() || height <= 0 || fillVideoHeight <= fitVideoHeight) {
                videoView.animate().scaleX(1f).scaleY(1f).translationX(0).translationY(0).setDuration(220).setInterpolator(CubicBezierInterpolator.DEFAULT).start();
                scheduleHideControls();
                return;
            }
            final float scale = videoView.getScaleX();
            final float shown = height * scale;
            final boolean fill = Math.abs(shown - fillVideoHeight) < Math.abs(shown - fitVideoHeight);
            final float targetScale = (fill ? fillVideoHeight : fitVideoHeight) / height;

            final float centerX = videoView.getWidth() / 2f;
            final float centerY = height / 2f;
            videoView.setTranslationX(videoView.getTranslationX() + (videoView.getPivotX() - centerX) * (1f - scale));
            videoView.setTranslationY(videoView.getTranslationY() + (videoView.getPivotY() - centerY) * (1f - scale));
            videoView.setPivotX(centerX);
            videoView.setPivotY(centerY);
            if (fillAnimator != null) {
                fillAnimator.cancel();
                fillAnimator = null;
            }
            fillWindow = fill;
            videoView.animate().scaleX(targetScale).scaleY(targetScale).translationX(0).translationY(0).setDuration(220).setInterpolator(CubicBezierInterpolator.DEFAULT).withEndAction(() -> {

                fillProgress = fill ? 1f : 0f;
                resetZoomOnLayout = true;
                requestLayout();
            }).start();
            scheduleHideControls();
        }

        private void finishSheetDrag(boolean up) {
            velocityTracker.computeCurrentVelocity(1000);
            final float velocity = velocityTracker.getYVelocity();
            final int sheetHeight = getHeight() - collapsedSheetTop;
            if (sheetPosition < 0) {


                final float travel = getExpandTravel();
                final float flingVelocity = !up || Math.abs(velocity) < minFlingVelocity ? 0 : Math.max(-maxFlingVelocity, Math.min(maxFlingVelocity, velocity));
                if (sheetOverscroll < 0) {

                    springSheetTo(-travel, 0, SHEET_EDGE_STIFFNESS);
                    return;
                }
                cancelSheetAnimation();
                scroller.fling(0, Math.round(sheetPosition), 0, Math.round(flingVelocity), 0, 0, Math.round(-travel), 0);
                if (scroller.getFinalY() > -travel && isAboveHeaderPlace(scroller.getFinalY())) {


                    scroller.abortAnimation();
                    springSheetTo(-travel, flingVelocity, SHEET_SETTLE_STIFFNESS);
                } else {
                    postOnAnimation(flingRunnable);
                }
            } else if (up && (velocity > dp(700) || sheetPosition > sheetHeight / 3f && velocity > -dp(300))) {
                RtmpStreamActivity.this.dismiss();
            } else {
                animateSheetTo(0, 250, null);
            }
        }
    }


    private void updateSystemBars() {
        final Window window = getWindow();
        if (window == null) {
            return;
        }
        final WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(!fullscreen && lightStatusBarUnderSheet && contentView.getSheetEdge() > stableInsets.top / 2);
        if (isExpanded() && !controlsVisible) {
            controller.hide(WindowInsetsCompat.Type.systemBars());
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars());
        }
    }

    private void setControlsVisible(boolean visible, boolean animated) {
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable);
        if (!fullscreen) {
            visible = true;
        }
        if (controlsVisible != visible) {
            controlsVisible = visible;
            if (!visible) {
                closeMenu(false);
            }
            updateSystemBars();
        }
        if (controlsAnimator != null) {
            controlsAnimator.cancel();
            controlsAnimator = null;
        }
        final float to = visible ? 1f : 0f;
        if (animated && controlsProgress != to) {
            controlsAnimator = ValueAnimator.ofFloat(controlsProgress, to);
            controlsAnimator.setDuration(200);
            controlsAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
            controlsAnimator.addUpdateListener(a -> applyControlsProgress((float) a.getAnimatedValue()));
            controlsAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    controlsAnimator = null;
                }
            });
            controlsAnimator.start();
        } else {
            applyControlsProgress(to);
        }
        if (visible) {
            scheduleHideControls();
        }
    }

    private void applyControlsProgress(float progress) {
        controlsProgress = progress;
        final int visibility = progress <= 0f ? View.INVISIBLE : View.VISIBLE;
        actionBar.setAlpha(progress);
        actionBar.setVisibility(visibility);
        buttonsLayout.setAlpha(progress);
        buttonsLayout.setVisibility(visibility);

        final float scrim = progress * fullscreenProgress;
        topScrim.setAlpha(scrim);
        bottomScrim.setAlpha(scrim);
        topScrim.setVisibility(scrim <= 0f ? View.INVISIBLE : View.VISIBLE);
        bottomScrim.setVisibility(scrim <= 0f ? View.INVISIBLE : View.VISIBLE);
    }

    private boolean isMenuOpen() {
        return menuOverlay.isOpened();
    }

    private void closeMenu(boolean animated) {
        menuOverlay.close(animated);
    }

    private void onHideControlsTimer() {
        if (isMenuOpen()) {

            scheduleHideControls();
        } else {
            setControlsVisible(false, true);
        }
    }


    private void scheduleHideControls() {
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable);
        if (fullscreen && controlsVisible && !dismissed) {
            AndroidUtilities.runOnUIThread(hideControlsRunnable, HIDE_CONTROLS_DELAY_MS);
        }
    }


    private void updateState() {
        final TLRPC.Chat newChat = accountInstance.getMessagesController().getChat(call.chatId);
        if (newChat != null) {
            chat = newChat;
        }
        final String title = !TextUtils.isEmpty(call.call.title) ? call.call.title : chat != null ? chat.title : "";
        if (!TextUtils.equals(actionBar.getTitle(), title)) {
            actionBar.setTitle(title);
        }

        if (actionBar.getTitleTextView() != null && (actionBar.getTitleTextView().getRightDrawable() == null || recording != call.recording)) {
            recording = call.recording;
            actionBar.getTitleTextView().setRightDrawable(null);
            actionBar.getTitleTextView().setRightDrawable(liveLabel);
        }
        final int viewers = call.call.participants_count;
        actionBar.setSubtitle(LocaleController.formatPluralString("ViewersWatching", viewers));


        final boolean canManage = ChatObject.canManageCalls(chat);
        final boolean canShareLink = ChatObject.isPublic(chat) || ChatObject.canUserDoAdminAction(chat, ChatObject.ACTION_INVITE);
        inviteItem.setVisibility(canShareLink ? View.VISIBLE : View.GONE);
        editTitleItem.setVisibility(canManage ? View.VISIBLE : View.GONE);
        recordItem.setVisibility(canManage ? View.VISIBLE : View.GONE);
        endItem.setVisibility(canManage ? View.VISIBLE : View.GONE);
        menuItem.setVisibility(canManage || canShareLink ? View.VISIBLE : View.GONE);
        recordItem.setText(getString(call.recording ? R.string.VoipGroupStopRecordCall : R.string.VoipGroupRecordCall));
        shareButton.setButtonEnabled(ChatObject.isPublic(chat) || ChatObject.hasAdminRights(chat) && ChatObject.canAddUsers(chat));
        AndroidUtilities.cancelRunOnUIThread(recordTimeRunnable);
        updateRecordTime();
        updateConnected();
    }


    private void updateRecordTime() {
        if (dismissed) {
            return;
        }
        if (call.recording) {
            recordItem.setSubtext(AndroidUtilities.formatDuration(accountInstance.getConnectionsManager().getCurrentTime() - call.call.record_start_date, false));
            AndroidUtilities.runOnUIThread(recordTimeRunnable, 1000);
        } else {
            recordItem.setSubtext(null);
        }
    }


    private void updateConnected() {
        final VoIPService service = VoIPService.getSharedInstance();
        final boolean now = firstFrameRendered || service != null && service.getCallState() == VoIPService.STATE_ESTABLISHED;
        if (connected != now) {
            connected = now;
            if (liveColorAnimator != null) {
                liveColorAnimator.cancel();
            }
            liveColorAnimator = ValueAnimator.ofFloat(liveColorProgress, now ? 1f : 0f);
            liveColorAnimator.setDuration(300);
            liveColorAnimator.addUpdateListener(a -> {
                liveColorProgress = (float) a.getAnimatedValue();
                if (actionBar.getTitleTextView() != null) {
                    actionBar.getTitleTextView().invalidate();
                }
            });
            liveColorAnimator.start();
        }
        updateRotateButton();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.groupCallUpdated) {
            final Long callId = (Long) args[1];
            if (call.call.id == callId) {
                if (call.call instanceof TLRPC.TL_groupCallDiscarded) {
                    dismiss();
                } else {
                    updateState();
                }
            }
        } else if (id == NotificationCenter.chatInfoDidLoad) {
            final TLRPC.ChatFull chatFull = (TLRPC.ChatFull) args[0];
            if (chatFull.id == call.chatId) {
                updateState();
            }
        } else if (id == NotificationCenter.needShowAlert) {
            if ((Integer) args[0] == 6) {
                showJoinError((String) args[1]);
            }
        } else if (id == NotificationCenter.didEndCall) {
            if (VoIPService.getSharedInstance() == null) {
                dismiss();
            }
        }
    }


    private void showJoinError(String text) {
        final boolean channel = ChatObject.isChannelOrGiga(chat);
        final String error;
        if ("GROUPCALL_PARTICIPANTS_TOO_MUCH".equals(text)) {
            error = getString(channel ? R.string.VoipChannelTooMuch : R.string.VoipGroupTooMuch);
        } else if ("ANONYMOUS_CALLS_DISABLED".equals(text) || "GROUPCALL_ANONYMOUS_FORBIDDEN".equals(text)) {
            error = getString(channel ? R.string.VoipChannelJoinAnonymousAdmin : R.string.VoipGroupJoinAnonymousAdmin);
        } else {
            error = getString(R.string.ErrorOccurred) + "\n" + text;
        }
        final AlertDialog.Builder builder = createAlert();
        builder.setTitle(getString(R.string.VoipGroupVoiceChat));
        builder.setMessage(error);
        builder.setPositiveButton(getString(R.string.OK), null);
        builder.setOnDismissListener(dialog -> dismiss());
        try {
            showAlert(builder.create());
        } catch (Exception ignore) {
        }
    }

    @Override
    public void onStateChanged(int state) {
        if (state == VoIPService.STATE_ENDED) {
            dismiss();
        } else {
            updateConnected();
        }
    }


    private void onActionBarItemClick(int id) {
        scheduleHideControls();
        if (id == -1) {
            onBackPressed();
        } else if (id == ITEM_PIP) {

            RtmpStreamPipContent.openFloating(parentActivity);
        } else if (id == ITEM_INVITE_LINK) {
            getLink();
        } else if (id == ITEM_EDIT_TITLE) {
            editTitle();
        } else if (id == ITEM_RECORD) {
            toggleRecord();
        } else if (id == ITEM_END) {
            endStream();
        }
    }

    private AlertDialog.Builder createAlert() {
        final AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), resourcesProvider);
        builder.setDialogButtonColorKey(Theme.key_voipgroup_listeningText);
        return builder;
    }

    private EditTextBoldCursor createAlertEditText(AlertDialog.Builder builder, CharSequence hint) {
        final EditTextBoldCursor editText = new EditTextBoldCursor(getContext());
        editText.setBackgroundDrawable(Theme.createEditTextDrawable(getContext(), true));
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        editText.setTextColor(Theme.getColor(Theme.key_voipgroup_nameText));
        editText.setHintTextColor(Theme.getColor(Theme.key_voipgroup_lastSeenText));
        editText.setCursorColor(Theme.getColor(Theme.key_voipgroup_nameText));
        editText.setMaxLines(1);
        editText.setLines(1);
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editText.setImeOptions(EditorInfo.IME_ACTION_DONE);
        editText.setGravity(Gravity.LEFT | Gravity.TOP);
        editText.setHint(hint);
        editText.setCursorSize(dp(20));
        editText.setCursorWidth(1.5f);
        editText.setPadding(0, dp(4), 0, 0);
        final LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(editText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, Gravity.TOP | Gravity.LEFT, 24, 6, 24, 12));
        builder.setView(layout);
        return editText;
    }

    private void showAlert(AlertDialog dialog) {
        dialog.setBackgroundColor(Theme.getColor(Theme.key_voipgroup_dialogBackground));
        dialog.show();
        dialog.setTextColor(Theme.getColor(Theme.key_voipgroup_nameText));
    }

    private void showAlertWithInput(AlertDialog.Builder builder, EditTextBoldCursor editText) {
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            editText.requestFocus();
            AndroidUtilities.showKeyboard(editText);
        });

        editText.setOnEditorActionListener((v, actionId, event) -> {
            AndroidUtilities.hideKeyboard(v);
            final View button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (button != null) {
                button.callOnClick();
            }
            return false;
        });
        showAlert(dialog);
    }

    private void editTitle() {
        final AlertDialog.Builder builder = createAlert();
        builder.setTitle(getString(ChatObject.isChannelOrGiga(chat) ? R.string.VoipChannelTitle : R.string.VoipGroupTitle));
        final EditTextBoldCursor editText = createAlertEditText(builder, chat != null ? chat.title : "");
        editText.setFilters(new InputFilter[]{new InputFilter.LengthFilter(TITLE_MAX_LENGTH)});
        if (!TextUtils.isEmpty(call.call.title)) {
            editText.setText(call.call.title);
            editText.setSelection(editText.length());
        }
        builder.setPositiveButton(getString(R.string.Save), (dialog, which) -> {
            AndroidUtilities.hideKeyboard(editText);
            call.setTitle(editText.getText().toString());
        });
        builder.setNegativeButton(getString(R.string.Cancel), (dialog, which) -> AndroidUtilities.hideKeyboard(editText));
        showAlertWithInput(builder, editText);
    }

    private void toggleRecord() {
        final AlertDialog.Builder builder = createAlert();
        if (call.recording) {
            final boolean video = call.call.record_video_active;
            builder.setTitle(getString(R.string.VoipGroupStopRecordingTitle));
            builder.setMessage(getString(ChatObject.isChannelOrGiga(chat) ? R.string.VoipChannelStopRecordingText : R.string.VoipGroupStopRecordingText));
            builder.setPositiveButton(getString(R.string.Stop), (dialog, which) -> {
                call.toggleRecord(null, ChatObject.Call.RECORD_TYPE_AUDIO);
                undoView.showWithAction(0, video ? UndoView.ACTION_VOIP_VIDEO_RECORDING_FINISHED : UndoView.ACTION_VOIP_RECORDING_FINISHED, null);
            });
            builder.setNegativeButton(getString(R.string.Cancel), null);
            showAlert(builder.create());
            return;
        }
        builder.setTitle(getString(R.string.VoipGroupStartRecordingTitle));
        builder.setMessage(getString(R.string.VoipGroupStartRecordingRtmpVideoText));
        final EditTextBoldCursor editText = createAlertEditText(builder, getString(R.string.VoipGroupSaveFileHint));
        builder.setPositiveButton(getString(R.string.Start), (dialog, which) -> {
            AndroidUtilities.hideKeyboard(editText);
            call.toggleRecord(editText.getText().toString(), ChatObject.Call.RECORD_TYPE_VIDEO_LANDSCAPE);
            undoView.showWithAction(0, UndoView.ACTION_VOIP_VIDEO_RECORDING_STARTED, null);
            if (VoIPService.getSharedInstance() != null) {
                VoIPService.getSharedInstance().playStartRecordSound();
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), (dialog, which) -> AndroidUtilities.hideKeyboard(editText));
        showAlertWithInput(builder, editText);
    }

    private void endStream() {
        final AlertDialog.Builder builder = createAlert();
        final boolean channel = ChatObject.isChannelOrGiga(chat);
        builder.setTitle(getString(channel ? R.string.VoipChannelEndAlertTitle : R.string.VoipGroupEndAlertTitle));
        builder.setMessage(getString(channel ? R.string.VoipChannelEndAlertText : R.string.VoipGroupEndAlertText));
        builder.setPositiveButton(getString(R.string.VoipGroupEnd), (dialog, which) -> {
            if (VoIPService.getSharedInstance() != null) {
                VoIPService.getSharedInstance().hangUp(1);
            }
            dismiss();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.didStartedCall);
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        final AlertDialog dialog = builder.create();
        showAlert(dialog);
        final View button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button instanceof TextView) {
            ((TextView) button).setTextColor(Theme.getColor(Theme.key_voipgroup_leaveCallMenu));
        }
    }


    private void getLink() {
        if (chat == null) {
            return;
        }
        final MessagesController controller = accountInstance.getMessagesController();
        final String username = ChatObject.getPublicUsername(chat);
        if (ChatObject.isPublic(chat)) {
            final String chatLink = TextUtils.isEmpty(username) ? null : controller.linkPrefix + "/" + username;
            final TL_phone.exportGroupCallInvite req = new TL_phone.exportGroupCallInvite();
            req.call = call.getInputGroupCall();
            accountInstance.getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (response instanceof TL_phone.exportedGroupCallInvite && !TextUtils.isEmpty(((TL_phone.exportedGroupCallInvite) response).link)) {
                    openShareAlert(((TL_phone.exportedGroupCallInvite) response).link, false);
                } else {
                    openShareAlert(chatLink, true);
                }
            }));
            return;
        }
        if (!TextUtils.isEmpty(username)) {
            openShareAlert(controller.linkPrefix + "/" + username, true);
            return;
        }
        final TLRPC.ChatFull chatFull = controller.getChatFull(chat.id);
        if (chatFull != null && chatFull.exported_invite != null && !TextUtils.isEmpty(chatFull.exported_invite.link)) {
            openShareAlert(chatFull.exported_invite.link, true);
            return;
        }
        final TLRPC.TL_messages_exportChatInvite req = new TLRPC.TL_messages_exportChatInvite();
        req.peer = MessagesController.getInputPeer(chat);
        accountInstance.getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (response instanceof TLRPC.TL_chatInviteExported) {
                final TLRPC.TL_chatInviteExported invite = (TLRPC.TL_chatInviteExported) response;
                if (chatFull != null) {
                    chatFull.exported_invite = invite;
                }
                openShareAlert(invite.link, true);
            }
        }));
    }

    private void openShareAlert(String url, boolean withMessage) {
        if (dismissed || TextUtils.isEmpty(url) || shareAlert != null) {
            return;
        }
        final String message = withMessage ? LocaleController.formatString(ChatObject.isChannelOrGiga(chat) ? R.string.VoipChannelInviteText : R.string.VoipGroupInviteText, url) : url;
        shareAlert = new ShareAlert(getContext(), null, null, message, null, false, url, null, false, true) {
            @Override
            protected void onSend(LongSparseArray<TLRPC.Dialog> dids, int count, TLRPC.TL_forumTopic topic, boolean showToast) {
                if (!showToast) {
                    return;
                }
                if (dids.size() == 1) {
                    undoView.showWithAction(dids.valueAt(0).id, UndoView.ACTION_VOIP_INVITE_LINK_SENT, count);
                } else {
                    undoView.showWithAction(0, UndoView.ACTION_VOIP_INVITE_LINK_SENT, count, dids.size(), null, null);
                }
            }
        };
        shareAlert.setDelegate(new ShareAlert.ShareAlertDelegate() {
            @Override
            public boolean didCopy() {
                if (AndroidUtilities.shouldShowClipboardToast()) {
                    undoView.showWithAction(0, UndoView.ACTION_VOIP_LINK_COPIED, null, null, null, null);
                }
                return true;
            }
        });
        shareAlert.setOnDismissListener(dialog -> shareAlert = null);
        shareAlert.show();
    }


    private void updateUnderlyingContent() {
        final boolean cover = !dismissed && !closing && contentView.isShown() && contentView.getAlpha() >= 1f && contentView.getTranslationY() == 0
            && (fullscreenProgress >= 1f || contentView.getSheetEdge() <= 0);
        if (cover == underlyingHidden) {
            return;
        }
        final View content = parentActivity.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }
        underlyingHidden = cover;
        content.setVisibility(cover ? View.INVISIBLE : View.VISIBLE);
    }

    private void updateScreenGlass() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && screenGlassSource != null && contentView != null) {
            ((ScreenGlassSource) screenGlassSource).update(contentView.getWidth(), contentView.getHeight());
        }
    }


    @RequiresApi(api = Build.VERSION_CODES.S)
    private static final class ScreenGlassSource implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner {
        private static final int DOWNSAMPLE = 5;
        private static final float BLUR_DP = 9;

        interface Backdrop {
            void draw(Canvas canvas);
        }

        private final RenderNode node = new RenderNode("rtmpStreamGlass");
        private final Backdrop backdrop;
        private boolean recording;

        ScreenGlassSource(Backdrop backdrop) {
            this.backdrop = backdrop;

            final float sigma = (0.57735f * AndroidUtilities.dpf2(BLUR_DP) + 0.5f) / DOWNSAMPLE;
            final float radius = Math.max(0f, (sigma - 0.5f) / 0.57735f);
            node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            node.setPivotX(0);
            node.setPivotY(0);
            node.setScaleX(DOWNSAMPLE);
            node.setScaleY(DOWNSAMPLE);
        }

        void update(int width, int height) {

            if (recording || width <= 0 || height <= 0 || !GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
                return;
            }
            final int w = (width + DOWNSAMPLE - 1) / DOWNSAMPLE, h = (height + DOWNSAMPLE - 1) / DOWNSAMPLE;
            node.setPosition(0, 0, w, h);
            recording = true;
            final RecordingCanvas canvas = node.beginRecording(w, h);
            try {
                canvas.scale(1f / DOWNSAMPLE, 1f / DOWNSAMPLE);
                backdrop.draw(canvas);
            } finally {
                node.endRecording();
                recording = false;
            }
        }


        @Override
        public BlurredBackgroundDrawable createDrawable() {
            final BlurredBackgroundDrawable drawable = new BlurredBackgroundDrawable(this) {
                private final RectF sheenRect = new RectF();

                @Override
                public void draw(@NonNull Canvas canvas) {
                    super.draw(canvas);
                    final Rect b = getPaddedBounds();
                    if (b.isEmpty() || getAlpha() == 0) {
                        return;
                    }
                    sheenRect.set(b);
                    canvas.save();
                    canvas.clipPath(getPath());

                    QrGlass.drawSheenRound(canvas, sheenRect, 0, false, getAlpha() / 255f);
                    canvas.restore();
                }
            };
            return drawable;
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            canvas.save();
            canvas.clipRect(left, top, right, bottom);
            if (!GlassEngine.getCurrentGlassSettings().isBlurEnabled || !canvas.isHardwareAccelerated()) {


                canvas.drawColor(SHEET_COLOR);
            } else {

                canvas.drawRenderNode(node);
            }
            canvas.restore();
        }
    }


    private static int leaveButtonColor() {
        return ColorUtils.setAlphaComponent(ColorUtils.compositeColors(Theme.getColor(Theme.key_voipgroup_leaveButton), SHEET_COLOR), LEAVE_BUTTON_ALPHA);
    }


    private BlurredBackgroundColorProvider glassButtonColors() {
        return buttonColors(() -> ColorUtils.blendARGB(SHEET_BUTTON_COLOR, BUTTON_COLOR, fullscreenProgress));
    }

    private BlurredBackgroundColorProvider buttonColors(int color) {
        return buttonColors(() -> color);
    }


    private BlurredBackgroundColorProvider buttonColors(java.util.function.IntSupplier color) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> color.getAsInt())
            .setStrokeColorTop(0, 0)
            .setStrokeColorBottom(0, 0)
            .setShadowColor(0, 0)
            .build();
    }

    private static class StreamButton extends LinearLayout {
        private final ImageView imageView;
        private final BlurredBackgroundDrawable glass;
        private final TextView textView;

        StreamButton(Context context, int icon, BlurredBackgroundDrawableViewFactory glass, BlurredBackgroundColorProvider colors, String text) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            imageView = new ImageView(context);


            imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            imageView.setPadding(dp(BUTTON_RIM_ROOM_DP + 14), dp(BUTTON_RIM_ROOM_DP + 14), dp(BUTTON_RIM_ROOM_DP + 14), dp(BUTTON_RIM_ROOM_DP + 14));
            this.glass = glass.create(imageView, colors).setRadius(dp(26)).setPadding(dp(BUTTON_RIM_ROOM_DP));
            imageView.setBackground(this.glass);
            imageView.setForeground(new InsetDrawable(Theme.createSimpleSelectorCircleDrawable(dp(52), Color.TRANSPARENT, ColorUtils.setAlphaComponent(Color.WHITE, 0x33)), dp(BUTTON_RIM_ROOM_DP)));
            imageView.setColorFilter(Color.WHITE);
            addView(imageView, LayoutHelper.createLinear(52 + BUTTON_RIM_ROOM_DP * 2, 52 + BUTTON_RIM_ROOM_DP * 2, Gravity.CENTER_HORIZONTAL, 0, 6 - BUTTON_RIM_ROOM_DP, 0, 0));
            textView = new TextView(context);
            textView.setTextColor(Color.WHITE);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            textView.setSingleLine(true);
            textView.setGravity(Gravity.CENTER_HORIZONTAL);
            addView(textView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 6, 0, 0));
            set(icon, text);
        }

        void set(int icon, String text) {
            imageView.setImageResource(icon);
            textView.setText(text);
            setContentDescription(text);
        }

        void updateGlassColors() {
            glass.updateColors();
            glass.invalidateSelf();
        }

        void setButtonEnabled(boolean enabled) {
            imageView.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.5f);
        }

        @Override
        public void setOnClickListener(OnClickListener listener) {
            imageView.setOnClickListener(listener);
        }
    }


    private class LiveLabelDrawable extends Drawable {
        private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String text = getString(R.string.VoipChannelLabelLive);
        private final RectF rect = new RectF();
        private final float textWidth;

        LiveLabelDrawable() {
            textPaint.setTextSize(dp(11));
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setColor(Color.WHITE);
            textWidth = textPaint.measureText(text);
        }

        private int getLabelWidth() {
            return (int) Math.ceil(textWidth) + dp(16);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect bounds = getBounds();
            rect.set(bounds.left + dp(6), bounds.top, bounds.left + dp(6) + getLabelWidth(), bounds.bottom);
            paint.setColor(ColorUtils.blendARGB(LIVE_CONNECTING_COLOR, LIVE_COLOR, liveColorProgress));
            canvas.drawRoundRect(rect, dp(9), dp(9), paint);
            final Paint.FontMetrics metrics = textPaint.getFontMetrics();
            canvas.drawText(text, rect.centerX() - textWidth / 2f, rect.centerY() - (metrics.ascent + metrics.descent) / 2f, textPaint);
            if (recording) {
                paint.setColor(LIVE_COLOR);
                canvas.drawCircle(rect.right + dp(6 + 4), rect.centerY(), dp(4), paint);
            }
        }

        @Override
        public int getIntrinsicWidth() {
            return dp(6) + getLabelWidth() + (recording ? dp(6 + 8) : 0);
        }

        @Override
        public int getIntrinsicHeight() {
            return dp(18);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
