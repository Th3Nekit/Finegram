package org.telegram.ui.Stories;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.broadcast.RtmpStreamPlayer;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.voip.PipEglRenderer;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.recorder.LivePlayerView;
import org.telegram.utils.pip.PipContent;
import org.telegram.utils.pip.PipCoordinator;
import org.telegram.utils.pip.PipSession;
import org.telegram.utils.pip.PipTextureView;
import org.webrtc.VideoFrame;
import org.webrtc.VideoSink;


public class LiveStoryPipContent implements PipContent {
    private static @Nullable LiveStoryPipContent instance;

    private @Nullable PipSession session;
    private @Nullable LivePlayer player;

    private @Nullable StoryViewer viewer;


    private @Nullable FrameTap tap;
    private @Nullable PipEglRenderer floatingRenderer;

    private @Nullable LiveStreamPipOutput streamOutput;
    private @Nullable LivePlayerView systemView;

    private @Nullable VideoSink primarySink;

    private @Nullable RtmpStreamPlayer.VideoOutput primaryOutput;
    private boolean primaryOutputTaken;

    private @NonNull FrameTap tap() {
        if (tap == null) {
            tap = new FrameTap();
        }
        return tap;
    }


    private void setPlayer(@Nullable LivePlayer p) {
        if (player == p) {
            return;
        }
        if (player instanceof RtmpLivePlayer) {
            ((RtmpLivePlayer) player).setOnVideoSizeChanged(null);
        }
        player = p;
        if (p instanceof RtmpLivePlayer) {
            ((RtmpLivePlayer) p).setOnVideoSizeChanged(() -> {
                if (session != null) {
                    session.invalidate();
                }
            });
        }
    }


    private void releaseStreamOutput(@Nullable SurfaceTexture texture) {
        final LiveStreamPipOutput output = streamOutput;
        streamOutput = null;
        if (output != null) {
            output.release(texture);
        } else if (texture != null) {
            texture.release();
        }
    }


    private final Runnable onUserLeaveHint = () -> {
        final StoryViewer v = viewer;
        if (v != null && isPrimaryVisible() && session != null && session.getState() == PipSession.STATE_PRIMARY
            && LaunchActivity.instance != null && org.telegram.utils.pip.PipEnvironment.canDrawOverlays(LaunchActivity.instance)) {
            v.switchToPip();
        }
    };

    private @Nullable LaunchActivity leaveHintActivity;

    private LiveStoryPipContent() {}

    private void setLeaveHintRegistered(boolean registered) {
        final LaunchActivity target = registered ? LaunchActivity.instance : null;
        if (leaveHintActivity == target) {
            return;
        }
        if (leaveHintActivity != null) {
            leaveHintActivity.removeOnUserLeaveHintListener(onUserLeaveHint);
        }
        leaveHintActivity = target;
        if (target != null) {
            target.addOnUserLeaveHintListener(onUserLeaveHint);
        }
    }

    private static LiveStoryPipContent get() {
        if (instance == null) {
            instance = new LiveStoryPipContent();
        }
        return instance;
    }


    public static void onPrimary(@NonNull StoryViewer viewer, @NonNull LivePlayer player) {
        final LiveStoryPipContent content = get();
        if (content.session != null && content.session.isAlive() && content.session.getState() != PipSession.STATE_PRIMARY) {

            if (content.player != player) {
                content.session.dismiss();
            } else {
                return;
            }
        }
        content.viewer = viewer;
        content.setPlayer(player);
        content.ensureSession();
        content.setLeaveHintRegistered(true);
        content.session.invalidate();
    }


    public static void onPrimaryGone(@NonNull StoryViewer viewer) {
        final LiveStoryPipContent content = instance;
        if (content == null || content.viewer != viewer) {
            return;
        }
        content.viewer = null;
        content.setLeaveHintRegistered(false);
        if (content.session != null && content.session.isAlive() && content.session.getState() == PipSession.STATE_PRIMARY) {
            final PipSession session = content.session;
            content.session = null;
            content.setPlayer(null);
            session.release();
        }
    }


