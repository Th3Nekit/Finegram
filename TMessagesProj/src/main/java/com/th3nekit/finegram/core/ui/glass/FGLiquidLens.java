/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

public final class FGLiquidLens {
    public interface Content {
        void drawBackdrop(Canvas canvas);

        void drawSelected(Canvas canvas, RectF area, float zoom);
    }

    private static final float MAGNIFICATION = 1.15f;
    private static final float LIFT_OUTSET_DP = 8f;
    private static final float EDGE_STRETCH_DP = 2f;

    private final View host;
    private final Content content;
    private final FGLensMotion motion = new FGLensMotion();

    private final RectF rect = new RectF();
    private final Path shape = new Path();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader rimShader;
    private float rimHeight;
    private boolean rimDark;

    private Object node;
    private boolean moving;

    public FGLiquidLens(View host, Content content) {
        this.host = host;
        this.content = content;
        rimPaint.setStyle(Paint.Style.STROKE);
    }

    public FGLensMotion motion() {
        return motion;
    }

    public boolean isLifted() {
        return motion.isPlaced() && motion.getLift() > 0.001f;
    }

    public boolean isResting() {
        return motion.isPlaced() && !moving && !isLifted();
    }

    public void update(float left, float top, float right, float bottom) {
        shape.rewind();
        moving = false;
        if (!motion.isPlaced()) return;
        if (motion.advance(AnimationUtils.currentAnimationTimeMillis(), bottom - top)) {
            moving = true;
            host.postInvalidateOnAnimation();
        }
        final float outset = dpf2(LIFT_OUTSET_DP) * motion.getLift();
        final float limit = outset + dpf2(EDGE_STRETCH_DP) * motion.getLift();
        final float center = motion.getCenter() + motion.getDrift();
        final float halfWidth = (motion.getWidth() / 2f + outset) * motion.getScaleX();
        final float halfHeight = ((bottom - top) / 2f + outset) * motion.getScaleY();
        final float middle = (top + bottom) / 2f;
        float start = Math.max(center - halfWidth, left - limit);
        float end = Math.min(center + halfWidth, right + limit);
        final float narrow = Math.min(halfWidth, halfHeight) * 1.5f;
        if (end - start < narrow) {
            if (center > (left + right) / 2f) start = end - narrow;
            else end = start + narrow;
        }
        rect.set(start, middle - halfHeight, end, middle + halfHeight);
        shape.addRoundRect(rect, radius(), radius(), Path.Direction.CW);
    }

    private float radius() {
        return Math.min(rect.width(), rect.height()) / 2f;
    }

    public void drawFlat(Canvas canvas, int color) {
        if (!motion.isPlaced()) return;
        fillPaint.setColor(color);
        canvas.drawPath(shape, fillPaint);
    }

    public void draw(Canvas canvas, int restingColor, boolean dark) {
        if (!motion.isPlaced()) return;
        if (isLifted()) {
            drawLifted(canvas, restingColor, dark);
            return;
        }
        drawFlat(canvas, restingColor);
        canvas.save();
        canvas.clipPath(shape);
        content.drawSelected(canvas, rect, zoom());
        canvas.restore();
    }

    private float zoom() {
        return 1f + (MAGNIFICATION - 1f) * motion.getZoom();
    }

