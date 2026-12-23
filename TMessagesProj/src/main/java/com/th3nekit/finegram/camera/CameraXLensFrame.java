/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

                                               

package com.th3nekit.finegram.camera;


public final class CameraXLensFrame {

    public final String physicalId;

    public final float zoomRatio;

    public final long timestampNanos;

    CameraXLensFrame(String physicalId, float zoomRatio, long timestampNanos) {
        this.physicalId = physicalId;
        this.zoomRatio = zoomRatio;
        this.timestampNanos = timestampNanos;
    }
}