    public static boolean keepsPlayer(@Nullable LivePlayer player) {
        final LiveStoryPipContent content = instance;
        if (player == null || content == null || content.player != player || content.session == null || !content.session.isAlive()) {
            return false;
        }


        return content.session.getState() != PipSession.STATE_PRIMARY;
    }


    public static float getPipVolume() {
        final LiveStoryPipContent content = instance;
        return content != null && content.pausedInBackground ? 0f : 1f;
    }


    public static boolean isInPip(@Nullable LivePlayer player) {
        final LiveStoryPipContent content = instance;
        return player != null && content != null && content.player == player && content.session != null
            && content.session.isAlive() && content.session.getState() != PipSession.STATE_PRIMARY;
    }


    public static boolean isFloating() {
        final LiveStoryPipContent content = instance;
        return content != null && content.session != null && content.session.isFloating();
    }


    public static @Nullable LivePlayer takePlayer(@NonNull TLRPC.InputGroupCall call) {
        final LiveStoryPipContent content = instance;
        if (content == null || content.player == null || content.session == null || !content.session.isFloating() || !content.player.equals(call)) {
            return null;
        }
        final LivePlayer player = content.player;
        content.closeFloatingForViewer();
        return player;
    }


    public static void closeFloating() {
        final LiveStoryPipContent content = instance;
        if (content != null && content.session != null && content.session.isFloating()) {
            content.session.dismiss();
        }
    }


    public static boolean openFloating(@NonNull Activity activity, @NonNull StoryViewer viewer, @NonNull LivePlayer player, @Nullable Bitmap placeholder) {
        final LiveStoryPipContent content = get();
        if (content.session != null && content.session.isAlive() && content.session.getState() != PipSession.STATE_PRIMARY) {
            if (content.player == player) {
                return true;
            }
            content.session.dismiss();
        }
        content.viewer = viewer;
        content.setPlayer(player);
        content.ensureSession();
        final PipTextureView target = content.session.startFloating(activity, placeholder, true);
        if (target == null) {
            return false;
        }
        if (player instanceof RtmpLivePlayer) {
            content.streamOutput = new LiveStreamPipOutput(target);
            ((RtmpLivePlayer) player).setVideoOutput(content.streamOutput);
        } else {
            content.floatingRenderer = new PipEglRenderer(target);
            content.tap().target = content.floatingRenderer;
            ((RtcLivePlayer) player).setDisplaySink(content.tap());
        }
        player.setVolume(1f);
        log("floating, call " + player.getCallId());
        return true;
    }


    private void ensureSession() {
        if (session == null || !session.isAlive()) {
            session = PipCoordinator.getInstance().register(this);
        }
    }

    private void closeFloatingForViewer() {
        if (session == null) {
            return;
        }
        final PipEglRenderer renderer = floatingRenderer;
        floatingRenderer = null;
        if (tap != null) {
            tap.target = null;
        }
        final LiveStreamPipOutput output = streamOutput;
        streamOutput = null;

        session.completeExpand(texture -> {
            if (renderer != null) {
                renderer.release();
            }
            if (output != null) {
                output.release(texture);
            } else if (texture != null) {
                texture.release();
            }
        });
    }


    private void setViewerHidden(boolean hidden) {
        final StoryViewer v = viewer;
        if (v != null && v.windowView != null) {
            v.windowView.setVisibility(hidden ? View.GONE : View.VISIBLE);
        }
    }


    @Override
    public int getContentWidth() {
        if (player instanceof RtmpLivePlayer) {
            final int w = ((RtmpLivePlayer) player).getVideoWidth();
            return w > 0 ? w : 9;
        }
        if (tap != null && tap.frameWidth > 0) {
            return tap.frameWidth;
        }
        final org.telegram.messenger.voip.render.TextureViewRenderer renderer = getViewerRenderer();
        return renderer != null && renderer.rotatedFrameWidth > 0 ? renderer.rotatedFrameWidth : 9;
    }

    @Override
    public int getContentHeight() {
        if (player instanceof RtmpLivePlayer) {
            final int h = ((RtmpLivePlayer) player).getVideoHeight();
            return h > 0 ? h : 16;
        }
        if (tap != null && tap.frameHeight > 0) {
            return tap.frameHeight;
        }
        final org.telegram.messenger.voip.render.TextureViewRenderer renderer = getViewerRenderer();
        return renderer != null && renderer.rotatedFrameHeight > 0 ? renderer.rotatedFrameHeight : 16;
    }


