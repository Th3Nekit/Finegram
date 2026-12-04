package org.telegram.ui.Stories;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.broadcast.RtmpStreamPlayer;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_phone;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;


public class RtmpLivePlayer extends LivePlayer {


    private static final long REJOIN_MIN_GAP_MS = 4_000;
    private static final long REJOIN_MAX_GAP_MS = 60_000;

    private static final long REJOIN_RESET_AFTER_MS = 60_000;


    private static final ArrayList<RtmpLivePlayer> active = new ArrayList<>();

    private static final ArrayList<RtmpStreamPlayer> releasing = new ArrayList<>();

    private RtmpStreamPlayer streamPlayer;

    private boolean rejoining;
    private @Nullable Runnable deferredRejoin;
    private long rejoinGapMs;
    private long nextRejoinAtMs;
    private long lastRejoinAtMs;

    private @Nullable RtmpStreamPlayer.VideoOutput videoOutput;

    private @Nullable OutputTap outputTap;
    private volatile int videoWidth, videoHeight;
    private @Nullable Runnable onVideoSizeChanged;

    RtmpLivePlayer(
        Context context,
        int currentAccount,
        TL_stories.StoryItem storyItem,
        long dialogId,
        int storyId,
        TLRPC.InputGroupCall inputCall
    ) {
        super(context, currentAccount, storyItem, dialogId, storyId, true, inputCall, false);
        active.add(this);

        final AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        am.setMode(AudioManager.MODE_NORMAL);
        am.setBluetoothScoOn(false);
    }


    @Override
    protected void init() {
        if (destroyed) return;
        final int ssrc = (Utilities.random.nextInt() & 0x7fffffff) | 1;
        joinCall(ssrc, "{\"fingerprints\": [], \"ufrag\": \"\", \"pwd\": \"\", \"ssrc\": " + ssrc + ", \"ssrc-groups\": []}");
    }

    @Override
    protected boolean isEngineFree() {
        return true;
    }

    @Override
    protected boolean canUseJoin() {
        return true;
    }

    @Override
    protected void onJoined(TLRPC.TL_dataJSON params, boolean isRtmpStream) {
        AndroidUtilities.runOnUIThread(this::onJoinAnswered);
    }

    private void onJoinAnswered() {
        if (destroyed) return;
        if (streamPlayer != null) {
            if (rejoining) {
                rejoining = false;

                streamPlayer.rejoined();
            }
            return;
        }
        rejoining = false;
        startStreamPlayer();
    }

    @Override
    protected void onJoinFailed(TLRPC.TL_error err) {
        AndroidUtilities.runOnUIThread(() -> {

            if (!destroyed && rejoining) {
                FileLog.d("[LivePlayer] rejoin failed: " + (err != null ? err.text : null));
                requestRejoin();
            }
        });
    }


    @Override
    protected void onJoinMissing() {
        requestRejoin();
    }

    @Override
    protected void onJoinConfirmed() {
        if (rejoinGapMs != 0 && SystemClock.elapsedRealtime() - lastRejoinAtMs >= REJOIN_RESET_AFTER_MS) {
            rejoinGapMs = 0;
            nextRejoinAtMs = 0;
        }
    }


    private void requestRejoin() {
        if (destroyed) return;
        rejoining = true;
        if (deferredRejoin != null || joinInFlight) return;
        final long wait = nextRejoinAtMs - SystemClock.elapsedRealtime();
        if (wait > 0) {
            FileLog.d("[LivePlayer] rejoin in " + wait + " ms");
            AndroidUtilities.runOnUIThread(deferredRejoin = () -> {
                deferredRejoin = null;
                rejoinNow();
            }, wait);
            return;
        }
        rejoinNow();
    }

    private void rejoinNow() {
        if (destroyed) return;
        final long now = SystemClock.elapsedRealtime();
        rejoinGapMs = rejoinGapMs == 0 ? REJOIN_MIN_GAP_MS : Math.min(rejoinGapMs * 2, REJOIN_MAX_GAP_MS);
        nextRejoinAtMs = now + rejoinGapMs;
        lastRejoinAtMs = now;
        init();
    }


    private void startStreamPlayer() {
        if (destroyed || streamPlayer != null) return;

        setConnected(true);
        streamPlayer = new RtmpStreamPlayer(currentAccount, inputCall, getCallStreamDatacenterId(), false, new RtmpStreamPlayer.Listener() {
            @Override
            public void onStreamChannels(ArrayList<TL_phone.TL_groupCallStreamChannel> channels) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (destroyed) return;
                    if (channels.isEmpty()) {
                        setEmptyStream(true);
                    } else {
                        setEmptyStream(false);
                        if (participant == null) {
                            participant = new TLRPC.TL_groupCallParticipant();
                            participant.peer = MessagesController.getInstance(currentAccount).getPeer(dialogId);
                            participant.video = new TLRPC.TL_groupCallParticipantVideo();
                            final TLRPC.TL_groupCallParticipantVideoSourceGroup sourceGroup = new TLRPC.TL_groupCallParticipantVideoSourceGroup();
                            sourceGroup.semantics = "SIM";
                            for (TL_phone.TL_groupCallStreamChannel channel : channels) {
                                sourceGroup.sources.add(channel.channel);
                            }
                            participant.video.source_groups.add(sourceGroup);
                            participant.video.endpoint = "unified";
                            participant.videoEndpoint = "unified";
                        }
                    }
                });
            }

