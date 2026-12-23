/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.Components.blur3.utils;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.NinePatchDrawable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import androidx.core.math.MathUtils;

import org.telegram.messenger.ApplicationLoader;

public class NinePatchBuilder {
    public static final int TRANSPARENT_COLOR = 0x00000000;
    public static final int NO_COLOR = 0x00000001;

    public interface NinePathRenderer {
        void draw(Canvas canvas, RectF rect, float[] radii);
    }


    private NinePatchBuilder() {}

    public static NinePatchDrawable createNinePatch(
        Bitmap[] bitmapRef,
        int fillColor,
        float[] radii,
        float shadowRadiusPx,
        int shadowColor,
        float shadowDxPx,
        float shadowDyPx,
        int centralColorHint
    ) {
        return createNinePatch(bitmapRef, radii, shadowRadiusPx, shadowDxPx, shadowDyPx, centralColorHint, (canvas, rect, radii1) -> {
            final Path path = new Path();
            path.addRoundRect(rect, radii1, Path.Direction.CW);

            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fillColor);

            if (shadowRadiusPx > 0f) {
                paint.setShadowLayer(shadowRadiusPx, shadowDxPx, shadowDyPx, shadowColor);
            }

            canvas.drawPath(path, paint);

            if (shadowRadiusPx > 0f) {
                paint.clearShadowLayer();
                canvas.drawPath(path, paint);
            }
        });
    }

    public static NinePatchDrawable createNinePatch(
        Bitmap[] bitmapRef,
        float[] radii,
        float shadowRadiusPx,
        float shadowDxPx,
        float shadowDyPx,
        int centralColorHint,
        NinePathRenderer renderer
    ) {
        if (radii == null || radii.length != 8) {
            throw new IllegalArgumentException("radii must have 8 values: TLx,TLy, TRx,TRy, BRx,BRy, BLx,BLy");
        }

        final float tlRx = Math.max(0f, radii[0]);
        final float tlRy = Math.max(0f, radii[1]);
        final float trRx = Math.max(0f, radii[2]);
        final float trRy = Math.max(0f, radii[3]);
        final float brRx = Math.max(0f, radii[4]);
        final float brRy = Math.max(0f, radii[5]);
        final float blRx = Math.max(0f, radii[6]);
        final float blRy = Math.max(0f, radii[7]);

        final int blurPad = (int) Math.ceil(2.0f * shadowRadiusPx);

        final int padLeft   = blurPad + (int) Math.ceil(Math.max(0f, -shadowDxPx));
        final int padRight  = blurPad + (int) Math.ceil(Math.max(0f,  shadowDxPx));
        final int padTop    = blurPad + (int) Math.ceil(Math.max(0f, -shadowDyPx));
        final int padBottom = blurPad + (int) Math.ceil(Math.max(0f,  shadowDyPx));

        final int shadowReach = blurPad + (int) Math.ceil(Math.max(Math.abs(shadowDxPx), Math.abs(shadowDyPx)));
        final float leftCap = Math.max(tlRx, blRx) > 0 ? Math.max(tlRx, blRx) : shadowReach;
        final float rightCap = Math.max(trRx, brRx) > 0 ? Math.max(trRx, brRx) : shadowReach;
        final float topCap = Math.max(tlRy, trRy) > 0 ? Math.max(tlRy, trRy) : shadowReach;
        final float botCap = Math.max(blRy, brRy) > 0 ? Math.max(blRy, brRy) : shadowReach;

        final float reqW = Math.max(Math.max(tlRx + trRx, blRx + brRx), leftCap + rightCap);
        final float reqH = Math.max(Math.max(tlRy + blRy, trRy + brRy), topCap + botCap);

        final int contentW = (int) Math.ceil(reqW + 2f);
        final int contentH = (int) Math.ceil(reqH + 2f);

        final int bitmapW = contentW + padLeft + padRight;
        final int bitmapH = contentH + padTop + padBottom;

        final boolean hasBitmapRef = bitmapRef != null && bitmapRef.length == 1;

        Bitmap bitmap = null;
        if (hasBitmapRef && bitmapRef[0] != null) {
            final Bitmap b = bitmapRef[0];
            if (!b.isRecycled() && b.isMutable() && b.getWidth() == bitmapW && b.getHeight() == bitmapH && b.getConfig() == Bitmap.Config.ARGB_8888) {
                b.eraseColor(0);
                bitmap = b;
            }
        }
        if (bitmap == null) {
            bitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888);
        }
        if (hasBitmapRef) {
            bitmapRef[0] = bitmap;
        }

        final Canvas canvas = new Canvas(bitmap);
        final RectF rect = new RectF(
            padLeft,
            padTop,
            padLeft + contentW,
            padTop + contentH
        );
        renderer.draw(canvas, rect, new float[]{
            tlRx, tlRy,
            trRx, trRy,
            brRx, brRy,
            blRx, blRy
        });

        int v3 = padLeft + (int) Math.ceil(leftCap);
        final int x1 = MathUtils.clamp(v3, 1, bitmapW - 2);
        int v2 = bitmapW - padRight - (int) Math.ceil(rightCap);
        final int x2 = MathUtils.clamp(v2, x1 + 1, bitmapW - 1);

        int v1 = padTop + (int) Math.ceil(topCap);
        final int y1 = MathUtils.clamp(v1, 1, bitmapH - 2);
        int v = bitmapH - padBottom - (int) Math.ceil(botCap);
        final int y2 = MathUtils.clamp(v, y1 + 1, bitmapH - 1);

        final byte[] chunk = createNinePatchChunk(
                x1, x2,
                y1, y2,
                padLeft, padTop, padRight, padBottom,
                centralColorHint
        ).array();

        final Rect padding = new Rect(padLeft, padTop, padRight, padBottom);
        return new NinePatchDrawable(ApplicationLoader.applicationContext.getResources(),
            bitmap, chunk, padding, null);
    }

    public static NinePatchDrawable createNinePatch(Bitmap bitmap, Rect padding, int centerX, int centerY) {
        if (bitmap == null) {
            throw new IllegalArgumentException("bitmap == null");
        }
        if (bitmap.isRecycled()) {
            throw new IllegalArgumentException("bitmap is recycled");
        }
        if (centerX < 0 || centerX >= bitmap.getWidth() || centerY < 0 || centerY >= bitmap.getHeight()) {
            throw new IllegalArgumentException(
                    "center pixel is outside bitmap: (" + centerX + ", " + centerY + ") for "
                            + bitmap.getWidth() + "x" + bitmap.getHeight());
        }

        final int centralColor = bitmap.getPixel(centerX, centerY);
        final byte[] chunk = createNinePatchChunk(
                centerX, centerX + 1,
                centerY, centerY + 1,
                padding.left, padding.top, padding.right, padding.bottom,
                centralColor
        ).array();

        return new NinePatchDrawable(
                ApplicationLoader.applicationContext.getResources(),
                bitmap,
                chunk,
                padding,
                null
        );
    }

    public static ByteBuffer createNinePatchChunk(
            int x1, int x2,
            int y1, int y2,
            int padLeft, int padTop,
            int padRight, int padBottom,
            int centralColorHint
    ) {
        final byte xDivsCount = 2;
        final byte yDivsCount = 2;
        final byte colorsCount = 9;

        final int size = 4 + 8 + 16 + 4
                + (xDivsCount + yDivsCount + colorsCount) * 4;

        ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder());

        buffer.put((byte) 1);
        buffer.put(xDivsCount);
        buffer.put(yDivsCount);
        buffer.put(colorsCount);

        buffer.putInt(0);
        buffer.putInt(0);

        buffer.putInt(padLeft);
        buffer.putInt(padRight);
        buffer.putInt(padTop);
        buffer.putInt(padBottom);

        buffer.putInt(0);

        buffer.putInt(x1);
        buffer.putInt(x2);
        buffer.putInt(y1);
        buffer.putInt(y2);

        buffer.putInt(NO_COLOR);
        buffer.putInt(NO_COLOR);
        buffer.putInt(NO_COLOR);
        buffer.putInt(NO_COLOR);
        buffer.putInt(centralColorHint);
        buffer.putInt(NO_COLOR);
        buffer.putInt(NO_COLOR);
        buffer.putInt(NO_COLOR);
        buffer.putInt(NO_COLOR);

        return buffer;
    }
}