    private @Nullable org.telegram.messenger.voip.render.TextureViewRenderer getViewerRenderer() {
        final StoryViewer v = viewer;
        return v != null && v.liveView != null ? v.liveView.textureView : null;
    }


    @Override
    public boolean hasPlaybackControls() {
        return false;
    }

    @Override
    public boolean resumesWithApp() {
        return true;
    }


    private boolean pausedInBackground;

    @Override
    public boolean isPlaying() {
        return !pausedInBackground;
    }

    @Override
    public boolean isCompleted() {
        return false;
    }

    @Override
    public void play() {
        if (pausedInBackground) {
            pausedInBackground = false;
            if (player != null) {
                player.setVolume(1f);
            }
        }
    }

    @Override
    public void pause() {
        if (!pausedInBackground) {
            pausedInBackground = true;
            if (player != null) {
                player.setVolume(0f);
            }
        }
    }

    @Override
    public long getDuration() {
        return 0;
    }

    @Override
    public long getCurrentPosition() {
        return 0;
    }

    @Override
    public float getBufferedProgress() {
        return 0;
    }

    @Override
    public void seekTo(long positionMs) {}


    @Override
    public boolean needsPipOutsideApp() {
        return player != null && !player.destroyed;
    }

    @Override
    public boolean isPrimaryVisible() {
        final StoryViewer v = viewer;
        return v != null && v.isShown() && player != null && v.livePlayer == player;
    }


    @Override
    public void getPrimaryVideoRect(@NonNull Rect outScreenRect) {
        outScreenRect.setEmpty();
    }


    @Override
    public void releasePrimary(@NonNull PipTextureView target) {
        if (player == null) {
            return;
        }
        if (player instanceof RtmpLivePlayer) {
            final RtmpLivePlayer rtmp = (RtmpLivePlayer) player;
            primaryOutput = rtmp.getVideoOutput();
            primaryOutputTaken = true;
            streamOutput = new LiveStreamPipOutput(target);
            rtmp.setVideoOutput(streamOutput);
            return;
        }
        final RtcLivePlayer rtc = (RtcLivePlayer) player;
        floatingRenderer = new PipEglRenderer(target);
        tap().target = floatingRenderer;
        primarySink = rtc.getDisplaySink();
        rtc.setDisplaySink(tap());
    }

    @Override
    public void restorePrimary(@NonNull SurfaceTexture surfaceTexture) {
        if (streamOutput != null) {
            if (player instanceof RtmpLivePlayer && primaryOutputTaken) {
                ((RtmpLivePlayer) player).setVideoOutput(primaryOutput);
            }
            primaryOutput = null;
            primaryOutputTaken = false;
            releaseStreamOutput(surfaceTexture);
            return;
        }
        final PipEglRenderer renderer = floatingRenderer;
        floatingRenderer = null;
        if (tap != null) {
            tap.target = null;
        }
        if (player instanceof RtcLivePlayer && primarySink != null) {
            ((RtcLivePlayer) player).setDisplaySink(primarySink);
        }
        primarySink = null;
        if (renderer != null) {
            renderer.release();
        }
        surfaceTexture.release();
    }


    @Override
    public void onExpandRequested() {
        final LivePlayer p = player;
        if (p == null || p.destroyed) {
            if (session != null) {
                session.dismiss();
            }
            return;
        }
        if (p.currentAccount != UserConfig.selectedAccount && LaunchActivity.instance != null) {
            LaunchActivity.instance.switchToAccount(p.currentAccount, true);
        }
        final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        TL_stories.StoryItem storyItem = MessagesController.getInstance(p.currentAccount).getStoriesController().findStory(p.dialogId, p.storyId);
        if (storyItem == null) {
            storyItem = p.storyItem;
        }
        if (fragment == null || storyItem == null || fragment.getContext() == null) {
            if (session != null) {
                session.dismiss();
            }
            return;
        }

        fragment.getOrCreateStoryViewer().open(p.currentAccount, fragment.getContext(), storyItem, null);
    }

