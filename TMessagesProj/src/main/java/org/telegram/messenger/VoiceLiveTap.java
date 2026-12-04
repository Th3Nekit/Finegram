

package org.telegram.messenger;

import java.nio.ByteBuffer;

public final class VoiceLiveTap {

    public static final int SOURCE_LEGACY = 1;
    public static final int SOURCE_V2 = 2;

    public interface Sink {

        void onPcm(ByteBuffer buf, int len, int sampleRate, int source);
    }

    private static volatile Sink sink;

    private VoiceLiveTap() {}

    public static void setSink(Sink s) {
        sink = s;
    }

    public static void clearSink(Sink s) {
        if (sink == s) sink = null;
    }

    public static void feed(ByteBuffer buf, int len, int sampleRate, int source) {
        final Sink s = sink;
        if (s == null || buf == null || len <= 0) return;
        try {
            s.onPcm(buf, len, sampleRate, source);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }
}
