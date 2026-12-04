

package org.telegram.ui.Dictation;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

import org.telegram.messenger.R;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

public class DictationControlsView extends View {

    public interface Delegate {
        void onCancel();
        void onStop();
        void onRightButton();
    }

    public static final int RIGHT_STOP = 0, RIGHT_DOTS = 1, RIGHT_SEND = 2, RIGHT_BUSY = 3;

    private final Delegate delegate;
    private View cancelAnchor, rightAnchor;
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bluePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable sendDrawable;
    private final RectF cancelRect = new RectF(), rightRect = new RectF();
    private final RectF tmp = new RectF();
    private final float[] center = new float[2];

    private boolean shown, cancelShown;
    private final AnimatedFloat shownT = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT);
    private final AnimatedFloat cancelT = new AnimatedFloat(this, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat stopT = new AnimatedFloat(this, 0, 200, CubicBezierInterpolator.EASE_BOTH);
    private final AnimatedFloat dotsT = new AnimatedFloat(this, 0, 300, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat sendT = new AnimatedFloat(this, 0, 200, CubicBezierInterpolator.EASE_BOTH);
    private final AnimatedFloat pressT = new AnimatedFloat(this, 0, 160, CubicBezierInterpolator.EASE_OUT_QUINT);
    private int rightMode = RIGHT_STOP;
    private float level, levelTarget, ring;
    private final float[] bar = new float[3];
    private int pressed = -1;
    private boolean morph;
    private float morphX, morphY;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path crossPath = new android.graphics.Path();
    private org.telegram.ui.Components.RLottieDrawable cancelBinD;
    private int binTint;


    private org.telegram.ui.Components.RLottieDrawable cancelBin() {
        if (cancelBinD == null) {
            try {
                cancelBinD = new org.telegram.ui.Components.RLottieDrawable(org.telegram.messenger.R.raw.chat_audio_record_delete_outline, dp(28), dp(28), false, null);
                cancelBinD.setAllowDecodeSingleFrame(true);
                cancelBinD.setMasterParent(this);
                cancelBinD.setCurrentFrame(0, false);
                binTint = 0;
            } catch (Throwable e) {
                return null;
            }
        }
        return cancelBinD;
    }

    private final Paint islandFill = new Paint(Paint.ANTI_ALIAS_FLAG), islandRim = new Paint(Paint.ANTI_ALIAS_FLAG),
        islandShadow = new Paint(Paint.ANTI_ALIAS_FLAG), stopIcon = new Paint(Paint.ANTI_ALIAS_FLAG), gradPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final AnimatedFloat stopIslandT = new AnimatedFloat(this, 0, 320, new CubicBezierInterpolator(.25, .1, .25, 1));
    private final AnimatedFloat stopIslandOutT = new AnimatedFloat(this, 0, 150, CubicBezierInterpolator.EASE_OUT);
    private float stopOutFromV, stopLastX, stopLastY;
    private boolean stopIsland;
    private final RectF stopRect = new RectF();
    private final RectF bubbleWin = new RectF();
    private final int[] myLoc = new int[2];
    private boolean dark;
    private int gradA, gradB;
    private android.graphics.LinearGradient grad;

    private android.graphics.RadialGradient gemSheen;
    private android.graphics.LinearGradient gemRim;
    private final Paint gemSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG),
        gemRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Matrix gemMatrix = new android.graphics.Matrix();
    private boolean gemDark;


    private void drawGem(Canvas canvas, float cx, float cy, float r, float a, long now) {
        if (!dark) {

            gradPaint.setShader(null);
            gradPaint.setColor(dayA != 0 ? dayA : 0xFF3A8EE6);
            gradPaint.setAlpha((int) (255 * a));
            canvas.drawCircle(cx, cy, r, gradPaint);
            grad = null;
            return;
        }
        if (grad == null || gemDark != dark) {
            gemDark = dark;

            final int c = dark ? DictationGlow.nightTint(0xFF2FB8FF) : 0xFF1592B8;
            grad = new android.graphics.LinearGradient(-1, 0, 1, 0, new int[]{gradB, c, gradA}, null, android.graphics.Shader.TileMode.MIRROR);
            gradPaint.setShader(grad);
            gemSheen = new android.graphics.RadialGradient(0, 0, 1, new int[]{0x2EFFFFFF, 0x1FFFFFFF, 0x0DFFFFFF, 0x00FFFFFF}, new float[]{0f, .35f, .7f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            gemSheenPaint.setShader(gemSheen);
            gemRim = new android.graphics.LinearGradient(0, -1, 0, 1, new int[]{0x40FFFFFF, 0x0AFFFFFF, 0x14FFFFFF}, new float[]{0f, .6f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            gemRimPaint.setShader(gemRim);
            gemRimPaint.setStyle(Paint.Style.STROKE);
        }


        final float u = (now % 5000L) / 5000f * 4f;
        gemMatrix.setTranslate(u, 0);
        gemMatrix.postScale(r * 2.6f, r * 2.6f);
        gemMatrix.postRotate(35f);
        gemMatrix.postTranslate(cx, cy);
        grad.setLocalMatrix(gemMatrix);
        gradPaint.setAlpha((int) (255 * a));
        canvas.drawCircle(cx, cy, r, gradPaint);


        final float drift = r * .06f * (float) Math.sin((now % 5000L) / 5000f * Math.PI * 2);
        gemMatrix.setScale(r * 1.35f, r * .62f);
        gemMatrix.postTranslate(cx + drift, cy - r * .62f);
        gemSheen.setLocalMatrix(gemMatrix);
        gemSheenPaint.setAlpha((int) (255 * a));
        canvas.drawCircle(cx, cy, r, gemSheenPaint);

        gemMatrix.setScale(r, r);
        gemMatrix.postTranslate(cx, cy);
        gemRim.setLocalMatrix(gemMatrix);
        gemRimPaint.setStrokeWidth(Math.max(1f, dpf2(.8f)));
        gemRimPaint.setAlpha((int) (255 * a));
        canvas.drawCircle(cx, cy, r - dpf2(.4f), gemRimPaint);
    }

    public interface BubbleProvider {

        boolean getBubbleRectInWindow(RectF out);

        boolean getSendRestInWindow(float[] out);
    }

    private final float[] rest = new float[5];


    private boolean circleMorph;
    private float cmX, cmY, cmR;
    private int cmColor;
    private long cmStart, cancelStart;
    private static final long CM_DURATION = 340;
    private long exitStart;
    private long paceMs, lastPaceFrame;
    private int cmLogFrames;
    private Drawable micDrawable;
    private final int[] micLoc = new int[2];


    private View findNativeMic() {
        if (!(rightAnchor instanceof android.view.ViewGroup)) return null;
        final android.view.ViewGroup g = (android.view.ViewGroup) rightAnchor;
        for (int i = 0; i < g.getChildCount(); i++) {
            final View c = g.getChildAt(i);
            if (c instanceof org.telegram.ui.Components.ChatActivityEnterViewAnimatedIconView && c.getWidth() > 0) return c;
        }
        return null;
    }

    private boolean exiting;
    private final AnimatedFloat exitT = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT);

    public void setCircleMorph(float[] circleWin, int color) {
        circleMorph = circleWin != null;
        if (circleMorph) {
            getLocationInWindow(myLoc);
            cmX = circleWin[0] - myLoc[0];
            cmY = circleWin[1] - myLoc[1];
            cmR = circleWin[2];
            cmColor = color;
            cmLogFrames = 0;
            cmStart = 0;
            if (micDrawable == null) {
                micDrawable = getResources().getDrawable(R.drawable.input_mic_pressed).mutate();
            }
            micDrawable.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        }
    }


    public void beginExit() {
        exiting = true;
        morph = false;
        exitStart = SystemClock.uptimeMillis();
        if (micDrawable == null) {
            micDrawable = getResources().getDrawable(R.drawable.input_mic_pressed).mutate();
            micDrawable.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        }
        invalidate();
    }

    private static float easeOut3(float x) {
        x = Math.max(0f, Math.min(1f, x));
        final float u = 1f - x;
        return 1f - u * u * u;
    }

    private static float easeBoth(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x < .5f ? 4f * x * x * x : 1f - (float) Math.pow(-2f * x + 2f, 3) / 2f;
    }

    private final AnimatedFloat gradOutT = new AnimatedFloat(this, 0, 420, CubicBezierInterpolator.EASE_BOTH);


    private final AnimatedFloat busyT = new AnimatedFloat(this, 0, 260, CubicBezierInterpolator.EASE_OUT);
    private final Paint spinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF spinRect = new RectF();


    private long spinStart;
    private final android.graphics.Matrix glintMatrix = new android.graphics.Matrix();

    private final android.util.SparseArray<android.graphics.SweepGradient> glintShaders = new android.util.SparseArray<>();


    private void drawGlint(Canvas canvas, float cx, float cy, float rr, float centerDeg, int color, float alpha) {
        if (alpha <= .01f) return;
        final int c = (color & 0xF8F8F8) | 0xFF000000;
        android.graphics.SweepGradient glintShader = glintShaders.get(c);
        if (glintShader == null) {
            final int t = c & 0x00FFFFFF;

            glintShader = new android.graphics.SweepGradient(0, 0, new int[]{t, c, t, t}, new float[]{0f, 70f / 360f, 140f / 360f, 1f});
            if (glintShaders.size() > 256) glintShaders.clear();
            glintShaders.put(c, glintShader);
        }
        glintMatrix.setRotate(centerDeg - 70f);
        glintMatrix.postTranslate(cx, cy);
        glintShader.setLocalMatrix(glintMatrix);
        rimPaint.setShader(glintShader);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeCap(Paint.Cap.BUTT);
        rimPaint.setStrokeWidth(Math.max(1f, dpf2(1.1f)));
        rimPaint.setColor(0xFFFFFFFF);
        rimPaint.setAlpha((int) (255 * Math.min(1f, alpha)));
        tmp.set(cx - rr, cy - rr, cx + rr, cy + rr);
        canvas.drawArc(tmp, centerDeg - 70f, 140f, false, rimPaint);
        rimPaint.setShader(null);
    }
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public interface BorderColorSource {

        int colorAtWindow(float x, float y);
    }

    private BorderColorSource borderColorSource;


    private int lightBorderTone(int c) {
        return dark ? androidx.core.graphics.ColorUtils.blendARGB(c, 0xFFFFFFFF, .40f) : androidx.core.graphics.ColorUtils.blendARGB(dayIconBase, androidx.core.graphics.ColorUtils.blendARGB(c, dayRim, .5f), DictationGlowConfig.get(DictationGlowConfig.ICON_TINT));
    }


    private int crossTone(int c) {
        if (dark) return lightBorderTone(c);
        final float k = DictationGlowConfig.get(DictationGlowConfig.ICON_TINT) * Math.max(0f, Math.min(1f, reflectK));
        if (k <= .004f) return dayIconRaw;
        return androidx.core.graphics.ColorUtils.blendARGB(dayIconRaw, androidx.core.graphics.ColorUtils.blendARGB(c, dayRim, .5f) | 0xFF000000, k);
    }

    public void setBorderColorSource(BorderColorSource s) {
        borderColorSource = s;
    }
    private org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable stopGlass;
    private final android.graphics.Path stopClip = new android.graphics.Path();
    private Paint stopMask;

    public float reflectBoost;

    public float reflectK;

    public void setStopGlass(org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable g) {
        stopGlass = g;
        if (g != null) {
            g.setRadius(0);
            g.setShadowAlpha(0f);
        }
    }

    private static float smooth01(float x) {
        return x * x * (3f - 2f * x);
    }

    public void showBusy() {
        spinStart = SystemClock.uptimeMillis();
        setVisibility(VISIBLE);
        shown = true;
        cancelShown = false;
        morph = false;
        circleMorph = false;
        exiting = false;
        stopIsland = false;
        handOffGradient = false;
        shownT.force(1);
        cancelT.force(0);
        stopT.force(0);
        dotsT.force(0);
        sendT.force(1);
        busyT.force(0);
        busyOutStart = 0;
        gradOutT.force(1);
        rightMode = RIGHT_BUSY;
        invalidate();
    }


    public void endBusy(long delayMs, long durationMs) {
        if (rightMode != RIGHT_BUSY) return;
        busyOutStart = SystemClock.uptimeMillis() + delayMs;
        busyOutDuration = Math.max(1, durationMs);
        invalidate();
    }

    private long busyOutStart, busyOutDuration;


    private float busyOut(long now) {
        if (busyOutStart == 0) return -1f;
        final float k = Math.max(0f, Math.min(1f, (now - busyOutStart) / (float) busyOutDuration));
        if (k >= 1f) {
            busyOutStart = 0;
            rightMode = RIGHT_SEND;
            handOffGradient = true;
            gradOutT.force(1);
            busyT.force(0);
            sendT.force(1);
            return 1f;
        }
        return CubicBezierInterpolator.EASE_BOTH.getInterpolation(k);
    }

    public void hideInstantly() {
        shown = false;
        cancelShown = false;
        shownT.force(0);
        cancelT.force(0);
        setVisibility(GONE);
    }

    public void setSendIconColor(int color) {
        sendDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
    }

    private BubbleProvider bubbleProvider;

    public void setBubbleProvider(BubbleProvider p) {
        bubbleProvider = p;
    }


    public void setStopIsland(boolean shown) {
        if (stopIsland == shown) return;
        stopIsland = shown;
        if (shown) {
            stopIslandT.force(0);
            stopIslandOutT.force(0);
        } else {

            stopOutFromV = stopIslandT.get();
            stopIslandT.force(stopOutFromV);
        }
        invalidate();
    }


    private int dayA = 0xFF0E9AA2, dayB = 0xFF1C7AD2, dayRim = 0xFF1C7AD2, dayIconBase = 0xFF8A8F94, dayIconRaw = 0x991B2227;

    public void setDayIconBase(int c) {
        dayIconBase = c | 0xFF000000;
        dayIconRaw = c;
    }


    public void setDayColors(int a, int b, int rim) {
        dayA = a;
        dayB = b;
        dayRim = rim;
        if (!dark) {
            gradA = a;
            gradB = b;
            grad = null;
            invalidate();
        }
    }

    public void setPalette(boolean dark, int icon) {
        this.dark = dark;
        gradA = dark ? DictationGlow.nightTint(0xFF2F7BFF) : dayA;
        gradB = dark ? DictationGlow.nightTint(0xFF8E5BFF) : dayB;
        grad = null;
        islandFill.setColor(dark ? 0x66303640 : 0xA6FFFFFF);
        islandRim.setStyle(Paint.Style.STROKE);
        islandRim.setStrokeWidth(dpf2(.66f));
        islandRim.setColor(dark ? 0x26FFFFFF : 0x1A000000);
        islandShadow.setColor(0x01000000);
        islandShadow.setShadowLayer(dpf2(1), 0, dpf2(1 / 3f), dark ? 0x66000000 : 0x33000000);
        stopIcon.setColor(icon);
        invalidate();
    }


    public void setMorphFrom(float[] dot, int color) {
        morph = dot != null;
        if (morph) {
            morphX = dot[0] - getLeft();
            morphY = dot[1] - getTop();
            dotPaint.setColor(color);
        }
    }

    public DictationControlsView(Context context, Delegate delegate) {
        super(context);
        this.delegate = delegate;
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeWidth(dpf2(2f));
        whitePaint.setColor(0xFFFFFFFF);
        sendDrawable = context.getResources().getDrawable(R.drawable.send_plane_24).mutate();
        sendDrawable.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
    }

    public void setAnchors(View cancel, View right) {
        cancelAnchor = cancel;
        rightAnchor = right;
    }

    public void setColors(int icon, int blue) {
        iconPaint.setColor(icon);
        bluePaint.setColor(blue);
        ringPaint.setColor(blue);
        invalidate();
    }


    private boolean tickPosted;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            tickPosted = false;
            if (!isAttachedToWindow() || getVisibility() != VISIBLE) return;
            invalidate();
            tickPosted = true;
            postOnAnimation(this);
        }
    };

    private void startTick() {
        if (tickPosted || !isAttachedToWindow()) return;
        tickPosted = true;
        postOnAnimation(tick);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) startTick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(tick);
        tickPosted = false;
    }

    @Override
    protected void onVisibilityChanged(@androidx.annotation.NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && getVisibility() == VISIBLE) startTick();
    }


    public void setShown(boolean shown) {
        if (this.shown == shown && cancelShown == shown) return;
        this.shown = shown;
        cancelShown = shown;
        if (shown) {
            setVisibility(VISIBLE);
            startTick();
            cancelT.force(0);
            exiting = false;
            handOffGradient = false;
            exitT.force(0);
            cancelStart = 0;
            shownT.force(circleMorph ? 1 : 0);
            rightMode = RIGHT_STOP;
            stopT.force(1);
            dotsT.force(0);
            sendT.force(0);
        }
        invalidate();
    }


    public void setCancelShown(boolean s) {
        cancelShown = s;
        if (!s) morph = false;
        invalidate();
    }

    public int getRightMode() {
        return rightMode;
    }


    private boolean handOffGradient;

    public void setHandOff(boolean h) {
        handOffGradient = h;
        invalidate();
    }

    public void setRightMode(int mode) {
        if (rightMode == mode) return;
        rightMode = mode;
        invalidate();
    }

    public void setLevel(float level) {
        levelTarget = level;
    }


    private boolean centerOf(View anchor, float[] out) {
        if (anchor == null || anchor.getWidth() == 0) return false;
        float x = anchor.getWidth() / 2f, y = anchor.getHeight() / 2f;
        View v = anchor;
        final ViewParent myParent = getParent();
        while (v != null && v != myParent) {
            x += v.getLeft() + v.getTranslationX();
            y += v.getTop() + v.getTranslationY();
            final ViewParent p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        if (v == null) return false;
        out[0] = x - getLeft();
        out[1] = y - getTop();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float t = shownT.set(shown);
        if (t <= 0f && !shown) {
            setVisibility(GONE);
            return;
        }
        level += (levelTarget - level) * 0.2f;
        final long now = SystemClock.uptimeMillis();
        final float press = pressT.set(pressed >= 0);


        final long now0 = SystemClock.uptimeMillis();


        if (lastPaceFrame == 0) lastPaceFrame = now0;
        paceMs += Math.min(20, now0 - lastPaceFrame);
        lastPaceFrame = now0;
        if (cmStart == 0) cmStart = paceMs + 1;
        if (cancelStart == 0) cancelStart = paceMs + 1;
        if (cancelShown && !exiting) {

            cancelT.force(easeBoth((paceMs - cancelStart) / 170f));
        }
        final float ctRaw = exiting ? cancelT.get() * (1f - exitT.set(true)) : cancelT.set(cancelShown);
        final float ct = ctRaw * (morph && cancelShown ? 1f : t);
        if ((ct > 0f || morph && cancelShown) && centerOf(cancelAnchor, center)) {
            float cx = center[0], cy = center[1];
            cancelRect.set(cx - dp(22), cy - dp(22), cx + dp(22), cy + dp(22));
            float rot = 0f, s;
            final float exitE = exiting ? exitT.get() : 0f;
            if (exiting) {


                cx = center[0];
                cy = center[1];
                rot = 30f * exitE;
                s = lerp(1f, .6f, exitE);
            } else if (morph && cancelShown) {


                cx = lerp(morphX, cx, ct);
                cy = lerp(morphY, cy, ct);
                final float dotA = 1f - Math.min(1f, ct / 0.55f);
                if (dotA > 0f) {
                    dotPaint.setAlpha((int) (255 * dotA));
                    canvas.drawCircle(cx, cy, dpf2(5) * lerp(1f, 0.35f, Math.min(1f, ct / 0.55f)), dotPaint);
                }
                rot = -90f * (1f - ct);
                s = lerp(0.35f, 1f, ct);
            } else {
                s = lerp(0.5f, 1f, CubicBezierInterpolator.EASE_OUT_BACK.getInterpolation(ct));
            }
            s *= pressed == 0 ? 1f - 0.12f * press : 1f;
            final int baseIcon = iconPaint.getColor();
            if (borderColorSource != null) {


                getLocationInWindow(myLoc);
                final int c = borderColorSource.colorAtWindow(cx + myLoc[0], cy + myLoc[1]);
                if (c != 0) iconPaint.setColor(crossTone(c));
            }
            final int a = iconPaint.getAlpha();
            iconPaint.setAlpha((int) (a * (exiting ? 1f - exitE : Math.min(1f, ct * 1.6f))));
            final float h = dpf2(6.2f) * s;
            canvas.save();


            final org.telegram.ui.Components.RLottieDrawable bin = cancelBin();
            if (bin != null) {
                canvas.rotate(rot * 0.25f, cx, cy);
                canvas.scale(s, s, cx, cy);
                if (binTint != iconPaint.getColor()) {
                    binTint = iconPaint.getColor();
                    bin.setColorFilter(new android.graphics.PorterDuffColorFilter(binTint | 0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
                }
                final int bh = dp(14);
                bin.setBounds((int) cx - bh, (int) cy - bh, (int) cx + bh, (int) cy + bh);
                bin.setAlpha(iconPaint.getAlpha());
                bin.draw(canvas);
            } else {
                canvas.rotate(rot, cx, cy);

                crossPath.rewind();
                crossPath.moveTo(cx - h, cy - h); crossPath.lineTo(cx + h, cy + h);
                crossPath.moveTo(cx - h, cy + h); crossPath.lineTo(cx + h, cy - h);
                canvas.drawPath(crossPath, iconPaint);
            }
            canvas.restore();
            iconPaint.setColor(baseIcon);
        } else {
            cancelRect.setEmpty();
        }


        drawStopIsland(canvas, t);


        if (centerOf(rightAnchor, center)) {
            float cx = center[0] + rightAnchor.getWidth() / 2f - dpf2(3) - dpf2(19);
            float cy = center[1] + rightAnchor.getHeight() / 2f - dpf2(3) - dpf2(19);
            float restR = dpf2(19);
            final boolean exact = bubbleProvider != null && bubbleProvider.getSendRestInWindow(rest);
            int iconOffX = 0, iconOffY = 0;
            if (exact) {

                getLocationInWindow(myLoc);
                cx = rest[0] - myLoc[0];
                cy = rest[1] - myLoc[1];
                restR = rest[2];
                iconOffX = (int) rest[3] - myLoc[0];
                iconOffY = (int) rest[4] - myLoc[1];
            }
            final float stop = stopT.set(rightMode == RIGHT_STOP);
            final float dots = dotsT.set(rightMode == RIGHT_DOTS);
            final float bo = busyOut(now);
            final float send = bo >= 0f ? bo : sendT.set(rightMode == RIGHT_SEND);
            final float appear = CubicBezierInterpolator.EASE_OUT_BACK.getInterpolation(Math.min(1f, t));


            float s = (circleMorph || exiting ? 1f : lerp(0.7f, 1f, appear)) * (pressed == 2 ? 1f - 0.08f * press : 1f);
            float r = restR * s;


            final float cmLin = Math.max(0f, Math.min(1f, (paceMs - cmStart) / (float) CM_DURATION));
            final float cm = circleMorph ? (float) (0.5 - 0.5 * Math.cos(Math.PI * cmLin)) : 1f;
            lastBtnX = cx;
            lastBtnY = cy;
            if (cm < 1f) {
                cx = lerp(cmX, cx, cm);
                cy = lerp(cmY, cy, cm);
                r = lerp(cmR, r, cm);
            }
            rightRect.set(cx - dp(24), cy - dp(24), cx + dp(24), cy + dp(24));
            final float alphaRaw = circleMorph || exiting ? (shown ? 1f : t) : Math.min(1f, t * 1.6f);
            final float exitF = exiting ? exitT.set(true) : 0f;


            final float target = 0f;
            ring += (target - ring) * 0.25f;
            if (ring > 0.01f) {

                final float rr = r + dpf2(0.8f) + dpf2(1.8f) * ring + dpf2(0.3f) * (float) Math.sin(now / 240.0);
                ringPaint.setAlpha((int) (255 * alphaRaw * (0.22f + 0.30f * ring)));
                canvas.drawCircle(cx, cy, rr, ringPaint);
            }


            final boolean exitLayer = exiting && alphaRaw < 1f;
            final int exitSc = exitLayer ? canvas.saveLayerAlpha(cx - r - dp(2), cy - r - dp(2), cx + r + dp(2), cy + r + dp(2), (int) (255 * alphaRaw)) : -1;
            float alpha = exitLayer ? 1f : alphaRaw;
            final int ba = bluePaint.getAlpha();
            final int baseColor = bluePaint.getColor();
            if (cm < 1f) bluePaint.setColor(androidx.core.graphics.ColorUtils.blendARGB(cmColor, baseColor, cm));
            bluePaint.setAlpha((int) (ba * alpha));
            canvas.drawCircle(cx, cy, r, bluePaint);
            bluePaint.setColor(baseColor);
            bluePaint.setAlpha(ba);


            final float gA = alpha * cm * (bo >= 0f ? 1f - bo : exiting ? 1f - exitF : 1f - gradOutT.set(rightMode == RIGHT_SEND && handOffGradient));
            if (gA > 0.01f && gradA != 0) {
                drawGem(canvas, cx, cy, r, gA, now);
            }

            if (cm < 1f && micDrawable != null) {
                final float ma = 1f - Math.min(1f, cm / .5f);
                if (ma > 0f) {
                    final int iw = micDrawable.getIntrinsicWidth(), ih = micDrawable.getIntrinsicHeight();
                    final float ms = lerp(1f, .6f, Math.min(1f, cm / .5f));
                    canvas.save();
                    canvas.scale(ms, ms, cx, cy);
                    micDrawable.setBounds((int) (cx - iw / 2f), (int) (cy - ih / 2f), (int) (cx - iw / 2f) + iw, (int) (cy - ih / 2f) + ih);
                    micDrawable.setAlpha((int) (255 * ma));
                    micDrawable.draw(canvas);
                    canvas.restore();
                }
            }
            final float barsIn = cm >= 1f ? 1f : Math.max(0f, (cm - .4f) / .6f);


            final View nativeMic = exiting ? findNativeMic() : null;
            if (exiting && nativeMic != null && exitF > 0f) {


                nativeMic.getLocationInWindow(micLoc);
                getLocationInWindow(myLoc);
                final float ms = lerp(.6f, 1f, exitF);
                final int sc = canvas.saveLayerAlpha(cx - r, cy - r, cx + r, cy + r, (int) (255 * exitF * alpha));
                canvas.scale(ms, ms, cx, cy);


                canvas.translate(cx - nativeMic.getWidth() / 2f, cy - nativeMic.getHeight() / 2f);
                nativeMic.draw(canvas);
                canvas.restoreToCount(sc);
            } else if (exiting && micDrawable != null) {
                final float ma = exitF;
                if (ma > 0f) {
                    final int iw = micDrawable.getIntrinsicWidth(), ih = micDrawable.getIntrinsicHeight();
                    final float ms = lerp(.6f, 1f, ma);
                    canvas.save();
                    canvas.scale(ms, ms, cx, cy);
                    micDrawable.setBounds((int) (cx - iw / 2f), (int) (cy - ih / 2f), (int) (cx - iw / 2f) + iw, (int) (cy - ih / 2f) + ih);
                    micDrawable.setAlpha((int) (255 * ma * alpha));
                    micDrawable.draw(canvas);
                    canvas.restore();
                }
            }

            if (exitSc >= 0) canvas.restoreToCount(exitSc);
            alpha = alphaRaw;


            if (stop > 0f || dots > 0f) {
                final float m = dots / Math.max(0.001f, stop + dots);
                for (int i = 0; i < 3; i++) {
                    final float ph = (float) Math.sin(now / (150.0 + i * 37) + i * 1.9);
                    final float barTarget = 0.28f + level * (0.62f + 0.18f * ph) + 0.05f * (float) Math.sin(now / 260.0 + i);
                    bar[i] += (Math.max(0.2f, Math.min(1f, barTarget)) - bar[i]) * 0.3f;
                    final float pulse = 0.55f + 0.45f * (float) Math.max(0, Math.sin(now / 200.0 - i * 0.9));
                    final float bw = dpf2(3.2f) * s;
                    final float bh = lerp(dpf2(6.5f) + dpf2(10f) * bar[i], dpf2(4.2f), m) * s;
                    final float bx = cx + (i - 1) * lerp(dpf2(6f), dpf2(6.5f), m) * s;
                    tmp.set(bx - bw / 2f, cy - bh / 2f, bx + bw / 2f, cy + bh / 2f);
                    whitePaint.setAlpha((int) (255 * alpha * barsIn * (1f - exitF) * Math.max(stop, dots) * lerp(1f, pulse, m)));
                    canvas.drawRoundRect(tmp, bw / 2f, bw / 2f, whitePaint);
                }
            }
            final float busyV = bo >= 0f ? 1f - bo : busyT.set(rightMode == RIGHT_BUSY);
            if (busyV > 0.01f) {

                spinPaint.setStyle(Paint.Style.STROKE);
                spinPaint.setStrokeCap(Paint.Cap.ROUND);
                spinPaint.setStrokeWidth(dpf2(2f));
                spinPaint.setColor(0xFFFFFFFF);
                spinPaint.setAlpha((int) (255 * busyV * alpha));
                final float sr = dpf2(8.5f) * lerp(.7f, 1f, busyV);
                spinRect.set(cx - sr, cy - sr, cx + sr, cy + sr);


                final long el = now - spinStart;
                final long cyc = el / 1400L;
                final float ph = (el % 1400L) / 1400f;
                final float headK = smooth01(Math.min(1f, ph * 2f)), tailK = smooth01(Math.max(0f, ph * 2f - 1f));
                final float base = (el % 6000L) / 6000f * 360f * 5f;
                final float tail = (cyc % 18) * 220f + tailK * 220f, head = (cyc % 18) * 220f + headK * 220f;
                canvas.drawArc(spinRect, (base + tail) % 360f, 30f + head - tail, false, spinPaint);
            }
            if (send > 0) {


                final int iw = sendDrawable.getIntrinsicWidth(), ih = sendDrawable.getIntrinsicHeight();
                final int il = exact ? iconOffX : (int) (cx - iw / 2f), it = exact ? iconOffY : (int) (cy - ih / 2f);
                sendDrawable.setBounds(il, it, il + iw, it + ih);
                final float sendOut = exiting ? 1f - exitF : 1f;
                final float ss = lerp(0.6f, 1f, send * sendOut) * s;
                canvas.save();
                if (ss != 1f) canvas.scale(ss, ss, il + iw / 2f, it + ih / 2f);
                sendDrawable.setAlpha((int) (255 * send * sendOut * alpha));
                sendDrawable.draw(canvas);
                canvas.restore();
            }
        }
        invalidate();
    }

    private float lastBtnX, lastBtnY;

    private void drawStopIsland(Canvas canvas, float t) {
        final float in = stopIsland ? stopIslandT.set(true) : stopOutFromV;
        final float out = stopIslandOutT.set(!stopIsland);
        final float v = in;
        if ((!stopIsland && out >= 1f) || v <= 0.005f || lastBtnX == 0) {
            stopRect.setEmpty();
            return;
        }


        float ty = lastBtnY - dp(19) - dp(9) - dp(18);
        if (bubbleProvider != null && bubbleProvider.getBubbleRectInWindow(bubbleWin)) {
            getLocationInWindow(myLoc);
            ty = bubbleWin.top - myLoc[1] - dp(9) - dp(18);
        }
        final float tx = lastBtnX;

        final float px = circleMorph ? cmX : lastBtnX, py = circleMorph ? cmY : lastBtnY;
        float cx = lerp(px, tx, v), cy = lerp(py, ty, v);
        if (stopIsland) {
            stopLastX = cx;
            stopLastY = cy;
        } else if (stopLastX != 0) {
            cx = stopLastX;
            cy = stopLastY;
        }
        final float outS = stopIsland ? 1f : lerp(1f, .6f, out);
        final float r = lerp(circleMorph ? Math.min(cmR, dpf2(26)) : dpf2(19), dpf2(18), Math.min(1f, v)) * (pressed == 1 ? 1f - 0.08f * pressT.get() : 1f) * outS;
        final float a = Math.min(1f, v * 1.5f) * (stopIsland ? 1f : 1f - out);
        stopRect.set(cx - dp(22), cy - dp(22), cx + dp(22), cy + dp(22));


        if (!dark) islandShadow.setShadowLayer(dpf2(8), 0, dpf2(2), androidx.core.graphics.ColorUtils.setAlphaComponent(0xFF000000, (int) (0x29 * a * (stopIsland ? 1f : (1f - out) * (1f - out)))));
        else
        islandShadow.setShadowLayer(dpf2(1), 0, dpf2(1 / 3f), androidx.core.graphics.ColorUtils.setAlphaComponent(0xFF000000, (int) ((dark ? 0x66 : 0x33) * a)));


        if (true) {


            islandShadow.setColor(0x01000000);
            stopClip.rewind();
            stopClip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
            canvas.save();
            if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(stopClip); else canvas.clipPath(stopClip, android.graphics.Region.Op.DIFFERENCE);
            canvas.drawCircle(cx, cy, r, islandShadow);
            canvas.restore();
        } else {
            islandShadow.setAlpha((int) (255 * a));
            canvas.drawCircle(cx, cy, r, islandShadow);
        }


        if (stopGlass != null) {
            if (true) {


                final int gm = dp(6);
                final float lp = gm + 2;


                final float ga = stopIsland || dark ? a : a * a;
                final int sc = canvas.saveLayerAlpha(cx - r - lp, cy - r - lp, cx + r + lp, cy + r + lp, (int) (255 * ga));
                stopGlass.setBounds((int) (cx - r) - gm, (int) (cy - r) - gm, (int) (cx + r) + gm, (int) (cy + r) + gm);


                stopGlass.setAlpha(255);
                stopGlass.draw(canvas);
                if (stopMask == null) {
                    stopMask = new Paint(Paint.ANTI_ALIAS_FLAG);
                    stopMask.setColor(0xFF000000);
                    stopMask.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT));
                }
                stopClip.rewind();


                stopClip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
                stopClip.setFillType(android.graphics.Path.FillType.INVERSE_WINDING);
                canvas.save();
                canvas.clipRect(cx - r - lp, cy - r - lp, cx + r + lp, cy + r + lp);
                canvas.drawPath(stopClip, stopMask);
                canvas.restore();
                stopClip.setFillType(android.graphics.Path.FillType.WINDING);
                canvas.restoreToCount(sc);
            } else {
            stopClip.rewind();
            stopClip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
            canvas.save();
            canvas.clipPath(stopClip);
            stopGlass.setBounds((int) (cx - r) - 1, (int) (cy - r) - 1, (int) (cx + r) + 1, (int) (cy + r) + 1);
            stopGlass.setAlpha((int) (255 * a));
            stopGlass.draw(canvas);
            canvas.restore();
            }
        }
        if (!dark) {
            final int fc = islandFill.getColor();
            islandFill.setColor(0xC4FFFFFF);
            islandFill.setAlpha((int) (0xC4 * a));
            canvas.drawCircle(cx, cy, r, islandFill);
            islandFill.setColor(fc);
            final int rc = islandRim.getColor();
            final float rw = islandRim.getStrokeWidth();
            islandRim.setColor(0x17000000);
            islandRim.setAlpha((int) (0x17 * a));
            islandRim.setStrokeWidth(Math.max(1f, dpf2(.5f)));
            canvas.drawCircle(cx, cy, r, islandRim);
            islandRim.setStrokeWidth(rw);
            islandRim.setColor(rc);
        }
        if (dark) {
        final int fa = islandFill.getAlpha();
        islandFill.setAlpha((int) (fa * a));
        canvas.drawCircle(cx, cy, r, islandFill);
        islandFill.setAlpha(fa);
        GlassLight.drawReflection(canvas, cx - r, cy - r, cx + r, cy + r, r, dark, a * reflectK, reflectBoost);


        final float lit = Math.max(0f, Math.min(1f, reflectK));
        int topC = 0xFFFFFFFF, botC = 0xFFFFFFFF;
        if (lit > .01f && borderColorSource != null) {
            getLocationInWindow(myLoc);
            final int ct = borderColorSource.colorAtWindow(cx + myLoc[0], cy + myLoc[1] - r);
            final int cb = borderColorSource.colorAtWindow(cx + myLoc[0], cy + myLoc[1] + r);
            if (ct != 0) topC = androidx.core.graphics.ColorUtils.blendARGB(0xFFFFFFFF, lightBorderTone(ct), lit * (.8f + .2f * reflectBoost));
            if (cb != 0) botC = androidx.core.graphics.ColorUtils.blendARGB(0xFFFFFFFF, lightBorderTone(cb), lit * (.8f + .2f * reflectBoost));
        }
        drawGlint(canvas, cx, cy, r - dpf2(.6f), -90f, topC, a * (dark ? .85f : .95f));
        drawGlint(canvas, cx, cy, r - dpf2(.6f), 90f, botC, a * (dark ? .35f : .45f));
        }


        final float ic = Math.max(0f, Math.min(1f, (v - .15f) / .6f)) * a * (stopIsland ? 1f : Math.max(0f, 1f - out / .4f));
        if (ic > 0) {
            if (borderColorSource != null) {

                getLocationInWindow(myLoc);
                final int bc = borderColorSource.colorAtWindow(cx + myLoc[0], cy + myLoc[1]);
                if (bc != 0) stopIcon.setColor(crossTone(bc));
            }
            final int sa = stopIcon.getAlpha();
            stopIcon.setAlpha((int) (sa * ic));
            final float hs = dpf2(5.5f) * (stopIsland ? lerp(.5f, 1f, ic) : outS);
            tmp.set(cx - hs, cy - hs, cx + hs, cy + hs);
            canvas.drawRoundRect(tmp, dpf2(2.4f), dpf2(2.4f), stopIcon);
            stopIcon.setAlpha(sa);
        }
    }

    private int hit(float x, float y) {
        if (stopIsland && !stopRect.isEmpty() && stopIslandT.get() > .7f && stopRect.contains(x, y)) return 1;
        if (shownT.get() < 0.6f || !shown) return -1;
        if (!cancelRect.isEmpty() && cancelShown && cancelRect.contains(x, y)) return 0;
        if (rightRect.contains(x, y)) return 2;
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!shown) return false;
        final int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            pressed = hit(e.getX(), e.getY());
            invalidate();
            return pressed >= 0;
        } else if (a == MotionEvent.ACTION_UP) {
            final int h = hit(e.getX(), e.getY());
            final int p = pressed;
            pressed = -1;
            invalidate();
            if (p >= 0 && p == h) {
                try {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                } catch (Exception ignore) {}
                if (p == 0) delegate.onCancel();
                else if (p == 1) delegate.onStop();
                else delegate.onRightButton();
            }
            return true;
        } else if (a == MotionEvent.ACTION_CANCEL) {
            pressed = -1;
            invalidate();
        }
        return pressed >= 0;
    }
}