    @Override
    public void onDismissed() {
        pausedInBackground = false;
        final LivePlayer p = player;
        final StoryViewer v = viewer;
        final boolean fromViewer = systemView != null || primarySink != null || primaryOutputTaken;
        session = null;
        setPlayer(null);
        if (tap != null) {
            tap.target = null;
        }
        if (floatingRenderer != null) {
            floatingRenderer.release();
            floatingRenderer = null;
        }
        if (fromViewer && v != null) {

            setViewerHidden(false);
            if (p instanceof RtcLivePlayer && primarySink != null) {
                ((RtcLivePlayer) p).setDisplaySink(primarySink);
            }
            if (p instanceof RtmpLivePlayer && primaryOutputTaken) {
                ((RtmpLivePlayer) p).setVideoOutput(primaryOutput);
            }
            primarySink = null;
            primaryOutput = null;
            primaryOutputTaken = false;
            takeAndReleaseStreamOutput();
            viewer = null;
            v.close(false);
            return;
        }
        viewer = null;

        if (p != null && !p.destroyed && (v == null || v.livePlayer != p)) {
            if (p.outgoing || p == LivePlayer.recording) {
                p.clearDisplay();
            } else {
                p.destroy();
            }
        }
        takeAndReleaseStreamOutput();
    }


    private void takeAndReleaseStreamOutput() {
        if (streamOutput != null) {
            releaseStreamOutput(streamOutput.getView().takeSurfaceTexture());
        }
    }


    @Override
    public View createSystemView(@NonNull Context context) {

        return new LivePlayerView(context, player != null ? player.currentAccount : UserConfig.selectedAccount, false);
    }

    @Override
    public void onSystemEnter(@NonNull View view) {
        systemView = (LivePlayerView) view;
    }

    @Override
    public void onSystemEntered(@NonNull View view) {
        if (player == null || view != systemView) {
            return;
        }
        if (player instanceof RtmpLivePlayer) {
            primaryOutput = ((RtmpLivePlayer) player).getVideoOutput();
            primaryOutputTaken = true;
            systemView.attachPlayer(player);
        } else {
            final RtcLivePlayer rtc = (RtcLivePlayer) player;
            primarySink = rtc.getDisplaySink();
            tap().target = systemView.getSink();
            rtc.setDisplaySink(tap());
        }
        player.setVolume(1f);

        setViewerHidden(true);
    }

    @Override
    public void onSystemExit(@NonNull View view) {
        setViewerHidden(false);
        if (view == systemView) {
            if (tap != null) {
                tap.target = null;
            }
            if (player instanceof RtcLivePlayer && primarySink != null) {
                ((RtcLivePlayer) player).setDisplaySink(primarySink);
            }
            if (player instanceof RtmpLivePlayer && primaryOutputTaken) {
                ((RtmpLivePlayer) player).setVideoOutput(primaryOutput);
            }
            primarySink = null;
            primaryOutput = null;
            primaryOutputTaken = false;
            systemView = null;
        }
    }

    @Override
    public void releaseSystemView(@NonNull View view) {
        if (view == systemView) {
            if (tap != null) {
                tap.target = null;
            }
            systemView = null;
        }
        ((LivePlayerView) view).release();
    }

    private static void log(String message) {
        if (BuildVars.LOGS_ENABLED) {
            FileLog.d("live story pip: " + message);
        }
    }


    private final class FrameTap implements VideoSink {
        volatile @Nullable VideoSink target;
        volatile int frameWidth, frameHeight;

        private final Runnable onSizeChanged = () -> {
            if (session != null) {
                session.invalidate();
            }
        };

        @Override
        public void onFrame(VideoFrame frame) {
            final int w = frame.getRotatedWidth(), h = frame.getRotatedHeight();
            if (w != frameWidth || h != frameHeight) {
                frameWidth = w;
                frameHeight = h;
                AndroidUtilities.runOnUIThread(onSizeChanged);
            }
            final VideoSink t = target;
            if (t != null) {
                t.onFrame(frame);
            }
        }
    }
}
