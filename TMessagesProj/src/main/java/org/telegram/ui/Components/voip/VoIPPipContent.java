package org.telegram.ui.Components.voip;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.voip.Instance;
import org.telegram.messenger.voip.VideoCapturerDevice;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.ui.VoIPFragment;
import org.telegram.utils.pip.PipAction;
import org.telegram.utils.pip.PipContent;
import org.telegram.utils.pip.PipCoordinator;
import org.telegram.utils.pip.PipSession;
import org.telegram.utils.pip.PipTextureView;
import org.webrtc.RendererCommon;
import org.telegram.messenger.voip.render.TextureViewRenderer;

import java.util.List;


public class VoIPPipContent implements PipContent {
    private static final int PRIORITY = 10;

    private static VoIPPipContent instance;

    private PipSession session;


    public static void update() {
        final VoIPService service = VoIPService.getSharedInstance();
        final boolean hasUi = VoIPFragment.getInstance() != null || VoIPPiPView.getInstance() != null;
        if (service == null || !hasUi) {
            if (instance != null) {
                final VoIPPipContent content = instance;
                instance = null;
                content.release();
            }
            return;
        }
        if (instance == null) {
            instance = new VoIPPipContent();
        }
        instance.updateState();
    }

    private void updateState() {
        if (session == null || !session.isAlive()) {
            session = PipCoordinator.getInstance().register(this);
        }
        if (session.getState() == PipSession.STATE_SYSTEM) {
            session.invalidate();
            return;
        }
        final VoIPPiPView bubble = VoIPFragment.getInstance() == null ? VoIPPiPView.getInstance() : null;
        session.setOwnFloating(bubble != null, bubble != null && bubble.isOverlay());
        session.invalidate();
    }

    private void release() {
        if (session != null) {
            final PipSession s = session;
            session = null;
            s.release();
        }
    }

    private static @Nullable TextureViewRenderer getRemoteRenderer() {
        final VoIPFragment fragment = VoIPFragment.getInstance();
        if (fragment != null && fragment.getCallingUserVideoView() instanceof VoIPTextureView) {
            return ((VoIPTextureView) fragment.getCallingUserVideoView()).renderer;
        }
        final VoIPPiPView bubble = VoIPPiPView.getInstance();
        if (bubble != null) {
            return bubble.callingUserTextureView.renderer;
        }
        return null;
    }


    private @Nullable CallSystemPipView systemView;


    @Override
    public int getContentWidth() {
        if (!CallSystemPipView.hasRemoteVideo(VoIPService.getSharedInstance())) {
            return 1;
        }
        final TextureViewRenderer renderer = getSizeRenderer();
        return renderer != null && renderer.rotatedFrameWidth > 0 ? renderer.rotatedFrameWidth : 9;
    }

    @Override
    public int getContentHeight() {
        if (!CallSystemPipView.hasRemoteVideo(VoIPService.getSharedInstance())) {
            return 1;
        }
        final TextureViewRenderer renderer = getSizeRenderer();
        return renderer != null && renderer.rotatedFrameHeight > 0 ? renderer.rotatedFrameHeight : 16;
    }


    private @Nullable TextureViewRenderer getSizeRenderer() {
        if (systemView != null && systemView.textureView.renderer.rotatedFrameWidth > 0) {
            return systemView.textureView.renderer;
        }
        return getRemoteRenderer();
    }

    @Override
    public int getPriority() {
        return PRIORITY;
    }


    @Override
    public boolean needsPipOutsideApp() {
        final VoIPService service = VoIPService.getSharedInstance();
        return service != null && !service.isHangingUp() && service.getCallState() != VoIPService.STATE_ENDED && service.getCallState() != VoIPService.STATE_HANGING_UP;
    }

    @Override
    public boolean isPrimaryVisible() {
        final VoIPFragment fragment = VoIPFragment.getInstance();
        return fragment != null && fragment.getCallingUserVideoView().isAttachedToWindow();
    }


