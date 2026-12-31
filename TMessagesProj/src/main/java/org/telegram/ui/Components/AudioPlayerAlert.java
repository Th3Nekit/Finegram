/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.FloatProperty;
import android.util.Property;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import androidx.media3.common.C;
import com.google.android.gms.cast.framework.CastContext;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.FileRefController;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.messenger.chromecast.ChromecastController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSlider;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.CastSync;
import org.telegram.ui.Cells.AudioPlayerCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ChooseQualityLayout;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;
import org.telegram.ui.Stories.recorder.SelectAudioAlert;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.helpers.SleepHelper;
import com.th3nekit.finegram.core.ui.MusicLyricsView;
import com.th3nekit.finegram.core.ui.MusicPlayerLayout;
import com.th3nekit.finegram.core.ui.MusicPlayerSurface;
import com.th3nekit.finegram.core.ui.PlayerButtonDrawable;
import com.th3nekit.finegram.core.ui.PlayerPalette;
import com.th3nekit.finegram.core.ui.PlayerShapeDrawable;
import com.th3nekit.finegram.core.ui.PlayerSpring;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;
import com.th3nekit.finegram.core.configs.FinegramPlayerConfig;
import com.th3nekit.finegram.core.configs.FinegramCoreConfig;

public class AudioPlayerAlert extends BottomSheet implements NotificationCenter.NotificationCenterDelegate, DownloadController.FileDownloadProgressListener {

    public static AudioPlayerAlert instance;

    private final FinegramPlayerConfig.Observer playerSettingsObserver = new FinegramPlayerConfig.Observer("FG_Player", () -> {
        if (this.containerView != null && !isDismissed()) {
            this.containerView.requestLayout();
            updatePlayerColors();
            updatePlayingVisuals(false);
        }
    });

    private View actionBarBackground;
    private ActionBar actionBar;
    private View actionBarShadow;
    private View playerShadow;
    private boolean searchWas;
    private boolean searching;

    private RecyclerListView listView;
    private LinearLayoutManager layoutManager;
    private ListAdapter listAdapter;
    private LinearLayout emptyView;
    private ImageView emptyImageView;
    private TextView emptyTitleTextView;
    private TextView emptySubtitleTextView;

    private FrameLayout playerLayout;
    private FrameLayout transportLayout;
    private TextView queueButton;
    private ImageView lyricsButton;
    private MusicLyricsView lyricsView;
    private boolean showLyrics;
    private boolean showPlaylist;
    private ValueAnimator playlistAnimator;
    private float playlistProgress;
    private boolean playlistTransition;
    private MusicPlayerLayout musicLayout;
    private MusicPlayerLayout.Compact compactMusicLayout;
    private ScrollView playerViewport;
    private MusicPlayerSurface musicSurface;
    private int musicQueueExtra;
    private int musicPlayerWidth;
    private int transportSurfaceInset = -1;
    private boolean musicContainerMode;
    private PlayerButtonDrawable playBackground, prevBackground, nextBackground, shuffleBackground, repeatBackground;
    private PlayerButtonDrawable optionsBackground, speedBackground, queueBackground, lyricsBackground;
    private boolean playerButtonsStyled;
    private final boolean material = FinegramPlayerConfig.INSTANCE.getMaterialPlayer();
    private PlayerPalette palette;
    private PlayerShapeDrawable[] transportShapes, toolShapes;
    private final PlayerSpring[] transportPress = {new PlayerSpring(700f, .62f), new PlayerSpring(700f, .62f), new PlayerSpring(700f, .62f)};
    private long transportFrame;
    private boolean transportMoving;
    private int materialSurface, materialPanel;
    private ValueAnimator materialFade;
    private final Paint materialPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private PlayPauseDrawable largePlayPause;
    private boolean speedIconPlain;
    private int playerAccent;
    private float coverSpin;
    private long coverSpinFrame;
    private final Rect coverVisibleRect = new Rect();
    private final Runnable coverSpinTick = this::spinCover;
    private ValueAnimator coverSwipeAnimator;
    private ButtonWithCounterView saveToProfileButton;
    private ButtonWithCounterView unsaveFromProfileButton;
    private ItemTouchHelper itemTouchHelper;
    private CoverContainer coverContainer;
    private ClippingTextViewSwitcher titleTextView;
    private RLottieImageView prevButton;
    private RLottieImageView nextButton;
    private ClippingTextViewSwitcher authorTextView;
    private ActionBarMenuItem optionsButton;
    private ChooseQualityLayout.QualityIcon optionsIcon;
    private ActionBarMenuSubItem castItem;
    private CastMediaRouteButton castItemButton;
    private boolean castAvailable;
    private LineProgressView progressView;
    private SeekBarView seekBarView;
    private SimpleTextView timeTextView;
    private ActionBarMenuItem playbackSpeedButton;
    private SpeedIconDrawable speedIcon;
    private ActionBarMenuSlider.SpeedSlider speedSlider;
    private ActionBarMenuSubItem musicPitchItem;
    private boolean slidingSpeed;
    private ActionBarMenuSubItem[] speedItems = new ActionBarMenuSubItem[6];
    private TextView durationTextView;
    private ActionBarMenuItem repeatButton;
    private ActionBarMenuSubItem repeatSongItem;
    private ActionBarMenuSubItem repeatListItem;
    private ActionBarMenuSubItem shuffleListItem;
    private ActionBarMenuSubItem reverseOrderItem;
    private ImageView playButton;
    private PlayPauseDrawable playPauseDrawable;
    private FrameLayout blurredView;
    private BackupImageView bigAlbumConver;
    private ActionBarMenuItem addItem;
    private ActionBarMenuItem searchItem;
    private boolean blurredAnimationInProgress;
    private View[] buttons = new View[5];
    private SpringAnimation seekBarBufferSpring;

    private boolean draggingSeekBar;
    private MessageObject seekMessageObject;
    private ImageView shuffleButton;
    private TransportButton activeTransportButton;

    private long lastBufferedPositionCheck;
    private boolean currentAudioFinishedLoading;

    private boolean scrollToSong = true;

    private int searchOpenPosition = -1;
    private int searchOpenOffset;

    private final boolean isProfilePlaylist;
    private final boolean padWithItem;

    private MessagesController.SavedMusicList savedMusicList;
    private boolean isMyList() {
        return savedMusicList != null && savedMusicList.dialogId == UserConfig.getInstance(currentAccount).getClientUserId();
    }

    private ArrayList<MessageObject> playlist;
    private MessageObject lastMessageObject;
    private boolean noforwards;

    private int scrollOffsetY = Integer.MAX_VALUE;
    private int topBeforeSwitch;

    private boolean inFullSize;

    private String currentFile;

    private AnimatorSet actionBarAnimation;

    private int lastTime = -1;
    private int lastDuration;

    private int TAG;

    private LaunchActivity parentActivity;
    int rewindingState;
    float rewindingProgress = -1;

    private boolean wasLight;
    private float lastStatusBarRad = -1f;

    private static final int SPEED_PITCH_ITEM = 6;

    private final static float[] speeds = new float[] {
            .5f, 1f, 1.2f, 1.5f, 1.7f, 2f
    };

    public static boolean showLyrics(BaseFragment host) {
        MessageObject message = MediaController.getInstance().getPlayingMessageObject();
        if (host == null || !(host.getParentActivity() instanceof LaunchActivity)
                || host.getParentLayout() == null || host.getParentActivity().isFinishing() || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter
                || message == null || !message.isMusic() || message.currentAccount != host.getCurrentAccount()
                || message.currentAccount != UserConfig.selectedAccount
                || !UserConfig.getInstance(message.currentAccount).isClientActivated()) return false;
        AudioPlayerAlert alert = instance;
        if (alert == null || alert.isDismissed() || alert.currentAccount != message.currentAccount) {
            if (alert != null && !alert.isDismissed()) alert.dismiss();
            alert = new AudioPlayerAlert(host.getParentActivity(), host.getResourceProvider());
            if (host.showDialog(alert) == null) { alert.dismiss(); return false; }
            }
        alert.setLyricsVisible(true);
        return true;
            }

    public AudioPlayerAlert(final Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context, true, resourcesProvider);
        doNotOverlayNavigationBar = true;
        occupyNavigationBar = isPlayingMusic();
        fixNavigationBar(occupyNavigationBar ? Color.TRANSPARENT : getThemedColor(Theme.key_windowBackgroundGray));

        MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject != null) {
            currentAccount = messageObject.currentAccount;
        } else {
            currentAccount = UserConfig.selectedAccount;
        }

        parentActivity = (LaunchActivity) context;

        TAG = DownloadController.getInstance(currentAccount).generateObserverTag();
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.fileLoadProgressChanged);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.musicDidLoad);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.moreMusicDidLoad);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.musicIdsLoaded);
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.messagePlayingSpeedChanged);

        containerView = new FrameLayout(context) {

            private RectF rect = new RectF();
            private boolean ignoreLayout = false;
            private int lastMeasturedHeight;
            private int lastMeasturedWidth;

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                return !isDismissed() && super.onTouchEvent(e);
            }

            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                if (musicContainerMode && isDismissed()) {
                    super.onMeasure(MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY));
                    return;
                }
                int safeBottom = occupyNavigationBar ? Math.max(0, getSystemBottomInset()) : 0;
                if (getPaddingBottom() != safeBottom) {
                    setPadding(getPaddingLeft(), getPaddingTop(), getPaddingRight(), safeBottom);
                }
                int totalHeight = MeasureSpec.getSize(heightMeasureSpec);
                int w = MeasureSpec.getSize(widthMeasureSpec);
                if (totalHeight != lastMeasturedHeight || w != lastMeasturedWidth) {
                    cancelPlaylistAnimation();
                    if (blurredView.getTag() != null) {
                        showAlbumCover(false, false);
                    }
                    lastMeasturedWidth = w;
                    lastMeasturedHeight = totalHeight;
                }
                ignoreLayout = true;
                playerViewport.setVisibility(searchWas || keyboardVisible ? INVISIBLE : VISIBLE);
                playerShadow.setVisibility(playerViewport.getVisibility());
                int availableHeight = Math.max(0, totalHeight - getPaddingTop() - getPaddingBottom());
                int playerWidth = Math.max(0, w - getPaddingLeft() - getPaddingRight());
                updatePlayerLayout(playerWidth, availableHeight - ActionBar.getCurrentActionBarHeight() - AndroidUtilities.statusBarHeight - dp(12));

                LayoutParams layoutParams = (LayoutParams) listView.getLayoutParams();
                layoutParams.topMargin = ActionBar.getCurrentActionBarHeight() + AndroidUtilities.statusBarHeight;

                layoutParams = (LayoutParams) actionBarShadow.getLayoutParams();
                layoutParams.topMargin = ActionBar.getCurrentActionBarHeight() + AndroidUtilities.statusBarHeight;

                layoutParams = (LayoutParams) blurredView.getLayoutParams();
                layoutParams.topMargin = -getPaddingTop();

                int playerHeight = playerViewport.getLayoutParams().height;
                int contentSize = playerHeight;
                if (playlist.size() > 1) {
                    contentSize += backgroundPaddingTop + playlist.size() * dp(56);
                }
                int padding;
                if (searching || keyboardVisible) {
                    padding = dp(8);
                } else {
                    padding = (contentSize < availableHeight ? availableHeight - contentSize : availableHeight - (int) (availableHeight / 5 * 3.5f)) + dp(8);
                    if (padding > availableHeight - playerHeight - dp(150)) {
                        padding = availableHeight - playerHeight - dp(150);
                    }
                    if (padding < 0) {
                        padding = 0;
                    }
                }


                if (padWithItem || musicContainerMode) {
                    padding = 0;
                }
                if (listView.getPaddingTop() != padding) {
                    listView.setPadding(0, padding, 0, searching && keyboardVisible ? 0 : listView.getPaddingBottom());
                }
                ignoreLayout = false;
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(totalHeight, MeasureSpec.EXACTLY));
                inFullSize = getMeasuredHeight() >= totalHeight;
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                updateLayout();
                updateEmptyViewPosition();
            }

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (!musicContainerMode && ev.getAction() == MotionEvent.ACTION_DOWN && scrollOffsetY != 0 && actionBar.getAlpha() == 0.0f) {
                    boolean dismiss;
                    if (listAdapter.getItemCount() > 0) {
                        dismiss = ev.getY() < scrollOffsetY + dp(12);
                    } else {
                        dismiss = ev.getY() < getMeasuredHeight() - playerViewport.getLayoutParams().height - dp(12);
                    }
                    if (dismiss) {
                        dismiss();
                        return true;
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }

            @Override
            public void requestLayout() {
                if (ignoreLayout) {
                    return;
                }
                super.requestLayout();
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (musicContainerMode) {
                    shadowDrawable.setBounds(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    shadowDrawable.draw(canvas);
                    drawMusicBackground(canvas, getMeasuredWidth(), getMeasuredHeight());
                } else if (playlist.size() <= 1) {
                    shadowDrawable.setBounds(0, getMeasuredHeight() - playerViewport.getMeasuredHeight() - backgroundPaddingTop, getMeasuredWidth(), getMeasuredHeight());
                    shadowDrawable.draw(canvas);
                    if (isProfilePlaylist) {
                        actionBar.setVisibility(View.GONE);
                    }
                } else {
                    if (listView.getVisibility() != View.VISIBLE) return;

                    int offset = dp(13);
                    int top = scrollOffsetY - backgroundPaddingTop - offset;
                    top += listView.getTranslationY();
                    if (isProfilePlaylist) {
                        top -= ActionBar.getCurrentActionBarHeight();
                        top += dp(10);
                    }
                    int y = top + dp(20);

                    int height = getMeasuredHeight() + dp(15) + backgroundPaddingTop;
                    float rad = 1.0f;

                    float moveProgress = 0;
                    if (!isProfilePlaylist && top + backgroundPaddingTop < ActionBar.getCurrentActionBarHeight()) {
                        float toMove = offset + dp(11 - 7);
                        moveProgress = Math.min(1.0f, (ActionBar.getCurrentActionBarHeight() - top - backgroundPaddingTop) / toMove);
                        float availableToMove = ActionBar.getCurrentActionBarHeight() - toMove;

                        int diff = (int) (availableToMove * moveProgress);
                        top -= diff;
                        y -= diff;
                        height += diff;
                        rad = 1.0f - moveProgress;
                    }

                    top += (int) (AndroidUtilities.statusBarHeight * (1f - moveProgress));
                    y += (int) (AndroidUtilities.statusBarHeight * (1f - moveProgress));

                    shadowDrawable.setBounds(0, top, getMeasuredWidth(), height);
                    shadowDrawable.draw(canvas);

                    if (!isProfilePlaylist && rad != 1.0f) {
                        Theme.dialogs_onlineCirclePaint.setColor(getThemedColor(Theme.key_dialogBackground));
                        rect.set(backgroundPaddingLeft, backgroundPaddingTop + top, getMeasuredWidth() - backgroundPaddingLeft, backgroundPaddingTop + top + dp(24));
                        canvas.drawRoundRect(rect, dp(12) * rad, dp(12) * rad, Theme.dialogs_onlineCirclePaint);
                    }

                    if (!isProfilePlaylist && rad != 0) {
                        float alphaProgress = 1.0f;
                        int w = dp(36);
                        rect.set((getMeasuredWidth() - w) / 2, y, (getMeasuredWidth() + w) / 2, y + dp(4));
                        int color = getThemedColor(Theme.key_sheet_scrollUp);
                        int alpha = Color.alpha(color);
                        Theme.dialogs_onlineCirclePaint.setColor(color);
                        Theme.dialogs_onlineCirclePaint.setAlpha((int) (alpha * alphaProgress * rad));
                        canvas.drawRoundRect(rect, dp(2), dp(2), Theme.dialogs_onlineCirclePaint);
                    }

                    if (isProfilePlaylist) {
                        actionBar.setVisibility(View.VISIBLE);
                        final float actionBarY = Math.max(0, top - AndroidUtilities.statusBarHeight - backgroundPaddingTop + dp(20) + dp(6) * (1.0f - actionBarSlide) - actionBar.getTop());
                        actionBar.setTranslationY(actionBarY);
                        actionBarShadow.setTranslationY(actionBarY);
                    }
                }
            }

            @Override
            protected void onAttachedToWindow() {
                playerSettingsObserver.start();
                super.onAttachedToWindow();
                Bulletin.addDelegate(this, new Bulletin.Delegate() {
                    @Override
                    public int getBottomOffset(int tag) {
                        return playerViewport.getHeight();
                    }
                });
            }

            @Override
            public void onWindowFocusChanged(boolean focused) {
                super.onWindowFocusChanged(focused);
                if (focused) updatePlayingVisuals(false);
                else stopCoverMotion();
            }

            @Override
            protected void onWindowVisibilityChanged(int visibility) {
                super.onWindowVisibilityChanged(visibility);
                if (visibility == VISIBLE) updatePlayingVisuals(false);
                else stopCoverMotion();
            }

            @Override
            protected void onDetachedFromWindow() {
                playerSettingsObserver.stop();
                super.onDetachedFromWindow();
                cancelPlaylistAnimation();
                stopCoverMotion();
                Bulletin.removeDelegate(this);
            }
        };
        containerView.setWillNotDraw(false);
        containerView.setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, 0);

        actionBar = new ActionBar(context, resourcesProvider) {
            @Override
            public void setAlpha(float alpha) {
                super.setAlpha(alpha);
                containerView.invalidate();
            }
        };
        actionBar.setBackgroundColor(0);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        ThemeBind.actionBarItemsColor(actionBar, Theme.key_player_actionBarTitle, resourcesProvider, false);
        ThemeBind.actionBarItemsBackgroundColor(actionBar, Theme.key_player_actionBarSelector, resourcesProvider, false);
        ThemeBind.actionBarTitleColor(actionBar, Theme.key_player_actionBarTitle, resourcesProvider);
        ThemeBind.actionBarSubtitleColor(actionBar, Theme.key_player_actionBarSubtitle, resourcesProvider);
        actionBar.setOccupyStatusBar(true);

        final ActionBarMenu menu = actionBar.createMenu();
        menu.setLayoutParams(LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        actionBarBackground = new View(context);
        ThemeBind.backgroundColor(actionBarBackground, Theme.key_dialogBackground, resourcesProvider);
        actionBar.addView(actionBarBackground, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        actionBarBackground.setAlpha(0.0f);
        actionBar.setAlpha(0.0f);

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    dismiss();
                } else {
                    onSubItemClick(id);
                }
            }
        });

        actionBarShadow = new View(context);
        actionBarShadow.setAlpha(0.0f);
        actionBarShadow.setBackgroundResource(R.drawable.header_shadow);

        playerShadow = new View(context);
        ThemeBind.backgroundColor(playerShadow, Theme.key_dialogShadowLine, resourcesProvider);

        playerLayout = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int height = getLayoutParams().height;
                if (height >= 0) {
                    heightMeasureSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (isMaterial()) return;
                if (musicLayout != null && coverContainer != null && coverContainer.getVisibility() == VISIBLE) {
                    float cx = coverContainer.getLeft() + coverContainer.getTranslationX() + coverContainer.getWidth() / 2f;
                    float cy = coverContainer.getTop() + coverContainer.getHeight() / 2f;
                    float hw = coverContainer.getWidth() * coverContainer.getScaleX() / 2f;
                    float hh = coverContainer.getHeight() * coverContainer.getScaleY() / 2f;
                    musicSurface.drawCoverGlow(canvas, cx - hw, cy - hh, cx + hw, cy + hh, AndroidUtilities.density, coverContainer.getAlpha());
                }
                musicSurface.drawPanel(canvas, musicLayout, getWidth(), AndroidUtilities.density,
                        getThemedColor(Theme.key_player_background), getThemedColor(Theme.key_player_buttonActive), musicQueueExtra);
            }

            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                musicSurface.clear();
            }

            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                if (coverContainer != null) musicSurface.update(coverContainer.getImageReceiver());
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (musicLayout == null && compactMusicLayout == null && playbackSpeedButton != null && durationTextView != null) {
                    int x = durationTextView.getLeft() - dp(4) - playbackSpeedButton.getMeasuredWidth();
                    playbackSpeedButton.layout(x, playbackSpeedButton.getTop(), x + playbackSpeedButton.getMeasuredWidth(), playbackSpeedButton.getBottom());
                }
            }

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                return true;
            }
        };
        musicSurface = new MusicPlayerSurface(containerView);
        musicSurface.setOnArtworkReady(() -> {
            updatePlayerColors();
            if (playerLayout != null) playerLayout.invalidate();
        });
        playerLayout.setWillNotDraw(false);

        coverContainer = new CoverContainer(context) {

            private final Drawable placeholder = ContextCompat.getDrawable(context, R.drawable.music_empty).mutate();
            private final int coverTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            private int placeholderColor;
            private float startX, startY;
            private boolean tracking, swiping, peeking;
            private final Runnable peek = () -> {
                if (getImageReceiver().hasBitmapImage()) {
                    peeking = true;
                    showAlbumCover(true, true);
                }
            };

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (coverSwipeAnimator != null) return false;
                        startX = event.getRawX();
                        startY = event.getRawY();
                        tracking = true;
                        swiping = peeking = false;
                        postDelayed(peek, ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!tracking || peeking) return true;
                        float dx = event.getRawX() - startX, dy = event.getRawY() - startY;
                        if (!swiping && Math.max(Math.abs(dx), Math.abs(dy)) > coverTouchSlop) {
                            removeCallbacks(peek);
                            swiping = musicLayout != null && Math.abs(dx) > Math.abs(dy);
                            tracking = swiping;
                            if (swiping && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    }
                        if (swiping) setCoverSwipe(playlist.size() > 1 ? dx : dx * .25f);
                        return true;
                    case MotionEvent.ACTION_UP:
                        removeCallbacks(peek);
                        if (peeking) {
                        showAlbumCover(false, true);
                        } else if (swiping) {
                            finishCoverSwipe(event.getRawX() - startX);
                        } else if (tracking && getImageReceiver().hasBitmapImage()) {
                            showAlbumCover(true, true);
                    }
                        tracking = swiping = peeking = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        removeCallbacks(peek);
                        if (peeking) showAlbumCover(false, true);
                        if (swiping) finishCoverSwipe(0);
                        tracking = swiping = peeking = false;
                        return true;
                }
                return true;
            }

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if ((musicLayout != null || isMaterial()) && !getImageReceiver().hasBitmapImage()) {
                    int color = isMaterial() && palette != null ? palette.onSurfaceVariant : getThemedColor(Theme.key_player_button);
                    if (placeholderColor != color) {
                        placeholderColor = color;
                        placeholder.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                    }
                    int size = Math.min(dp(56), getWidth() / 2);
                    int x = (getWidth() - size) / 2;
                    int y = (getHeight() - size) / 2;
                    placeholder.setBounds(x, y, x + size, y + size);
                    placeholder.draw(canvas);
                }
            }

            @Override
            protected void onImageUpdated(ImageReceiver imageReceiver) {
                int previousAccent = musicSurface.getAccent();
                musicSurface.update(imageReceiver);
                if (previousAccent != musicSurface.getAccent() && musicLayout != null) updatePlayerColors();
                final Bitmap b = imageReceiver.getBitmap();
                final int padding = musicLayout != null || compactMusicLayout != null ? 0 : dp(64);
                setCustomPaddingRight(padding, true);
                if (blurredView.getTag() != null) {
                    bigAlbumConver.setImageBitmap(b);
                }
            }
        };
        coverContainer.setWillNotDraw(false);
        playerLayout.addView(coverContainer, LayoutHelper.createFrame(44, 44, Gravity.TOP | Gravity.RIGHT, 0, 20, 20, 0));

        titleTextView = new ClippingTextViewSwitcher(context) {
            @Override
            protected TextView createTextView() {
                final TextView textView = new MarqueeTextView(context);
                ThemeBind.textColor(textView, Theme.key_player_actionBarTitle, AudioPlayerAlert.this.resourcesProvider);
                textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
                textView.setTypeface(AndroidUtilities.bold());
                textView.setIncludeFontPadding(false);
                textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                textView.setEllipsize(TextUtils.TruncateAt.END);
                textView.setSingleLine(true);
                return textView;
            }
        };
        playerLayout.addView(titleTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 20, 20, 20, 0));

        authorTextView = new ClippingTextViewSwitcher(context) {
            @Override
            protected TextView createTextView() {
                final TextView textView = new MarqueeTextView(context);
                ThemeBind.textColor(textView, Theme.key_player_time, AudioPlayerAlert.this.resourcesProvider);
                textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                textView.setIncludeFontPadding(false);
                textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                textView.setEllipsize(TextUtils.TruncateAt.END);
                textView.setSingleLine(true);
                textView.setPadding(dp(6), 0, dp(6), dp(1));
                ThemeBind.selectorBackground(textView, Theme.createRadSelectorDrawable(getThemedColor(Theme.key_listSelector), dp(4), dp(4)), null, ThemeBind.of(Theme.key_listSelector), AudioPlayerAlert.this.resourcesProvider);

                textView.setOnClickListener(view -> {
                    int dialogsCount = MessagesController.getInstance(currentAccount).getTotalDialogsCount();
                    if (dialogsCount <= 10 || TextUtils.isEmpty(textView.getText().toString())) {
                        return;
                    }
                    String query = textView.getText().toString();
                    if (parentActivity.getActionBarLayout().getLastFragment() instanceof DialogsActivity) {
                        DialogsActivity dialogsActivity = (DialogsActivity) parentActivity.getActionBarLayout().getLastFragment();
                        if (!dialogsActivity.onlyDialogsAdapter()) {
                            dialogsActivity.setShowSearch(query, FiltersView.FILTER_INDEX_MUSIC);
                            dismiss();
                            return;
                        }
                    }
                    DialogsActivity fragment = new DialogsActivity(null);
                    fragment.setSearchString(query);
                    fragment.setInitialSearchType(FiltersView.FILTER_INDEX_MUSIC);
                    parentActivity.presentFragment(fragment, false, false);
                    dismiss();
                });
                return textView;
            }
        };
        playerLayout.addView(authorTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 14, 47, 20, 0));

        seekBarView = new SeekBarView(context, resourcesProvider) {
            @Override
            boolean onTouch(MotionEvent ev) {
                if (activeTransportButton != null) {
                    return false;
                }
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    seekMessageObject = MediaController.getInstance().getPlayingMessageObject();
                    if (seekMessageObject == null) return false;
                }
                boolean handled = super.onTouch(ev);
                if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    seekMessageObject = null;
                    draggingSeekBar = false;
                    MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                    if (playing != null) updateProgress(playing);
                }
                return handled;
            }
        };
        seekBarView.setLineWidth(4);
        seekBarView.setDelegate(new SeekBarView.SeekBarViewDelegate() {
            @Override
            public void onSeekBarDrag(boolean stop, float progress) {
                MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
                if (messageObject == null || seekMessageObject != null && seekMessageObject != messageObject || !Float.isFinite(progress)) return;
                progress = Math.max(0f, Math.min(1f, progress));
                if (stop && !MediaController.getInstance().seekToProgress(messageObject, progress)) {
                    return;
                }
                showSeekProgress(messageObject, progress);
            }

            @Override
            public void onSeekBarPressed(boolean pressed) {
                draggingSeekBar = pressed;
                if (pressed) {
                    if (seekMessageObject == null) seekMessageObject = MediaController.getInstance().getPlayingMessageObject();
                } else {
                    seekMessageObject = null;
                    MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                    if (playing != null && !seekBarView.isDragging()) updateProgress(playing);
                }
            }

            @Override
            public CharSequence getContentDescription() {
                final String time = LocaleController.formatPluralString("Minutes", lastTime / 60) + ' ' + LocaleController.formatPluralString("Seconds", lastTime % 60);
                final String totalTime = LocaleController.formatPluralString("Minutes", lastDuration / 60) + ' ' + LocaleController.formatPluralString("Seconds", lastDuration % 60);
                return LocaleController.formatString("AccDescrPlayerDuration", R.string.AccDescrPlayerDuration, time, totalTime);
            }
        });
        seekBarView.setReportChanges(true);
        playerLayout.addView(seekBarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 38 + 6, Gravity.TOP | Gravity.LEFT, 5, 67, 5, 0));

        seekBarBufferSpring = new SpringAnimation(new FloatValueHolder(0))
                .setSpring(new SpringForce()
                        .setStiffness(750f)
                        .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY))
                .addUpdateListener((animation, value, velocity) -> seekBarView.setBufferedProgress(value / 1000f));

        progressView = new LineProgressView(context);
        progressView.setVisibility(View.INVISIBLE);
        ThemeBind.backgroundColor(progressView, Theme.key_player_progressBackground, resourcesProvider);
        progressView.setProgressColor(getThemedColor(Theme.key_player_progress));
        playerLayout.addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 2, Gravity.TOP | Gravity.LEFT, 21, 90, 21, 0));

        timeTextView = new SimpleTextView(context);
        timeTextView.setTextSize(12);
        timeTextView.setText("0:00");
        ThemeBind.textColor(timeTextView, Theme.key_player_time, resourcesProvider);
        timeTextView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        playerLayout.addView(timeTextView, LayoutHelper.createFrame(100, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 20, 98, 0, 0));

        durationTextView = new TextView(context);
        durationTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        ThemeBind.textColor(durationTextView, Theme.key_player_time, resourcesProvider);
        durationTextView.setGravity(Gravity.CENTER);
        durationTextView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        playerLayout.addView(durationTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT, 0, 96, 20, 0));

        playbackSpeedButton = new ActionBarMenuItem(context, null, 0, getThemedColor(Theme.key_player_time), false, resourcesProvider);
        playbackSpeedButton.setLongClickEnabled(false);
        playbackSpeedButton.setShowSubmenuByMove(false);
        playbackSpeedButton.setAdditionalYOffset(-dp(224));
        playbackSpeedButton.setContentDescription(LocaleController.getString(R.string.AccDescrPlayerSpeed));
        playbackSpeedButton.setDelegate(id -> {
            if (id == SPEED_PITCH_ITEM) {
                if (isPlayingMusic()) {
                    MediaController media = MediaController.getInstance();
                    media.setMusicPitchFollowsSpeed(!media.getMusicPitchFollowsSpeed());
                    musicPitchItem.setChecked(media.getMusicPitchFollowsSpeed());
                }
                return;
            }
            if (id < 0 || id >= speeds.length) {
                return;
            }
            MediaController.getInstance().setPlaybackSpeed(isPlayingMusic(), speeds[id]);
            updatePlaybackButton(true);
        });
        setSpeedIcon(true);
        final float[] toggleSpeeds = new float[] { 1.0F, 1.5F, 2F };
        speedSlider = new ActionBarMenuSlider.SpeedSlider(getContext(), resourcesProvider);
        speedSlider.setRoundRadiusDp(6);
        speedSlider.setDrawShadow(true);
        speedSlider.setOnValueChange((value, isFinal) -> {
            slidingSpeed = !isFinal;
            MediaController.getInstance().setPlaybackSpeed(isPlayingMusic(), speedSlider.getSpeed(value));
        });
        speedItems[0] = playbackSpeedButton.addSubItem(0, R.drawable.msg_speed_slow, LocaleController.getString(R.string.SpeedSlow));
        speedItems[1] = playbackSpeedButton.addSubItem(1, R.drawable.msg_speed_normal, LocaleController.getString(R.string.SpeedNormal));
        speedItems[2] = playbackSpeedButton.addSubItem(2, R.drawable.msg_speed_medium, LocaleController.getString(R.string.SpeedMedium));
        speedItems[3] = playbackSpeedButton.addSubItem(3, R.drawable.msg_speed_fast, LocaleController.getString(R.string.SpeedFast));
        speedItems[4] = playbackSpeedButton.addSubItem(4, R.drawable.msg_speed_veryfast, LocaleController.getString(R.string.SpeedVeryFast));
        speedItems[5] = playbackSpeedButton.addSubItem(5, R.drawable.msg_speed_superfast, LocaleController.getString(R.string.SpeedSuperFast));
        musicPitchItem = playbackSpeedButton.addSubItem(SPEED_PITCH_ITEM, 0, null, getString(R.string.FG_Player_Pitch), false, true);
        musicPitchItem.setVisibility(View.GONE);
        if (AndroidUtilities.density >= 3.0f) {
            playbackSpeedButton.setPadding(0, 1, 0, 0);
        }
        playbackSpeedButton.setAdditionalXOffset(dp(8));
        playbackSpeedButton.setAdditionalYOffset(-dp(400));
        playbackSpeedButton.setShowedFromBottom(true);
        playerLayout.addView(playbackSpeedButton, LayoutHelper.createFrame(36, 36, Gravity.TOP | Gravity.RIGHT, 0, 86, 20, 0));
        playbackSpeedButton.setOnClickListener(v -> {
            if (isPlayingMusic()) {
                showSpeedMenu();
                return;
            }
            float currentPlaybackSpeed = MediaController.getInstance().getPlaybackSpeed(false);
            int index = -1;
            for (int i = 0; i < toggleSpeeds.length; ++i) {
                if (currentPlaybackSpeed - 0.1F <= toggleSpeeds[i]) {
                    index = i;
                    break;
                }
            }
            index++;
            if (index >= toggleSpeeds.length) {
                index = 0;
            }
            MediaController.getInstance().setPlaybackSpeed(isPlayingMusic(), toggleSpeeds[index]);

            checkSpeedHint();
        });
        playbackSpeedButton.setOnLongClickListener(view -> {
            showSpeedMenu();
            return true;
        });
        queueButton = new TextView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                Drawable icon = getCompoundDrawablesRelative()[0];
                int contentWidth = (int) Math.ceil(getPaint().measureText(getText().toString()));
                if (icon != null) contentWidth += icon.getBounds().width() + getCompoundDrawablePadding();
                int padding = Math.max(dp(12), (MeasureSpec.getSize(widthMeasureSpec) - contentWidth) / 2);
                setPadding(padding, 0, padding, 0);
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        queueButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        queueButton.setTypeface(AndroidUtilities.bold());
        queueButton.setIncludeFontPadding(false);
        queueButton.setSingleLine(true);
        queueButton.setEllipsize(TextUtils.TruncateAt.END);
        queueButton.setGravity(Gravity.CENTER);
        queueButton.setCompoundDrawablePadding(dp(8));
        Drawable queueIcon = ContextCompat.getDrawable(context, R.drawable.msg_list).mutate();
        queueIcon.setBounds(0, 0, dp(22), dp(22));
        queueButton.setCompoundDrawablesRelative(queueIcon, null, null, null);
        queueButton.setText(getString(R.string.FG_PlaybackQueue));
        queueButton.setContentDescription(getString(R.string.FG_PlaybackQueue));
        queueButton.setOnClickListener(v -> setPlaylistVisible(!showPlaylist, true));
        playerLayout.addView(queueButton, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, Gravity.TOP | Gravity.LEFT, 20, 183, 20, 0));

        lyricsButton = new ImageView(context);
        lyricsButton.setScaleType(ImageView.ScaleType.CENTER);
        lyricsButton.setImageResource(R.drawable.outline_caption_24);
        lyricsButton.setContentDescription(getString(R.string.FG_Player_Lyrics));
        lyricsButton.setOnClickListener(v -> setLyricsVisible(!showLyrics));
        playerLayout.addView(lyricsButton, LayoutHelper.createFrame(MusicPlayerLayout.LYRICS_BUTTON_WIDTH, 48));
        lyricsView = new MusicLyricsView(context, resourcesProvider);
        playerLayout.addView(lyricsView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0));
        updatePlaybackButton(false);

        FrameLayout bottomView = transportLayout = new FrameLayout(context) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                if (isMaterial()) {
                    layoutMaterialTransport();
                    return;
                }
                int dist = ((right - left) - dp(8 + 48 * 5)) / 4;
                for (int a = 0; a < 5; a++) {
                    View button = a == 4 ? shuffleButton : buttons[a];
                    if (button.getVisibility() == GONE) continue;
                    int l = musicLayout == null ? dp(4 + 48 * a) + dist * a : dp(musicLayout.buttonLeft(Math.round((right - left) / AndroidUtilities.density), a));
                    if (musicLayout != null) {
                        int inset = dp(MusicPlayerLayout.panelSideInset(Math.round((right - left) / AndroidUtilities.density)));
                        l = Math.max(inset, Math.min(l, right - left - inset - button.getMeasuredWidth()));
                    } else if (compactMusicLayout != null && LocaleController.isRTL) {
                        l = right - left - l - button.getMeasuredWidth();
                    }
                    int t = musicLayout == null ? dp(9) : (getHeight() - button.getMeasuredHeight()) / 2;
                    button.layout(l, t, l + button.getMeasuredWidth(), t + button.getMeasuredHeight());
                }
            }
        };
        playerLayout.addView(bottomView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 66, Gravity.TOP | Gravity.LEFT, 0, 111, 0, 0));

        buttons[0] = repeatButton = new ActionBarMenuItem(context, null, 0, 0, false, resourcesProvider);
        repeatButton.setLongClickEnabled(false);
        repeatButton.setOnLongClickListener(v -> {
            updateSubMenu();
            repeatButton.toggleSubMenu();
            return true;
        });
        repeatButton.setShowSubmenuByMove(false);
        repeatButton.setAdditionalYOffset(-dp(166));
        ThemeBind.selectorBackground(repeatButton, Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(18)), null, ThemeBind.of(Theme.key_listSelector), resourcesProvider);
        bottomView.addView(repeatButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP));
        repeatButton.setVisibility(messageObject != null && !messageObject.isVoice() ? View.VISIBLE : View.GONE);
        repeatButton.setOnClickListener(v -> {
            if (musicLayout != null || isMaterial()) {
                SharedConfig.setRepeatMode((SharedConfig.repeatMode + 1) % 3);
                updateRepeatButton();
            } else {
            updateSubMenu();
            repeatButton.toggleSubMenu();
            }
        });
        repeatSongItem = repeatButton.addSubItem(3, R.drawable.player_new_repeatone, LocaleController.getString(R.string.RepeatSong));
        repeatListItem = repeatButton.addSubItem(4, R.drawable.player_new_repeatall, LocaleController.getString(R.string.RepeatList));
        repeatButton.addColoredGap().getLayoutParams().height = dp(4);
        shuffleListItem = repeatButton.addSubItem(2, R.drawable.player_new_shuffle, LocaleController.getString(R.string.ShuffleList));
        repeatButton.addColoredGap().getLayoutParams().height = dp(4);
        reverseOrderItem = repeatButton.addSubItem(1, R.drawable.player_new_order, LocaleController.getString(R.string.ReverseOrder));
        repeatButton.setShowedFromBottom(true);

        repeatButton.setDelegate(id -> {
            if (id == 1 || id == 2) {
                boolean oldReversed = SharedConfig.playOrderReversed;
                if (SharedConfig.playOrderReversed && id == 1 || SharedConfig.shuffleMusic && id == 2) {
                    MediaController.getInstance().setPlaybackOrderType(0);
                } else {
                    MediaController.getInstance().setPlaybackOrderType(id);
                }
                listAdapter.notifyDataSetChanged();
                if (oldReversed != SharedConfig.playOrderReversed) {
                    listView.stopScroll();
                    scrollToCurrentSong(false);
                }
            } else {
                if (id == 4) {
                    if (SharedConfig.repeatMode == 1) {
                        SharedConfig.setRepeatMode(0);
                    } else {
                        SharedConfig.setRepeatMode(1);
                    }
                } else {
                    if (SharedConfig.repeatMode == 2) {
                        SharedConfig.setRepeatMode(0);
                    } else {
                        SharedConfig.setRepeatMode(2);
                    }
                }
            }
            updateRepeatButton();
        });

        final int iconColor = getThemedColor(Theme.key_player_button);
        float touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        buttons[1] = prevButton = new TransportButton(context, false, touchSlop);
        prevButton.setScaleType(ImageView.ScaleType.CENTER);
        prevButton.setAnimation(R.raw.player_prev, 24, 24);
        prevButton.setLayerColor("Triangle 3", iconColor);
        prevButton.setLayerColor("Triangle 4", iconColor);
        prevButton.setLayerColor("Rectangle 4", iconColor);
        ThemeBind.selectorBackground(prevButton, Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(22)), null, ThemeBind.of(Theme.key_listSelector), resourcesProvider);
        bottomView.addView(prevButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP));
        prevButton.setVisibility(messageObject != null && !messageObject.isVoice() ? View.VISIBLE : View.GONE);
        prevButton.setContentDescription(LocaleController.getString(R.string.AccDescrPrevious));

        buttons[2] = playButton = new ImageView(context);
        playButton.setScaleType(ImageView.ScaleType.CENTER);
        playButton.setImageDrawable(playPauseDrawable = new PlayPauseDrawable(32));
        playPauseDrawable.setPause(!MediaController.getInstance().isMessagePaused(), false);
        ThemeBind.colorFilter(playButton, Theme.key_player_button, resourcesProvider, PorterDuff.Mode.MULTIPLY);
        ThemeBind.selectorBackground(playButton, Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(24)), null, ThemeBind.of(Theme.key_listSelector), resourcesProvider);
        bottomView.addView(playButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP));
        playButton.setOnClickListener(v -> {
            if (MediaController.getInstance().isDownloadingCurrentMessage()) {
                return;
            }
            if (MediaController.getInstance().isMessagePaused()) {
                MediaController.getInstance().playMessage(MediaController.getInstance().getPlayingMessageObject());
            } else {
                MediaController.getInstance().pauseMessage(MediaController.getInstance().getPlayingMessageObject());
            }
        });

        buttons[3] = nextButton = new TransportButton(context, true, touchSlop);
        nextButton.setScaleType(ImageView.ScaleType.CENTER);
        nextButton.setAnimation(R.raw.player_prev, 24, 24);
        nextButton.setLayerColor("Triangle 3", iconColor);
        nextButton.setLayerColor("Triangle 4", iconColor);
        nextButton.setLayerColor("Rectangle 4", iconColor);
        nextButton.setRotation(180f);
        ThemeBind.selectorBackground(nextButton, Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(22)), null, ThemeBind.of(Theme.key_listSelector), resourcesProvider);
        bottomView.addView(nextButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP));
        nextButton.setVisibility(messageObject != null && !messageObject.isVoice() ? View.VISIBLE : View.GONE);
        nextButton.setContentDescription(LocaleController.getString(R.string.Next));

        buttons[4] = optionsButton = new ActionBarMenuItem(context, null, 0, iconColor, false, resourcesProvider);
        optionsButton.setIcon(optionsIcon = new ChooseQualityLayout.QualityIcon(context, R.drawable.ic_ab_other, resourcesProvider));
        optionsButton.setLongClickEnabled(false);
        optionsButton.setAdditionalYOffset(-dp(157 + 40));
        ThemeBind.selectorBackground(optionsButton, Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(18)), null, ThemeBind.of(Theme.key_listSelector), resourcesProvider);
        optionsButton.setOnClickListener(this::showMenuOptions);

        playerLayout.addView(optionsButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP));
        shuffleButton = new ImageView(context);
        shuffleButton.setImageResource(R.drawable.player_new_shuffle);
        shuffleButton.setScaleType(ImageView.ScaleType.CENTER);
        shuffleButton.setContentDescription(getString(R.string.ShuffleList));
        shuffleButton.setOnClickListener(v -> {
            MediaController.getInstance().setPlaybackOrderType(SharedConfig.shuffleMusic ? 0 : 2);
            updateRepeatButton();
            listAdapter.notifyDataSetChanged();
        });
        bottomView.addView(shuffleButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP));

        optionsButton.addSubItem(1390, R.drawable.alarm_sleep_solar, getString(R.string.FG_Sleep));
        optionsButton.setSubItemShown(1390, false);
        optionsButton.addColoredGap(1391);
        optionsButton.setSubItemShown(1391, false);

        castItemButton = new CastMediaRouteButton(context) {
            @Override
            public void stateUpdated(boolean connected) {
                updateColors();
                if (optionsIcon != null) {
                    optionsIcon.setCasting(CastSync.isActive(), true);
                }
            }
        };
        castAvailable = true;
        try {
            castItemButton.setRouteSelector(CastContext.getSharedInstance(context).getMergedSelector());
        } catch (Exception e) {
            FileLog.e(e);
            castAvailable = false;
        }
        castItemButton.setVisibility(View.INVISIBLE);
        if (optionsIcon != null) {
            optionsIcon.setCasting(CastSync.isActive(), true);
        }

        optionsButton.setShowedFromBottom(true);
        optionsButton.setDelegate(this::onSubItemClick);
        optionsButton.setContentDescription(LocaleController.getString(R.string.AccDescrMoreOptions));

        emptyView = new LinearLayout(context);
        emptyView.setOrientation(LinearLayout.VERTICAL);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setVisibility(View.GONE);
        containerView.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        emptyView.setOnTouchListener((v, event) -> true);

        emptyImageView = new ImageView(context);
        emptyImageView.setImageResource(R.drawable.music_empty);
        ThemeBind.colorFilter(emptyImageView, Theme.key_dialogEmptyImage, resourcesProvider, PorterDuff.Mode.MULTIPLY);
        emptyView.addView(emptyImageView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        emptyTitleTextView = new TextView(context);
        ThemeBind.textColor(emptyTitleTextView, Theme.key_dialogEmptyText, resourcesProvider);
        emptyTitleTextView.setGravity(Gravity.CENTER);
        emptyTitleTextView.setText(LocaleController.getString(R.string.NoAudioFound));
        emptyTitleTextView.setTypeface(AndroidUtilities.bold());
        emptyTitleTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        emptyTitleTextView.setPadding(dp(40), 0, dp(40), 0);
        emptyView.addView(emptyTitleTextView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 0, 11, 0, 0));

        emptySubtitleTextView = new TextView(context);
        ThemeBind.textColor(emptySubtitleTextView, Theme.key_dialogEmptyText, resourcesProvider);
        emptySubtitleTextView.setGravity(Gravity.CENTER);
        emptySubtitleTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        emptySubtitleTextView.setPadding(dp(40), 0, dp(40), 0);
        emptyView.addView(emptySubtitleTextView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 0, 6, 0, 0));

        listView = new RecyclerListView(context) {

            boolean ignoreLayout;

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);

                if (searchOpenPosition != -1 && !actionBar.isSearchFieldVisible()) {
                    ignoreLayout = true;
                    layoutManager.scrollToPositionWithOffset(searchOpenPosition, searchOpenOffset - listView.getPaddingTop());
                    super.onLayout(false, l, t, r, b);
                    ignoreLayout = false;
                    searchOpenPosition = -1;
                } else if (scrollToSong) {
                    scrollToSong = false;
                    ignoreLayout = true;
                    if (scrollToCurrentSong(true)) {
                        super.onLayout(false, l, t, r, b);
                    }
                    ignoreLayout = false;
                }
            }

            @Override
            protected boolean allowSelectChildAtPosition(float x, float y) {
                return playerViewport.getVisibility() != View.VISIBLE || y < playerViewport.getY() - listView.getTop();
            }

            @Override
            public void requestLayout() {
                if (ignoreLayout) {
                    return;
                }
                super.requestLayout();
            }
        };
        listView.setClipToPadding(false);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(getContext(), LinearLayoutManager.VERTICAL, false));
        listView.setHorizontalScrollBarEnabled(false);
        listView.setVerticalScrollBarEnabled(false);
        containerView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));
        listView.setAdapter(listAdapter = new ListAdapter(context));
        ThemeBind.listGlowColor(listView, Theme.key_dialogScrollGlow, resourcesProvider);
        listView.setOnItemClickListener((view, position) -> {
            if (view instanceof AudioPlayerCell) {
                ((AudioPlayerCell) view).didPressedButton();
            }
        });
        listView.setOnItemLongClickListener((view, position) -> {
            if (view instanceof AudioPlayerCell && !isMyList()) {
                showOptions((AudioPlayerCell) view, ((AudioPlayerCell) view).getMessageObject());
                return true;
            }
            return false;
        });
        listView.setOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (!isPlayingMusic() && newState == RecyclerView.SCROLL_STATE_IDLE) {
                    int offset = dp(13);
                    int top = scrollOffsetY - backgroundPaddingTop - offset;
                    if (top + backgroundPaddingTop < ActionBar.getCurrentActionBarHeight() && listView.canScrollVertically(1)) {
                        RecyclerListView.Holder holder = (RecyclerListView.Holder) listView.findViewHolderForAdapterPosition(padWithItem ? 1 : 0);
                        if (holder != null && holder.itemView.getTop() > dp(7)) {
                            listView.smoothScrollBy(0, holder.itemView.getTop() - dp(7));
                        }
                    }
                } else if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    AndroidUtilities.hideKeyboard(getCurrentFocus());
                }
            }

            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                updateLayout();
                updateEmptyViewPosition();

                if (!searchWas) {
                    int firstVisibleItem = layoutManager.findFirstVisibleItemPosition();
                    if (padWithItem) {
                        firstVisibleItem = Math.max(0, firstVisibleItem - 1);
                    }
                    int visibleItemCount = firstVisibleItem == RecyclerView.NO_POSITION ? 0 : Math.abs(layoutManager.findLastVisibleItemPosition() - firstVisibleItem) + 1;
                    int totalItemCount = recyclerView.getAdapter().getItemCount();

                    MessageObject playingMessageObject = MediaController.getInstance().getPlayingMessageObject();
                    if (SharedConfig.playOrderReversed) {
                        if (firstVisibleItem < 10) {
                            MediaController.getInstance().loadMoreMusic();
                        }
                    } else {
                        if (firstVisibleItem + visibleItemCount > totalItemCount - 10) {
                            MediaController.getInstance().loadMoreMusic();
                        }
                    }
                }
            }
        });

        saveToProfileButton = new ButtonWithCounterView(context, resourcesProvider).setRound();
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append("+ ");
        sb.setSpan(new ColoredImageSpan(R.drawable.filled_track_add), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(getString(R.string.AudioAddToProfile));
        saveToProfileButton.setText(sb);
        saveToProfileButton.setOnClickListener(v -> {
            final MessageObject messageObject1 = MediaController.getInstance().getPlayingMessageObject();
            if (messageObject1 == null || parentActivity == null) {
                return;
            }
            saveToProfile(messageObject1, true, () -> {}, false);
            setVisibleInProfile(true);
            BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                .createSimpleBulletin(R.raw.saved_messages, getString(R.string.AudioSaveToMyProfileSaved))
                .show();
        });
        playerLayout.addView(saveToProfileButton, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM, 16, 22, 72, 16));

        unsaveFromProfileButton = new ButtonWithCounterView(context, resourcesProvider).setRound().setNeutral();
        unsaveFromProfileButton.setText(getString(R.string.AudioRemoveFromProfile));
        unsaveFromProfileButton.setOnClickListener(v -> {
            final MessageObject messageObject1 = MediaController.getInstance().getPlayingMessageObject();
            if (messageObject1 == null || parentActivity == null) {
                return;
            }
            saveToProfile(messageObject1, false, () -> {}, false);
            setVisibleInProfile(false);
            BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                .createSimpleBulletin(R.raw.ic_delete, getString(R.string.AudioSaveToMyProfileUnsaved))
                .show();
        });
        playerLayout.addView(unsaveFromProfileButton, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 42, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM, 16, 22, 72, 16));

        sleepTimerButton = new ButtonWithCounterView(context, resourcesProvider).setRound();
        SpannableStringBuilder sb1 = new SpannableStringBuilder();
        sb1.append("+");
        sb1.setSpan(new ColoredImageSpan(ContextCompat.getDrawable(getContext(), R.drawable.alarm_sleep_filled_solar)), 0, 1, 0);
        sleepTimerButton.setText(sb1, false);
        sleepTimerButton.setOnClickListener(v -> setSleepTimer());
        playerLayout.addView(sleepTimerButton, LayoutHelper.createFrame(48, 44, Gravity.BOTTOM | Gravity.RIGHT, 0, 22, 16, 16));

        savedMusicList = MediaController.getInstance().currentSavedMusicList;
        isProfilePlaylist = savedMusicList != null;
        actionBar.menuOccupyBack = isProfilePlaylist;
        padWithItem = isMyList();
        playlist = MediaController.getInstance().getPlaylist();
        if (isMyList()) {
            addItem = menu.addItem(8, R.drawable.msg_add);
        }
        searchItem = menu.addItem(0, R.drawable.outline_header_search)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {

            @Override
            public void onSearchCollapse() {
                if (searching) {
                    searchWas = false;
                    searching = false;
                    setAllowNestedScroll(true);
                    listAdapter.search(null);
                    if (addItem != null) {
                        addItem.setVisibility(View.VISIBLE);
                    }
                }
            }

            @Override
            public void onSearchExpand() {
                searchOpenPosition = layoutManager.findLastVisibleItemPosition();
                View firstVisView = layoutManager.findViewByPosition(searchOpenPosition);
                searchOpenOffset = firstVisView == null ? 0 : firstVisView.getTop();
                searching = true;
                setAllowNestedScroll(false);
                listAdapter.notifyDataSetChanged();
                if (addItem != null) {
                    addItem.setVisibility(View.GONE);
                }
            }

            @Override
            public void onTextChanged(EditText editText) {
                if (editText.length() > 0) {
                    listAdapter.search(editText.getText().toString());
                } else {
                    searchWas = false;
                    listAdapter.search(null);
                }
            }
        });
        searchItem.setContentDescription(LocaleController.getString(R.string.Search));
        EditTextBoldCursor editText = searchItem.getSearchField();
        editText.setHint(LocaleController.getString(R.string.Search));
        ThemeBind.textColor(editText, Theme.key_player_actionBarTitle, resourcesProvider);
        ThemeBind.hintTextColor(editText, Theme.key_player_time, resourcesProvider);
        ThemeBind.cursorColor(editText, Theme.key_player_actionBarTitle, resourcesProvider);

        if (isProfilePlaylist) {
            if (!material || !isPlayingMusic()) listView.setSections();
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider));

            actionBar.setAlpha(1.0f);
            actionBarBackground.setAlpha(0.0f);
            actionBarSlideProperty.set(actionBar, 0.0f);
        }

        listAdapter.setup();

        actionBar.setTitle(LocaleController.getString(R.string.AttachMusic));
        if (savedMusicList != null) {
            if (savedMusicList.dialogId == UserConfig.getInstance(currentAccount).getClientUserId()) {
                actionBar.setTitle(getString(R.string.ProfilePlaylistTitleMine));
            } else {
                actionBar.setTitle(formatString(R.string.ProfilePlaylistTitle, DialogObject.getShortName(savedMusicList.dialogId)));
            }
        } else if (messageObject != null && !MediaController.getInstance().currentPlaylistIsGlobalSearch()) {
            long did = messageObject.getDialogId();
            if (DialogObject.isEncryptedDialog(did)) {
                TLRPC.EncryptedChat encryptedChat = MessagesController.getInstance(currentAccount).getEncryptedChat(DialogObject.getEncryptedChatId(did));
                if (encryptedChat != null) {
                    TLGen_User user = MessagesController.getInstance(currentAccount).getUser(encryptedChat.user_id);
                    if (user != null) {
                        actionBar.setTitle(ContactsController.formatName(user.first_name, user.last_name));
                    }
                }
            } else if (did == UserConfig.getInstance(currentAccount).getClientUserId()) {
                if (messageObject.getSavedDialogId() == UserObject.ANONYMOUS) {
                    actionBar.setTitle(LocaleController.getString(R.string.AnonymousForward));
                } else {
                    actionBar.setTitle(LocaleController.getString(R.string.SavedMessages));
                }
            } else if (DialogObject.isUserDialog(did)) {
                TLGen_User user = MessagesController.getInstance(currentAccount).getUser(did);
                if (user != null) {
                    actionBar.setTitle(ContactsController.formatName(user.first_name, user.last_name));
                }
            } else {
                TLGen_Chat chat = MessagesController.getInstance(currentAccount).getChat(-did);
                if (chat != null) {
                    actionBar.setTitle(chat.title);
                }
            }
        }

        if (isMyList()) {
            sleepTimerButton.setVisibility(View.GONE);
            saveToProfileButton.setVisibility(View.GONE);
            unsaveFromProfileButton.setVisibility(View.GONE);

            itemTouchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
                @Override
                public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                    if (viewHolder.getItemViewType() != 0) {
                        return 0;
                    }
                    return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
                }

                @Override
                public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                    int fromPosition = viewHolder.getAdapterPosition();
                    int toPosition = target.getAdapterPosition();
                    if (padWithItem) {
                        if (fromPosition <= 0 || toPosition <= 0)
                            return false;
                        savedMusicList.move(fromPosition - 1, toPosition - 1);
                    } else {
                        savedMusicList.move(fromPosition, toPosition);
                    }
                    playlist.clear();
                    playlist.addAll(savedMusicList.list);
                    listAdapter.notifyItemMoved(fromPosition, toPosition);
                    return true;
                }

                @Override
                public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {

                }

                @Override
                public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                    if (viewHolder != null) {
                        listView.hideSelector(false);
                    }
                    if (actionState != ItemTouchHelper.ACTION_STATE_IDLE) {
                        listView.cancelClickRunnables(false);
                        if (viewHolder != null) {
                            viewHolder.itemView.setPressed(true);
                        }
                    }
                    super.onSelectedChanged(viewHolder, actionState);
                    if (viewHolder != null) {
                        viewHolder.itemView.setTag(R.id.dragging, actionState == ItemTouchHelper.ACTION_STATE_DRAG ? true : null);
                    }
                }

                @Override
                public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                    super.clearView(recyclerView, viewHolder);
                    viewHolder.itemView.setPressed(false);
                    viewHolder.itemView.setTag(R.id.dragging, null);
                }

            });
            itemTouchHelper.attachToRecyclerView(listView);
        }

        playerViewport = new ScrollView(context) {
            @Override
            protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                if (t != oldt && musicLayout != null) updatePlayingVisuals(false);
            }
        };
        playerViewport.setVerticalScrollBarEnabled(false);
        playerViewport.setOverScrollMode(View.OVER_SCROLL_NEVER);
        playerViewport.addView(playerLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, getCompactPlayerHeight()));
        containerView.addView(playerViewport, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, getCompactPlayerHeight(), Gravity.LEFT | Gravity.BOTTOM));
        containerView.addView(playerShadow, new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, AndroidUtilities.getShadowHeight(), Gravity.LEFT | Gravity.BOTTOM));
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) playerLayout.getLayoutParams();
        layoutParams.height = dp(getCompactPlayerHeight());
        layoutParams = (FrameLayout.LayoutParams) playerShadow.getLayoutParams();
        layoutParams.bottomMargin = dp(getCompactPlayerHeight());
        containerView.addView(actionBarShadow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 3));
        containerView.addView(actionBar);

        blurredView = new FrameLayout(context) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (blurredView.getTag() != null) {
                    showAlbumCover(false, true);
                }
                return true;
            }
        };
        blurredView.setAlpha(0.0f);
        blurredView.setVisibility(View.INVISIBLE);
        getContainer().addView(blurredView);

        bigAlbumConver = new BackupImageView(context);
        bigAlbumConver.setAspectFit(true);
        bigAlbumConver.setRoundRadius(dp(8));
        bigAlbumConver.setScaleX(0.9f);
        bigAlbumConver.setScaleY(0.9f);
        blurredView.addView(bigAlbumConver, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT | Gravity.TOP, 30, 30, 30, 30));

        listAdapter.notifyDataSetChanged();

        updateTitle(false);
        updateRepeatButton();
        updateEmptyView();
    }

    @Override
    public int getContainerViewHeight() {
        if (playerLayout == null) {
            return 0;
        }
        if (musicContainerMode) return containerView.getMeasuredHeight();
        if (playlist.size() <= 1) {
            return playerViewport.getMeasuredHeight() + backgroundPaddingTop;
        } else {
            int offset = dp(13);
            int top = scrollOffsetY - backgroundPaddingTop - offset;
                top += listView.getTranslationY();
            if (top + backgroundPaddingTop < ActionBar.getCurrentActionBarHeight()) {
                float toMove = offset + dp(11 - 7);
                float moveProgress = Math.min(1.0f, (ActionBar.getCurrentActionBarHeight() - top - backgroundPaddingTop) / toMove);
                float availableToMove = ActionBar.getCurrentActionBarHeight() - toMove;

                int diff = (int) (availableToMove * moveProgress);
                top -= diff;
            }

            top += AndroidUtilities.statusBarHeight;

            return container.getMeasuredHeight() - top;
        }
    }

    private class TransportButton extends RLottieImageView {
        private final boolean forward;
        private final float touchSlop;
        private MessageObject messageAtPress;
        private float startX, startY;
        private int holdCount;
        private long lastSeekTime, lastCommitTime;

        private final Runnable hold = new Runnable() {
            @Override
            public void run() {
                if (!isCurrentGesture() || !isPressed()) return;
                holdCount = Math.min(3, holdCount + 1);
                if (holdCount == 1) {
                    rewindingState = forward ? 1 : -1;
                    rewindingProgress = Float.isFinite(messageAtPress.audioProgress) ? Math.max(0f, Math.min(1f, messageAtPress.audioProgress)) : 0f;
                    lastSeekTime = SystemClock.elapsedRealtime();
                    lastCommitTime = lastSeekTime;
                    AndroidUtilities.runOnUIThread(seek, 16);
        }
                if (holdCount < 3) AndroidUtilities.runOnUIThread(this, 2000);
            }
        };

        private final Runnable seek = new Runnable() {
            @Override
            public void run() {
                if (!isCurrentGesture()) {
                    stopGesture();
                    return;
                }
                long now = SystemClock.elapsedRealtime();
                long duration = MediaController.getInstance().getDuration();
                if (duration <= 0 || duration == C.TIME_UNSET) duration = (long) (messageAtPress.getDuration() * 1000);
                if (duration <= 0) {
                    stopGesture();
                    return;
                }
                int multiplier = holdCount == 1 ? 3 : holdCount == 2 ? 6 : 12;
                float delta = (now - lastSeekTime) * multiplier / (float) duration;
                lastSeekTime = now;
                rewindingProgress = Math.max(0f, Math.min(1f, rewindingProgress + (forward ? delta : -delta)));
                if (now - lastCommitTime >= 200 || rewindingProgress == 0f || rewindingProgress == 1f) {
                    lastCommitTime = now;
                    if (!MediaController.getInstance().seekToProgress(messageAtPress, rewindingProgress)) {
                        stopGesture();
                        return;
                    }
                }
                updateProgress(messageAtPress);
                if (rewindingProgress > 0f && rewindingProgress < 1f) AndroidUtilities.runOnUIThread(this, 16);
            }
        };

        TransportButton(Context context, boolean forward, float touchSlop) {
            super(context);
            this.forward = forward;
            this.touchSlop = touchSlop;
            setClickable(true);
        }

        private boolean isCurrentGesture() {
            return activeTransportButton == this && messageAtPress != null && messageAtPress == MediaController.getInstance().getPlayingMessageObject();
        }

        private void stopGesture() {
            AndroidUtilities.cancelRunOnUIThread(hold);
            AndroidUtilities.cancelRunOnUIThread(seek);
            if (activeTransportButton == this) {
                activeTransportButton = null;
                rewindingState = 0;
                rewindingProgress = -1f;
            }
            messageAtPress = null;
            holdCount = 0;
            setPressed(false);
        }

        @Override
        public boolean performClick() {
            super.performClick();
            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
            if (playing == null || !playing.isMusic()) return false;
            if (forward) MediaController.getInstance().playNextMessage();
            else MediaController.getInstance().playPreviousMessage();
            setProgress(0f);
            playAnimation();
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (seekMessageObject != null || seekBarView.isDragging() || activeTransportButton != null) return false;
                    messageAtPress = MediaController.getInstance().getPlayingMessageObject();
                    if (messageAtPress == null || !messageAtPress.isMusic()) return false;
                    activeTransportButton = this;
                    startX = event.getX();
                    startY = event.getY();
                    setPressed(true);
                    if (getBackground() != null) getBackground().setHotspot(startX, startY);
                    AndroidUtilities.runOnUIThread(hold, 300);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getX() - startX, dy = event.getY() - startY;
                    if (holdCount == 0 && dx * dx + dy * dy > touchSlop * touchSlop) stopGesture();
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean click = isCurrentGesture() && isPressed() && holdCount == 0;
                    if (isCurrentGesture() && holdCount > 0) MediaController.getInstance().seekToProgress(messageAtPress, rewindingProgress);
                    stopGesture();
                    if (click) performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    stopGesture();
                    return true;
            }
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            stopGesture();
            super.onDetachedFromWindow();
        }
    }

    private void cancelTransportGesture() {
        if (activeTransportButton != null) activeTransportButton.stopGesture();
    }

    private void showSeekProgress(MessageObject message, float progress) {
        seekBarView.setProgress(progress);
        lastTime = (int) (Math.max(0, message.getDuration()) * progress);
        timeTextView.setText(AndroidUtilities.formatShortDuration(lastTime));
    }

    private int getCompactPlayerHeight() {
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        if (playing != null && playing.isMusic()) {
            return MusicPlayerLayout.compact(getContext().getResources().getConfiguration().fontScale, !isMyList() && !noforwards).height;
        }
        return 179 + (!isMyList() && !noforwards ? 52 : 0);
    }

    private void setLyricsVisible(boolean visible) {
        if (showLyrics == visible || isDismissed() || visible && !isPlayingMusic()) return;
        if (visible && showPlaylist) setPlaylistVisible(false, false);
        showLyrics = visible;
        if (showLyrics) {
            if (blurredView.getTag() != null) showAlbumCover(false, false);
            updateLyrics(MediaController.getInstance().getPlayingMessageObject());
        } else {
            lyricsView.setTrack(null, null, false, false);
        }
        playerViewport.scrollTo(0, 0);
        updatePlayerColors();
        updatePlayingVisuals(false);
        containerView.requestLayout();
    }

    private void updateLyrics(MessageObject message) {
        if (!showLyrics) return;
        if (message != null && message.currentAccount != currentAccount) { dismiss(); return; }
        if (message == null) { lyricsView.setTrack(null, null, false, false); return; }
        if (!message.isMusic()) {
            setLyricsVisible(false);
            return;
        }
        boolean searchOnline = !DialogObject.isEncryptedDialog(message.getDialogId())
                && !message.hasProtectedContent()
                && !MessagesController.getInstance(message.currentAccount).isPeerNoForwards(message.getDialogId());
        lyricsView.setTrack(message, MediaController.getInstance().getAudioInfo(), currentAudioFinishedLoading, searchOnline);
    }

    private void setPlaylistVisible(boolean visible, boolean animated) {
        if (visible && showLyrics) setLyricsVisible(false);
        if (showPlaylist == visible || isDismissed()) return;
        boolean animate = animated && isPlayingMusic() && !searching && !searchWas && !keyboardVisible
                && containerView.isLaidOut() && containerView.isAttachedToWindow()
                && SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
        float start = playlistTransition ? playlistProgress : showPlaylist ? 1f : 0f;
        cancelPlaylistAnimation();
        listView.animate().cancel();
        showPlaylist = visible;
        playlistProgress = visible ? 1f : 0f;
        if (animate) {
            playlistTransition = true;
            playlistProgress = start;
            applyPlaylistProgress();
        }
        listAdapter.notifyDataSetChanged();
        if (isMaterial()) updatePlayerColors();
        containerView.requestLayout();
        if (visible) {
            listView.post(() -> {
                if (showPlaylist && !isDismissed()) scrollToCurrentSong(false);
            });
        }
        if (!animate) return;
        final float target = visible ? 1f : 0f;
        final ValueAnimator animator = ValueAnimator.ofFloat(start, target);
        playlistAnimator = animator;
        animator.setDuration(Math.max(1, Math.round(200 * Math.abs(target - start))));
        animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        animator.addUpdateListener(a -> {
            playlistProgress = (float) a.getAnimatedValue();
            applyPlaylistProgress();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (playlistAnimator != animation) return;
                playlistAnimator = null;
                playlistTransition = false;
                playlistProgress = target;
                listView.setAlpha(1f);
                listView.setTranslationY(0);
                listAdapter.notifyDataSetChanged();
                containerView.requestLayout();
            }
        });
        animator.start();
    }

    private void applyPlaylistProgress() {
        listView.setAlpha(playlistProgress);
        listView.setTranslationY(dp(12) * (1f - playlistProgress));
    }

    private void stopPlaylistAnimator() {
        if (playlistAnimator != null) {
            playlistAnimator.removeAllListeners();
            playlistAnimator.removeAllUpdateListeners();
            playlistAnimator.cancel();
            playlistAnimator = null;
        }
    }

    private void cancelPlaylistAnimation() {
        if (playlistAnimator == null && !playlistTransition) return;
        stopPlaylistAnimator();
        playlistTransition = false;
        playlistProgress = showPlaylist ? 1f : 0f;
        if (listView != null) {
            listView.animate().cancel();
            listView.setAlpha(1f);
            listView.setTranslationY(0);
        }
    }

    private void drawMusicBackground(Canvas canvas, int width, int height) {
        if (material) {
            canvas.drawColor(palette == null ? getThemedColor(Theme.key_player_background) : materialSurface);
            if (palette != null && musicLayout == null && playerViewport.getVisibility() == View.VISIBLE) {
                materialPaint.setColor(materialPanel);
                float top = playerViewport.getY();
                canvas.drawRoundRect(0, top, width, height + dp(28), dp(28), dp(28), materialPaint);
            }
            return;
        }
        boolean ambient = musicLayout != null && !FinegramPlayerConfig.themeBackground();
        int base = getThemedColor(Theme.key_player_background);
        if (ambient && FinegramPlayerConfig.liveBackground()) {
            int save = canvas.save();
            canvas.clipRect(0, 0, width, height);
            canvas.translate(-width / 2f, -height / 2f);
            musicSurface.drawBackground(canvas, width * 2f, height * 2f, AndroidUtilities.density, base, true);
            canvas.restoreToCount(save);
        } else {
            musicSurface.drawBackground(canvas, width, height, AndroidUtilities.density, base, ambient);
        }
    }

    private void updatePlayerLayout(int width, int availableHeight) {
        if (isDismissed()) return;
        musicPlayerWidth = width;
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        boolean musicControls = playing != null && playing.isMusic();
        musicContainerMode = musicControls;
        seekBarView.setWavyProgress(musicControls && FinegramPlayerConfig.INSTANCE.getWavyProgress(), musicControls && !MediaController.getInstance().isMessagePaused());
        repeatButton.setVisibility(musicControls ? View.VISIBLE : View.GONE);
        prevButton.setVisibility(musicControls ? View.VISIBLE : View.GONE);
        nextButton.setVisibility(musicControls ? View.VISIBLE : View.GONE);
        if (playlistTransition && (!musicControls || searching || searchWas || keyboardVisible
                || !SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()
                || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            cancelPlaylistAnimation();
        }
        boolean wasExpanded = musicLayout != null;
        int w = Math.round(width / AndroidUtilities.density);
        float fontScale = getContext().getResources().getConfiguration().fontScale;
        int queueWidth = (int) Math.ceil(queueButton.getPaint().measureText(getString(R.string.FG_PlaybackQueue)) / AndroidUtilities.density) + 46;
        MusicPlayerLayout.ToolRow toolRow = MusicPlayerLayout.toolRow(w, queueWidth, MusicPlayerLayout.LYRICS_BUTTON_WIDTH);
        final boolean lyricsVisible = showLyrics && musicControls && !searching && !searchWas && !keyboardVisible;
        boolean stackQueue = !material && toolRow.stacked;
        int queueExtra = Math.max(48, (int) Math.ceil(20 * fontScale)) + 8;
        musicLayout = playing != null && playing.isMusic() && FinegramPlayerConfig.INSTANCE.getFullscreenPlayer()
                && !showPlaylist && !playlistTransition && !searching && !searchWas && !keyboardVisible
                ? material ? MusicPlayerLayout.material(w, (int) (availableHeight / AndroidUtilities.density), fontScale, !isMyList() && !noforwards)
                : MusicPlayerLayout.createScrollable(w, Math.round(availableHeight / AndroidUtilities.density) - (stackQueue ? queueExtra : 0), fontScale, !isMyList() && !noforwards)
                : null;
        boolean expanded = musicLayout != null;
        boolean profileActions = !isMyList() && !noforwards;
        compactMusicLayout = !expanded && musicControls ? material
                ? MusicPlayerLayout.compactMaterial(fontScale, profileActions, 0)
                : MusicPlayerLayout.compact(fontScale, profileActions) : null;
        int compactLyricsHeight = 0;
        if (lyricsVisible && compactMusicLayout != null) {
            compactLyricsHeight = Math.max(136 + Math.round(72 * Math.max(0, fontScale - 1)), Math.min(236,
                    Math.round(availableHeight / AndroidUtilities.density) - compactMusicLayout.height));
            compactMusicLayout = material ? MusicPlayerLayout.compactMaterial(fontScale, profileActions, compactLyricsHeight)
                    : MusicPlayerLayout.compact(fontScale, profileActions, compactLyricsHeight);
        }
        musicQueueExtra = expanded && stackQueue ? queueExtra : 0;
        if (expanded != wasExpanded) {
            if (!playlistTransition) {
                listView.animate().cancel();
                listView.setTranslationY(0);
            }
            playerViewport.scrollTo(0, 0);
        }
        int height = dp(expanded ? musicLayout.height + musicQueueExtra
                : compactMusicLayout != null ? compactMusicLayout.height : getCompactPlayerHeight());
        playerLayout.getLayoutParams().height = height;
        boolean queueVisible = !expanded && !lyricsVisible && (playlist.size() > 1 || showPlaylist || searching || playlistTransition);
        int viewportSpace = Math.max(0, availableHeight);
        if (musicControls && queueVisible && playerViewport.getVisibility() == View.VISIBLE) {
            viewportSpace = Math.max(0, viewportSpace - dp(56));
        }
        int visibleHeight = Math.min(height, viewportSpace);
        playerViewport.getLayoutParams().height = visibleHeight;
        FrameLayout.LayoutParams viewportParams = (FrameLayout.LayoutParams) playerViewport.getLayoutParams();
        viewportParams.gravity = Gravity.LEFT | (expanded ? Gravity.TOP : Gravity.BOTTOM);
        viewportParams.topMargin = expanded ? ActionBar.getCurrentActionBarHeight() + AndroidUtilities.statusBarHeight + dp(12) : 0;
        ((FrameLayout.LayoutParams) playerShadow.getLayoutParams()).bottomMargin = visibleHeight;
        FrameLayout.LayoutParams queueParams = (FrameLayout.LayoutParams) listView.getLayoutParams();
        queueParams.bottomMargin = musicControls && playerViewport.getVisibility() == View.VISIBLE ? visibleHeight : 0;
        listView.setClipToPadding(musicControls);
        listView.setPadding(0, listView.getPaddingTop(), 0, !musicControls && playerViewport.getVisibility() == View.VISIBLE ? visibleHeight : 0);
        listView.setVisibility(queueVisible ? View.VISIBLE : View.GONE);
        playerShadow.setVisibility(expanded || isMaterial() || playerViewport.getVisibility() != View.VISIBLE ? View.GONE : View.VISIBLE);
        if (musicControls) {
            if (!playlistTransition) {
                listView.animate().cancel();
                listView.setAlpha(1f);
                listView.setTranslationY(0);
            }
            playerLayout.setBackgroundColor(Color.TRANSPARENT);
        }
        queueButton.setVisibility(musicControls ? View.VISIBLE : View.GONE);
        lyricsButton.setVisibility(musicControls ? View.VISIBLE : View.GONE);
        lyricsView.setVisibility(lyricsVisible ? View.VISIBLE : View.GONE);
        coverContainer.setVisibility(lyricsVisible && expanded ? View.INVISIBLE : View.VISIBLE);
        shuffleButton.setVisibility(expanded || isMaterial() ? View.VISIBLE : View.GONE);
        if (isMaterial()) {
            placeMaterialPlayer(w, lyricsVisible, compactLyricsHeight);
        } else if (expanded) {
            int artLeft = (w - musicLayout.artwork) / 2;
            int contentInset = MusicPlayerLayout.contentSideInset(w);
            placePlayerView(coverContainer, musicLayout.artwork, musicLayout.artwork, artLeft, musicLayout.artworkTop, artLeft);
            if (lyricsVisible) {
                placePlayerView(lyricsView, LayoutHelper.MATCH_PARENT, musicLayout.artwork, contentInset, musicLayout.artworkTop, contentInset);
            }
            placePlayerView(titleTextView, LayoutHelper.MATCH_PARENT, musicLayout.authorTop - musicLayout.titleTop, contentInset, musicLayout.titleTop, contentInset);
            placePlayerView(authorTextView, LayoutHelper.MATCH_PARENT, musicLayout.seekTop - musicLayout.authorTop - 4, contentInset - 6, musicLayout.authorTop, contentInset);
            placePlayerView(seekBarView, LayoutHelper.MATCH_PARENT, 44, contentInset - 16, musicLayout.seekTop, contentInset - 16);
            placePlayerView(progressView, LayoutHelper.MATCH_PARENT, 2, contentInset, musicLayout.seekTop + 22, contentInset);
            placePlayerView(timeTextView, (w - contentInset * 2) / 2, musicLayout.timeHeight, contentInset, musicLayout.timeTop, 0);
            placePlayerView(durationTextView, (w - contentInset * 2) / 2, musicLayout.timeHeight, w / 2, musicLayout.timeTop, contentInset);
            durationTextView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            placePlayerView(transportLayout, LayoutHelper.MATCH_PARENT, musicLayout.controlsHeight, 0, musicLayout.controlsTop, 0);
            placePlayerView(playbackSpeedButton, MusicPlayerLayout.SPEED_BUTTON_WIDTH, musicLayout.toolsHeight, toolRow.speedLeft, musicLayout.toolsTop,
                    w - toolRow.speedLeft - MusicPlayerLayout.SPEED_BUTTON_WIDTH);
            placePlayerView(lyricsButton, MusicPlayerLayout.LYRICS_BUTTON_WIDTH, musicLayout.toolsHeight, toolRow.lyricsLeft, musicLayout.toolsTop,
                    w - toolRow.lyricsLeft - MusicPlayerLayout.LYRICS_BUTTON_WIDTH);
            placePlayerView(optionsButton, 48, musicLayout.toolsHeight, toolRow.optionsLeft, musicLayout.toolsTop,
                    w - toolRow.optionsLeft - 48);
            placePlayerView(queueButton, toolRow.queueWidth, musicLayout.toolsHeight, toolRow.queueLeft,
                    musicLayout.toolsTop + musicQueueExtra, w - toolRow.queueLeft - toolRow.queueWidth);
        } else if (compactMusicLayout != null) {
            placePlayerView(coverContainer, 44, 44, w - 64, 20, 20);
            placePlayerView(titleTextView, LayoutHelper.MATCH_PARENT, compactMusicLayout.titleHeight, 20, compactMusicLayout.titleTop, 84);
            placePlayerView(authorTextView, LayoutHelper.MATCH_PARENT, compactMusicLayout.authorHeight, 14, compactMusicLayout.authorTop, 84);
            if (lyricsVisible) {
                placePlayerView(lyricsView, LayoutHelper.MATCH_PARENT, compactLyricsHeight - 12, 20, compactMusicLayout.lyricsTop + 8, 20);
            }
            placePlayerView(seekBarView, LayoutHelper.MATCH_PARENT, 44, 5, compactMusicLayout.seekTop, 5);
            placePlayerView(progressView, LayoutHelper.MATCH_PARENT, 2, 21, compactMusicLayout.seekTop + 22, 21);
            placePlayerView(timeTextView, (w - 40) / 2, compactMusicLayout.timeHeight, 20, compactMusicLayout.timeTop, 0);
            placePlayerView(durationTextView, (w - 40) / 2, compactMusicLayout.timeHeight, w / 2, compactMusicLayout.timeTop, 20);
            durationTextView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            placePlayerView(transportLayout, LayoutHelper.MATCH_PARENT, 66, 0, compactMusicLayout.controlsTop, 0);
            placePlayerView(playbackSpeedButton, 48, compactMusicLayout.toolsHeight, 20, compactMusicLayout.toolsTop, 0);
            placePlayerView(lyricsButton, MusicPlayerLayout.LYRICS_BUTTON_WIDTH, compactMusicLayout.toolsHeight, MusicPlayerLayout.COMPACT_LYRICS_LEFT, compactMusicLayout.toolsTop, 0);
            int queueLeft = MusicPlayerLayout.COMPACT_QUEUE_LEFT;
            placePlayerView(queueButton, Math.max(0, w - queueLeft - 20), compactMusicLayout.toolsHeight, queueLeft, compactMusicLayout.toolsTop, 20);
            placePlayerView(optionsButton, 48, 48, w - 52, compactMusicLayout.controlsTop + 9, 4);
        } else {
            placePlayerView(coverContainer, 44, 44, w - 64, 20, 20);
            placePlayerView(titleTextView, LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 20, 20);
            placePlayerView(authorTextView, LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 47, 20);
            placePlayerView(seekBarView, LayoutHelper.MATCH_PARENT, 44, 5, 67, 5);
            placePlayerView(progressView, LayoutHelper.MATCH_PARENT, 2, 21, 90, 21);
            placePlayerView(timeTextView, 100, LayoutHelper.WRAP_CONTENT, 20, 98, 0);
            placePlayerView(durationTextView, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 96, 20);
            ((FrameLayout.LayoutParams) durationTextView.getLayoutParams()).gravity = Gravity.TOP | Gravity.RIGHT;
            durationTextView.setGravity(Gravity.CENTER);
            placePlayerView(transportLayout, LayoutHelper.MATCH_PARENT, 66, 0, 111, 0);
            placePlayerView(playbackSpeedButton, 36, 36, 0, 86, 20);
            ((FrameLayout.LayoutParams) playbackSpeedButton.getLayoutParams()).gravity = Gravity.TOP | Gravity.RIGHT;
            placePlayerView(queueButton, w - 40, 44, 20, 183, 20);
            placePlayerView(optionsButton, 48, 48, w - 52, 120, 4);
        }
        int coverStyle = expanded ? FinegramPlayerConfig.INSTANCE.getCoverStyle() : FinegramPlayerConfig.COVER_FLAT;
        final boolean cookie = coverStyle == FinegramPlayerConfig.COVER_COOKIE;
        if (coverStyle != FinegramPlayerConfig.COVER_VINYL && !cookie) {
            coverContainer.removeCallbacks(coverSpinTick);
            coverSpinFrame = 0;
            coverContainer.setSpin(expanded && coverStyle == FinegramPlayerConfig.COVER_TILT ? -4f : 0f, false);
        } else {
            coverContainer.setSpin(coverSpin, cookie);
        }
        coverContainer.setCookie(cookie);
        coverContainer.setElevation(expanded && !material && !cookie ? dp(10) : 0f);
        durationTextView.setIncludeFontPadding(false);
        if (!isMaterial()) {
            for (int i = 0; i < buttons.length; i++) {
                int size = expanded ? musicLayout.buttonSize(i) : 48;
                buttons[i].getLayoutParams().width = dp(size);
                buttons[i].getLayoutParams().height = dp(size);
            }
            shuffleButton.getLayoutParams().width = dp(48);
            shuffleButton.getLayoutParams().height = dp(48);
        }
        for (int i = 0; i < 2; i++) {
            BackupImageView image = i == 0 ? coverContainer.getImageView() : coverContainer.getNextImageView();
            image.setRoundRadius(cookie ? 0 : expanded && coverStyle == FinegramPlayerConfig.COVER_VINYL ? dp(musicLayout.artwork) / 2 : dp(expanded ? 28 : isMaterial() ? 16 : 4));
            image.setAspectFit(false);
            TextView title = i == 0 ? titleTextView.getTextView() : titleTextView.getNextTextView();
            TextView author = i == 0 ? authorTextView.getTextView() : authorTextView.getNextTextView();
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, isMaterial() ? expanded ? 24 : 18 : expanded ? 22 : 17);
            author.setTextSize(TypedValue.COMPLEX_UNIT_SP, isMaterial() ? expanded ? 16 : 14 : expanded ? 14 : 13);
        }
        timeTextView.setTextSize(Math.round(12 * fontScale));
        timeTextView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        durationTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        if (saveToProfileButton != null) {
            int actionInset = isMaterial() ? MusicPlayerLayout.materialInset(w) : expanded ? MusicPlayerLayout.contentSideInset(w) : 20;
            int profileActionsTop = expanded
                    ? musicLayout.toolsTop + musicLayout.toolsHeight + musicQueueExtra + 12
                    : compactMusicLayout != null ? compactMusicLayout.toolsTop + compactMusicLayout.toolsHeight + 12 : -1;
            for (int i = 0; i < 2; i++) {
                View button = i == 0 ? saveToProfileButton : unsaveFromProfileButton;
                if (profileActionsTop >= 0) {
                    placePlayerView(button, LayoutHelper.MATCH_PARENT, 48, actionInset,
                            profileActionsTop, actionInset + 58);
                } else {
                    FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) button.getLayoutParams();
                    params.height = dp(i == 0 ? 44 : 42);
                    params.gravity = Gravity.LEFT | Gravity.BOTTOM;
                    params.leftMargin = dp(16);
                    params.rightMargin = dp(72);
                    params.topMargin = dp(22);
                    params.bottomMargin = dp(16);
                }
            }
            if (profileActionsTop >= 0) {
                placePlayerView(sleepTimerButton, 48, 48, w - actionInset - 48, profileActionsTop, actionInset);
            } else {
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) sleepTimerButton.getLayoutParams();
                params.height = dp(44);
                params.gravity = Gravity.BOTTOM | Gravity.RIGHT;
                params.leftMargin = 0;
                params.rightMargin = dp(16);
                params.topMargin = dp(22);
                params.bottomMargin = dp(16);
            }
        }
        setCustomPaddingRight(musicControls ? 0 : dp(64), false);
        if (wasExpanded != expanded || isMaterial() && palette == null || transportSurfaceInset != (expanded && w < 360 ? dp(4) : 0)) updatePlayerColors();
        updateRepeatButton();
        updatePlayingVisuals(wasExpanded == expanded);
    }

    private boolean isMaterial() {
        return material && (musicLayout != null || compactMusicLayout != null);
    }

    private int materialSide() {
        return dp(MusicPlayerLayout.materialInset(Math.round(musicPlayerWidth / AndroidUtilities.density)));
    }

    private int toolEdge(int index) {
        int side = materialSide();
        return side + Math.round((musicPlayerWidth - side * 2 + dp(2)) * index / 6f);
    }

    private void placeMaterialPlayer(int w, boolean lyricsVisible, int compactLyricsHeight) {
        final boolean expanded = musicLayout != null;
        final int side = MusicPlayerLayout.materialInset(w);
        final int seekTop, timeTop, timeHeight, controlsTop, controlsHeight, toolsTop, toolsHeight;
        if (expanded) {
            int left = (w - musicLayout.artwork) / 2;
            placePlayerView(coverContainer, musicLayout.artwork, musicLayout.artwork, left, musicLayout.artworkTop, left);
            if (lyricsVisible) {
                placePlayerView(lyricsView, LayoutHelper.MATCH_PARENT, musicLayout.artwork, side, musicLayout.artworkTop, side);
            }
            placePlayerView(titleTextView, LayoutHelper.MATCH_PARENT, musicLayout.authorTop - musicLayout.titleTop, side, musicLayout.titleTop, side);
            placePlayerView(authorTextView, LayoutHelper.MATCH_PARENT, musicLayout.seekTop - musicLayout.authorTop - 8, side - 6, musicLayout.authorTop, side);
            seekTop = musicLayout.seekTop;
            timeTop = musicLayout.timeTop;
            timeHeight = musicLayout.timeHeight;
            controlsTop = musicLayout.controlsTop;
            controlsHeight = musicLayout.controlsHeight;
            toolsTop = musicLayout.toolsTop;
            toolsHeight = musicLayout.toolsHeight;
        } else {
            placePlayerView(coverContainer, 56, 56, side, 20, w - side - 56);
            placePlayerView(titleTextView, LayoutHelper.MATCH_PARENT, compactMusicLayout.titleHeight, side + 72, compactMusicLayout.titleTop, side);
            placePlayerView(authorTextView, LayoutHelper.MATCH_PARENT, compactMusicLayout.authorHeight, side + 66, compactMusicLayout.authorTop, side);
            if (lyricsVisible) {
                placePlayerView(lyricsView, LayoutHelper.MATCH_PARENT, compactLyricsHeight - 12, side, compactMusicLayout.lyricsTop + 8, side);
            }
            seekTop = compactMusicLayout.seekTop;
            timeTop = compactMusicLayout.timeTop;
            timeHeight = compactMusicLayout.timeHeight;
            controlsTop = compactMusicLayout.controlsTop;
            controlsHeight = compactMusicLayout.controlsHeight;
            toolsTop = compactMusicLayout.toolsTop;
            toolsHeight = compactMusicLayout.toolsHeight;
        }
        placePlayerView(seekBarView, LayoutHelper.MATCH_PARENT, 44, side - 16, seekTop, side - 16);
        placePlayerView(progressView, LayoutHelper.MATCH_PARENT, 4, side, seekTop + 20, side);
        placePlayerView(timeTextView, (w - side * 2) / 2, timeHeight, side, timeTop, 0);
        placePlayerView(durationTextView, (w - side * 2) / 2, timeHeight, w / 2, timeTop, side);
        durationTextView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        placePlayerView(transportLayout, LayoutHelper.MATCH_PARENT, toolsTop + toolsHeight - controlsTop, 0, controlsTop, 0);
        View[] tools = {shuffleButton, repeatButton, playbackSpeedButton, lyricsButton, queueButton, optionsButton};
        for (int i = 0; i < tools.length; i++) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) tools[i].getLayoutParams();
            int left = toolEdge(i), right = toolEdge(i + 1) - dp(2);
            params.width = right - left;
            params.height = dp(toolsHeight);
            if (i < 2) continue;
            params.gravity = Gravity.LEFT | Gravity.TOP;
            params.leftMargin = LocaleController.isRTL ? musicPlayerWidth - right : left;
            params.rightMargin = 0;
            params.topMargin = dp(toolsTop);
            params.bottomMargin = 0;
        }
        for (int i = 1; i <= 3; i++) {
            buttons[i].getLayoutParams().width = dp(controlsHeight);
            buttons[i].getLayoutParams().height = dp(controlsHeight);
        }
    }

    private void layoutMaterialTransport() {
        final int width = transportLayout.getWidth();
        final int height = dp(musicLayout != null ? musicLayout.controlsHeight : compactMusicLayout.controlsHeight);
        final int side = materialSide();
        final int gap = dp(8);
        final float unit = (width - side * 2 - gap * 2) / 3.5f;
        final float prev = unit * .16f * transportPress[0].value;
        final float play = unit * .18f * transportPress[1].value;
        final float next = unit * .16f * transportPress[2].value;
        final int first = side + Math.round(unit + prev - play / 2f);
        final int second = width - side - Math.round(unit + next - play / 2f);
        placeTransport(prevButton, side, first, height, width);
        placeTransport(playButton, first + gap, second - gap, height, width);
        placeTransport(nextButton, second, width - side, height, width);
        final int toolsHeight = shuffleButton.getMeasuredHeight();
        final int top = transportLayout.getHeight() - toolsHeight;
        for (int i = 0; i < 2; i++) {
            View view = i == 0 ? shuffleButton : repeatButton;
            int left = toolEdge(i), right = toolEdge(i + 1) - dp(2);
            view.layout(LocaleController.isRTL ? width - right : left, top, LocaleController.isRTL ? width - left : right, top + toolsHeight);
        }
    }

    private void placeTransport(View view, int left, int right, int height, int width) {
        if (view.getVisibility() == View.GONE) return;
        view.layout(LocaleController.isRTL ? width - right : left, 0, LocaleController.isRTL ? width - left : right, height);
    }

    private void moveTransport() {
        if (transportMoving || !isMaterial()) return;
        if (!PlayerShapeDrawable.canAnimate()) return;
        transportMoving = true;
        transportFrame = SystemClock.uptimeMillis();
        transportLayout.postOnAnimation(this::stepTransport);
    }

    private void stepTransport() {
        transportMoving = false;
        if (!isMaterial() || transportShapes == null || isDismissed()) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.max(1, Math.min(48, now - transportFrame)) / 1000f;
        transportFrame = now;
        boolean moving = false;
        for (int i = 0; i < 3; i++) moving |= transportPress[i].step(transportShapes[i].isPressed() ? 1f : 0f, dt, .004f);
        layoutMaterialTransport();
        if (moving) {
            transportMoving = true;
            transportLayout.postOnAnimation(this::stepTransport);
        }
    }

    private void updatePlayShape(boolean playing) {
        if (transportShapes == null || !isMaterial()) return;
        float radius = playing ? dp(musicLayout != null ? 26 : 20) : PlayerShapeDrawable.FULL;
        transportShapes[1].setShape(radius, radius);
    }

    private void styleTool(int index, boolean selected) {
        if (toolShapes == null || palette == null) return;
        float inner = dp(8);
        boolean first = LocaleController.isRTL ? index == 5 : index == 0;
        boolean last = LocaleController.isRTL ? index == 0 : index == 5;
        toolShapes[index].setShape(selected || first ? PlayerShapeDrawable.FULL : inner, selected || last ? PlayerShapeDrawable.FULL : inner);
        toolShapes[index].setColors(selected ? palette.primaryContainer : palette.containerHigh,
                selected ? palette.onPrimaryContainer : palette.onSurfaceVariant);
    }

    private void styleMaterialPlayer() {
        int seed = FinegramPlayerConfig.artworkAccent() ? musicSurface.getAccent() : 0;
        if (seed == 0) seed = FGM3Expressive.primary(resourcesProvider);
        final PlayerPalette before = palette;
        palette = PlayerPalette.of(palette, seed, getThemedColor(Theme.key_player_background));
        playerAccent = palette.primary;
        if (transportShapes == null) {
            transportShapes = new PlayerShapeDrawable[3];
            for (int i = 0; i < 3; i++) transportShapes[i] = new PlayerShapeDrawable().setPressedRadius(dp(16)).setOnPress(this::moveTransport);
            toolShapes = new PlayerShapeDrawable[6];
            for (int i = 0; i < 6; i++) toolShapes[i] = new PlayerShapeDrawable().setPressedRadius(dp(4));
        }
        View[] transport = {prevButton, playButton, nextButton};
        View[] tools = {shuffleButton, repeatButton, playbackSpeedButton, lyricsButton, queueButton, optionsButton};
        if (prevButton.getBackground() != transportShapes[0]) {
            for (int i = 0; i < 3; i++) transport[i].setBackground(transportShapes[i]);
            for (int i = 0; i < 6; i++) tools[i].setBackground(toolShapes[i]);
            for (View view : transport) ScaleStateListAnimator.reset(view);
            for (View view : tools) ScaleStateListAnimator.reset(view);
            prevButton.setAnimation(R.raw.player_prev, 32, 32);
            nextButton.setAnimation(R.raw.player_prev, 32, 32);
            if (largePlayPause == null) {
                largePlayPause = new PlayPauseDrawable(40);
                largePlayPause.setPause(!MediaController.getInstance().isMessagePaused(), false);
            }
            playButton.setImageDrawable(largePlayPause);
            queueButton.setText("");
            queueButton.setCompoundDrawablePadding(0);
        }
        transportShapes[0].setColors(palette.secondaryContainer, palette.onSecondaryContainer);
        transportShapes[1].setColors(palette.primary, palette.onPrimary);
        transportShapes[2].setColors(palette.secondaryContainer, palette.onSecondaryContainer);
        playButton.setColorFilter(new PorterDuffColorFilter(palette.onPrimary, PorterDuff.Mode.SRC_IN));
        updatePlayShape(isPlayingMusic() && !MediaController.getInstance().isMessagePaused()
                && !MediaController.getInstance().isDownloadingCurrentMessage());

        lyricsButton.setSelected(showLyrics);
        lyricsButton.setColorFilter(new PorterDuffColorFilter(showLyrics ? palette.onPrimaryContainer : palette.onSurfaceVariant, PorterDuff.Mode.SRC_IN));
        styleTool(3, showLyrics);
        queueButton.setSelected(showPlaylist);
        for (Drawable drawable : queueButton.getCompoundDrawablesRelative()) {
            if (drawable != null) drawable.setColorFilter(new PorterDuffColorFilter(showPlaylist ? palette.onPrimaryContainer : palette.onSurfaceVariant, PorterDuff.Mode.SRC_IN));
        }
        styleTool(4, showPlaylist);
        styleTool(5, false);
        lyricsView.setSurfaceColor(palette.container);
        lyricsView.setAccentColor(palette.primary);
        if (speedIconPlain) updateSpeedButtonColors();
        else setSpeedIcon(false);
        updateSpeedButtonColors();

        for (int i = 0; i < 2; i++) {
            (i == 0 ? titleTextView.getTextView() : titleTextView.getNextTextView()).setTextColor(palette.onSurface);
            (i == 0 ? authorTextView.getTextView() : authorTextView.getNextTextView()).setTextColor(palette.onSurfaceVariant);
        }
        timeTextView.setTextColor(palette.onSurfaceVariant);
        durationTextView.setTextColor(palette.onSurfaceVariant);
        actionBar.setTitleColor(palette.onSurface);
        actionBar.setItemsColor(palette.onSurface, false);
        seekBarView.setMaterialTrack(true, palette.primary, palette.secondaryContainer);
        progressView.setProgressColor(palette.primary);
        progressView.setBackColor(palette.secondaryContainer);
        if (saveToProfileButton != null) {
            saveToProfileButton.setColor(palette.secondaryContainer);
            saveToProfileButton.setTextColor(palette.onSecondaryContainer);
            unsaveFromProfileButton.setColor(palette.containerHigh);
            unsaveFromProfileButton.setTextColor(palette.onSurfaceVariant);
            sleepTimerButton.setColor(palette.secondaryContainer);
            sleepTimerButton.setTextColor(palette.onSecondaryContainer);
        }
        int style = FinegramPlayerConfig.INSTANCE.getCoverStyle();
        coverContainer.setBackground(musicLayout == null ? Theme.createRoundRectDrawable(dp(16), palette.containerHigh)
                : style == FinegramPlayerConfig.COVER_VINYL ? Theme.createCircleDrawable(dp(musicLayout.artwork), palette.containerHigh)
                : Theme.createRoundRectDrawable(style == FinegramPlayerConfig.COVER_COOKIE ? 0 : dp(28), palette.containerHigh));
        playerLayout.setBackgroundColor(Color.TRANSPARENT);
        applyPlayerIconColors();
        updateRepeatButton();
        fadeMaterialSurface(before != null && before != palette);
    }

    private void fadeMaterialSurface(boolean animated) {
        if (materialSurface == palette.surface && materialPanel == palette.container && materialFade == null) return;
        if (materialFade != null) {
            materialFade.cancel();
            materialFade = null;
        }
        if (animated && PlayerShapeDrawable.canAnimate()) {
            final int surface = materialSurface, panel = materialPanel;
            final int toSurface = palette.surface, toPanel = palette.container;
            final ValueAnimator animator = materialFade = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(300);
            animator.addUpdateListener(a -> {
                float progress = (float) a.getAnimatedValue();
                materialSurface = ColorUtils.blendARGB(surface, toSurface, progress);
                materialPanel = ColorUtils.blendARGB(panel, toPanel, progress);
                containerView.invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (materialFade == animation) materialFade = null;
                }
            });
            animator.start();
        } else {
            materialSurface = palette.surface;
            materialPanel = palette.container;
        }
        containerView.invalidate();
        for (int i = 0; i < listView.getChildCount(); i++) listView.getChildAt(i).invalidate();
    }

    private void resetMaterialPlayer() {
        if (transportShapes == null || prevButton.getBackground() != transportShapes[0]) return;
        seekBarView.setMaterialTrack(false, getThemedColor(Theme.key_player_progress), 0);
        prevButton.setAnimation(R.raw.player_prev, 24, 24);
        nextButton.setAnimation(R.raw.player_prev, 24, 24);
        playButton.setImageDrawable(playPauseDrawable);
        queueButton.setText(getString(R.string.FG_PlaybackQueue));
        queueButton.setCompoundDrawablePadding(dp(8));
        for (int i = 0; i < 2; i++) {
            (i == 0 ? titleTextView.getTextView() : titleTextView.getNextTextView()).setTextColor(getThemedColor(Theme.key_player_actionBarTitle));
            (i == 0 ? authorTextView.getTextView() : authorTextView.getNextTextView()).setTextColor(getThemedColor(Theme.key_player_time));
        }
        timeTextView.setTextColor(getThemedColor(Theme.key_player_time));
        durationTextView.setTextColor(getThemedColor(Theme.key_player_time));
        actionBar.setTitleColor(getThemedColor(Theme.key_player_actionBarTitle));
        actionBar.setItemsColor(getThemedColor(Theme.key_player_actionBarTitle), false);
        progressView.setProgressColor(getThemedColor(Theme.key_player_progress));
        progressView.setBackColor(getThemedColor(Theme.key_player_progressBackground));
        applyPlayerIconColors();
    }

    private void updatePlayingVisuals(boolean animated) {
        if (coverContainer == null) return;
        boolean expanded = musicLayout != null;
        boolean playing = isPlayingMusic() && !MediaController.getInstance().isMessagePaused()
                && !MediaController.getInstance().isDownloadingCurrentMessage();
        boolean motion = musicSurface.canAnimate();
        if (playBackground != null) playBackground.setCorner(playing ? 0f : 1f, animated && motion);
        updatePlayShape(playing);
        musicSurface.setLive(!material && expanded && FinegramPlayerConfig.liveBackground(), playing && motion);
        float scale = expanded && FinegramPlayerConfig.INSTANCE.getCoverBreath() && !playing ? .88f : 1f;
        if (Math.abs(coverContainer.getScaleX() - scale) > .001f) {
            coverContainer.animate().cancel();
            if (animated && motion && expanded) {
                coverContainer.animate().scaleX(scale).scaleY(scale).setDuration(420)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f))
                        .setUpdateListener(a -> playerLayout.invalidate()).start();
            } else {
                coverContainer.setScaleX(scale);
                coverContainer.setScaleY(scale);
                playerLayout.invalidate();
            }
        }
        boolean spin = expanded && !showLyrics && playing && motion && FinegramPlayerConfig.INSTANCE.getCoverStyle() >= FinegramPlayerConfig.COVER_VINYL;
        coverContainer.removeCallbacks(coverSpinTick);
        coverSpinFrame = 0;
        if (spin) coverContainer.postOnAnimation(coverSpinTick);
    }

    private void setCoverSwipe(float offset) {
        coverContainer.setTranslationX(offset);
        coverContainer.setAlpha(1f - .7f * Math.min(1f, Math.abs(offset) / Math.max(1, coverContainer.getWidth())));
        playerLayout.invalidate();
    }

    private void animateCoverSwipe(float to, Runnable done) {
        coverSwipeAnimator = ValueAnimator.ofFloat(coverContainer.getTranslationX(), to);
        coverSwipeAnimator.setDuration(to == 0 ? 280 : 150);
        coverSwipeAnimator.setInterpolator(to == 0 ? CubicBezierInterpolator.EASE_OUT_QUINT : CubicBezierInterpolator.EASE_IN);
        coverSwipeAnimator.addUpdateListener(a -> setCoverSwipe((float) a.getAnimatedValue()));
        coverSwipeAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (coverSwipeAnimator != animation) return;
                coverSwipeAnimator = null;
                if (done != null) done.run();
            }
        });
        coverSwipeAnimator.start();
    }

    private void finishCoverSwipe(float distance) {
        float width = coverContainer.getWidth();
        if (playlist.size() < 2 || Math.abs(distance) < width * .22f) {
            animateCoverSwipe(0, null);
            return;
        }
        boolean forward = distance < 0;
        animateCoverSwipe(forward ? -width : width, () -> {
            (forward ? nextButton : prevButton).performClick();
            setCoverSwipe(forward ? width * .6f : -width * .6f);
            animateCoverSwipe(0, null);
        });
    }

    private void cancelCoverSwipe() {
        if (coverSwipeAnimator != null) {
            ValueAnimator animator = coverSwipeAnimator;
            coverSwipeAnimator = null;
            animator.cancel();
        }
        setCoverSwipe(0);
    }

    private void stopCoverMotion() {
        if (coverContainer != null) {
            coverContainer.removeCallbacks(coverSpinTick);
            coverContainer.animate().cancel();
            cancelCoverSwipe();
        }
        coverSpinFrame = 0;
        if (musicSurface != null) musicSurface.setLive(!material && musicLayout != null && FinegramPlayerConfig.liveBackground(), false);
    }

    private void spinCover() {
        if (coverContainer == null || isDismissed() || musicLayout == null || !musicSurface.canAnimate()
                || !coverContainer.isShown() || !coverContainer.getGlobalVisibleRect(coverVisibleRect)
                || coverVisibleRect.isEmpty() || MediaController.getInstance().isMessagePaused()
                || MediaController.getInstance().isDownloadingCurrentMessage()
                || FinegramPlayerConfig.INSTANCE.getCoverStyle() < FinegramPlayerConfig.COVER_VINYL) {
            coverSpinFrame = 0;
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (coverSpinFrame != 0) {
            boolean cookie = FinegramPlayerConfig.INSTANCE.getCoverStyle() == FinegramPlayerConfig.COVER_COOKIE;
            coverSpin = (coverSpin + Math.min(64, now - coverSpinFrame) * (cookie ? .012f : .03f)) % 360f;
            coverContainer.setSpin(coverSpin, cookie);
        }
        coverSpinFrame = now;
        coverContainer.postOnAnimation(coverSpinTick);
    }

    private int resolvePlayerAccent(int surface) {
        int accent = getThemedColor(Theme.key_player_buttonActive);
        if (FinegramPlayerConfig.artworkAccent() && musicSurface.getAccent() != 0) {
            accent = musicSurface.getAccent();
        }
        int contrast = ColorUtils.calculateLuminance(surface) > .5 ? Color.BLACK : Color.WHITE;
        for (int i = 0; i < 6 && ColorUtils.calculateContrast(ColorUtils.setAlphaComponent(accent, 255), ColorUtils.setAlphaComponent(surface, 255)) < 1.8; i++) {
            accent = ColorUtils.blendARGB(accent, contrast, .2f);
        }
        return ColorUtils.setAlphaComponent(accent, 255);
    }

    private void styleExpandedButtons() {
        int base = getThemedColor(Theme.key_player_background);
        int neutral = getThemedColor(Theme.key_player_button);
        boolean expressive = com.th3nekit.finegram.preferences.helpers.FGM3Expressive.isExpressiveListsEnabled();
        int accent = resolvePlayerAccent(base);
        if (expressive) {
            float[] hsl = new float[3];
            ColorUtils.colorToHSL(accent, hsl);
            if (hsl[1] < 0.20f) {
                accent = com.th3nekit.finegram.preferences.helpers.FGM3Expressive.primary(resourcesProvider);
            }
        }
        int surface = ColorUtils.blendARGB(base, accent, expressive ? .10f : .07f);
        playerAccent = accent;
        int tonal = FinegramPlayerConfig.artworkAccentAll() || expressive
                ? ColorUtils.setAlphaComponent(ColorUtils.blendARGB(surface, accent, expressive ? .24f : .18f), 255)
                : ColorUtils.setAlphaComponent(ColorUtils.blendARGB(surface, neutral, .13f), 255);
        if (playBackground == null) {
            playBackground = new PlayerButtonDrawable(accent);
            prevBackground = new PlayerButtonDrawable(tonal);
            nextBackground = new PlayerButtonDrawable(tonal);
            shuffleBackground = new PlayerButtonDrawable(Theme.multAlpha(accent, .2f));
            repeatBackground = new PlayerButtonDrawable(Theme.multAlpha(accent, .2f));
            optionsBackground = new PlayerButtonDrawable(tonal);
            speedBackground = new PlayerButtonDrawable(tonal);
            queueBackground = new PlayerButtonDrawable(tonal);
            lyricsBackground = new PlayerButtonDrawable(tonal);
        }
        playBackground.setColor(accent);
        prevBackground.setColor(tonal);
        nextBackground.setColor(tonal);
        shuffleBackground.setColor(Theme.multAlpha(accent, .2f));
        repeatBackground.setColor(Theme.multAlpha(accent, .2f));
        optionsBackground.setColor(tonal);
        speedBackground.setColor(tonal);
        queueBackground.setColor(tonal);
        lyricsBackground.setColor(showLyrics ? accent : tonal);
        lyricsButton.setSelected(showLyrics);
        int lyricsInk = ColorUtils.calculateLuminance(accent) > .179 ? Color.BLACK : Color.WHITE;
        lyricsButton.setColorFilter(new PorterDuffColorFilter(showLyrics ? lyricsInk : playerIconColor(), PorterDuff.Mode.SRC_IN));
        lyricsView.setSurfaceColor(surface);
        lyricsView.setAccentColor(accent);
        for (PlayerButtonDrawable drawable : new PlayerButtonDrawable[]{playBackground, prevBackground, nextBackground, shuffleBackground, repeatBackground}) {
            drawable.setInset(transportSurfaceInset);
        }
        if (playButton.getBackground() != playBackground) playButton.setBackground(playBackground);
        if (prevButton.getBackground() != prevBackground) prevButton.setBackground(prevBackground);
        if (nextButton.getBackground() != nextBackground) nextButton.setBackground(nextBackground);
        if (shuffleButton.getBackground() != shuffleBackground) shuffleButton.setBackground(shuffleBackground);
        if (repeatButton.getBackground() != repeatBackground) repeatButton.setBackground(repeatBackground);
        if (optionsButton.getBackground() != optionsBackground) optionsButton.setBackground(optionsBackground);
        if (playbackSpeedButton.getBackground() != speedBackground) playbackSpeedButton.setBackground(speedBackground);
        if (queueButton.getBackground() != queueBackground) queueButton.setBackground(queueBackground);
        if (lyricsButton.getBackground() != lyricsBackground) lyricsButton.setBackground(lyricsBackground);
        playButton.setColorFilter(new PorterDuffColorFilter(ColorUtils.calculateLuminance(accent) > .45 ? 0xff141414 : Color.WHITE, PorterDuff.Mode.SRC_IN));
        if (!playerButtonsStyled) {
            playerButtonsStyled = true;
            for (View button : new View[]{playButton, prevButton, nextButton, shuffleButton, repeatButton, optionsButton, playbackSpeedButton, queueButton, lyricsButton}) {
                ScaleStateListAnimator.apply(button, .06f, 1.4f);
            }
        }
        boolean playing = isPlayingMusic() && !MediaController.getInstance().isMessagePaused()
                && !MediaController.getInstance().isDownloadingCurrentMessage();
        playBackground.setCorner(playing ? 0f : 1f, false);
        shuffleBackground.setFilled(SharedConfig.shuffleMusic, false);
        repeatBackground.setFilled(SharedConfig.repeatMode != 0, false);
        if (!speedIconPlain) {
            setSpeedIcon(false);
        }
    }

    private int speedIconColor(float speed) {
        if (isMaterial() && palette != null) return equals(speed, 1.0f) ? palette.onSurfaceVariant : palette.onPrimaryContainer;
        return getThemedColor(!equals(speed, 1.0f) ? Theme.key_featuredStickers_addButtonPressed : Theme.key_inappPlayerClose);
    }

    private void setSpeedIcon(boolean outline) {
        speedIconPlain = !outline;
        MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        float speed = MediaController.getInstance().getPlaybackSpeed(messageObject != null && messageObject.isMusic());
        speedIcon = new SpeedIconDrawable(outline);
        speedIcon.setValue(speed, false);
        speedIcon.setColor(speedIconColor(speed));
        playbackSpeedButton.setIcon(speedIcon);
    }

    private void placePlayerView(View view, int width, int height, int left, int top, int right) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        params.width = width < 0 ? width : dp(width);
        params.height = height < 0 ? height : dp(height);
        params.gravity = Gravity.LEFT | Gravity.TOP;
        params.leftMargin = dp(left);
        params.rightMargin = dp(right);
        params.topMargin = dp(top);
        params.bottomMargin = 0;
        if (musicLayout != null || compactMusicLayout != null) {
            if (width > 0 && left + width + right == Math.round(musicPlayerWidth / AndroidUtilities.density)) {
                params.width = Math.max(0, musicPlayerWidth - params.leftMargin - params.rightMargin);
            }
            if (LocaleController.isRTL) {
                if (width > 0) {
                    params.leftMargin = musicPlayerWidth - params.leftMargin - params.width;
                    params.rightMargin = dp(left);
                } else {
                    params.leftMargin = dp(right);
                    params.rightMargin = dp(left);
                }
            }
        }
    }

    private void updatePlayerColors() {
        if (playButton == null || queueButton == null) return;
        boolean expanded = musicLayout != null;
        transportSurfaceInset = expanded && Math.round(musicPlayerWidth / AndroidUtilities.density) < 360 ? dp(4) : 0;
        if (isMaterial()) {
            styleMaterialPlayer();
            return;
        }
        if (material) resetMaterialPlayer();
        if (expanded || compactMusicLayout != null) {
            styleExpandedButtons();
            int neutral = playerIconColor();
            queueButton.setTextColor(neutral);
            for (Drawable drawable : queueButton.getCompoundDrawablesRelative()) {
                if (drawable != null) drawable.setColorFilter(new PorterDuffColorFilter(neutral, PorterDuff.Mode.SRC_IN));
            }
            coverContainer.setBackground(expanded && FinegramPlayerConfig.INSTANCE.getCoverStyle() == FinegramPlayerConfig.COVER_VINYL
                    ? Theme.createCircleDrawable(dp(musicLayout.artwork), Theme.multAlpha(Color.BLACK, .35f))
                    : Theme.createRoundRectDrawable(dp(expanded ? 28 : 4), Theme.multAlpha(neutral, .08f)));
            playerLayout.setBackgroundColor(Color.TRANSPARENT);
            playerLayout.invalidate();
            applyPlayerIconColors();
            updateRepeatButton();
            return;
        }
        if (speedIconPlain) {
            setSpeedIcon(true);
        }
        int accent = getThemedColor(Theme.key_player_buttonActive);
        int neutral = getThemedColor(Theme.key_player_button);
        playButton.setColorFilter(new PorterDuffColorFilter(neutral, PorterDuff.Mode.SRC_IN));
        playButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(24)));
        int surface = Theme.blendOver(getThemedColor(Theme.key_player_background), Theme.multAlpha(accent, .16f));
        prevButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(22)));
        nextButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(22)));
        repeatButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(18)));
        shuffleButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), surface, Theme.blendOver(surface, getThemedColor(Theme.key_listSelector))));
        optionsButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(18)));
        playbackSpeedButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(18)));
        coverContainer.setBackground(null);
        queueButton.setTextColor(neutral);
        for (Drawable drawable : queueButton.getCompoundDrawablesRelative()) {
            if (drawable != null) drawable.setColorFilter(new PorterDuffColorFilter(neutral, PorterDuff.Mode.SRC_IN));
        }
        queueButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), surface, Theme.blendOver(surface, getThemedColor(Theme.key_listSelector))));
        playerLayout.setBackgroundColor(Color.TRANSPARENT);
        playerLayout.invalidate();
    }

    private void updateEmptyViewPosition() {
        if (emptyView.getVisibility() != View.VISIBLE) {
            return;
        }
        int h = playerViewport.getVisibility() == View.VISIBLE ? dp(150) : -dp(30);
        emptyView.setTranslationY((emptyView.getMeasuredHeight() - containerView.getMeasuredHeight() - h) / 2);
    }

    private void updateEmptyView() {
        emptyView.setVisibility(searching && listAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        updateEmptyViewPosition();
    }

    private boolean scrollToCurrentSong(boolean search) {
        MessageObject playingMessageObject = MediaController.getInstance().getPlayingMessageObject();
        if (playingMessageObject != null) {
            boolean found = false;
            if (search) {
                int count = listView.getChildCount();
                for (int a = 0; a < count; a++) {
                    View child = listView.getChildAt(a);
                    if (child instanceof AudioPlayerCell) {
                        if (((AudioPlayerCell) child).getMessageObject() == playingMessageObject) {
                            if (child.getBottom() <= listView.getMeasuredHeight()) {
                                found = true;
                            }
                            break;
                        }
                    }
                }
            }
            if (!found) {
                int idx = playlist.indexOf(playingMessageObject);
                if (idx >= 0) {
                    boolean forwardOrder = savedMusicList != null ? !SharedConfig.playOrderReversed : SharedConfig.playOrderReversed;
                    int position = (forwardOrder ? idx : playlist.size() - idx - 1) + (padWithItem ? 1 : 0);
                    layoutManager.scrollToPosition(position);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean onCustomMeasure(View view, int width, int height) {
        if (view == blurredView) {
            final int w = getContainer().getMeasuredWidth();
            final int h = getContainer().getMeasuredHeight();
            blurredView.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            return true;
        }
        return false;
    }

    @Override
    protected boolean onCustomLayout(View view, int left, int top, int right, int bottom) {
        if (view == blurredView) {
            blurredView.layout(0, 0, blurredView.getMeasuredWidth(), blurredView.getMeasuredHeight());
            return true;
        }
        return false;
    }

    private void setMenuItemChecked(ActionBarMenuSubItem item, boolean checked) {
        if (checked) {
            item.setTextColor(getThemedColor(Theme.key_player_buttonActive));
            item.setIconColor(getThemedColor(Theme.key_player_buttonActive));
        } else {
            item.setTextColor(getThemedColor(Theme.key_actionBarDefaultSubmenuItem));
            item.setIconColor(getThemedColor(Theme.key_actionBarDefaultSubmenuItem));
        }
    }

    private HintView speedHintView;
    private long lastPlaybackClick;

    private void checkSpeedHint() {
        final long now = System.currentTimeMillis();
        if (now - lastPlaybackClick > 300) {
            int hintValue = MessagesController.getGlobalNotificationsSettings().getInt("speedhint", 0);
            hintValue++;
            if (hintValue > 2) {
                hintValue = -10;
            }
            MessagesController.getGlobalNotificationsSettings().edit().putInt("speedhint", hintValue).apply();
            if (hintValue >= 0) {
                showSpeedHint();
            }
        }
        lastPlaybackClick = now;
    }

    private void showSpeedHint() {
        if (containerView != null) {
            speedHintView = new HintView(getContext(), 5, false) {
                @Override
                public void setVisibility(int visibility) {
                    super.setVisibility(visibility);
                    if (visibility != View.VISIBLE) {
                        try {
                            ((ViewGroup) getParent()).removeView(this);
                        } catch (Exception e) {}
                    }
                }
            };
            speedHintView.setExtraTranslationY(dp(6));
            speedHintView.setText(LocaleController.getString(R.string.SpeedHint));
            playerLayout.addView(speedHintView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 0, 0, 6, 0));
            speedHintView.showForView(playbackSpeedButton, true);
        }
    }

    private void updateSubMenu() {
        setMenuItemChecked(shuffleListItem, SharedConfig.shuffleMusic);
        setMenuItemChecked(reverseOrderItem, SharedConfig.playOrderReversed);
        setMenuItemChecked(repeatListItem, SharedConfig.repeatMode == 1);
        setMenuItemChecked(repeatSongItem, SharedConfig.repeatMode == 2);
    }

    private boolean equals(float a, float b) {
        return Math.abs(a - b) < 0.05f;
    }

    private boolean isPlayingMusic() {
        MessageObject playingMessage = MediaController.getInstance().getPlayingMessageObject();
        return playingMessage != null && playingMessage.isMusic();
    }

    private void updatePlayerNavigation() {
        boolean music = isPlayingMusic();
        if (occupyNavigationBar != music) {
            occupyNavigationBar = music;
            fixNavigationBar(music ? Color.TRANSPARENT : getThemedColor(Theme.key_windowBackgroundGray));
            containerView.requestLayout();
        }
        if (music) {
            AndroidUtilities.setLightNavigationBar(this, AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_player_background)) > .721f);
        }
    }

    private void showSpeedMenu() {
        final boolean music = isPlayingMusic();
        musicPitchItem.setVisibility(music ? View.VISIBLE : View.GONE);
        musicPitchItem.setChecked(MediaController.getInstance().getMusicPitchFollowsSpeed());
        playbackSpeedButton.setSubMenuOpenSide(music ? 1 : 0);
        playbackSpeedButton.setAdditionalYOffset(-dp(music ? 448 : 400));
        ThemeBind.backgroundColor(speedSlider, Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider);
        updatePlaybackButton(false);
        playbackSpeedButton.setDimMenu(.15f);
        playbackSpeedButton.toggleSubMenu(speedSlider, null);
        MessagesController.getGlobalNotificationsSettings().edit().putInt("speedhint", -15).apply();
    }

    private void updatePlaybackButton(boolean animated) {
        if (seekBarView != null) seekBarView.setWavyProgress(isPlayingMusic() && FinegramPlayerConfig.INSTANCE.getWavyProgress(), isPlayingMusic() && !MediaController.getInstance().isMessagePaused());
        if (playbackSpeedButton == null) {
            return;
        }
        MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        float currentPlaybackSpeed = MediaController.getInstance().getPlaybackSpeed(messageObject != null && messageObject.isMusic());
        speedIcon.setValue(currentPlaybackSpeed, animated);
        speedSlider.setSpeed(currentPlaybackSpeed, animated);
        updateSpeedButtonColors();

        boolean isFinal = !slidingSpeed;
        slidingSpeed = false;

        for (int a = 0; a < speedItems.length; a++) {
            if (isFinal && equals(currentPlaybackSpeed, speeds[a])) {
                speedItems[a].setColors(getThemedColor(Theme.key_featuredStickers_addButtonPressed), getThemedColor(Theme.key_featuredStickers_addButtonPressed));
            } else {
                speedItems[a].setColors(getThemedColor(Theme.key_actionBarDefaultSubmenuItem), getThemedColor(Theme.key_actionBarDefaultSubmenuItem));
            }
        }
    }

    public void updateColors() {
        updatePlayerNavigation();
        updatePlayerColors();
        updateSpeedButtonColors();
        if (castItem != null) {
            castItem.setEnabledByColor(castItemButton != null && castItemButton.isConnected(), getThemedColor(Theme.key_actionBarDefaultSubmenuItem), getThemedColor(Theme.key_actionBarDefaultSubmenuItemIcon), getThemedColor(Theme.key_featuredStickers_addButton));
            castItem.setSelectorColor(castItemButton != null && castItemButton.isConnected() ? Theme.multAlpha(getThemedColor(Theme.key_featuredStickers_addButton), .10f) : getThemedColor(Theme.key_listSelector));
        }
    }

    private void updateSpeedButtonColors() {
        if (playbackSpeedButton != null) {
            MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
            float currentPlaybackSpeed = MediaController.getInstance().getPlaybackSpeed(messageObject != null && messageObject.isMusic());
            final int color = speedIconColor(currentPlaybackSpeed);
            if (speedIcon != null) {
                speedIcon.setColor(color);
            }
            if (isMaterial()) {
                styleTool(2, !equals(currentPlaybackSpeed, 1.0f));
            } else if (musicLayout == null && compactMusicLayout == null) {
                playbackSpeedButton.setBackground(Theme.createSelectorDrawable(color & 0x19ffffff, 1, dp(14)));
            }
        }
    }

    private void onSubItemClick(int id) {
        final MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject == null || parentActivity == null) {
            return;
        }
        if (id == 1) {
            forward(messageObject);
        } else if (id == 2) {
            share(messageObject);
        } else if (id == 4) {
            if (UserConfig.selectedAccount != currentAccount) {
                parentActivity.switchToAccount(currentAccount, true);
            }

            Bundle args = new Bundle();
            long did = messageObject.getDialogId();
            if (DialogObject.isEncryptedDialog(did)) {
                args.putInt("enc_id", DialogObject.getEncryptedChatId(did));
            } else if (DialogObject.isUserDialog(did)) {
                args.putLong("user_id", did);
            } else {
                TLGen_Chat chat = MessagesController.getInstance(currentAccount).getChat(-did);
                if (chat != null && chat.migrated_to != null) {
                    args.putLong("migrated_to", did);
                    did = -chat.migrated_to.channel_id;
                }
                args.putLong("chat_id", -did);
            }
            args.putInt("message_id", messageObject.getId());
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.closeChats);
            parentActivity.presentFragment(new ChatActivity(args), false, false);
            dismiss();
        } else if (id == 5) {
            saveToMusic(messageObject);
        } else if (id == 6) {
            ChromecastController.getInstance().setCurrentMediaAndCastIfNeeded(MediaController.getInstance().getCurrentChromecastMedia());
            castItemButton.performClick();
        } else if (id == 7) {
            saveToProfile(messageObject, false, () -> {
                if (savedMusicList != null) {
                    savedMusicList.remove(messageObject);
                    if (savedMusicList.list.isEmpty()) {
                        MediaController.getInstance().cleanup();
                        dismiss();
                    } else {
                        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.musicListLoaded, savedMusicList);
                    }
                }
            }, false);
        } else if (id == 8) {
            new SelectAudioAlert(getContext(), true, null, audio -> {
                if (audio == null || savedMusicList == null) return;
                final TLRPC.Document document = audio.getDocument();
                if (document == null) return;
                if (document.id != 0) {
                    final TLMethod_account_saveMusic req = new TLMethod_account_saveMusic();
                    req.id = new TLGen_InputDocument_inputDocument();
                    req.id.id = document.id;
                    req.id.access_hash = document.access_hash;
                    req.id.file_reference = document.file_reference;
                    if (savedMusicList != null) {
                        savedMusicList.add(document);
                    }
                    playlist.clear();
                    playlist.addAll(savedMusicList.list);
                    listAdapter.notifyDataSetChanged();
                    ConnectionsManager.getInstance(currentAccount).sendRequest(req, null);
                    return;
                }
                final AlertDialog progressDialog = new AlertDialog(getContext(), AlertDialog.ALERT_TYPE_SPINNER);
                progressDialog.showDelayed(180);
                final File localFile = new File(audio.messageOwner.attachPath);
                if (!localFile.exists()) return;
                FileLoader.getInstance(currentAccount).uploadFile(localFile.getAbsolutePath(), file -> {
                    if (file == null) {
                        progressDialog.dismiss();
                        return;
                    }
                    final TLMethod_messages_uploadMedia req = new TLMethod_messages_uploadMedia();
                    req.peer = MessagesController.getInstance(currentAccount).getInputPeer(UserConfig.getInstance(currentAccount).getClientUserId());
                    req.media = new TLRPC.TL_inputMediaUploadedDocument();
                    req.media.file = file;
                    req.media.mime_type = document.mime_type;
                    req.media.attributes.addAll(document.attributes);
                    ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                        progressDialog.dismiss();
                        if (res instanceof TLRPC.TL_messageMediaDocument) {
                            final TLRPC.TL_messageMediaDocument r = (TLRPC.TL_messageMediaDocument) res;

                            final TLMethod_account_saveMusic req2 = new TLMethod_account_saveMusic();
                            req2.id = new TLGen_InputDocument_inputDocument();
                            req2.id.id = r.document.id;
                            req2.id.access_hash = r.document.access_hash;
                            req2.id.file_reference = r.document.file_reference;
                            if (savedMusicList != null) {
                                savedMusicList.add(r.document);
                            }
                            playlist.clear();
                            playlist.addAll(savedMusicList.list);
                            listAdapter.notifyDataSetChanged();
                            ConnectionsManager.getInstance(currentAccount).sendRequest(req2, null);
                        }
                    }));
                });
            }, null).withoutSavedMusic().show();
        } else if (id == 1390) {
            setSleepTimer();
        }
    }

    private void showAlbumCover(boolean show, boolean animated) {
        if (show) {
            if (blurredView.getVisibility() == View.VISIBLE || blurredAnimationInProgress) {
                return;
            }
            blurredView.setTag(1);
            bigAlbumConver.setImageBitmap(coverContainer.getImageReceiver().getBitmap());
            blurredAnimationInProgress = true;
            ScrimOptions.makeGlobalBlurBitmaps((bitmapBg, bitmapOptions) ->
                blurredView.setBackground(new BitmapDrawable(bitmapBg)));

            blurredView.setVisibility(View.VISIBLE);
            blurredView.animate().alpha(1.0f).setDuration(180).setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    blurredAnimationInProgress = false;
                }
            }).start();
            bigAlbumConver.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
        } else {
            if (blurredView.getVisibility() != View.VISIBLE) {
                return;
            }
            blurredView.setTag(null);
            if (animated) {
                blurredAnimationInProgress = true;
                blurredView.animate().alpha(0.0f).setDuration(180).setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        blurredView.setVisibility(View.INVISIBLE);
                        bigAlbumConver.setImageBitmap(null);
                        blurredAnimationInProgress = false;
                    }
                }).start();
                bigAlbumConver.animate().scaleX(0.9f).scaleY(0.9f).setDuration(180).start();
            } else {
                blurredView.setAlpha(0.0f);
                blurredView.setVisibility(View.INVISIBLE);
                bigAlbumConver.setImageBitmap(null);
                bigAlbumConver.setScaleX(0.9f);
                bigAlbumConver.setScaleY(0.9f);
            }
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messagePlayingDidStart || id == NotificationCenter.messagePlayingPlayStateChanged || id == NotificationCenter.messagePlayingDidReset) {
            updateTitle(id == NotificationCenter.messagePlayingDidReset && (Boolean) args[1]);
            if (id == NotificationCenter.messagePlayingDidReset || id == NotificationCenter.messagePlayingPlayStateChanged) {
                int count = listView.getChildCount();
                for (int a = 0; a < count; a++) {
                    View view = listView.getChildAt(a);
                    if (view instanceof AudioPlayerCell) {
                        AudioPlayerCell cell = (AudioPlayerCell) view;
                        MessageObject messageObject = cell.getMessageObject();
                        if (messageObject != null && (messageObject.isVoice() || messageObject.isMusic())) {
                            cell.updateButtonState(false, true);
                        }
                    }
                }
            } else {
                MessageObject messageObject = (MessageObject) args[0];
                if (messageObject.eventId != 0) {
                    return;
                }
                int count = listView.getChildCount();
                for (int a = 0; a < count; a++) {
                    View view = listView.getChildAt(a);
                    if (view instanceof AudioPlayerCell) {
                        AudioPlayerCell cell = (AudioPlayerCell) view;
                        MessageObject messageObject1 = cell.getMessageObject();
                        if (messageObject1 != null && (messageObject1.isVoice() || messageObject1.isMusic())) {
                            cell.updateButtonState(false, true);
                        }
                    }
                }
            }
            if (optionsIcon != null) {
                optionsIcon.setCasting(CastSync.isActive(), true);
            }
        } else if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
            if (messageObject != null && (messageObject.isMusic() || messageObject.isVoice())) {
                updateProgress(messageObject);
            }
        } else if (id == NotificationCenter.messagePlayingSpeedChanged) {
            updatePlaybackButton(true);
        } else if (id == NotificationCenter.musicDidLoad) {
            savedMusicList = MediaController.getInstance().currentSavedMusicList;
            playlist = MediaController.getInstance().getPlaylist();
            listAdapter.notifyDataSetChanged();
        } else if (id == NotificationCenter.moreMusicDidLoad) {
            savedMusicList = MediaController.getInstance().currentSavedMusicList;
            playlist = MediaController.getInstance().getPlaylist();
            listAdapter.notifyDataSetChanged();
            if (SharedConfig.playOrderReversed) {
                listView.stopScroll();
                int addedCount = (Integer) args[0];
                int firstVisibleItem = layoutManager.findFirstVisibleItemPosition();
                int position = layoutManager.findLastVisibleItemPosition();
                if (position != RecyclerView.NO_POSITION) {
                    View firstVisView = layoutManager.findViewByPosition(position);
                    int offset = firstVisView == null ? 0 : firstVisView.getTop();
                    layoutManager.scrollToPositionWithOffset(position + addedCount, offset);
                }
            }
        } else if (id == NotificationCenter.fileLoaded) {
            String name = (String) args[0];
            if (name.equals(currentFile)) {
                currentAudioFinishedLoading = true;
                updateTitle(false);
            }
        } else if (id == NotificationCenter.fileLoadProgressChanged) {
            String name = (String) args[0];
            if (name.equals(currentFile)) {
                MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
                if (messageObject == null) {
                    return;
                }
                Long loadedSize = (Long) args[1];
                Long totalSize = (Long) args[2];
                float bufferedProgress;
                if (currentAudioFinishedLoading) {
                    bufferedProgress = 1.0f;
                } else {
                    long newTime = SystemClock.elapsedRealtime();
                    if (Math.abs(newTime - lastBufferedPositionCheck) >= 500) {
                        bufferedProgress = MediaController.getInstance().isStreamingCurrentAudio() ? FileLoader.getInstance(currentAccount).getBufferedProgressFromPosition(messageObject.audioProgress, currentFile) : 1.0f;
                        lastBufferedPositionCheck = newTime;
                    } else {
                        bufferedProgress = -1;
                    }
                }
                if (bufferedProgress != -1) {
                    seekBarBufferSpring.getSpring().setFinalPosition(bufferedProgress * 1000);
                    seekBarBufferSpring.start();
                }
            }
        } else if (id == NotificationCenter.musicIdsLoaded) {
            updateTitle(false);
        }
    }

    @Override
    protected boolean canDismissWithSwipe() {
        return false;
    }

    @Override
    protected void appendOpenAnimator(boolean opening, ArrayList<Animator> animators) {
        if (opening || !musicContainerMode) return;
        for (int i = animators.size() - 1; i >= 0; i--) {
            Animator animator = animators.get(i);
            if (animator == navigationBarAnimation) {
                animators.remove(i);
            } else if (animator instanceof ObjectAnimator) {
                ObjectAnimator objectAnimator = (ObjectAnimator) animator;
                if (objectAnimator.getTarget() == backDrawable) {
                    animators.remove(i);
                } else if (objectAnimator.getTarget() == containerView
                        && View.TRANSLATION_Y.getName().equals(objectAnimator.getPropertyName())) {
                    objectAnimator.setFloatValues(containerView.getTranslationY() + dp(24));
                }
            }
        }
        container.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        ObjectAnimator fade = ObjectAnimator.ofFloat(container, View.ALPHA, 0f);
        fade.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                container.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        });
        animators.add(fade);
    }

    private void updateLayout() {
        if (musicContainerMode) {
            if (actionBarAnimation != null) {
                actionBarAnimation.cancel();
                actionBarAnimation = null;
            }
            actionBar.setTag(1);
            actionBar.setVisibility(View.VISIBLE);
            actionBar.setAlpha(1f);
            actionBar.setTranslationY(0);
            actionBarBackground.setAlpha(musicLayout != null || material ? 0f : 1f);
            actionBarShadow.setAlpha(0f);
            actionBarShadow.setTranslationY(0);
            if (isProfilePlaylist) actionBarSlideProperty.set(actionBar, 1f);
            scrollOffsetY = 0;
            boolean light = ColorUtils.calculateLuminance(getThemedColor(Theme.key_player_background)) > .7f;
            if (light != wasLight) AndroidUtilities.setLightStatusBar(this, wasLight = light);
            return;
        }
        if (listView.getChildCount() <= 0) {
            listView.setTopGlowOffset(scrollOffsetY = listView.getPaddingTop());
            containerView.invalidate();
            return;
        }
        View child = listView.getChildAt(0);
        RecyclerListView.Holder holder = (RecyclerListView.Holder) listView.findContainingViewHolder(child);
        int top = child instanceof AudioPlayerCell ? child.getTop() : child.getBottom();
        int newOffset = dp(7);
        if (top >= dp(7) && holder != null && holder.getAdapterPosition() == 0) {
            newOffset = top;
        }
        boolean show = newOffset <= dp(12);
        if (show && actionBar.getTag() == null || !show && actionBar.getTag() != null) {
            actionBar.setTag(show ? 1 : null);
            if (actionBarAnimation != null) {
                actionBarAnimation.cancel();
                actionBarAnimation = null;
            }
            actionBarAnimation = new AnimatorSet();
            if (isProfilePlaylist) {
                actionBarAnimation.playTogether(
                    ObjectAnimator.ofFloat(actionBar, actionBarSlideProperty, show ? 1.0f : 0.0f),
                    ObjectAnimator.ofFloat(actionBarBackground, View.ALPHA, show ? 1.0f : 0.0f),
                    ObjectAnimator.ofFloat(actionBarShadow, View.ALPHA, show ? 1.0f : 0.0f)
                );
            } else {
                actionBarAnimation.playTogether(
                    ObjectAnimator.ofFloat(actionBar, View.ALPHA, show ? 1.0f : 0.0f),
                    ObjectAnimator.ofFloat(actionBarShadow, View.ALPHA, show ? 1.0f : 0.0f)
                );
            }
            actionBarAnimation.setDuration(320);
            actionBarAnimation.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            actionBarAnimation.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {

                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    actionBarAnimation = null;
                }
            });
            actionBarAnimation.start();
        }
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) listView.getLayoutParams();
        newOffset += layoutParams.topMargin - AndroidUtilities.statusBarHeight - dp(11);
        if (scrollOffsetY != newOffset) {
            listView.setTopGlowOffset((scrollOffsetY = newOffset) - layoutParams.topMargin - AndroidUtilities.statusBarHeight);
            containerView.invalidate();
        }

        int offset = dp(13);
        top = scrollOffsetY - backgroundPaddingTop - offset;
            top += listView.getTranslationY();
        float rad = 1.0f;

        if (top + backgroundPaddingTop < ActionBar.getCurrentActionBarHeight()) {
            float toMove = offset + dp(11 - 7);
            float moveProgress = Math.min(1.0f, (ActionBar.getCurrentActionBarHeight() - top - backgroundPaddingTop) / toMove);

            rad = 1.0f - moveProgress;
        }

        lastStatusBarRad = rad;
        boolean light = rad <= 0.5f && ColorUtils.calculateLuminance(getThemedColor(Theme.key_dialogBackground)) > 0.7f;
        if (light != wasLight) {
            AndroidUtilities.setLightStatusBar(this, wasLight = light);
        }
    }

    private float actionBarSlide;
    private final Property<ActionBar, Float> actionBarSlideProperty = new AnimationProperties.FloatProperty<ActionBar>("actionBarSlide") {
        @Override
        public void setValue(ActionBar actionBar, float value) {
            actionBarSlide = value;
            final View titleTextView = actionBar.getTitleTextView();
            final View backButton = actionBar.getBackButton();

            if (FinegramAppearanceConfig.INSTANCE.getCenterTitle()) {
                titleTextView.setTranslationX(0);
            } else {

            titleTextView.setTranslationX(dp(-52) * (1.0f - value));
            }
            backButton.setTranslationX(dp(-52) * (1.0f - value));
            if (searchItem != null && searchItem.getSearchContainer() != null) {
                searchItem.getSearchContainer().setClipChildren(false);
                searchItem.getSearchContainer().setClipToPadding(false);
                searchItem.getSearchContainer().setPadding(0, 0, dp(AndroidUtilities.isTablet() ? 74 : 66), 0);
                searchItem.getSearchContainer().setTranslationX(dp(AndroidUtilities.isTablet() ? 74 : 66) + dp(-52) * (1.0f - value));
                if (searchItem.getSearchClearButton() != null) {
                    searchItem.getSearchClearButton().setTranslationX(dp(52) * (1.0f - value));
                }
            }

            backButton.setScaleX(lerp(0.6f, 1.0f, value));
            backButton.setScaleY(lerp(0.6f, 1.0f, value));
            backButton.setAlpha(lerp(0.0f, 1.0f, value));
            containerView.invalidate();
        }

        @Override
        public Float get(ActionBar object) {
            return actionBarSlide;
        }
    };

    @Override
    public void onDismissAnimationStart() {
        super.onDismissAnimationStart();
        if (musicContainerMode) {
            stopPlaylistAnimator();
        } else {
            cancelPlaylistAnimation();
        }
    }

    @Override
    public void dismiss() {
        if (musicContainerMode && (!SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()
                || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            skipDismissAnimation();
        }
        cancelTransportGesture();
        stopCoverMotion();
        if (materialFade != null) materialFade.cancel();
        lyricsView.setTrack(null, null, false, false);
        musicSurface.clear();
        seekBarBufferSpring.cancel();
        super.dismiss();
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.fileLoadProgressChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicDidLoad);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.moreMusicDidLoad);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicIdsLoaded);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.messagePlayingSpeedChanged);
        DownloadController.getInstance(currentAccount).removeLoadingFileObserver(this);
        if (instance == this) {
            instance = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (actionBar != null && actionBar.isSearchFieldVisible()) {
            actionBar.closeSearchField();
            return;
        }
        if (blurredView.getTag() != null) {
            showAlbumCover(false, true);
            return;
        }
        if (showLyrics) {
            setLyricsVisible(false);
            return;
        }
        if (showPlaylist) {
            setPlaylistVisible(false, true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onFailedDownload(String fileName, boolean canceled) {

    }

    @Override
    public void onSuccessDownload(String fileName) {

    }

    @Override
    public void onProgressDownload(String fileName, long downloadedSize, long totalSize) {
        progressView.setProgress(Math.min(1f, downloadedSize / (float) totalSize), true);
    }

    @Override
    public void onProgressUpload(String fileName, long uploadedSize, long totalSize, boolean isEncrypted) {

    }

    @Override
    public int getObserverTag() {
        return TAG;
    }

    private int playerIconColor() {
        if (isMaterial() && palette != null) return palette.onSurfaceVariant;
        return FinegramPlayerConfig.artworkAccentAll() && playerAccent != 0 && (musicLayout != null || compactMusicLayout != null)
                ? playerAccent : getThemedColor(Theme.key_player_button);
    }

    private void applyPlayerIconColors() {
        if (isMaterial() && palette != null) {
            for (RLottieImageView button : new RLottieImageView[]{prevButton, nextButton}) {
                button.setLayerColor("Triangle 3", palette.onSecondaryContainer);
                button.setLayerColor("Triangle 4", palette.onSecondaryContainer);
                button.setLayerColor("Rectangle 4", palette.onSecondaryContainer);
            }
            optionsButton.setIconColor(palette.onSurfaceVariant);
            return;
        }
        final int color = playerIconColor();
        if (prevButton != null) {
            prevButton.setLayerColor("Triangle 3", color);
            prevButton.setLayerColor("Triangle 4", color);
            prevButton.setLayerColor("Rectangle 4", color);
        }
        if (nextButton != null) {
            nextButton.setLayerColor("Triangle 3", color);
            nextButton.setLayerColor("Triangle 4", color);
            nextButton.setLayerColor("Rectangle 4", color);
        }
        if (optionsButton != null) {
            optionsButton.setIconColor(color);
        }
        if (seekBarView != null) {
            seekBarView.setOuterColor(FinegramPlayerConfig.artworkAccentAll() && playerAccent != 0 && (musicLayout != null || compactMusicLayout != null)
                    ? playerAccent : getThemedColor(Theme.key_player_progress));
        }
    }

    public void updateRepeatButton() {
        int mode = SharedConfig.repeatMode;
        if (isMaterial() && toolShapes != null) {
            shuffleButton.setSelected(SharedConfig.shuffleMusic);
            shuffleButton.setColorFilter(new PorterDuffColorFilter(SharedConfig.shuffleMusic ? palette.onPrimaryContainer : palette.onSurfaceVariant, PorterDuff.Mode.SRC_IN));
            boolean reversed = mode == 0 && SharedConfig.playOrderReversed;
            repeatButton.setIcon(reversed ? R.drawable.player_new_order : mode == 2 ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall);
            repeatButton.setIconColor(mode != 0 || reversed ? palette.onPrimaryContainer : palette.onSurfaceVariant);
            repeatButton.setContentDescription(getString(reversed ? R.string.ReverseOrder : mode == 0 ? R.string.AccDescrRepeatOff
                    : mode == 1 ? R.string.AccDescrRepeatList : R.string.AccDescrRepeatOne));
            styleTool(0, SharedConfig.shuffleMusic);
            styleTool(1, mode != 0 || reversed);
            return;
        }
        int activeColor = musicLayout != null && playerAccent != 0 ? playerAccent : getThemedColor(Theme.key_player_buttonActive);
        if (shuffleButton != null) {
            shuffleButton.setSelected(SharedConfig.shuffleMusic);
            shuffleButton.setColorFilter(new PorterDuffColorFilter(SharedConfig.shuffleMusic ? activeColor : playerIconColor(), PorterDuff.Mode.SRC_IN));
            if (shuffleBackground != null) shuffleBackground.setFilled(SharedConfig.shuffleMusic, true);
        }
        if (musicLayout != null) {
            if (repeatBackground != null) repeatBackground.setFilled(mode != 0, true);
            repeatButton.setIcon(mode == 2 ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall);
            repeatButton.setTag(mode == 0 ? Theme.key_player_button : Theme.key_player_buttonActive);
            repeatButton.setIconColor(mode == 0 ? playerIconColor() : activeColor);
            repeatButton.setContentDescription(getString(mode == 0 ? R.string.AccDescrRepeatOff : mode == 1 ? R.string.AccDescrRepeatList : R.string.AccDescrRepeatOne));
            return;
        }
        if (mode == 0 || mode == 1) {
            if (SharedConfig.shuffleMusic) {
                if (mode == 0) {
                    repeatButton.setIcon(R.drawable.player_new_shuffle);
                } else {
                    repeatButton.setIcon(R.drawable.player_new_repeat_shuffle);
                }
            } else if (SharedConfig.playOrderReversed) {
                if (mode == 0) {
                    repeatButton.setIcon(R.drawable.player_new_order);
                } else {
                    repeatButton.setIcon(R.drawable.player_new_repeat_reverse);
                }
            } else {
                repeatButton.setIcon(R.drawable.player_new_repeatall);
            }
            if (mode == 0 && !SharedConfig.shuffleMusic && !SharedConfig.playOrderReversed) {
                repeatButton.setTag(Theme.key_player_button);
                repeatButton.setIconColor(getThemedColor(Theme.key_player_button));
                Theme.setSelectorDrawableColor(repeatButton.getBackground(), getThemedColor(Theme.key_listSelector), true);
                repeatButton.setContentDescription(LocaleController.getString(R.string.AccDescrRepeatOff));
            } else {
                repeatButton.setTag(Theme.key_player_buttonActive);
                repeatButton.setIconColor(getThemedColor(Theme.key_player_buttonActive));
                Theme.setSelectorDrawableColor(repeatButton.getBackground(), getThemedColor(Theme.key_player_buttonActive) & 0x19ffffff, true);
                if (mode == 0) {
                    if (SharedConfig.shuffleMusic) {
                        repeatButton.setContentDescription(LocaleController.getString(R.string.ShuffleList));
                    } else {
                        repeatButton.setContentDescription(LocaleController.getString(R.string.ReverseOrder));
                    }
                } else {
                    repeatButton.setContentDescription(LocaleController.getString(R.string.AccDescrRepeatList));
                }
            }
        } else if (mode == 2) {
            repeatButton.setIcon(R.drawable.player_new_repeatone);
            repeatButton.setTag(Theme.key_player_buttonActive);
            repeatButton.setIconColor(getThemedColor(Theme.key_player_buttonActive));
            Theme.setSelectorDrawableColor(repeatButton.getBackground(), getThemedColor(Theme.key_player_buttonActive) & 0x19ffffff, true);
            repeatButton.setContentDescription(LocaleController.getString(R.string.AccDescrRepeatOne));
        }
    }

    private void updateProgress(MessageObject messageObject) {
        updateProgress(messageObject, false);
    }

    private void updateProgress(MessageObject messageObject, boolean animated) {
        if (seekBarView != null) {
            int newTime;
            if ((draggingSeekBar || seekBarView.isDragging()) && (seekMessageObject == null || seekMessageObject == messageObject)) {
                newTime = (int) (messageObject.getDuration() * seekBarView.getProgress());
            } else {
                boolean updateRewinding = rewindingProgress >= 0 && rewindingState != 0;
                if (updateRewinding) {
                    seekBarView.setProgress(rewindingProgress, animated);
                } else {
                    seekBarView.setProgress(messageObject.audioProgress, animated);
                }

                float bufferedProgress;
                if (currentAudioFinishedLoading) {
                    bufferedProgress = 1.0f;
                } else {
                    long time = SystemClock.elapsedRealtime();
                    if (Math.abs(time - lastBufferedPositionCheck) >= 500) {
                        bufferedProgress = MediaController.getInstance().isStreamingCurrentAudio() ? FileLoader.getInstance(currentAccount).getBufferedProgressFromPosition(messageObject.audioProgress, currentFile) : 1.0f;
                        lastBufferedPositionCheck = time;
                    } else {
                        bufferedProgress = -1;
                    }
                }
                if (bufferedProgress != -1) {
                    seekBarBufferSpring.getSpring().setFinalPosition(bufferedProgress * 1000);
                    seekBarBufferSpring.start();
                }
                if (updateRewinding) {
                    newTime = (int) (messageObject.getDuration() * seekBarView.getProgress());
                } else {
                    newTime = (int) (messageObject.getDuration() * Math.max(0f, Math.min(1f, messageObject.audioProgress)));
                }
            }
            if (lastTime != newTime) {
                lastTime = newTime;
                timeTextView.setText(AndroidUtilities.formatShortDuration(newTime));
            }
            seekBarView.updateTimestamps(messageObject, null);
        }
    }

    private void checkIfMusicDownloaded(MessageObject messageObject) {
        File cacheFile = null;
        if (messageObject.messageOwner.attachPath != null && messageObject.messageOwner.attachPath.length() > 0) {
            cacheFile = new File(messageObject.messageOwner.attachPath);
            if (!cacheFile.exists()) {
                cacheFile = null;
            }
        }
        if (cacheFile == null) {
            cacheFile = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner);
        }
        currentFile = messageObject.getFileName();
        boolean loaded = cacheFile != null && cacheFile.exists();
        currentAudioFinishedLoading = loaded;
        boolean canStream = SharedConfig.streamMedia && (int) messageObject.getDialogId() != 0 && messageObject.isMusic();
        if (!loaded && !canStream) {
            String fileName = messageObject.getFileName();
            DownloadController.getInstance(currentAccount).addLoadingFileObserver(fileName, this);
            Float progress = ImageLoader.getInstance().getFileProgress(fileName);
            progressView.setProgress(progress != null ? progress : 0, false);
            progressView.setVisibility(View.VISIBLE);
            seekBarView.setVisibility(View.INVISIBLE);
            playButton.setEnabled(false);
        } else {
            DownloadController.getInstance(currentAccount).removeLoadingFileObserver(this);
            progressView.setVisibility(View.INVISIBLE);
            seekBarView.setVisibility(View.VISIBLE);
            playButton.setEnabled(true);
        }
    }

    private void updateTitle(boolean shutdown) {
        if (seekBarView != null) seekBarView.setWavyProgress(isPlayingMusic() && FinegramPlayerConfig.INSTANCE.getWavyProgress(), isPlayingMusic() && !MediaController.getInstance().isMessagePaused());
        MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject == null && shutdown || messageObject != null && !(messageObject.isMusic() || messageObject.isVoice())) {
            dismiss();
        } else {
            if (messageObject == null) {
                lastMessageObject = null;
                updateLyrics(null);
                return;
            }
            final boolean sameMessageObject = messageObject == lastMessageObject;
            if (!sameMessageObject) {
                cancelTransportGesture();
                lastTime = -1;
                lastBufferedPositionCheck = 0;
            }
            lastMessageObject = messageObject;
            updatePlayerNavigation();
            if (messageObject.eventId != 0 || messageObject.getId() <= -2000000000) {
                optionsButton.setVisibility(View.INVISIBLE);
            } else {
                optionsButton.setVisibility(View.VISIBLE);
            }
            final long dialogId = messageObject.getDialogId();
            final long docId = messageObject.getDocument() != null ? messageObject.getDocument().id : 0L;
            final boolean noforwards = (
                dialogId < 0 && MessagesController.getInstance(currentAccount).isPeerNoForwards(dialogId) ||
                MessagesController.getInstance(currentAccount).isPeerNoForwards(messageObject.getDialogId()) ||
                messageObject.messageOwner.noforwards
            );
            if (noforwards != this.noforwards) {
                this.noforwards = noforwards;
                containerView.requestLayout();
            }
            if (noforwards) {
                optionsButton.hideSubItem(1);
                optionsButton.hideSubItem(2);
                optionsButton.hideSubItem(5);
                optionsButton.hideSubItem(6);
                optionsButton.setAdditionalYOffset(-dp(16 + 65));
            } else {
                optionsButton.showSubItem(1);
                optionsButton.showSubItem(2);
                optionsButton.showSubItem(5);
                optionsButton.setAdditionalYOffset(-dp(157 + 40 + 70));
            }
            optionsButton.setSubItemShown(1390, isMyList() || noforwards);
            optionsButton.setSubItemShown(1391, isMyList() || noforwards);

            checkIfMusicDownloaded(messageObject);
            updateLyrics(messageObject);
            updateProgress(messageObject, !sameMessageObject);
            updateCover(messageObject, !sameMessageObject);

            if (MediaController.getInstance().isMessagePaused()) {
                playPauseDrawable.setPause(false);
                if (largePlayPause != null) largePlayPause.setPause(false);
                playButton.setContentDescription(LocaleController.getString(R.string.AccActionPlay));
            } else {
                playPauseDrawable.setPause(true);
                if (largePlayPause != null) largePlayPause.setPause(true);
                playButton.setContentDescription(LocaleController.getString(R.string.AccActionPause));
            }
            updatePlayingVisuals(true);
            String title = messageObject.getMusicTitle();
            String author = messageObject.getMusicAuthor();
            titleTextView.setText(title);
            authorTextView.setText(author);

            final MessagesController.SavedMusicIds musicIds = MessagesController.getInstance(currentAccount).getSavedMusicIds();
            saveToProfileButton.setLoading(musicIds.loading);
            setVisibleInProfile(musicIds.ids.contains(docId));

            int duration = lastDuration = (int) messageObject.getDuration();

            if (durationTextView != null) {
                durationTextView.setText(duration != 0 ? AndroidUtilities.formatShortDuration(duration) : "-:--");
            }

            if (messageObject.isMusic() || messageObject.isVoice()) {
                playbackSpeedButton.setVisibility(View.VISIBLE);
            } else {
                playbackSpeedButton.setVisibility(View.GONE);
            }

            if (!sameMessageObject) {
                if (!messageObject.isMusic() && playbackSpeedButton.isSubMenuShowing()) playbackSpeedButton.closeSubMenu();
                preloadNeighboringThumbs();
            }
        }
    }

    private void updateCover(MessageObject messageObject, boolean animated) {
        final BackupImageView imageView = animated ? coverContainer.getNextImageView() : coverContainer.getImageView();
        final AudioInfo audioInfo = MediaController.getInstance().getAudioInfo();
        if (audioInfo != null && audioInfo.getCover() != null) {
            imageView.setImageBitmap(audioInfo.getCover());
        } else {
            String artworkUrl = messageObject.getArtworkUrl(false);
            final ImageLocation thumbImageLocation = getArtworkThumbImageLocation(messageObject);
            if (!TextUtils.isEmpty(artworkUrl)) {
                imageView.setImage(ImageLocation.getForPath(artworkUrl), null, thumbImageLocation, null, null, 0, 1, messageObject);
            } else if (thumbImageLocation != null) {
                imageView.setImage(null, null, thumbImageLocation, null, null, 0, 1, messageObject);
            } else {
                imageView.setImageDrawable(null);
                musicSurface.clear();
                if (isMaterial()) updatePlayerColors();
            }
            imageView.invalidate();
        }
        if (animated) coverContainer.switchImageViews();
    }

    public static ImageLocation getArtworkThumbImageLocation(MessageObject messageObject) {
        final TLRPC.Document document = messageObject.getDocument();
        TLRPC.PhotoSize thumb = document != null ? FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 360) : null;
        if (!(thumb instanceof TLRPC.TL_photoSize) && !(thumb instanceof TLRPC.TL_photoSizeProgressive)) {
            thumb = null;
        }
        if (thumb != null) {
            return ImageLocation.getForDocument(thumb, document);
        }
        final String smallArtworkUrl = messageObject.getArtworkUrl(true);
        if (smallArtworkUrl != null) {
            return ImageLocation.getForPath(smallArtworkUrl);
        }
        return null;
    }

    private void preloadNeighboringThumbs() {
        final MediaController mediaController = MediaController.getInstance();
        final List<MessageObject> playlist = mediaController.getPlaylist();
        if (playlist.size() <= 1) {
            return;
        }

        final List<MessageObject> neighboringItems = new ArrayList<>();
        final int playingIndex = mediaController.getPlayingMessageObjectNum();

        int nextIndex = playingIndex + 1;
        int prevIndex = playingIndex - 1;
        if (nextIndex >= playlist.size()) {
            nextIndex = 0;
        }
        if (nextIndex <= -1) {
            nextIndex = playlist.size() - 1;
        }
        if (prevIndex <= -1) {
            prevIndex = playlist.size() - 1;
        }
        if (prevIndex >= playlist.size()) {
            prevIndex = 0;
        }

        neighboringItems.add(playlist.get(nextIndex));
        if (nextIndex != prevIndex) {
            neighboringItems.add(playlist.get(prevIndex));
        }

        for (int i = 0, N = neighboringItems.size(); i < N; i++) {
            final MessageObject messageObject = neighboringItems.get(i);
            final ImageLocation thumbImageLocation = getArtworkThumbImageLocation(messageObject);
            if (thumbImageLocation != null) {
                if (thumbImageLocation.path != null) {
                    ImageLoader.getInstance().preloadArtwork(thumbImageLocation.path);
                } else {
                    FileLoader.getInstance(currentAccount).loadFile(thumbImageLocation, messageObject, null, FileLoader.PRIORITY_LOW, 1);
                }
            }
        }
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {

        private Context context;
        private ArrayList<MessageObject> searchResult = new ArrayList<>();
        private String searchQuery;
        private Runnable searchRunnable;

        public ListAdapter(Context context) {
            this.context = context;
        }

        private boolean listViewIsVisible;
        public void setup() {
            listViewIsVisible = playlist.size() > 1;
            if (listViewIsVisible) {
                listView.setVisibility(View.VISIBLE);
                listView.setTranslationY(0);
            } else {
                listView.setVisibility(View.GONE);
                listView.setTranslationY(AndroidUtilities.displaySize.y);
            }
        }

        @Override
        public void notifyDataSetChanged() {
            super.notifyDataSetChanged();
            if (isPlayingMusic()) {
                listViewIsVisible = showPlaylist || searching || playlistTransition;
                listView.setVisibility(listViewIsVisible ? View.VISIBLE : View.GONE);
                playerLayout.setBackgroundColor(Color.TRANSPARENT);
                updateEmptyView();
                containerView.requestLayout();
                return;
            }
            if ((playlist.size() > 1) != listViewIsVisible) {
                listViewIsVisible = playlist.size() > 1;
                if (listViewIsVisible) {
                    listView.setVisibility(View.VISIBLE);
                    listView.setTranslationY(AndroidUtilities.displaySize.y);
                    listView.animate()
                        .translationY(0)
                        .setUpdateListener(a -> containerView.invalidate())
                        .setDuration(420)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .start();
                } else {
                    listView.animate()
                        .translationY(AndroidUtilities.displaySize.y)
                        .setUpdateListener(a -> containerView.invalidate())
                        .setDuration(420)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .withEndAction(() -> listView.setVisibility(View.GONE))
                        .start();
                }
            }
            if (playlist.size() > 1) {
                ThemeBind.backgroundColor(playerLayout, Theme.key_player_background, AudioPlayerAlert.this.resourcesProvider);
                playerShadow.setVisibility(View.VISIBLE);
                listView.setPadding(0, listView.getPaddingTop(), 0, playerViewport.getLayoutParams().height);
            } else {
                ThemeBind.backgroundColor(playerLayout, Theme.key_player_background, AudioPlayerAlert.this.resourcesProvider);
                playerShadow.setVisibility(View.VISIBLE);
                listView.setPadding(0, listView.getPaddingTop(), 0, 0);
            }
            updateEmptyView();
            containerView.requestLayout();
        }

        @Override
        public int getItemCount() {
            if (searchWas) {
                return (padWithItem ? 1 : 0) + searchResult.size();
            }
            return playlist.size() > 1 || showPlaylist || playlistTransition ? (padWithItem ? 1 : 0) + playlist.size() : 0;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            if (padWithItem && holder.getAdapterPosition() == 0)
                return false;
            return true;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == 1) {
                View paddingView = new View(context) {
                    @Override
                    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                        super.onMeasure(
                            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(isPlayingMusic() ? 0 : dp(300), MeasureSpec.EXACTLY)
                        );
                    }
                };
                paddingView.setTag(RecyclerListView.TAG_NOT_SECTION);
                return new RecyclerListView.Holder(paddingView);
            } else {
                View view = new AudioPlayerCell(context, MediaController.getInstance().currentPlaylistIsGlobalSearch() ? AudioPlayerCell.VIEW_TYPE_GLOBAL_SEARCH : AudioPlayerCell.VIEW_TYPE_DEFAULT, resourcesProvider);
                return new RecyclerListView.Holder(view);
            }
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            if (padWithItem) {
                if (position == 0) {
                    final View paddingView = holder.itemView;
                    return;
                }
                position--;
            }
            final AudioPlayerCell cell = (AudioPlayerCell) holder.itemView;
            final MessageObject messageObject;
            final boolean needDivider;
            final View.OnTouchListener onReorderTouch;
            if (searchWas) {
                messageObject = searchResult.get(position);
                needDivider = position + 1 < searchResult.size();
            } else if (savedMusicList != null ? !SharedConfig.playOrderReversed : SharedConfig.playOrderReversed) {
                messageObject = playlist.get(position);
                needDivider = position + 1 < playlist.size();
            } else {
                messageObject = playlist.get(playlist.size() - position - 1);
                needDivider = (playlist.size() - position - 2) >= 0;
            }
            if (messageObject != null) {
                messageObject.setQuery(searchQuery);
            }
            if (isMyList()) {
                onReorderTouch = (v, e) -> {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) {
                        itemTouchHelper.startDrag(listView.getChildViewHolder(cell));
                    }
                    return false;
                };
            } else {
                onReorderTouch = null;
            }
            final boolean materialCell = material && isPlayingMusic();
            if (materialCell) {
                cell.setMaterial(() -> palette);
                cell.setBackground(null);
                RecyclerView.LayoutParams params = (RecyclerView.LayoutParams) cell.getLayoutParams();
                if (params == null) params = new RecyclerView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
                params.setMargins(dp(12), 0, dp(12), dp(2));
                cell.setLayoutParams(params);
            } else {
                if (material) {
                    cell.setMaterial(null);
                    if (cell.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                        ((ViewGroup.MarginLayoutParams) cell.getLayoutParams()).setMargins(0, 0, 0, 0);
                    }
                }
            ThemeBind.backgroundColor(cell, Theme.key_dialogBackground, resourcesProvider);
            }
            cell.setMessageObject(messageObject, isMyList(), isMyList() || noforwards || messageObject.getId() <= 0 ? null : btn -> showOptions(cell, messageObject), needDivider && !materialCell, onReorderTouch);
        }

        @Override
        public int getItemViewType(int i) {
            if (padWithItem && i == 0) {
                return 1;
            }
            return 0;
        }

        public void search(final String query) {
            if (searchRunnable != null) {
                Utilities.searchQueue.cancelRunnable(searchRunnable);
                searchRunnable = null;
            }
            if (query == null) {
                searchQuery = null;
                searchResult.clear();
                notifyDataSetChanged();
            } else {
                Utilities.searchQueue.postRunnable(searchRunnable = () -> {
                    searchRunnable = null;
                    processSearch(query);
                }, 300);
            }
        }

        private void processSearch(final String query) {
            AndroidUtilities.runOnUIThread(() -> {
                final ArrayList<MessageObject> copy = new ArrayList<>(playlist);
                Utilities.searchQueue.postRunnable(() -> {
                    String search1 = query.trim().toLowerCase();
                    if (search1.length() == 0) {
                        updateSearchResults(new ArrayList<>(), query);
                        return;
                    }
                    String search2 = LocaleController.getInstance().getTranslitString(search1);
                    if (search1.equals(search2) || search2.length() == 0) {
                        search2 = null;
                    }
                    String[] search = new String[1 + (search2 != null ? 1 : 0)];
                    search[0] = search1;
                    if (search2 != null) {
                        search[1] = search2;
                    }

                    ArrayList<MessageObject> resultArray = new ArrayList<>();

                    for (int a = 0; a < copy.size(); a++) {
                        MessageObject messageObject = copy.get(a);
                        for (int b = 0; b < search.length; b++) {
                            String q = search[b];
                            String name = messageObject.getDocumentName();
                            if (name == null || name.length() == 0) {
                                continue;
                            }
                            name = name.toLowerCase();
                            if (name.contains(q)) {
                                resultArray.add(messageObject);
                                break;
                            }
                            TLRPC.Document document;
                            if (messageObject.type == MessageObject.TYPE_TEXT) {
                                document = messageObject.messageOwner.media.webpage.document;
                            } else {
                                document = messageObject.messageOwner.media.document;
                            }
                            boolean ok = false;
                            for (int c = 0; c < document.attributes.size(); c++) {
                                TLRPC.DocumentAttribute attribute = document.attributes.get(c);
                                if (attribute instanceof TLRPC.TL_documentAttributeAudio) {
                                    if (attribute.performer != null) {
                                        ok = attribute.performer.toLowerCase().contains(q);
                                    }
                                    if (!ok && attribute.title != null) {
                                        ok = attribute.title.toLowerCase().contains(q);
                                    }
                                    break;
                                }
                            }
                            if (ok) {
                                resultArray.add(messageObject);
                                break;
                            }
                        }
                    }

                    updateSearchResults(resultArray, query);
                });
            });
        }

        private void updateSearchResults(final ArrayList<MessageObject> documents, String query) {
            AndroidUtilities.runOnUIThread(() -> {
                if (!searching) {
                    return;
                }
                searchWas = true;
                searchResult = documents;
                searchQuery = query;
                notifyDataSetChanged();
                layoutManager.scrollToPosition(0);
                emptySubtitleTextView.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.NoAudioFoundPlayerInfo, query)));
            });
        }
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> themeDescriptions = new ArrayList<>();

        ThemeDescription.ThemeDescriptionDelegate delegate = this::delegateThemeColors;

        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_SUBTITLECOLOR, null, null, null, null, Theme.key_player_actionBarTitle));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_SEARCHPLACEHOLDER, null, null, null, null, Theme.key_player_time));

        themeDescriptions.add(new ThemeDescription(containerView, 0, null, null, new Drawable[]{shadowDrawable}, null, Theme.key_dialogBackground));

        themeDescriptions.add(new ThemeDescription(progressView, 0, null, null, null, null, Theme.key_player_progress));

        themeDescriptions.add(new ThemeDescription(playbackSpeedButton, ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_IMAGECOLOR, null, null, null, null, Theme.key_inappPlayerPlayPause));
        themeDescriptions.add(new ThemeDescription(playbackSpeedButton, ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_IMAGECOLOR, null, null, null, null, Theme.key_inappPlayerClose));

        themeDescriptions.add(new ThemeDescription(repeatButton, 0, null, null, null, delegate, Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(repeatButton, 0, null, null, null, delegate, Theme.key_player_buttonActive));
        themeDescriptions.add(new ThemeDescription(repeatButton, 0, null, null, null, delegate, Theme.key_actionBarDefaultSubmenuItem));
        themeDescriptions.add(new ThemeDescription(repeatButton, 0, null, null, null, delegate, Theme.key_actionBarDefaultSubmenuBackground));
        themeDescriptions.add(new ThemeDescription(optionsButton, 0, null, null, null, delegate, Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(optionsButton, 0, null, null, null, delegate, Theme.key_actionBarDefaultSubmenuItem));
        themeDescriptions.add(new ThemeDescription(optionsButton, 0, null, null, null, delegate, Theme.key_actionBarDefaultSubmenuBackground));

        themeDescriptions.add(new ThemeDescription(prevButton, 0, null, new RLottieDrawable[]{prevButton.getAnimatedDrawable()}, "Triangle 3", Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(prevButton, 0, null, new RLottieDrawable[]{prevButton.getAnimatedDrawable()}, "Triangle 4", Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(prevButton, 0, null, new RLottieDrawable[]{prevButton.getAnimatedDrawable()}, "Rectangle 4", Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(prevButton, ThemeDescription.FLAG_IMAGECOLOR | ThemeDescription.FLAG_USEBACKGROUNDDRAWABLE, null, null, null, null, Theme.key_listSelector));

        themeDescriptions.add(new ThemeDescription(playButton, ThemeDescription.FLAG_IMAGECOLOR | ThemeDescription.FLAG_USEBACKGROUNDDRAWABLE, null, null, null, null, Theme.key_listSelector));

        themeDescriptions.add(new ThemeDescription(nextButton, 0, null, new RLottieDrawable[]{nextButton.getAnimatedDrawable()}, "Triangle 3", Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(nextButton, 0, null, new RLottieDrawable[]{nextButton.getAnimatedDrawable()}, "Triangle 4", Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(nextButton, 0, null, new RLottieDrawable[]{nextButton.getAnimatedDrawable()}, "Rectangle 4", Theme.key_player_button));
        themeDescriptions.add(new ThemeDescription(nextButton, ThemeDescription.FLAG_IMAGECOLOR | ThemeDescription.FLAG_USEBACKGROUNDDRAWABLE, null, null, null, null, Theme.key_listSelector));

        themeDescriptions.add(new ThemeDescription(emptyTitleTextView, ThemeDescription.FLAG_IMAGECOLOR, null, null, null, null, Theme.key_dialogEmptyText));
        themeDescriptions.add(new ThemeDescription(emptySubtitleTextView, ThemeDescription.FLAG_IMAGECOLOR, null, null, null, null, Theme.key_dialogEmptyText));

        themeDescriptions.add(new ThemeDescription(progressView, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_emptyListPlaceholder));
        themeDescriptions.add(new ThemeDescription(progressView, ThemeDescription.FLAG_PROGRESSBAR, null, null, null, null, Theme.key_progressCircle));

        themeDescriptions.add(new ThemeDescription(titleTextView.getTextView(), ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_player_actionBarTitle));
        themeDescriptions.add(new ThemeDescription(titleTextView.getNextTextView(), ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_player_actionBarTitle));
        themeDescriptions.add(new ThemeDescription(authorTextView.getTextView(), ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_player_time));
        themeDescriptions.add(new ThemeDescription(authorTextView.getNextTextView(), ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_player_time));

        themeDescriptions.add(new ThemeDescription(containerView, 0, null, null, null, null, Theme.key_sheet_scrollUp));

        return themeDescriptions;
    }

    private void saveToProfile(MessageObject messageObject, boolean save, Runnable done, boolean triedFileRef) {
        final TLRPC.Document document = messageObject.getDocument();
        if (document == null) {
            return;
        }
        final long documentId = document.id;
        final TLMethod_account_saveMusic req = new TLMethod_account_saveMusic();
        req.unsave = !save;
        req.id = new TLGen_InputDocument_inputDocument();
        req.id.id = documentId;
        req.id.access_hash = document.access_hash;
        req.id.file_reference = document.file_reference;
        if (req.id.file_reference == null) {
            req.id.file_reference = new byte[0];
        }
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> {
            if (err != null && FileRefController.isFileRefError(err.text)) {
                if (triedFileRef || messageObject.getId() < 0) {
                    AndroidUtilities.runOnUIThread(() -> {
                        BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                            .showForError(err);
                    });
                    return;
                }
                if (messageObject.getDialogId() >= 0) {
                    final int msg_id = messageObject.getId();
                    final TLMethod_messages_getMessages fileRefReq = new TLMethod_messages_getMessages();
                    fileRefReq.id.add(MessagesController.getInputMessage(msg_id));
                    ConnectionsManager.getInstance(currentAccount).sendRequest(fileRefReq, (res1, err1) -> {
                        if (res1 instanceof TLGen_messages_Messages) {
                            final TLGen_messages_Messages r = (TLGen_messages_Messages) res1;
                            TLRPC.Message message = null;
                            for (int i = 0; i < r.messages.size(); ++i) {
                                if (r.messages.get(i).id == msg_id) {
                                    message = r.messages.get(i);
                                    break;
                                }
                            }
                            if (message != null) {
                                saveToProfile(new MessageObject(currentAccount, message, false, true), save, done, true);
                            } else {
                                AndroidUtilities.runOnUIThread(() -> {
                                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                        .createErrorBulletin(LocaleController.formatString(R.string.UnknownErrorCode, "CLIENT_MESSAGE_NOT_FOUND"))
                                        .show();
                                });
                            }
                        } else if (err1 != null) {
                            AndroidUtilities.runOnUIThread(() -> {
                                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                    .showForError(err1);
                            });
                        }
                    });
                } else {
                    final int msg_id = messageObject.getId();
                    final TLMethod_channels_getMessages fileRefReq = new TLMethod_channels_getMessages();
                    fileRefReq.channel = MessagesController.getInstance(currentAccount).getInputChannel(-messageObject.getDialogId());
                    fileRefReq.id.add(MessagesController.getInputMessage(msg_id));
                    ConnectionsManager.getInstance(currentAccount).sendRequest(fileRefReq, (res1, err1) -> {
                        if (res1 instanceof TLGen_messages_Messages) {
                            final TLGen_messages_Messages r = (TLGen_messages_Messages) res1;
                            TLRPC.Message message = null;
                            for (int i = 0; i < r.messages.size(); ++i) {
                                if (r.messages.get(i).id == msg_id) {
                                    message = r.messages.get(i);
                                    break;
                                }
                            }
                            if (message != null) {
                                saveToProfile(new MessageObject(currentAccount, message, false, true), save, done, true);
                            } else {
                                AndroidUtilities.runOnUIThread(() -> {
                                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                        .createErrorBulletin(LocaleController.formatString(R.string.UnknownErrorCode, "CLIENT_MESSAGE_NOT_FOUND"))
                                        .show();
                                });
                            }
                        } else if (err1 != null) {
                            AndroidUtilities.runOnUIThread(() -> {
                                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                    .showForError(err1);
                            });
                        }
                    });
                }
                return;
            } else if (err != null) {
                AndroidUtilities.runOnUIThread(() -> {
                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                        .showForError(err);
                });
            }

            AndroidUtilities.runOnUIThread(() -> {
                MessagesController.getInstance(currentAccount)
                    .getSavedMusicIds()
                    .update(documentId, save);
                final long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
                final TLGen_UserFull userInfo = MessagesController.getInstance(currentAccount).getUserFull(selfId);
                if (userInfo != null) {
                    if (save) {
                        userInfo.flags2 |= TLObject.FLAG_21;
                        userInfo.saved_music = document;
                    } else if (userInfo.saved_music != null && userInfo.saved_music.id == documentId) {
                        userInfo.flags2 &=~ TLObject.FLAG_21;
                        userInfo.saved_music = null;
                    }
                    MessagesStorage.getInstance(currentAccount).updateUserInfo(userInfo, true);
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.profileMusicUpdated, selfId);
                }
                if (done != null) {
                    done.run();
                }
            });
        });
    }

    private void showMenuOptions(View v) {
        final MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject == null) {
            return;
        }

        final ItemOptions o = ItemOptions.makeOptions(container, resourcesProvider, v, true);
        ItemOptions o2 = buildSaveOptions(o, messageObject);
        if (!isMyList()) {
            o.addIf(!noforwards, R.drawable.msg_stories_save, getString(R.string.AudioSaveTo), () -> o.openSwipeback(o2));
            if (!noforwards && o.getLast() != null)
                o.getLast().setRightIcon(R.drawable.msg_arrowright);
            o.addGap();
        }

        o.addIf(!noforwards, R.drawable.msg_forward, getString(R.string.Forward), () -> {
            o.dismiss();
            onSubItemClick(1);
        });
        o.addIf(!noforwards, R.drawable.msg_shareout, getString(R.string.ShareFile), () -> {
            o.dismiss();
            onSubItemClick(2);
        });
        o.addIf(messageObject.getId() > 0, R.drawable.msg_message, getString(R.string.ShowInChat), () -> {
            o.dismiss();
            onSubItemClick(4);
        });
        if (castAvailable) {
            castItem = o.add();
            castItem.setTextAndIcon(getString(R.string.VideoPlayerChromecast), R.drawable.menu_video_chromecast);
            castItem.setOnClickListener(v2 -> {
                o.dismiss();
                onSubItemClick(6);
            });
            AndroidUtilities.removeFromParent(castItemButton);
            castItem.addView(castItemButton, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            updateColors();
        }
        o.addIf(isMyList(), R.drawable.msg_delete, getString(R.string.ProfilePlaylistRemoveFromProfile), true, () -> {
            o.dismiss();
            onSubItemClick(7);
        });
        o.setTranslationY(dp(64));
        o.show();
    }

    private ItemOptions buildSaveOptions(ItemOptions o, MessageObject messageObject) {
        final MessagesController.SavedMusicIds musicIds = MessagesController.getInstance(currentAccount).getSavedMusicIds();
        final TLRPC.Document document = messageObject.getDocument();
        final long documentId = document != null ? document.id : 0;

        final ItemOptions o2 = o.makeSwipeback();
        o2.add(R.drawable.ic_ab_back, getString(R.string.Back), o::closeSwipeback);
        o2.addGap();
        o2.addIf(!musicIds.ids.contains(documentId), R.drawable.left_status_profile, getString(R.string.AudioSaveToMyProfile), () -> {
            saveToProfile(messageObject, true, () -> {
                setVisibleInProfile(true);
                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                        .createSimpleBulletin(R.raw.saved_messages, getString(R.string.AudioSaveToMyProfileSaved))
                        .show();
                o.dismiss();
            }, false);
        });
        o2.add(R.drawable.msg_saved, getString(R.string.AudioSaveToSavedMessages), () -> {
            forward(messageObject, UserConfig.getInstance(currentAccount).getClientUserId());
            o.dismiss();

            BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                    .createSimpleBulletin(R.raw.saved_messages, getString(R.string.AudioSaveToSavedMessagesSaved))
                    .show();
        });
        o2.add(R.drawable.menu_download_round, getString(R.string.AudioSaveToMusicFolder), () -> {
            saveToMusic(messageObject);
            o.dismiss();
        });
        o2.addGap();
        o2.addText(getString(R.string.AudioSaveToInfo), 12, dp(200));
        return o2;
    }

    private void showOptions(AudioPlayerCell cell, MessageObject messageObject) {
        final ItemOptions o = ItemOptions.makeOptions(container, resourcesProvider, cell, true);

        if (isMyList()) {
            o.addIf(!noforwards, R.drawable.msg_forward, getString(R.string.Forward), () -> {
                o.dismiss();
                forward(messageObject);
            });
            o.addIf(!noforwards, R.drawable.msg_shareout, getString(R.string.ShareFile), () -> {
                o.dismiss();
                share(messageObject);
            });
            o.add(R.drawable.msg_delete, getString(R.string.Delete), true, () -> {
                saveToProfile(messageObject, false, () -> {
                    savedMusicList.remove(messageObject);
                    playlist.remove(messageObject);
                    listAdapter.notifyDataSetChanged();
                    o.dismiss();

                    setVisibleInProfile(false);
                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                        .createSimpleBulletin(R.raw.ic_delete, getString(R.string.AudioSaveToMyProfileUnsaved))
                        .show();
                }, false);
            });
        } else {
            ItemOptions o2 = buildSaveOptions(o, messageObject);

            o.addIf(!noforwards, R.drawable.msg_stories_save, getString(R.string.AudioSaveTo), () -> o.openSwipeback(o2));
            if (!noforwards && o.getLast() != null)
                o.getLast().setRightIcon(R.drawable.msg_arrowright);

            o.addGap();
            o.addIf(!noforwards, R.drawable.msg_forward, getString(R.string.Forward), () -> {
                o.dismiss();
                forward(messageObject);
            });
            o.addIf(!noforwards, R.drawable.msg_share, getString(R.string.ShareFile), () -> {
                o.dismiss();
                share(messageObject);
            });
            o.addIf(messageObject.getId() > 0, R.drawable.msg_view_file, getString(R.string.ShowInChat), () -> {
                if (UserConfig.selectedAccount != currentAccount) {
                    parentActivity.switchToAccount(currentAccount, true);
                }

                Bundle args = new Bundle();
                long did = messageObject.getDialogId();
                if (DialogObject.isEncryptedDialog(did)) {
                    args.putInt("enc_id", DialogObject.getEncryptedChatId(did));
                } else if (DialogObject.isUserDialog(did)) {
                    args.putLong("user_id", did);
                } else {
                    TLGen_Chat chat = MessagesController.getInstance(currentAccount).getChat(-did);
                    if (chat != null && chat.migrated_to != null) {
                        args.putLong("migrated_to", did);
                        did = -chat.migrated_to.channel_id;
                    }
                    args.putLong("chat_id", -did);
                }
                args.putInt("message_id", messageObject.getId());
                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.closeChats);
                parentActivity.presentFragment(new ChatActivity(args), false, false);
                dismiss();
            });
        }

        o.setGravity(LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT);
        o.show();
    }

    private void setVisibleInProfile(boolean visible) {
        if (isMyList() || noforwards) {
            sleepTimerButton.setVisibility(View.GONE);
            saveToProfileButton.setVisibility(View.GONE);
            unsaveFromProfileButton.setVisibility(View.GONE);
            return;
        }
        sleepTimerButton.setVisibility(View.VISIBLE);
        saveToProfileButton.setVisibility(View.VISIBLE);
        unsaveFromProfileButton.setVisibility(View.VISIBLE);
        saveToProfileButton.animate()
            .alpha(visible ? 0.0f : 1.0f)
            .scaleX(visible ? 0.8f : 1.0f)
            .scaleY(visible ? 0.8f : 1.0f)
            .setDuration(420)
            .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
            .withEndAction(() -> {
                saveToProfileButton.setVisibility(visible ? View.GONE : View.VISIBLE);
            })
            .start();
        unsaveFromProfileButton.animate()
            .alpha(!visible ? 0.0f : 1.0f)
            .scaleX(!visible ? 0.8f : 1.0f)
            .scaleY(!visible ? 0.8f : 1.0f)
            .setDuration(420)
            .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
            .withEndAction(() -> {
                unsaveFromProfileButton.setVisibility(visible ? View.VISIBLE : View.GONE);
            })
            .start();
    }

    private void saveToMusic(MessageObject messageObject) {
        if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE) && parentActivity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            parentActivity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return;
        }
        String fileName = FileLoader.getDocumentFileName(messageObject.getDocument());
        if (TextUtils.isEmpty(fileName)) {
            fileName = messageObject.getFileName();
        }
        String path = messageObject.messageOwner.attachPath;
        if (path != null && path.length() > 0) {
            File temp = new File(path);
            if (!temp.exists()) {
                path = null;
            }
        }
        if (path == null || path.length() == 0) {
            path = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner).toString();
        }
        MediaController.saveFile(path, parentActivity, 3, fileName, messageObject.getDocument() != null ? messageObject.getDocument().mime_type : "", uri -> BulletinFactory.of((FrameLayout) containerView, resourcesProvider).createDownloadBulletin(BulletinFactory.FileType.AUDIO).show());
    }

    private void share(MessageObject messageObject) {
        try {
            File f = null;
            boolean isVideo = false;

            if (!TextUtils.isEmpty(messageObject.messageOwner.attachPath)) {
                f = new File(messageObject.messageOwner.attachPath);
                if (!f.exists()) {
                    f = null;
                }
            }
            if (f == null) {
                f = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner);
            }

            if (f.exists()) {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType(messageObject.getMimeType());
                if (Build.VERSION.SDK_INT >= 24) {
                    try {
                        intent.putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(ApplicationLoader.applicationContext, ApplicationLoader.getApplicationId() + ".provider", f));
                        intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (Exception ignore) {
                        intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
                    }
                } else {
                    intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
                }

                parentActivity.startActivityForResult(Intent.createChooser(intent, LocaleController.getString(R.string.ShareFile)), 500);
            } else {
                AlertDialog.Builder builder = new AlertDialog.Builder(parentActivity);
                builder.setTitle(LocaleController.getString(R.string.AppName));
                builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
                builder.setMessage(LocaleController.getString(R.string.PleaseDownload));
                builder.show();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @Override
    public void show() {
        if (!AndroidUtilities.isSafeToShow(getContext())) return;
        cancelSheetAnimation();
        if (playlistTransition) {
            cancelPlaylistAnimation();
            listAdapter.notifyDataSetChanged();
        }
        container.setAlpha(1f);
        container.setLayerType(View.LAYER_TYPE_NONE, null);
        super.show();
        instance = this;
    }

    private void forward(MessageObject messageObject, long dialogId) {
        if (UserConfig.selectedAccount != currentAccount) {
            parentActivity.switchToAccount(currentAccount, true);
        }
        final ArrayList<MessageObject> fmessages;
        final TLRPC.TL_document document;
        if (messageObject.getId() < 0) {
            fmessages = null;
            if (!(messageObject.getDocument() instanceof TLRPC.TL_document)) {
                return;
            }
            document = (TLRPC.TL_document) messageObject.getDocument();
        } else {
            fmessages = new ArrayList<>();
            fmessages.add(messageObject);
            document = null;
        }
        if (fmessages != null) {
            SendMessagesHelper.getInstance(currentAccount).sendMessage(fmessages, dialogId, false, false, true, 0, 0);
        } else {
            SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(document, null, messageObject.messageOwner.attachPath, dialogId, null, null, null, null, null, null, true, 0, 0, 0, savedMusicList, null, false, false));
        }
        final BaseFragment lastFragment = LaunchActivity.getLastFragment();
        if (lastFragment != null) {
            BulletinFactory.of(lastFragment)
                .createSimpleBulletin(
                    R.raw.forward,
                    dialogId == UserConfig.getInstance(currentAccount).getClientUserId() ?
                        LocaleController.getString(R.string.FwdMessageToSavedMessages) :
                    dialogId > 0 ?
                        LocaleController.formatString(R.string.FwdMessageToUser, DialogObject.getShortName(dialogId)) :
                        LocaleController.formatString(R.string.FwdMessageToGroup, DialogObject.getShortName(dialogId))
                )
                .show();
        }
    }

    private void forward(MessageObject messageObject) {
        if (UserConfig.selectedAccount != currentAccount) {
            parentActivity.switchToAccount(currentAccount, true);
        }
        Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
        args.putBoolean("canSelectTopics", true);
        DialogsActivity fragment = new DialogsActivity(args);
        final ArrayList<MessageObject> fmessages;
        final TLRPC.TL_document document;
        if (messageObject.getId() < 0) {
            fmessages = null;
            if (!(messageObject.getDocument() instanceof TLRPC.TL_document)) {
                return;
            }
            document = (TLRPC.TL_document) messageObject.getDocument();
        } else {
            fmessages = new ArrayList<>();
            fmessages.add(messageObject);
            document = null;
        }
        fragment.setDelegate((fragment1, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
            if (dids.size() > 1 || dids.get(0).dialogId == UserConfig.getInstance(currentAccount).getClientUserId() || message != null || fmessages == null) {
                for (int a = 0; a < dids.size(); a++) {
                    long did = dids.get(a).dialogId;
                    if (message != null) {
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(message.toString(), did, null, null, null, true, null, null, null, true, 0, 0, null, false));
                    }
                    if (fmessages != null) {
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(fmessages, did, false, false, true, 0, 0);
                    } else {
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(document, null, messageObject.messageOwner.attachPath, did, null, null, null, null, null, null, notify, scheduleDate, 0, 0, savedMusicList, null, false, false));
                    }
                }
                fragment1.finishFragment();
                final BaseFragment lastFragment = LaunchActivity.getLastFragment();
                if (lastFragment != null) {
                    BulletinFactory.of(lastFragment)
                        .createSimpleBulletin(
                            R.raw.forward,
                            dids.size() == 1 && dids.get(0).dialogId == UserConfig.getInstance(currentAccount).getClientUserId() ?
                                LocaleController.getString(R.string.FwdMessageToSavedMessages) :
                            dids.size() == 1 && dids.get(0).dialogId > 0 ?
                                LocaleController.formatString(R.string.FwdMessageToUser, DialogObject.getShortName(dids.get(0).dialogId)) :
                            dids.size() == 1 && dids.get(0).dialogId < 0 ?
                                LocaleController.formatString(R.string.FwdMessageToGroup, DialogObject.getShortName(dids.get(0).dialogId)) :
                            LocaleController.formatPluralStringComma("FwdMessageToManyChats", dids.size())
                        )
                        .show();
                }
            } else {
                MessagesStorage.TopicKey topicKey = dids.get(0);
                long did = topicKey.dialogId;
                Bundle args1 = new Bundle();
                args1.putBoolean("scrollToTopOnResume", true);
                if (DialogObject.isEncryptedDialog(did)) {
                    args1.putInt("enc_id", DialogObject.getEncryptedChatId(did));
                } else if (DialogObject.isUserDialog(did)) {
                    args1.putLong("user_id", did);
                } else {
                    args1.putLong("chat_id", -did);
                }
                ChatActivity chatActivity = new ChatActivity(args1);
                if (topicKey.topicId != 0) {
                    ForumUtilities.applyTopic(chatActivity, topicKey);
                }
                chatActivity.getChatsPasswordHelper().unlockDialog(parentActivity, did, () -> {
                if (parentActivity.presentFragment(chatActivity, true, false)) {
                    chatActivity.showFieldPanelForForward(true, fmessages);
                    if (topicKey.topicId != 0) {
                        fragment1.removeSelfFromStack();
                    }
                } else {
                    fragment1.finishFragment();
                }
                });
            }
            return true;
        });
        parentActivity.presentFragment(fragment);
        dismiss();
    }

    private static abstract class CoverContainer extends FrameLayout {

        private final BackupImageView[] imageViews = new BackupImageView[2];

        private int activeIndex;
        private AnimatorSet animatorSet;
        private int animationGeneration;

        public CoverContainer(@NonNull Context context) {
            super(context);
            for (int i = 0; i < 2; i++) {
                imageViews[i] = new BackupImageView(context);
                final int index = i;
                imageViews[i].getImageReceiver().setDelegate((imageReceiver, set, thumb, memCache) -> {
                    if (index == activeIndex) {
                        onImageUpdated(imageReceiver);
                    }
                });
                imageViews[i].setRoundRadius(dp(4));
                if (i == 1) {
                    imageViews[i].setVisibility(GONE);
                }
                addView(imageViews[i], LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            }
        }

        public final void switchImageViews() {
            final int generation = ++animationGeneration;
            if (animatorSet != null) {
                animatorSet.cancel();
                animatorSet = null;
            }
            activeIndex = activeIndex == 0 ? 1 : 0;

            final BackupImageView prevImageView = imageViews[activeIndex == 0 ? 1 : 0];
            final BackupImageView currImageView = imageViews[activeIndex];
            currImageView.setAlpha(0f);
            currImageView.setScaleX(.96f);
            currImageView.setScaleY(.96f);
            currImageView.setVisibility(VISIBLE);
            currImageView.bringToFront();
            prevImageView.setScaleX(1f);
            prevImageView.setScaleY(1f);
            prevImageView.setAlpha(1f);
            if (!SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()
                    || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
                currImageView.setAlpha(1f);
                currImageView.setScaleX(1f);
                currImageView.setScaleY(1f);
                prevImageView.setVisibility(GONE);
                prevImageView.setImageDrawable(null);
                onImageUpdated(currImageView.getImageReceiver());
                return;
            }
            animatorSet = new AnimatorSet();
            ValueAnimator crossfade = ValueAnimator.ofFloat(0f, 1f);
            crossfade.setDuration(200);
            crossfade.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            crossfade.addUpdateListener(a -> {
                float progress = (float) a.getAnimatedValue();
                currImageView.setAlpha(progress);
                currImageView.setScaleX(.96f + .04f * progress);
                currImageView.setScaleY(.96f + .04f * progress);
                prevImageView.setAlpha(1f - progress);
            });
            crossfade.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                    if (generation != animationGeneration) return;
                        prevImageView.setVisibility(GONE);
                        prevImageView.setImageDrawable(null);
                        prevImageView.setAlpha(1f);
                    animatorSet = null;
                    }
                });
            animatorSet.play(crossfade);

            animatorSet.start();
            onImageUpdated(currImageView.getImageReceiver());
        }

        @Override
        protected void onDetachedFromWindow() {
            animationGeneration++;
            if (animatorSet != null) {
                animatorSet.cancel();
                animatorSet = null;
            }
            for (int i = 0; i < imageViews.length; i++) {
                imageViews[i].setAlpha(1f);
                imageViews[i].setScaleX(1f);
                imageViews[i].setScaleY(1f);
                imageViews[i].setVisibility(i == activeIndex ? VISIBLE : GONE);
            }
            super.onDetachedFromWindow();
        }

        private final Path cookiePath = new Path();
        private int cookieSize;
        private boolean cookie;

        public final void setCookie(boolean cookie) {
            if (this.cookie == cookie) return;
            this.cookie = cookie;
            invalidate();
        }

        public final void setSpin(float angle, boolean keepImage) {
            setRotation(angle);
            for (BackupImageView view : imageViews) view.setRotation(keepImage ? -angle : 0f);
        }

        @Override
        public void draw(Canvas canvas) {
            if (!cookie || getWidth() <= 0) {
                super.draw(canvas);
                return;
            }
            if (cookieSize != getWidth()) {
                cookieSize = getWidth();
                com.th3nekit.finegram.badges.FGBadgeShapes.cookie(cookiePath, cookieSize);
            }
            int save = canvas.save();
            canvas.clipPath(cookiePath);
            super.draw(canvas);
            canvas.restoreToCount(save);
        }

        public final BackupImageView getImageView() {
            return imageViews[activeIndex];
        }

        public final BackupImageView getNextImageView() {
            return imageViews[activeIndex == 0 ? 1 : 0];
        }

        public final ImageReceiver getImageReceiver() {
            return getImageView().getImageReceiver();
        }

        protected abstract void onImageUpdated(ImageReceiver imageReceiver);
    }

    public abstract static class ClippingTextViewSwitcher extends FrameLayout {

        private final TextView[] textViews = new TextView[2];
        private final float[] clipProgress = new float[]{0f, 0.75f};
        private final int gradientSize = dp(24);

        private final Matrix gradientMatrix;
        private final Paint gradientPaint;
        private final Paint erasePaint;

        private int activeIndex;
        private AnimatorSet animatorSet;
        private LinearGradient gradientShader;
        private int stableOffest = -1;
        private int animationGeneration;
        private final RectF rectF = new RectF();
        private int rightPadding;

        public ClippingTextViewSwitcher(@NonNull Context context) {
            super(context);
            for (int i = 0; i < 2; i++) {
                textViews[i] = createTextView();
                if (i == 1) {
                    textViews[i].setAlpha(0f);
                    textViews[i].setVisibility(GONE);
                }
                addView(textViews[i], LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
            }
            gradientMatrix = new Matrix();
            gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            gradientPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            erasePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            gradientShader = new LinearGradient(gradientSize, 0, 0, 0, 0, 0xFF000000, Shader.TileMode.CLAMP);
            gradientPaint.setShader(gradientShader);
        }

        private boolean isCenter;

        public void setIsCenter() {
            isCenter = true;
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (isCenter) {
                for (int a = 0; a < textViews.length; a++) {
                    View v = textViews[a];
                    if (v == null) continue;
                    if (v.getMeasuredWidth() < getMeasuredWidth()) {
                        int l = (getMeasuredWidth() - v.getMeasuredWidth()) / 2;
                        v.layout(l, 0, l + v.getMeasuredWidth(), v.getMeasuredHeight());
                    }
                }
            }
        }

        @Override
        protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
            final int index = child == textViews[0] ? 0 : 1;
            final boolean result;
            boolean hasStableRect = false;

            if (isCenter) {
                stableOffest = -1;
            }

            if (stableOffest > 0) {
                for (TextView tv : textViews) {
                    if (tv instanceof MarqueeTextView && ((MarqueeTextView) tv).isNeedMarquee()) {
                        stableOffest = -1;
                        break;
                    }
                }
            }

            if (stableOffest > 0 && textViews[activeIndex].getAlpha() != 1f && textViews[activeIndex].getLayout() != null) {
                float x1 = textViews[activeIndex].getLayout().getPrimaryHorizontal(0);
                float x2 = textViews[activeIndex].getLayout().getPrimaryHorizontal(stableOffest);
                hasStableRect = true;
                if (x1 == x2) {
                    hasStableRect = false;
                } else if (x2 > x1) {
                    rectF.set(x1, 0, x2, getMeasuredHeight());
                } else {
                    rectF.set(x2, 0, x1, getMeasuredHeight());
                }

                if (hasStableRect && index == activeIndex) {
                    canvas.save();
                    canvas.clipRect(rectF);
                    textViews[0].draw(canvas);
                    canvas.restore();
                }
            }
            if (clipProgress[index] > 0f || hasStableRect) {
                final int width = Math.min(child.getWidth(), getWidth());
                final int height = Math.min(child.getHeight(), getHeight());
                final int saveCount = canvas.saveLayer(0, 0, width, height, null, Canvas.ALL_SAVE_FLAG);
                result = super.drawChild(canvas, child, drawingTime);
                final float gradientStart = width * (1f - clipProgress[index]);
                final float gradientEnd = gradientStart + gradientSize;
                gradientMatrix.setTranslate(gradientStart, 0);
                gradientShader.setLocalMatrix(gradientMatrix);
                canvas.drawRect(gradientStart, 0, gradientEnd, height, gradientPaint);
                if (width > gradientEnd) {
                    canvas.drawRect(gradientEnd, 0, width, height, erasePaint);
                }
                if (hasStableRect) {
                    canvas.drawRect(rectF, erasePaint);
                }
                canvas.restoreToCount(saveCount);
            } else {
                result = super.drawChild(canvas, child, drawingTime);
            }
            return result;
        }

        public void setText(CharSequence text) {
            setText(text, true);
        }

        public void setText(CharSequence text, boolean animated) {
            final CharSequence currentText = textViews[activeIndex].getText();

            if (TextUtils.isEmpty(currentText) || !animated || !SharedConfig.animationsEnabled()
                    || LiteMode.isPowerSaverApplied() || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
                cancelTextAnimation();
                textViews[activeIndex].setText(text);
                normalizeTextState();
                return;
            } else if (TextUtils.equals(text, currentText)) {
                return;
            }

            stableOffest = 0;
            int n = Math.min(text.length(), currentText.length());
            for (int i = 0; i < n; i++) {
                if (text.charAt(i) != currentText.charAt(i)) {
                    break;
                }
                stableOffest++;
            }
            if (stableOffest <= 3) {
                stableOffest = -1;
            }

            final int index = activeIndex == 0 ? 1 : 0;
            final int prevIndex = activeIndex;
            cancelTextAnimation();
            final int generation = animationGeneration;
            activeIndex = index;
            animatorSet = new AnimatorSet();
            animatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (generation != animationGeneration) return;
                    normalizeTextState();
                    animatorSet = null;
                }
            });

            textViews[index].setText(text);
            textViews[index].bringToFront();
            textViews[index].setVisibility(VISIBLE);

            final int duration = 300;

            final ValueAnimator collapseAnimator = ValueAnimator.ofFloat(clipProgress[prevIndex], 0.75f);
            collapseAnimator.setDuration(duration / 3 * 2);
            collapseAnimator.addUpdateListener(a -> {
                clipProgress[prevIndex] = (float) a.getAnimatedValue();
                invalidate();
            });

            final ValueAnimator expandAnimator = ValueAnimator.ofFloat(clipProgress[index], 0f);
            expandAnimator.setStartDelay(duration / 3);
            expandAnimator.setDuration(duration / 3 * 2);
            expandAnimator.addUpdateListener(a -> {
                clipProgress[index] = (float) a.getAnimatedValue();
                invalidate();
            });

            final ObjectAnimator fadeOutAnimator = ObjectAnimator.ofFloat(textViews[prevIndex], View.ALPHA, 0f);
            fadeOutAnimator.setStartDelay(duration / 4);
            fadeOutAnimator.setDuration(duration / 2);

            final ObjectAnimator fadeInAnimator = ObjectAnimator.ofFloat(textViews[index], View.ALPHA, 1f);
            fadeInAnimator.setStartDelay(duration / 4);
            fadeInAnimator.setDuration(duration / 2);

            animatorSet.playTogether(collapseAnimator, expandAnimator, fadeOutAnimator, fadeInAnimator);
            animatorSet.start();
        }

        private void cancelTextAnimation() {
            animationGeneration++;
            if (animatorSet != null) {
                animatorSet.cancel();
                animatorSet = null;
            }
        }

        private void normalizeTextState() {
            stableOffest = -1;
            for (int i = 0; i < textViews.length; i++) {
                boolean current = i == activeIndex;
                textViews[i].setAlpha(current ? 1f : 0f);
                textViews[i].setVisibility(current ? VISIBLE : GONE);
                clipProgress[i] = current ? 0f : .75f;
            }
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelTextAnimation();
            normalizeTextState();
            super.onDetachedFromWindow();
        }

        public TextView getTextView() {
            return textViews[activeIndex];
        }

        public TextView getNextTextView() {
            return textViews[activeIndex == 0 ? 1 : 0];
        }

        public int getCustomPaddingRight() {
            return rightPadding;
        }

        public void setCustomPaddingRight(int padding) {
            rightPadding = padding;
            for (TextView tv : textViews) {
                if (tv instanceof MarqueeTextView) {
                    ((MarqueeTextView) tv).setCustomPaddingRight(padding);
                }
            }
            invalidate();
        }

        protected abstract TextView createTextView();
    }

    @Override
    protected boolean isTouchOutside(float x, float y) {
        if (topBulletinContainer != null && topBulletinContainer.getChildCount() > 0) {
            View bulletinLayout = topBulletinContainer.getChildAt(0);
            if (
                    y >= topBulletinContainer.getY() + bulletinLayout.getY() &&
                            y <= topBulletinContainer.getY() + bulletinLayout.getY() + bulletinLayout.getHeight() &&
                            x >= topBulletinContainer.getX() + bulletinLayout.getX() &&
                            x <= topBulletinContainer.getX() + bulletinLayout.getX() + bulletinLayout.getWidth()
            )
                return false;
        }
        return y < containerView.getTop() + (shadowDrawable != null ? shadowDrawable.getBounds().top : 0) || x < containerView.getLeft() || x > containerView.getRight();
    }

    private ValueAnimator rightPaddingAnimator;

    private void setCustomPaddingRight(int padding, boolean animated) {
        if (rightPaddingAnimator != null) {
            rightPaddingAnimator.cancel();
            rightPaddingAnimator = null;
        }
        if (titleTextView.getCustomPaddingRight() == padding) {
            return;
        }

        if (!animated) {
            titleTextView.setCustomPaddingRight(padding);
            authorTextView.setCustomPaddingRight(padding);
            return;
        }

        rightPaddingAnimator = ValueAnimator.ofInt(titleTextView.getCustomPaddingRight(), padding);
        if (padding == 0) {
            rightPaddingAnimator.setStartDelay(200L);
            rightPaddingAnimator.setDuration(100L);
        } else {
            rightPaddingAnimator.setDuration(200L);
        }
        rightPaddingAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        rightPaddingAnimator.addUpdateListener(animation -> {
            titleTextView.setCustomPaddingRight((int) animation.getAnimatedValue());
            authorTextView.setCustomPaddingRight((int) animation.getAnimatedValue());
        });
        rightPaddingAnimator.start();
    }
    private final ButtonWithCounterView sleepTimerButton;

    private void setSleepTimer() {
        ArrayList<CharSequence> presets = new ArrayList<>();
        ArrayList<Integer> presetValues = new ArrayList<>();

        presets.add(LocaleController.formatPluralString("Minutes", 1));
        presetValues.add(1);

        presets.add(LocaleController.formatPluralString("Minutes", 5));
        presetValues.add(5);

        presets.add(LocaleController.formatPluralString("Minutes", 10));
        presetValues.add(10);

        presets.add(LocaleController.formatPluralString("Minutes", 20));
        presetValues.add(20);

        presets.add(LocaleController.formatPluralString("Minutes", 40));
        presetValues.add(40);

        presets.add(LocaleController.formatPluralString("Hours", 1));
        presetValues.add(60);

        presets.add(getString(R.string.AutoDownloadCustom));

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), getResourcesProvider());
        builder.setTitle(getString(R.string.FG_Sleep));

        builder.setItems(presets.toArray(new CharSequence[0]), (d, which) -> {
            if (which < presetValues.size()) {
                int minutes = presetValues.get(which);
                setSleepIntent(minutes * 60);
            } else {
                AlertsCreator.createTimePickerDialog(
                        getContext(),
                        getString(R.string.FG_Sleep),
                        0,
                        0,
                        12 * 60,
                        pickedMinutes -> {
                            int seconds = pickedMinutes * 60;
                            setSleepIntent(seconds);
                        }
                );
            }
        });

        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.show();
    }

    private void setSleepIntent(int seconds) {
        AlarmManager alarmManager = (AlarmManager) ApplicationLoader.applicationContext.getSystemService(Context.ALARM_SERVICE);
        Intent myIntent = new Intent(ApplicationLoader.applicationContext, SleepHelper.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                ApplicationLoader.applicationContext, 1, myIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        alarmManager.cancel(pendingIntent);

        if (seconds > 0) {
            long triggerAtMillis = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(seconds);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (!alarmManager.canScheduleExactAlarms()) {
                    AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), getResourcesProvider());
                    builder.setTopAnimation(R.raw.permission_request_apk, AlertsCreator.PERMISSIONS_REQUEST_TOP_ICON_SIZE, false, Theme.getColor(Theme.key_dialogTopBackground));
                    builder.setMessage(getString(R.string.FG_Sleep_Permission));
                    builder.setPositiveButton(getString(R.string.PermissionOpenSettings), (dialog, which) -> {
                        Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                        intent.setData(Uri.parse("package:" + ApplicationLoader.applicationContext.getPackageName()));
                        try {
                            getContext().startActivity(intent);
                        } catch (Exception x) {
                            FileLog.e(x);
                        }
                    });
                    builder.setNegativeButton(getString(R.string.Cancel), null);
                    builder.show();
                    return;
                } else {
                    alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAtMillis,
                            pendingIntent
                    );
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                );
            }

            FinegramCoreConfig.INSTANCE.setSleepTimer(true);

            String formattedTime;
            if (seconds < 3600) {
                int minutes = seconds / 60;
                formattedTime = LocaleController.formatPluralString("Minutes", minutes);
            } else {
                int hours = seconds / 3600;
                formattedTime = LocaleController.formatPluralString("Hours", hours);
            }

            BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                    .createSimpleBulletin(R.raw.done, AndroidUtilities.replaceTags(LocaleController.formatString(R.string.FG_Sleep_Timer, formattedTime)))
                    .show();
        } else {
            if (FinegramCoreConfig.INSTANCE.getSleepTimer()) {
                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                        .createSimpleBulletin(R.raw.done, getString(R.string.FG_Sleep_Disabled))
                        .show();
            }
            FinegramCoreConfig.INSTANCE.setSleepTimer(false);
        }
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        try {
            if (searchItem != null && repeatButton != null && optionsButton != null && progressView != null) {
                delegateThemeColors();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        try {
            updateThemeColorsInternal();
        } catch (Exception e) {
            FileLog.e(e);
        }
        try {
            if (lastStatusBarRad >= 0) {
                final boolean light = lastStatusBarRad <= 0.5f && ColorUtils.calculateLuminance(getThemedColor(Theme.key_dialogBackground)) > 0.7f;
                if (light != wasLight) {
                    AndroidUtilities.setLightStatusBar(this, wasLight = light);
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private int lastSheetBackgroundColor;

    private void updateThemeColorsInternal() {
        final int sheetBackground = getThemedColor(isProfilePlaylist ? Theme.key_windowBackgroundGray : Theme.key_dialogBackground);
        if (sheetBackground != lastSheetBackgroundColor) {
            lastSheetBackgroundColor = sheetBackground;
            setBackgroundColor(sheetBackground);
        }
        final int iconColor = playerIconColor();
        if (isMaterial()) {
            updatePlayerColors();
        }
        if (prevButton != null && !isMaterial()) {
            prevButton.setLayerColor("Triangle 3", iconColor);
            prevButton.setLayerColor("Triangle 4", iconColor);
            prevButton.setLayerColor("Rectangle 4", iconColor);
        }
        if (nextButton != null && !isMaterial()) {
            nextButton.setLayerColor("Triangle 3", iconColor);
            nextButton.setLayerColor("Triangle 4", iconColor);
            nextButton.setLayerColor("Rectangle 4", iconColor);
        }
        if (seekBarView != null && !isMaterial()) {
            seekBarView.setOuterColor(FinegramPlayerConfig.artworkAccentAll() && playerAccent != 0 && (musicLayout != null || compactMusicLayout != null)
                    ? playerAccent : getThemedColor(Theme.key_player_progress));
        }
        if (playbackSpeedButton != null) {
            final float currentPlaybackSpeed = MediaController.getInstance().getPlaybackSpeed(true);
            final int color = isMaterial() ? speedIconColor(currentPlaybackSpeed) : getThemedColor(!equals(currentPlaybackSpeed, 1.0f) ? Theme.key_featuredStickers_addButtonPressed : Theme.key_inappPlayerClose);
            if (speedIcon != null) {
                speedIcon.setColor(color);
            }
            Theme.setSelectorDrawableColor(playbackSpeedButton.getBackground(), color & 0x19ffffff, true);
            for (int a = 0; a < speedItems.length; a++) {
                if (speedItems[a] == null) continue;
                final int c = getThemedColor(equals(currentPlaybackSpeed, speeds[a]) ? Theme.key_featuredStickers_addButtonPressed : Theme.key_actionBarDefaultSubmenuItem);
                speedItems[a].setColors(c, c);
            }
        }
        if (castItem != null) {
            castItem.setEnabledByColor(castItemButton != null && castItemButton.isConnected(), getThemedColor(Theme.key_actionBarDefaultSubmenuItem), getThemedColor(Theme.key_actionBarDefaultSubmenuItemIcon), getThemedColor(Theme.key_featuredStickers_addButton));
            castItem.setSelectorColor(castItemButton != null && castItemButton.isConnected() ? Theme.multAlpha(getThemedColor(Theme.key_featuredStickers_addButton), .10f) : getThemedColor(Theme.key_listSelector));
        }
    }

    private boolean delegateColorsApplied;
    private int lastRepeatIconColor, lastOptionsIconColor, lastSelectorColor;

    private void delegateThemeColors() {
        updateColors();
        final int repeatColor = SharedConfig.repeatMode == 0 ? playerIconColor()
                : musicLayout != null && playerAccent != 0 ? playerAccent : getThemedColor(Theme.key_player_buttonActive);
        final int optionsColor = playerIconColor();
        final int selectorColor = getThemedColor(Theme.key_listSelector);
        if (!delegateColorsApplied || repeatColor != lastRepeatIconColor) {
            lastRepeatIconColor = repeatColor;
            repeatButton.setIconColor(repeatColor);
        }
        if (!delegateColorsApplied || optionsColor != lastOptionsIconColor) {
            lastOptionsIconColor = optionsColor;
            optionsButton.setIconColor(optionsColor);
        }
        if (!delegateColorsApplied || selectorColor != lastSelectorColor) {
            lastSelectorColor = selectorColor;
            Theme.setSelectorDrawableColor(repeatButton.getBackground(), selectorColor, true);
            Theme.setSelectorDrawableColor(optionsButton.getBackground(), selectorColor, true);
        }
        delegateColorsApplied = true;
        if (isMaterial()) updateRepeatButton();

        progressView.setProgressColor(isMaterial() && palette != null ? palette.primary : getThemedColor(Theme.key_player_progress));

        updateSubMenu();
        repeatButton.redrawPopup(getThemedColor(Theme.key_actionBarDefaultSubmenuBackground));

        optionsButton.setPopupItemsColor(getThemedColor(Theme.key_actionBarDefaultSubmenuItem), false);
        optionsButton.setPopupItemsColor(getThemedColor(Theme.key_actionBarDefaultSubmenuItem), true);
        optionsButton.redrawPopup(getThemedColor(Theme.key_actionBarDefaultSubmenuBackground));
    }

    @Override
    public void addThemeColorKeys(HashSet<Integer> keys) {
        super.addThemeColorKeys(keys);
        keys.add(Theme.key_divider);
        keys.add(Theme.key_player_background);
        keys.add(Theme.key_player_progress);
        keys.add(Theme.key_player_progressCachedBackground);
        keys.add(Theme.key_chat_inAudioProgress);
        keys.add(Theme.key_chat_inAudioSelectedProgress);
        keys.add(Theme.key_windowBackgroundWhiteGrayText2);
        keys.add(Theme.key_chat_inMediaIconSelected);
        keys.add(Theme.key_chat_inMediaIcon);
        keys.add(Theme.key_chat_inLoaderSelected);
        keys.add(Theme.key_chat_outLoader);
        keys.add(Theme.key_chat_inLoader);
    }
}
