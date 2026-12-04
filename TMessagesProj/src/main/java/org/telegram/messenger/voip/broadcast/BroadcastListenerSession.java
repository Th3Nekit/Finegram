package org.telegram.messenger.voip.broadcast;

import android.os.Handler;
import android.os.HandlerThread;

import org.telegram.messenger.broadcast.BroadcastController;
import org.telegram.messenger.broadcast.BroadcastNetwork;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.NativeInstance;
import org.telegram.tgnet.TLRPC;


public final class BroadcastListenerSession implements BroadcastController.Host {

    public interface Listener {

        void onRejoinRequested();
    }

    private static final String TAG = "[BroadcastListener] ";

    private final HandlerThread thread;
    private final Handler handler;
    private final BroadcastNetwork network;
    private final BroadcastController controller;
    private final NativeInstance instance;
    private final Listener listener;
    private final Object nativeLock = new Object();
    private boolean stopped;
    private final BroadcastHardwareVideo hardwareVideo;

    public BroadcastListenerSession(int currentAccount, TLRPC.InputGroupCall inputCall, int datacenterId, NativeInstance instance, Listener listener) {
        this.instance = instance;
        this.listener = listener;
        thread = new HandlerThread("BroadcastListener");
        thread.start();
        handler = new Handler(thread.getLooper());
        network = new BroadcastNetwork(currentAccount, inputCall, datacenterId, false, handler::post, null);
        controller = new BroadcastController(this, true);
        hardwareVideo = new BroadcastHardwareVideo(instance);
    }

    public void start() {
        handler.post(controller::start);
    }

    public void rejoined() {
        handler.post(controller::rejoined);
    }

    public void setNetworkClass(boolean wifi) {
        handler.post(() -> controller.setNetworkClass(wifi ? BroadcastController.NETWORK_WIFI : BroadcastController.NETWORK_CELLULAR));
    }

    public void stop() {
        synchronized (nativeLock) {
            stopped = true;
        }
        hardwareVideo.release();
        handler.post(() -> {
            controller.stop();
            thread.quitSafely();
        });
    }


    @Override
    public long nowMs() {

        return System.nanoTime() / 1_000_000L;
    }

    @Override
    public BroadcastController.Cancellable schedule(long delayMs, Runnable action) {
        final Runnable guarded = () -> {
            if (!isStopped()) {
                action.run();
            }
        };
        handler.postDelayed(guarded, Math.max(0, delayMs));
        return () -> handler.removeCallbacks(guarded);
    }

    @Override
    public void requestLiveEdge(BroadcastController.LiveEdgeCallback callback) {
        network.requestLiveEdge(callback);
    }

    @Override
    public BroadcastController.Cancellable loadPart(BroadcastController.PartRequest request, BroadcastController.PartCallback callback) {
        return network.loadPart(request, answer -> {
            if (answer.type == BroadcastController.PartAnswer.DATA && request.videoChannel == 0) {


                callback.onAnswer(withAudioInfo(answer));
            } else {
                callback.onAnswer(answer);
            }
        });
    }

    private static BroadcastController.PartAnswer withAudioInfo(BroadcastController.PartAnswer answer) {
        final String info = answer.length > 0 ? NativeInstance.probeListenerAudio(answer.data, answer.length) : null;
        if (info == null) {
            return answer.withDuration(0);
        }
        final String[] lines = info.split("\n");
        int duration = 0;
        try {
            duration = Integer.parseInt(lines[0]);
        } catch (NumberFormatException ignore) {
        }
        final java.util.HashMap<String, Integer> channels = new java.util.HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            final int separator = lines[i].lastIndexOf('=');
            if (separator > 0) {
                try {
                    channels.put(lines[i].substring(0, separator), Integer.parseInt(lines[i].substring(separator + 1)));
                } catch (NumberFormatException ignore) {
                }
            }
        }
        return answer.withAudioInfo(Math.max(duration, 0), channels);
    }


    public void setRequestedVideoChannels(java.util.List<BroadcastController.VideoChannelRequest> requests) {
        final java.util.ArrayList<BroadcastController.VideoChannelRequest> copy = new java.util.ArrayList<>(requests);
        handler.post(() -> {
            hardwareVideo.setRequests(copy);
            controller.setRequestedVideoChannels(copy);
        });
    }

    @Override
    public void setUnifiedPosition(long positionMs) {
    }

    @Override
    public void deliver(BroadcastController.Segment segment) {
        synchronized (nativeLock) {
            if (stopped) {
                return;
            }
            if (segment.length > 0 && !instance.deliverListenerAudio(segment.timestampMs, segment.data, segment.length)) {
                log("segment " + segment.timestampMs + " was not queued");
            }
            for (BroadcastController.VideoPart part : segment.videoParts) {

                if (!hardwareVideo.deliver(segment.timestampMs, part)) {
                    instance.deliverListenerVideo(segment.timestampMs, part.data, part.length);
                }
            }
        }
    }

    @Override
    public void play(long timestampMs, long hostTimeMs, int offsetMs) {
        synchronized (nativeLock) {
            if (stopped) {
                return;
            }
            instance.playListenerAudio(timestampMs, hostTimeMs * 1000L, offsetMs);
            hardwareVideo.play(timestampMs, hostTimeMs, offsetMs);
        }
    }

    @Override
    public void requestRejoin() {
        if (listener != null && !isStopped()) {
            listener.onRejoinRequested();
        }
    }

    @Override
    public void log(String message) {
        if (BuildVars.LOGS_ENABLED) {
            FileLog.d(TAG + message);
        }
    }


    private boolean isStopped() {
        synchronized (nativeLock) {
            return stopped;
        }
    }
}