    @Override
    public void getPrimaryVideoRect(@NonNull Rect outScreenRect) {
        outScreenRect.setEmpty();
    }


    @Override
    public void getSystemActions(@NonNull List<PipAction> out, int maxActions) {
        CallPipActions.build(out, maxActions, false);
    }

    @Override
    public void onSystemAction(int actionId) {
        CallPipActions.perform(actionId, false);
        AndroidUtilities.runOnUIThread(VoIPPipContent::update, 300);
    }


    private long actionsKey;
    private boolean lastRemoteVideo;
    private final Runnable actionsTick = new Runnable() {
        @Override
        public void run() {
            if (systemView != null) {
                systemView.update();
            }
            final long key = CallPipActions.stateKey();
            final boolean remoteVideo = CallSystemPipView.hasRemoteVideo(VoIPService.getSharedInstance());
            if (key != actionsKey || remoteVideo != lastRemoteVideo) {
                actionsKey = key;
                lastRemoteVideo = remoteVideo;
                if (session != null) {
                    session.invalidate();
                }
            }
            AndroidUtilities.runOnUIThread(this, 500);
        }
    };


    @Override
    public View createSystemView(@NonNull Context context) {
        return new CallSystemPipView(context);
    }

    @Override
    public void onSystemEnter(@NonNull View systemView) {
        CallPipActions.onSystemEnter();
        this.systemView = (CallSystemPipView) systemView;
        this.systemView.update();
        actionsKey = CallPipActions.stateKey();
        lastRemoteVideo = CallSystemPipView.hasRemoteVideo(VoIPService.getSharedInstance());
        AndroidUtilities.cancelRunOnUIThread(actionsTick);
        AndroidUtilities.runOnUIThread(actionsTick, 500);
        fragmentInSystem = false;


        if (VoIPFragment.getInstance() == null && VoIPPiPView.getInstance() != null) {
            VoIPPiPView.getInstance().enterSystemPip(this.systemView.textureView);
        }
    }


    private boolean fragmentInSystem;

    @Override
    public void onSystemEntered(@NonNull View systemView) {
        final VoIPFragment fragment = VoIPFragment.getInstance();
        if (fragment != null && this.systemView == systemView && !fragmentInSystem) {
            fragmentInSystem = true;
            this.systemView.restartFrameWait();
            fragment.enterSystemPip(this.systemView.textureView);
        }
    }

    @Override
    public void onSystemExit(@NonNull View systemView) {
        CallPipActions.onSystemExit();
        AndroidUtilities.cancelRunOnUIThread(actionsTick);
        this.systemView = null;
        final VoIPFragment fragment = VoIPFragment.getInstance();
        if (fragment != null) {
            fragment.exitSystemPip();
        } else if (VoIPPiPView.getInstance() != null) {
            VoIPPiPView.getInstance().exitSystemPip();
        }
    }

    @Override
    public void releaseSystemView(@NonNull View systemView) {
        AndroidUtilities.cancelRunOnUIThread(actionsTick);
        if (this.systemView == systemView) {
            this.systemView = null;
        }
        ((CallSystemPipView) systemView).release();
    }

    @Override
    public void onDismissed() {

        session = null;
        if (instance == this) {
            instance = null;
        }
        final VoIPFragment fragment = VoIPFragment.getInstance();
        if (fragment != null) {
            fragment.closeWithoutPip();
        }
        VoIPPiPView.finish();
    }


    @Override
    public boolean isPlaying() {
        return true;
    }

    @Override
    public boolean isCompleted() {
        return false;
    }

    @Override
    public void play() {}

    @Override
    public void pause() {}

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
    public void releasePrimary(@NonNull PipTextureView target) {}

    @Override
    public void restorePrimary(@NonNull SurfaceTexture surfaceTexture) {
        surfaceTexture.release();
    }

    @Override
    public void onExpandRequested() {}
}
