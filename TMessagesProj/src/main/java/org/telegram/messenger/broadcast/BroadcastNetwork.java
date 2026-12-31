package org.telegram.messenger.broadcast;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.concurrent.Executor;

public final class BroadcastNetwork {

    public interface StreamChannelsListener {
        void onStreamChannels(ArrayList<TLGen_GroupCallStreamChannel> channels);
    }

    private static final int AUDIO_PART_LIMIT = 128 * 1024;
    private static final int VIDEO_PART_LIMIT = 512 * 1024;

    private final int currentAccount;
    private final TLGen_InputGroupCall inputCall;
    private final int datacenterId;
    private final boolean isUnified;
    private final Executor executor;
    private final StreamChannelsListener channelsListener;

    public BroadcastNetwork(int currentAccount, TLGen_InputGroupCall inputCall, int datacenterId, boolean isUnified, Executor executor, StreamChannelsListener channelsListener) {
        this.currentAccount = currentAccount;
        this.inputCall = inputCall;
        this.datacenterId = datacenterId;
        this.isUnified = isUnified;
        this.executor = executor;
        this.channelsListener = channelsListener;
    }

    private ConnectionsManager connections() {
        return ConnectionsManager.getInstance(currentAccount);
    }

    public void requestLiveEdge(BroadcastController.LiveEdgeCallback callback) {
        if (!isUnified) {
            final long now = connections().getCurrentTimeMillis();
            executor.execute(() -> callback.onLiveEdge(now));
            return;
        }
        final TLMethod_phone_getGroupCallStreamChannels req = new TLMethod_phone_getGroupCallStreamChannels();
        req.call = inputCall;
        connections().sendRequest(req, (response, error, responseTime) -> {
            long edge;
            ArrayList<TLGen_GroupCallStreamChannel> channels = null;
            if (response instanceof TLGen_phone_GroupCallStreamChannels) {
                channels = ((TLGen_phone_GroupCallStreamChannels) response).channels;
                edge = channels.isEmpty() || channels.get(0).last_timestamp_ms <= 0 ? 0 : channels.get(0).last_timestamp_ms + BroadcastController.PART_MS;
            } else {
                edge = 0;
            }
            final long result = edge;
            final ArrayList<TLGen_GroupCallStreamChannel> resultChannels = channels;
            executor.execute(() -> {
                if (resultChannels != null && channelsListener != null) {
                    channelsListener.onStreamChannels(resultChannels);
                }
                callback.onLiveEdge(result);
            });
        }, ConnectionsManager.RequestFlagFailOnServerErrors, ConnectionsManager.ConnectionTypeDownload, datacenterId);
    }

    public BroadcastController.Cancellable loadPart(BroadcastController.PartRequest request, BroadcastController.PartCallback callback) {
        final TLMethod_upload_getFile req = new TLMethod_upload_getFile();
        final TLGen_InputFileLocation_inputGroupCallStream location = new TLGen_InputFileLocation_inputGroupCallStream();
        location.call = inputCall;
        location.time_ms = request.timestampMs;
        location.scale = 0;
        if (request.videoChannel != 0) {
            location.flags |= 1;
            location.video_channel = request.videoChannel;
            location.video_quality = request.videoQuality;
        }
        req.location = location;
        req.offset = 0;
        req.limit = request.videoChannel != 0 ? VIDEO_PART_LIMIT : AUDIO_PART_LIMIT;
        final int requestId = connections().sendRequest(req, (response, error, responseTime) -> {
            final BroadcastController.PartAnswer answer = mapAnswer(response, error, responseTime);
            executor.execute(() -> callback.onAnswer(answer));
        }, ConnectionsManager.RequestFlagFailOnServerErrors, ConnectionsManager.ConnectionTypeDownload, datacenterId);
        return () -> connections().cancelRequest(requestId, true);
    }

    static BroadcastController.PartAnswer mapAnswer(Object response, TLRPC.TL_error error, long responseTime) {
        if (response instanceof TLGen_upload_File_file) {
            final TLGen_upload_File_file file = (TLGen_upload_File_file) response;
            final int length = file.bytes != null ? file.bytes.limit() : 0;
            final byte[] data = new byte[length];
            if (length > 0) {
                file.bytes.position(0);
                file.bytes.readBytes(data, false);
            }
            return BroadcastController.PartAnswer.data(data, length, responseTime);
        }
        if (response instanceof TLGen_upload_File_fileCdnRedirect) {
            return BroadcastController.PartAnswer.notReady(responseTime);
        }
        final String text = error != null && error.text != null ? error.text : "";
        if (text.startsWith("FLOOD_WAIT") || "TIME_TOO_BIG".equals(text)) {
            return BroadcastController.PartAnswer.notReady(responseTime);
        }
        if ("GROUPCALL_JOIN_MISSING".equals(text)) {
            return BroadcastController.PartAnswer.rejoin();
        }
        return BroadcastController.PartAnswer.resync(responseTime);
    }
}