            @Override
            public void onRejoinRequested() {
                AndroidUtilities.runOnUIThread(() -> {
                    if (destroyed || streamPlayer == null) return;
                    FileLog.d("[LivePlayer] stream asks to rejoin");
                    requestRejoin();
                });
            }
        });
        outputTap = videoOutput != null ? new OutputTap(this, videoOutput) : null;
        streamPlayer.setVideoOutput(outputTap, null);
        streamPlayer.setVolume(volume);
        streamPlayer.setNetworkClass(ApplicationLoader.isConnectedToWiFi());
        streamPlayer.start();
    }

    private void stopStreamPlayer() {
        if (streamPlayer == null) return;
        final RtmpStreamPlayer player = streamPlayer;
        streamPlayer = null;
        outputTap = null;
        releasing.add(player);
        player.release(() -> AndroidUtilities.runOnUIThread(() -> releasing.remove(player)));
    }

    @Override
    protected void applyVolume() {
        if (streamPlayer != null) {
            streamPlayer.setVolume(volume);
        }
    }

    @Override
    protected void onNetworkClass(boolean wifi) {
        if (streamPlayer != null) {
            streamPlayer.setNetworkClass(wifi);
        }
    }

    @Override
    protected void onDestroy() {
        if (deferredRejoin != null) {
            AndroidUtilities.cancelRunOnUIThread(deferredRejoin);
            deferredRejoin = null;
        }
        rejoining = false;
        stopStreamPlayer();
        active.remove(this);
    }


    public @Nullable RtmpStreamPlayer.VideoOutput getVideoOutput() {
        return videoOutput;
    }


    public void setVideoOutput(@Nullable RtmpStreamPlayer.VideoOutput output) {
        if (videoOutput == output) return;
        videoOutput = output;
        outputTap = output != null ? new OutputTap(this, output) : null;
        if (streamPlayer != null) {
            streamPlayer.setVideoOutput(outputTap, null);
        }
    }

    @Override
    public void clearDisplay() {
        setVideoOutput(null);
    }


    public int getVideoWidth() {
        return videoWidth;
    }

    public int getVideoHeight() {
        return videoHeight;
    }


    public void setOnVideoSizeChanged(@Nullable Runnable listener) {
        onVideoSizeChanged = listener;
    }


    public static void onOutputSurfaceChanged(@NonNull RtmpStreamPlayer.VideoOutput output, @Nullable Runnable onOldSurfaceUnused) {
        final ArrayList<RtmpStreamPlayer> livePlayers = new ArrayList<>();
        final ArrayList<OutputTap> taps = new ArrayList<>();
        for (int i = 0; i < active.size(); i++) {
            final RtmpLivePlayer p = active.get(i);
            if (p.videoOutput == output) {
                p.outputTap = new OutputTap(p, output);
            }
            if (p.streamPlayer != null) {
                livePlayers.add(p.streamPlayer);
                taps.add(p.outputTap);
            }
        }
        final ArrayList<RtmpStreamPlayer> releasedPlayers = new ArrayList<>(releasing);
        final int count = livePlayers.size() + releasedPlayers.size();
        if (count == 0) {
            if (onOldSurfaceUnused != null) {
                onOldSurfaceUnused.run();
            }
            return;
        }
        final int[] left = { count };

        final Runnable done = () -> AndroidUtilities.runOnUIThread(() -> {
            if (--left[0] == 0 && onOldSurfaceUnused != null) {
                onOldSurfaceUnused.run();
            }
        });
        for (int i = 0; i < livePlayers.size(); i++) {
            livePlayers.get(i).setVideoOutput(taps.get(i), done);
        }
        for (int i = 0; i < releasedPlayers.size(); i++) {
            releasedPlayers.get(i).release(done);
        }
    }


    private static final class OutputTap implements RtmpStreamPlayer.VideoOutput {
        private final RtmpLivePlayer owner;
        private final RtmpStreamPlayer.VideoOutput target;

        OutputTap(RtmpLivePlayer owner, RtmpStreamPlayer.VideoOutput target) {
            this.owner = owner;
            this.target = target;
        }

        @Override
        public Surface getSurface() {
            return target.getSurface();
        }

        @Override
        public boolean isWatched() {
            return target.isWatched();
        }

        @Override
        public void onVideoSizeChanged(int width, int height, int unappliedRotationDegrees) {
            final boolean turned = unappliedRotationDegrees == 90 || unappliedRotationDegrees == 270;
            final int w = turned ? height : width, h = turned ? width : height;
            if (owner.videoWidth != w || owner.videoHeight != h) {
                owner.videoWidth = w;
                owner.videoHeight = h;
                AndroidUtilities.runOnUIThread(() -> {
                    if (owner.onVideoSizeChanged != null) {
                        owner.onVideoSizeChanged.run();
                    }
                });
            }
            target.onVideoSizeChanged(width, height, unappliedRotationDegrees);
        }
    }
}
