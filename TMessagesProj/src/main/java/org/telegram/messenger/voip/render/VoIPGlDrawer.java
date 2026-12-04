package org.telegram.messenger.voip.render;


public interface VoIPGlDrawer {
    void drawOes(int oesTextureId, int originalWidth, int originalHeight, int rotatedWidth, int rotatedHeight, float[] texMatrix, int frameWidth, int frameHeight,
                 int viewportX, int viewportY, int viewportWidth, int viewportHeight, boolean blur);

    void drawRgb(int textureId, int originalWidth, int originalHeight, int rotatedWidth, int rotatedHeight, float[] texMatrix, int frameWidth, int frameHeight,
                 int viewportX, int viewportY, int viewportWidth, int viewportHeight, boolean blur);

    void drawYuv(int[] yuvTextures, int originalWidth, int originalHeight, int rotatedWidth, int rotatedHeight, float[] texMatrix, int frameWidth, int frameHeight,
                 int viewportX, int viewportY, int viewportWidth, int viewportHeight, boolean blur);

    void release();
}