    public void clipOut(Canvas canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(shape);
        } else {
            canvas.clipPath(shape, android.graphics.Region.Op.DIFFERENCE);
        }
    }

    private void drawLifted(Canvas canvas, int restingColor, boolean dark) {
        final float lift = motion.getLift();

        canvas.save();
        clipOut(canvas);
        shadowPaint.setColor(Color.TRANSPARENT);
        shadowPaint.setShadowLayer(dpf2(9), 0, dpf2(2.5f), Theme.multAlpha(dark ? 0x59000000 : 0x33000000, lift));
        canvas.drawPath(shape, shadowPaint);
        canvas.restore();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canvas.isHardwareAccelerated()) {
            if (node == null) node = new LensNode();
            ((LensNode) node).draw(canvas, lift, restingColor, dark);
        } else {
            canvas.save();
            canvas.clipPath(shape);
            drawInside(canvas, lift, restingColor, dark);
            canvas.restore();
        }
        drawRim(canvas, lift, dark);
    }

    private void drawInside(Canvas canvas, float lift, int restingColor, boolean dark) {
        if (lift < 1f) canvas.saveLayerAlpha(rect.left - 1, rect.top - 1, rect.right + 1, rect.bottom + 1, (int) (255 * lift));
        content.drawBackdrop(canvas);
        if (lift < 1f) canvas.restore();
        canvas.drawColor(Theme.multAlpha(restingColor, 1f - lift));
        canvas.drawColor(Theme.multAlpha(dark ? 0x17FFFFFF : 0x4DFFFFFF, lift));
        content.drawSelected(canvas, rect, zoom());
    }

    private void drawRim(Canvas canvas, float lift, boolean dark) {
        if (rimShader == null || rimHeight != rect.height() || rimDark != dark) {
            rimHeight = rect.height();
            rimDark = dark;
            rimShader = new LinearGradient(0, 0, 0, rimHeight,
                dark ? new int[]{0x8CFFFFFF, 0x1FFFFFFF, 0x1AFFFFFF, 0x59FFFFFF} : new int[]{0xE6FFFFFF, 0x40FFFFFF, 0x1F000000, 0x2E000000},
                new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP);
        }
        final float stroke = dpf2(0.8f);
        final float inset = stroke / 2f;
        final float radius = radius() - inset;
        rimPaint.setShader(rimShader);
        rimPaint.setStrokeWidth(stroke);
        rimPaint.setAlpha((int) (255 * lift));
        canvas.save();
        canvas.translate(rect.left, rect.top);
        canvas.drawRoundRect(inset, inset, rect.width() - inset, rect.height() - inset, radius, radius, rimPaint);
        canvas.restore();
    }

    public void discard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && node != null) {
            ((LensNode) node).discard();
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private final class LensNode {
        private final RenderNode renderNode = new RenderNode("FGLens");
        private final Outline outline = new Outline();
        private Object shader;
        private boolean shaderFailed;

        void draw(Canvas canvas, float lift, int restingColor, boolean dark) {
            final int left = (int) Math.floor(rect.left);
            final int topEdge = (int) Math.floor(rect.top);
            final int width = Math.max(1, (int) Math.ceil(rect.right) - left);
            final int height = Math.max(1, (int) Math.ceil(rect.bottom) - topEdge);
            renderNode.setPosition(0, 0, width, height);
            outline.setRoundRect(0, 0, width, height, Math.min(width, height) / 2f);
            renderNode.setOutline(outline);
            renderNode.setClipToOutline(true);

            final Canvas recording = renderNode.beginRecording();
            try {
                recording.translate(-left, -topEdge);
                drawInside(recording, lift, restingColor, dark);
            } finally {
                renderNode.endRecording();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                applyRefraction(width, height, lift);
            }

            canvas.save();
            canvas.translate(left, topEdge);
            canvas.drawRenderNode(renderNode);
            canvas.restore();
        }

        @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
        private void applyRefraction(int width, int height, float lift) {
            if (!LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS)) {
                renderNode.setRenderEffect(null);
                return;
            }
            if (shaderFailed) return;
            if (shader == null) {
                try {
                    shader = new RuntimeShader(AndroidUtilities.readRes(R.raw.fg_lens_shader));
                } catch (Throwable e) {
                    FileLog.e(e);
                    shaderFailed = true;
                    renderNode.setRenderEffect(null);
                    return;
                }
            }
            final RuntimeShader lens = (RuntimeShader) shader;
            lens.setFloatUniform("half_size", width / 2f, height / 2f);
            lens.setFloatUniform("radius", Math.min(width, height) / 2f);
            lens.setFloatUniform("thickness", dpf2(11));
            lens.setFloatUniform("power", dpf2(3f) * lift);
            lens.setFloatUniform("dispersion", 0.07f);
            lens.setFloatUniform("gloss", 0.32f * lift);
            renderNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(lens, "img"));
        }

        void discard() {
            renderNode.discardDisplayList();
        }
    }
}
