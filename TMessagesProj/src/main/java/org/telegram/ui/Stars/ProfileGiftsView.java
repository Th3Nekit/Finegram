/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Stars.StarsController.findAttribute;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.ButtonBounce;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;

public class ProfileGiftsView extends View implements NotificationCenter.NotificationCenterDelegate {

    private static final boolean BUBBLES_SUPPORTED = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;

    private boolean bubbles = BUBBLES_SUPPORTED;

    private static final float BUBBLE_RADIUS = 21, BUBBLE_GLOW = 10, BUBBLE_GIFT = 26;

    private static final double ORBIT_ELEVATION = Math.toRadians(22);
    private static final float ORBIT_PERSPECTIVE = 0.24f;
    private static final long ORBIT_PERIOD = 26_000;

    private static final float[] ORBIT_ROLL = {-24, 16, -8, 28, -16, 6};
    private static final float[] ORBIT_SIZE = {1.0f, 0.9f, 1.06f, 0.95f, 1.03f, 0.88f};

    private static final float ORBIT_SPEED = (float) (2 * Math.PI / ORBIT_PERIOD);

    private static final float SPIN_FADE = 1700;
    private static final float SPIN_MAX = (float) (2 * Math.PI / 400);


    private static final float ROLL_BY_SPEED = 0.35f, ROLL_EASE = 220;

    private final int currentAccount;
    private final long dialogId;
    private final View avatarContainer;
    private final ProfileActivity.AvatarImageView avatarImage;
    private final Theme.ResourcesProvider resourcesProvider;

    private boolean active = true;
    public void setActive(boolean f) {
        this.active = f;
    }

    public ProfileGiftsView(Context context, int currentAccount, long dialogId, @NonNull View avatarContainer, ProfileActivity.AvatarImageView avatarImage, Theme.ResourcesProvider resourcesProvider) {
        super(context);

        this.currentAccount = currentAccount;
        this.dialogId = dialogId;

        this.avatarContainer = avatarContainer;
        this.avatarImage = avatarImage;

        this.resourcesProvider = resourcesProvider;
        frontLayer = new View(context) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                if (frameValid) {
                    drawFrontDrops(canvas);
                    return;
                }
                if (!bubbles || !bubbleStyle() || ProfileGiftsView.this.getVisibility() != VISIBLE) {
                    return;
                }
                final float alpha = ProfileGiftsView.this.getAlpha();
                if (alpha <= 0f) {
                    return;
                }
                if (alpha < 1f) {
                    canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (0xFF * alpha));
                }
                drawBubbles(canvas, true);
                if (alpha < 1f) {
                    canvas.restore();
                }
            }

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                return frontTouch(event);
            }
        };
    }

    public final View frontLayer;

    public interface Backdrop {
        void draw(Canvas canvas, boolean front, float bottom);
    }

    private Backdrop backdrop;

    public void setBackdrop(Backdrop backdrop) {
        this.backdrop = backdrop;
    }

    private Runnable blurStripListener;
    private float blurStripTop, blurStripBottom;
    private boolean blurStripTouched;

    public void setBlurStripListener(Runnable listener) {
        blurStripListener = listener;
    }

    public void setBlurStrip(float top, float bottom) {
        blurStripTop = top;
        blurStripBottom = bottom;
    }

    private void checkBlurStrip() {
        if (blurStripListener == null) return;
        boolean touched = false;
        for (int i = 0; i < frameCount && !touched; ++i) {
            if (frameGifts[i] == null || frameDepth[i] >= 0f || frameAlpha[i] <= 0.01f) continue;
            final float reach = frameRadius[i] * 1.4f;
            touched = framePy[i] + reach >= blurStripTop && framePy[i] - reach <= blurStripBottom;
        }
        if (touched || blurStripTouched) blurStripListener.run();
        blurStripTouched = touched;
    }

    public void setBubbles(boolean enabled) {
        bubbles = BUBBLES_SUPPORTED && enabled;
    }

    public View getFrontLayer() {
        return frontLayer;
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (frontLayer != null) {
            frontLayer.invalidate();
        }
    }

    @Override
    public void setAlpha(float alpha) {
        super.setAlpha(alpha);
        if (frontLayer != null) {
            frontLayer.invalidate();
        }
    }

    public float expandProgress, collapseProgress;
    public boolean isOpening;

    public void setExpandProgress(float progress) {
        if (this.expandProgress != progress) {
            this.expandProgress = progress;
            invalidate();
        }
    }

    public void setCollapseProgress(float progress, boolean isOpening) {
        this.isOpening = isOpening;
        float newProgress = Utilities.clamp01((progress - 0.3f) / 0.7f);
        if (this.collapseProgress != newProgress) {
            this.collapseProgress = newProgress;
            invalidate();
        }
    }

    private float actionBarProgress;

    public void setActionBarActionMode(float progress) {
        actionBarProgress = progress;
        invalidate();
    }


    private float left, right, cy;
    private float expandY, maxExpandY;
    private final AnimatedFloat rightAnimated = new AnimatedFloat(this, 0, 350, CubicBezierInterpolator.EASE_OUT_QUINT);

    public void setBounds(float left, float right, float cy, boolean animated, int maxExpandY) {
        boolean changed = Math.abs(left - this.left) > 0.1f || Math.abs(right - this.right) > 0.1f || Math.abs(cy - this.cy) > 0.1f;
        this.left = left;
        this.right = right;
        if (!animated) {
            this.rightAnimated.set(this.right, true);
        }
        this.cy = cy;
        this.maxExpandY = maxExpandY + cy;
        if (changed) {
            invalidate();
        }
    }

    public void setExpandCoords(float y) {
        this.expandY = y;
        invalidate();
    }

    private float musicScale = 1f;

    public void setMusicScale(float scale) {
        if (musicScale == scale) {
            return;
        }
        musicScale = scale;
        if (frameValid) {
            invalidate();
        }
    }

    private float progressToInsets = 1f;

    public void setProgressToStoriesInsets(float progressToInsets) {
        if (this.progressToInsets == progressToInsets) {
            return;
        }
        this.progressToInsets = progressToInsets;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.addView(this);
        }

        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.removeView(this);
            gift.detachPattern(this);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starUserGiftsLoaded) {
            if ((long) args[0] == dialogId) {
                update();
            }
        }
    }

    public final class Gift {

        public final long id;
        public final TLRPC.Document document;
        public final long documentId;
        public final int color, edgeColor;
        public final String slug;
        private long patternId;
        private TLRPC.Document pattern;
        private AnimatedEmojiDrawable patternDrawable;
        private android.graphics.Bitmap symbol;
        private StarsReactionsSheet.Particles particles;

        public int position = -1;
        public com.th3nekit.finegram.profile.FGGiftDrops.Drop drop = new com.th3nekit.finegram.profile.FGGiftDrops.Drop();

        public Gift(TL_stars.TL_starGiftUnique gift) {
            id = gift.id;
            document = gift.getDocument();
            documentId = document == null ? 0 : document.id;
            final TLGen_StarGiftAttribute_starGiftAttributeBackdrop backdrop = findAttribute(gift.attributes, TLGen_StarGiftAttribute_starGiftAttributeBackdrop.class);
            color = backdrop.center_color | 0xFF000000;
            edgeColor = backdrop.edge_color | 0xFF000000;
            slug = gift.slug;
            final TLGen_StarGiftAttribute_starGiftAttributePattern symbolAttribute = findAttribute(gift.attributes, TLGen_StarGiftAttribute_starGiftAttributePattern.class);
            pattern = symbolAttribute == null ? null : symbolAttribute.document;
            patternId = pattern == null ? 0 : pattern.id;
            initParticles();
        }

        public Gift(TLRPC.TL_emojiStatusCollectible status) {
            id = status.collectible_id;
            document = null;
            documentId = status.document_id;
            color = status.center_color | 0xFF000000;
            edgeColor = status.edge_color | 0xFF000000;
            slug = status.slug;
            patternId = status.pattern_document_id;
            initParticles();
        }

        void attachPattern(View view) {
            if (patternId == 0 || symbol != null) return;
            if (patternDrawable == null) {
                patternDrawable = pattern != null
                        ? AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC, pattern)
                        : AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC, patternId);
                patternDrawable.addView(view);
            }
        }

        void detachPattern(View view) {
            if (patternDrawable != null) {
                patternDrawable.removeView(view);
                patternDrawable = null;
            }
        }

        android.graphics.Bitmap symbolAtlas(View view) {
            if (symbol != null || patternId == 0) return symbol;
            attachPattern(view);
            if (patternDrawable == null || patternDrawable.getImageReceiver() == null || !patternDrawable.getImageReceiver().hasImageLoaded()) return null;
            try {
                final android.graphics.Bitmap atlas = android.graphics.Bitmap.createBitmap(118, 64, android.graphics.Bitmap.Config.ARGB_8888);
                final Canvas c = new Canvas(atlas);
                drawSymbol(c, 0, 64);
                drawSymbol(c, 66, 32);
                drawSymbol(c, 100, 16);
                symbol = atlas;
                drop.setIcon(atlas);
                detachPattern(view);
            } catch (Throwable e) {
                org.telegram.messenger.FileLog.e(e);
                patternId = 0;
                detachPattern(view);
            }
            return symbol;
        }

        private void drawSymbol(Canvas c, int x, int size) {
            patternDrawable.setBounds(x, 0, x + size, size);
            patternDrawable.setAlpha(255);
            patternDrawable.draw(c);
        }

        private void initParticles() {
            particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 6);
            final float gsz = dp(36);
            particles.bounds.set(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f);
        }

        public boolean equals(Gift b) {
            return b != null && b.id == id;
        }

        public RadialGradient gradient;
        public final Matrix gradientMatrix = new Matrix();
        public Paint gradientPaint;

        public Paint bubblePaint;
        public AnimatedEmojiDrawable emojiDrawable;
        public AnimatedFloat animatedFloat;

        public final RectF bounds = new RectF();
        public final ButtonBounce bounce = new ButtonBounce(ProfileGiftsView.this);

        public void copy(Gift b) {
            gradient = b.gradient;
            emojiDrawable = b.emojiDrawable;
            gradientPaint = b.gradientPaint;
            bubblePaint = b.bubblePaint;
            animatedFloat = b.animatedFloat;
            particles = b.particles;
            position = b.position;
            drop = b.drop;
            symbol = b.symbol;
            patternDrawable = b.patternDrawable;
        }

        public void draw(
                Canvas canvas,
                float cx, float cy,
                float ascale, float rotate,
                float alpha,
                float gradientAlpha
        ) {
            if (alpha <= 0.0f) return;
            final float gsz = dp(45);
            bounds.set(cx - gsz / 2, cy - gsz / 2, cx + gsz / 2, cy + gsz / 2);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rotate);
            final float scale = ascale * bounce.getScale(0.1f);
            canvas.scale(scale, scale);
            if (gradientAlpha > 0f) {
                particles.process();
                particles.draw(canvas, color, alpha);
            }
            if (gradientPaint != null && gradientAlpha > 0f) {
                gradientPaint.setAlpha((int) (0xFF * alpha * gradientAlpha));
                canvas.drawRect(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f, gradientPaint);
            }
            if (emojiDrawable != null) {
                final int sz = dp(24);
                emojiDrawable.setBounds(-sz / 2, -sz / 2, sz / 2, sz / 2);
                emojiDrawable.setAlpha((int) (0xFF * alpha));
                emojiDrawable.draw(canvas);
            }
            canvas.restore();
        }


        float bubbleX, bubbleY, bubbleScale, bubbleDepth, bubbleAlpha;

        void drawBubble(Canvas canvas) {
            if (bubbleAlpha <= 0f) return;
            final float scale = bubbleScale * bounce.getScale(0.1f);
            final float radius = dp(BUBBLE_RADIUS) * scale;
            bounds.set(bubbleX - radius, bubbleY - radius, bubbleX + radius, bubbleY + radius);
            canvas.save();
            canvas.translate(bubbleX, bubbleY);
            canvas.scale(scale, scale);
            if (bubblePaint != null && canvas.isHardwareAccelerated()) {
                bubblePaint.setAlpha((int) (0xFF * bubbleAlpha));
                canvas.drawCircle(0, 0, dp(BUBBLE_RADIUS) + dp(BUBBLE_GLOW), bubblePaint);
            } else if (gradientPaint != null) {
                gradientPaint.setAlpha((int) (0xFF * bubbleAlpha));
                canvas.drawCircle(0, 0, dp(BUBBLE_RADIUS) + dp(BUBBLE_GLOW), gradientPaint);
            }
            particles.process();
            particles.draw(canvas, Theme.multAlpha(0xFFFFFFFF, 0.9f), bubbleAlpha);
            if (emojiDrawable != null) {
                final int sz = dp(BUBBLE_GIFT);
                emojiDrawable.setBounds(-sz / 2, -sz / 2, sz / 2, sz / 2);
                emojiDrawable.setAlpha((int) (0xFF * bubbleAlpha));
                emojiDrawable.draw(canvas);
            }
            canvas.restore();
        }
    }

    private StarsController.GiftsList list;

    public final ArrayList<Gift> oldGifts = new ArrayList<>();
    public final ArrayList<Gift> gifts = new ArrayList<>();
    public final HashSet<Long> giftIds = new HashSet<>();
    public int maxCount;

    public void update() {
        if (FinegramAppearanceConfig.INSTANCE.getDisablePremiumStatuses()) return;

        if (!MessagesController.getInstance(currentAccount).config.enableGiftsInProfile.get()) {
            return;
        }

        maxCount = MessagesController.getInstance(currentAccount).config.stargiftsPinnedToTopLimit.get();
        oldGifts.clear();
        oldGifts.addAll(gifts);
        gifts.clear();
        giftIds.clear();

        final TLRPC.EmojiStatus emojiStatus;
        if (dialogId >= 0) {
            final TLGen_User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
            emojiStatus = user == null ? null : user.emoji_status;
        } else {
            final TLGen_User chat = MessagesController.getInstance(currentAccount).getUser(-dialogId);
            emojiStatus = chat == null ? null : chat.emoji_status;
        }
        if (emojiStatus instanceof TLRPC.TL_emojiStatusCollectible) {
            giftIds.add(((TLRPC.TL_emojiStatusCollectible) emojiStatus).collectible_id);
        }
        list = StarsController.getInstance(currentAccount).getProfileGiftsList(dialogId);
        if (list != null) {
            for (int i = 0; i < list.gifts.size(); i++) {
                final TLGen_SavedStarGift savedGift = list.gifts.get(i);
                if (!savedGift.unsaved && savedGift.pinned_to_top && savedGift.gift instanceof TL_stars.TL_starGiftUnique) {
                    final Gift gift = new Gift((TL_stars.TL_starGiftUnique) savedGift.gift);
                    if (!giftIds.contains(gift.id)) {
                        gifts.add(gift);
                        giftIds.add(gift.id);
                    }
                }
            }
        }

        boolean changed = false;
        if (gifts.size() != oldGifts.size()) {
            changed = true;
        } else for (int i = 0; i < gifts.size(); i++) {
            if (!gifts.get(i).equals(oldGifts.get(i))) {
                changed = true;
                break;
            }
        }

        for (int i = 0; i < gifts.size(); i++) {
            final Gift g = gifts.get(i);
            Gift oldGift = null;
            for (int j = 0; j < oldGifts.size(); ++j) {
                if (oldGifts.get(j).id == g.id) {
                    oldGift = oldGifts.get(j);
                    break;
                }
            }

            if (oldGift != null) {
                g.copy(oldGift);
            } else {
                g.gradient = new RadialGradient(0, 0, dp(22.5f), new int[]{g.color, Theme.multAlpha(g.color, 0.0f)}, new float[]{0, 1}, Shader.TileMode.CLAMP);
                g.gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.gradientPaint.setShader(g.gradient);
                if (bubbles) {
                    g.bubblePaint = GiftBubbleShader.createPaint(g.color, g.edgeColor, dp(BUBBLE_RADIUS), dp(BUBBLE_GLOW));
                }
                if (g.document != null) {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.document);
                } else {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.documentId);
                }
                g.animatedFloat = new AnimatedFloat(this, 0, 320, null);
                g.animatedFloat.force(0.0f);
                if (isAttachedToWindow()) {
                    g.emojiDrawable.addView(this);
                }
            }
        }

        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < maxCount; i++) {
            positions.add(i);
        }

        for (int i = 0; i < oldGifts.size(); i++) {
            final Gift g = oldGifts.get(i);
            Gift newGift = null;
            for (int j = 0; j < gifts.size(); ++j) {
                if (gifts.get(j).id == g.id) {
                    newGift = gifts.get(j);
                    break;
                }
            }
            if (newGift == null) {
                g.emojiDrawable.removeView(this);
                g.emojiDrawable = null;
                g.gradient = null;
                g.detachPattern(this);
            } else {
                positions.remove((Object) g.position);
            }
        }

        if (!positions.isEmpty()) {
            BagRandomizer<Integer> bagRandomizer = new BagRandomizer<>(positions);
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift g = gifts.get(i);
                if (g.position == -1) {
                    g.position = bagRandomizer.next();
                }
            }
        }

        if (changed)
            invalidate();
    }

    private final TimeInterpolator giftCollapseXInterpolator = new DecelerateInterpolator();
    private final TimeInterpolator giftCollapseYInterpolator = new LinearInterpolator();

    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean bubbleStyle() {
        return com.th3nekit.finegram.core.configs.FinegramAppearanceConfig.INSTANCE.getProfileModern();
    }

    private void drawBubble(Canvas canvas, float x, float y, float scale, float alpha) {
        if (alpha <= 0f || scale <= 0f) return;
        final float radius = dp(22) * scale;
        bubblePaint.setStyle(Paint.Style.FILL);
        bubblePaint.setColor(0x2EFFFFFF);
        bubblePaint.setAlpha((int) (0x2E * alpha));
        canvas.drawCircle(x, y, radius, bubblePaint);
        bubblePaint.setStyle(Paint.Style.STROKE);
        bubblePaint.setStrokeWidth(dp(1));
        bubblePaint.setColor(0x66FFFFFF);
        bubblePaint.setAlpha((int) (0x66 * alpha));
        canvas.drawCircle(x, y, radius, bubblePaint);
        bubblePaint.setColor(0xA0FFFFFF);
        bubblePaint.setAlpha((int) (0xA0 * alpha));
        canvas.drawArc(x - radius * 0.72f, y - radius * 0.72f, x + radius * 0.72f, y + radius * 0.72f, 200, 50, false, bubblePaint);
    }

    private final com.th3nekit.finegram.profile.FGGiftOrbit orbit = new com.th3nekit.finegram.profile.FGGiftOrbit();
    private final java.util.HashMap<Long, Gift> orbitGifts = new java.util.HashMap<>();
    private final com.th3nekit.finegram.profile.FGGiftDrops.Light dropLight = new com.th3nekit.finegram.profile.FGGiftDrops.Light();
    private String orbitIds;
    private long lastDropFrame, dropClockStart;
    private float flowPhase;
    private Object backNode, frontNode;
    private int frameCount;
    private float[] framePx = new float[0], framePy = new float[0], frameRadius = new float[0], frameAlpha = new float[0], frameDepth = new float[0];
    private Gift[] frameGifts = new Gift[0];
    private float frameTime, frameClip, frameLightAlpha, frameLightCX, frameLightCY, frameLightHalfW, frameLightHalfH, frameLightCorner;
    private float frameCX, frameCY, frameUnit = 1f;
    private boolean frameValid;
    private boolean frontGrab;

    private boolean frontTouch(MotionEvent event) {
        if (!active) return false;
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            final com.th3nekit.finegram.profile.FGGiftOrbit.Satellite hit = frameValid
                    ? orbit.hitTest((event.getX() - frameCX) / frameUnit, (event.getY() - frameCY) / frameUnit) : null;
            frontGrab = hit != null && hit.z >= 0f;
        }
        if (!frontGrab) return false;
        final boolean handled = dropsTouch(event, false);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) frontGrab = false;
        return handled;
    }

    private void invalidateFront() {
        frontLayer.invalidate();
    }

    private void clearFrame() {
        if (frameValid) {
            frameValid = false;
            invalidateFront();
        }
    }

    private void syncOrbit() {
        final int count = Math.min(gifts.size(), 12);
        final StringBuilder key = new StringBuilder();
        final long[] ids = new long[count];
        for (int i = 0; i < count; i++) {
            final Gift gift = gifts.get(i);
            ids[i] = gift.id;
            orbitGifts.put(gift.id, gift);
            key.append(gift.id).append(',');
        }
        final String value = key.toString();
        if (!value.equals(orbitIds)) {
            orbit.setGifts(ids, orbitIds != null);
            orbitIds = value;
        }
    }

    private boolean drawDrops(Canvas canvas) {
        if (!bubbleStyle() || !com.th3nekit.finegram.profile.FGGiftDrops.available()) return false;
        final long nowMs = android.os.SystemClock.uptimeMillis();
        if (dropClockStart == 0) dropClockStart = nowMs;
        final float time = (nowMs - dropClockStart) % 3600000L / 1000f;
        final float dt = lastDropFrame == 0 ? 0.016f : Math.min(0.1f, (nowMs - lastDropFrame) / 1000f);
        lastDropFrame = nowMs;
        flowPhase = (flowPhase + dt * 0.9f) % 3600f;

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = avatarContainer.getWidth() * avatarContainer.getScaleX();
        final float realH = avatarContainer.getHeight() * avatarContainer.getScaleY();
        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);
        final float acx = ax + aw / 2f;
        final float acy = ay + ah / 2f;
        final float realCX = realX + realW / 2f;
        final float realCY = realY + realH / 2f;
        final float avatarRadius = Math.min(aw, ah) / 2f;
        final float unit = avatarRadius / com.th3nekit.finegram.profile.FGGiftOrbit.AVATAR_RADIUS;
        final float top = AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight();

        syncOrbit();
        orbit.setReduceMotion(!org.telegram.messenger.SharedConfig.animationsEnabled());
        orbit.setBounds(-acx / unit, -acy / unit, (getWidth() - acx) / unit, (Math.max(getWidth(), expandY) - acy) / unit);
        orbit.step(dt);

        final float closedAlpha = Utilities.clamp01((expandY - top) / dp(50));
        final float suck = 1f - Utilities.clamp01((collapseProgress - 0.15f) / 0.85f);
        final java.util.List<com.th3nekit.finegram.profile.FGGiftOrbit.Satellite> list = orbit.satellites();
        final int n = list.size();
        if (framePx.length != n) {
            framePx = new float[n];
            framePy = new float[n];
            frameRadius = new float[n];
            frameAlpha = new float[n];
            frameDepth = new float[n];
            frameGifts = new Gift[n];
            frameOrder = new Integer[n];
        }
        final float[] px = framePx, py = framePy, pr = frameRadius, pa = frameAlpha, pz = frameDepth;
        final Gift[] pg = frameGifts;
        final Integer[] order = frameOrder;
        dropLight.reset();
        for (int i = 0; i < n; ++i) {
            final com.th3nekit.finegram.profile.FGGiftOrbit.Satellite s = list.get(i);
            final Gift gift = orbitGifts.get(s.id);
            order[i] = i;
            pz[i] = s.z;
            pg[i] = gift;
            if (gift == null) {
                px[i] = py[i] = pr[i] = pa[i] = 0f;
                continue;
            }
            final float push = unit * (1f + (musicScale - 1f) * avatarRadius / Math.max(avatarRadius, (float) Math.hypot(s.x, s.y) * unit));
            final float[] p = com.th3nekit.finegram.profile.FGGiftOrbit.suction(acx + s.x * push, acy + s.y * push, acx, acy, realCX, realCY, suck, unit);
            final float sucked = p[2];
            px[i] = p[0];
            py[i] = p[1];
            pr[i] = s.radius * unit * (1f - 0.7f * sucked);
            pa[i] = (1f - com.th3nekit.finegram.profile.FGGiftOrbit.smoothstep((sucked - 0.8f) / 0.2f))
                    * (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha;
            final com.th3nekit.finegram.profile.FGGiftDrops.State state = gift.drop.state;
            final float grow = s.growth;
            final float grow01 = Utilities.clamp01(grow);
            final float[] pull = com.th3nekit.finegram.profile.FGGiftOrbit.scaledPull(s.pullX * unit, s.pullY * unit, pr[i], pr[i]);
            state.cx = px[i];
            state.cy = py[i];
            state.radius = pr[i];
            state.alpha = pa[i];
            state.time = time;
            state.flow = flowPhase;
            state.wobble = 1.05f * (1f - 0.45f * grow01);
            state.dim = Utilities.clamp01(-s.z / 100f) * 0.08f;
            state.fill = 1f + Math.max(0f, Math.min(1.2f, grow));
            state.glow = 0f;
            state.grow = grow;
            state.pullX = pull[0];
            state.pullY = pull[1];
            state.squashX = s.squashX;
            state.squashY = s.squashY;
            state.color = gift.color;
            gift.symbolAtlas(this);
            gift.drop.sparkles.step(dt, px[i] / AndroidUtilities.density, py[i] / AndroidUtilities.density, pr[i] / AndroidUtilities.density, grow);
            final float lightDepth = com.th3nekit.finegram.profile.FGGiftOrbit.smoothstep((s.z / Math.max(1f, s.ringRadius()) + 0.15f) / 0.3f);
            if (pa[i] > 0f && lightDepth > 0f) dropLight.add(px[i], py[i], pr[i], gift.color, pa[i] * lightDepth);
        }
        java.util.Arrays.sort(order, (a, b) -> Float.compare(pz[a], pz[b]));
        frameLightAlpha = realW > 0 && realH > 0 ? (1f - expandProgress) * (1f - actionBarProgress) * closedAlpha : 0f;
        frameLightCX = realCX;
        frameLightCY = realCY;
        final float lightInset = avatarImage.getStoriesInset();
        frameLightHalfW = (realW / 2f - lightInset * avatarContainer.getScaleX()) * musicScale;
        frameLightHalfH = (realH / 2f - lightInset * avatarContainer.getScaleY()) * musicScale;
        frameLightCorner = frameLightHalfW;
        try {
            frameLightCorner = avatarImage.getImageReceiver().getRoundRadius()[0] * avatarContainer.getScaleX() * musicScale;
        } catch (Throwable ignored) {
        }
        frameCount = n;
        frameTime = time;
        frameClip = expandY;
        frameCX = acx;
        frameCY = acy;
        frameUnit = unit;
        frameValid = true;
        if (!drawDropLayer(canvas, false, 1f)) {
            clearFrame();
            return false;
        }
        checkBlurStrip();
        invalidateFront();
        if (n > 0 && org.telegram.messenger.SharedConfig.animationsEnabled()) postInvalidateOnAnimation();
        return true;
    }

    private Integer[] frameOrder = new Integer[0];

    private final com.th3nekit.finegram.profile.FGGiftDrops.Lens backLens = new com.th3nekit.finegram.profile.FGGiftDrops.Lens();
    private final com.th3nekit.finegram.profile.FGGiftDrops.Lens frontLens = new com.th3nekit.finegram.profile.FGGiftDrops.Lens();

    private boolean drawDropLayer(Canvas canvas, boolean frontPass, float layerAlpha) {
        final boolean lens = backdrop != null && canvas.isHardwareAccelerated() && android.os.Build.VERSION.SDK_INT >= 33;
        final android.graphics.RenderNode node = lens && hasVisibleDrops(frontPass) ? recordBackdrop(frontPass) : null;
        final com.th3nekit.finegram.profile.FGGiftDrops.Lens batch = frontPass ? frontLens : backLens;
        batch.reset();
        for (int k = 0; k < frameCount; ++k) {
            final int i = frameOrder[k];
            final Gift gift = frameGifts[i];
            if (gift == null || (frameDepth[i] >= 0f) != frontPass) continue;
            final com.th3nekit.finegram.profile.FGGiftDrops.State state = gift.drop.state;
            state.alpha = frameAlpha[i] * layerAlpha;
            gift.drop.ownLens = false;
            if (node == null || state.alpha <= 0.01f || state.radius <= 0.5f) continue;
            gift.drop.ownLens = overlapsEarlier(k, frontPass) || !batch.add(state);
        }
        if (node != null) {
            final android.graphics.RenderNode source = node;
            batch.draw(canvas, c -> c.drawRenderNode(source));
        }
        for (int k = 0; k < frameCount; ++k) {
            final int i = frameOrder[k];
            final Gift gift = frameGifts[i];
            if (gift == null || (frameDepth[i] >= 0f) != frontPass) continue;
            final com.th3nekit.finegram.profile.FGGiftDrops.State state = gift.drop.state;
            if (state.alpha <= 0f || state.radius <= 0.5f) continue;
            if (gift.drop.ownLens && node != null) {
                final android.graphics.RenderNode source = node;
                final int index = k;
                gift.drop.lens.reset();
                gift.drop.lens.add(state);
                gift.drop.lens.draw(canvas, c -> {
                    c.drawRenderNode(source);
                    for (int j = 0; j < index; ++j) {
                        final Gift other = frameGifts[frameOrder[j]];
                        if (other != null && (frameDepth[frameOrder[j]] >= 0f) == frontPass && touches(other.drop.state, state)) drawDropContent(c, other);
                    }
                });
            }
            if (!drawDropContent(canvas, gift)) return false;
        }
        return true;
    }

    private boolean overlapsEarlier(int index, boolean frontPass) {
        final com.th3nekit.finegram.profile.FGGiftDrops.State state = frameGifts[frameOrder[index]].drop.state;
        for (int j = 0; j < index; ++j) {
            final int o = frameOrder[j];
            final Gift other = frameGifts[o];
            if (other != null && (frameDepth[o] >= 0f) == frontPass && touches(other.drop.state, state)) return true;
        }
        return false;
    }

    private static boolean touches(com.th3nekit.finegram.profile.FGGiftDrops.State other, com.th3nekit.finegram.profile.FGGiftDrops.State state) {
        if (other.alpha <= 0f || other.radius <= 0.5f) return false;
        return Math.hypot(other.cx - state.cx, other.cy - state.cy) < other.extent() + state.extent() + state.radius * 0.5f;
    }

    private boolean drawDropContent(Canvas canvas, Gift gift) {
        final com.th3nekit.finegram.profile.FGGiftDrops.State state = gift.drop.state;
        if (!gift.drop.drawBody(canvas)) return false;
        final float grow01 = Utilities.clamp01(state.grow);
        final float t = state.time;
        final float ix = state.cx + state.pullX * 0.45f + state.radius * 0.07f * (float) Math.sin(t * 0.43f);
        final float iy = state.cy + state.pullY * 0.45f + state.radius * (0.03f * (float) Math.sin(t * 1.1f) + 0.06f * (float) Math.sin(t * 0.61f + 1f));
        gift.draw(canvas, ix, iy, state.radius * 0.95f * (1f + 0.2f * grow01) / dp(24), 5f * (float) Math.sin(t * 0.5f), state.alpha, 0f);
        gift.drop.drawFront(canvas);
        return true;
    }

    private boolean hasVisibleDrops(boolean frontPass) {
        for (int i = 0; i < frameCount; ++i) {
            if (frameGifts[i] != null && (frameDepth[i] >= 0f) == frontPass && frameAlpha[i] > 0.01f && frameRadius[i] > 0.5f) return true;
        }
        return false;
    }

    private float dropsBottom(boolean frontPass) {
        float bottom = 0f;
        for (int i = 0; i < frameCount; ++i) {
            if (frameGifts[i] == null || (frameDepth[i] >= 0f) != frontPass || frameAlpha[i] <= 0.01f) continue;
            bottom = Math.max(bottom, framePy[i] + frameRadius[i] * 2.1f);
        }
        return bottom;
    }

    private android.graphics.RenderNode recordBackdrop(boolean frontPass) {
        try {
            android.graphics.RenderNode node = (android.graphics.RenderNode) (frontPass ? frontNode : backNode);
            if (node == null) {
                node = new android.graphics.RenderNode(frontPass ? "fg_drops_front" : "fg_drops_back");
                if (frontPass) frontNode = node;
                else backNode = node;
            }
            final int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return null;
            node.setPosition(0, 0, w, h);
            final Canvas rc = node.beginRecording(w, h);
            try {
                backdrop.draw(rc, frontPass, dropsBottom(frontPass));
            } finally {
                node.endRecording();
            }
            return node;
        } catch (Throwable e) {
            org.telegram.messenger.FileLog.e(e);
            return null;
        }
    }

    private void drawFrontDrops(Canvas canvas) {
        if (!frameValid || getVisibility() != VISIBLE || gifts.isEmpty()) return;
        final float layerAlpha = getAlpha();
        if (layerAlpha <= 0f) return;
        if (frameLightAlpha > 0f) {
            dropLight.draw(canvas, frameLightCX, frameLightCY, frameLightHalfW, frameLightHalfH, frameLightCorner, frameLightAlpha * layerAlpha);
        }
        drawDropLayer(canvas, true, layerAlpha);
    }

    private android.view.VelocityTracker dropVelocity;
    private boolean spinClaimed, spinCandidate;
    private float dropDownX, dropDownY;

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) {
            clearFrame();
            if (this.bubbles && bubbleStyle()) {
                layoutBubbles();
            }
            return;
        }
        if (drawDrops(canvas)) return;
        clearFrame();
        final boolean useBubbles = bubbleStyle();
        if (this.bubbles && useBubbles) {
            layoutBubbles();
            drawBubbles(canvas, false);
            if (frontLayer != null) {
                frontLayer.invalidate();
            }
            return;
        }
        final float floatTime = android.os.SystemClock.uptimeMillis() / 1000f;

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = (avatarContainer.getWidth()) * avatarContainer.getScaleX();
        final float realH = (avatarContainer.getHeight()) * avatarContainer.getScaleY();

        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);


        canvas.save();
        canvas.clipRect(0, 0, getWidth(), expandY);

        final float acx = ax + aw / 2.0f;
        final float acy = ay + ah / 2.0f;

        final float realCX = realX + realW / 2.0f;
        final float realCY = realY + realH / 2.0f;

        float expandScale = expandY / maxExpandY;
        float closedAlpha = Utilities.clamp01((expandY - (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())) / dp(50));

        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final float enter = gift.animatedFloat.set(1.0f);
            float scale = lerp(0.5f, 1.0f, enter);
            final float alpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * (closedAlpha);

            float gx, gy;
            float delayValue;

            switch (gift.position) {
                case 0:
                    gx = acx / 2f - (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 1:
                    gx = acx * 2f / 3f - (dp(6) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0;
                    break;
                case 2:
                    gx = acx * 2f / 3f - (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0.9f;
                    break;
                case 3:
                    gx = acx * 1.5f + (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 4:
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0.9f;
                    break;
                default:
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0;
                    break;
            }

            final float collapseProgressWithEnter;
            if (isOpening || enter >= 1f) {
                collapseProgressWithEnter = collapseProgress;
            } else {
                collapseProgressWithEnter = Math.min(enter, collapseProgress);
            }

            final float delayFraction = 0.2f;
            final float maxDelayFraction = 1.6f * delayFraction;
            final float intervalFraction = 1f - maxDelayFraction;

            float delay = delayValue * delayFraction;
            float collapse = collapseProgressWithEnter >= 1f - delay ? 1f
                    : Utilities.clamp01((collapseProgressWithEnter - maxDelayFraction + delay) / intervalFraction);
            if (collapse < 1f) {
                gx = AndroidUtilities.lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = AndroidUtilities.lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = AndroidUtilities.lerp(scale / 2f, scale, collapse);
            }

            if (useBubbles) {
                final float settle = collapse * (1f - expandProgress);
                gx += (float) Math.cos(floatTime * 0.8f + i * 1.7f) * dp(3) * settle;
                gy += (float) Math.sin(floatTime * 1.1f + i * 2.3f) * dp(4) * settle;
                drawBubble(canvas, gx, gy, scale * gift.bounce.getScale(0.1f), alpha);
                gift.draw(canvas, gx, gy, scale * 0.9f, 0, alpha, 0.5f);
            } else {
                gift.draw(canvas, gx, gy, scale, 0, alpha, 1f);
            }
        }

        canvas.restore();
        if (useBubbles && org.telegram.messenger.SharedConfig.animationsEnabled()) postInvalidateOnAnimation();
    }

    private final ArrayList<Gift> sortedGifts = new ArrayList<>();
    private float avatarCX, avatarCY, avatarR;
    private boolean bubblesVisible;


    private void layoutBubbles() {
        sortedGifts.clear();
        bubblesVisible = !gifts.isEmpty() && expandProgress < 1.0f && collapseProgress > 0f;
        if (!bubblesVisible) {
            return;
        }
        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = avatarContainer.getWidth() * avatarContainer.getScaleX();
        final float realH = avatarContainer.getHeight() * avatarContainer.getScaleY();

        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);
        final float acx = ax + aw / 2f, acy = ay + ah / 2f;
        final float realCX = realX + realW / 2f, realCY = realY + realH / 2f;
        avatarCX = realCX;
        avatarCY = realCY;
        avatarR = realW / 2f;


        final float orbit = Math.min(aw / 2f * 2.5f, getWidth() / 2f - dp(BUBBLE_RADIUS) * (1f + ORBIT_PERSPECTIVE) - dp(8));
        final double turn = updateOrbitTurn();

        spinRadius = orbit / (1f - ORBIT_PERSPECTIVE * (float) Math.cos(ORBIT_ELEVATION));
        spinAreaCX = acx;
        spinAreaCY = acy + dp(4);
        spinAreaHalfW = spinAreaHalfH = 0;
        final float closedAlpha = Utilities.clamp01((expandY - (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())) / dp(50));
        final int places = Math.max(maxCount, 1);

        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final int place = Math.max(gift.position, 0);
            final float enter = gift.animatedFloat.set(1.0f);

            final float radius = orbit * ORBIT_SIZE[place % ORBIT_SIZE.length];
            final double angle = turn + 2 * Math.PI * place / places;
            final float u = (float) Math.cos(angle) * radius;
            final float v = (float) Math.sin(angle) * radius;
            final float depth = v * (float) Math.cos(ORBIT_ELEVATION) / radius;
            final float perspective = 1f / (1f - ORBIT_PERSPECTIVE * depth);
            final float sx = u * perspective, sy = v * (float) Math.sin(ORBIT_ELEVATION) * perspective;
            final double fullRoll = Math.toRadians(ORBIT_ROLL[place % ORBIT_ROLL.length]);


            final float maxPerspective = 1f / (1f - ORBIT_PERSPECTIVE * (float) Math.cos(ORBIT_ELEVATION));
            final float ea = radius * maxPerspective, eb = radius * (float) Math.sin(ORBIT_ELEVATION) * maxPerspective;
            final float bubble = dp(BUBBLE_RADIUS) * maxPerspective + dp(8);
            final float fullCos = (float) Math.cos(fullRoll), fullSin = (float) Math.sin(fullRoll);
            spinAreaHalfW = Math.max(spinAreaHalfW, (float) Math.hypot(ea * fullCos, eb * fullSin) + bubble);
            spinAreaHalfH = Math.max(spinAreaHalfH, (float) Math.hypot(ea * fullSin, eb * fullCos) + bubble);

            final double roll = fullRoll * rollFactor;
            final float cos = (float) Math.cos(roll), sin = (float) Math.sin(roll);
            float gx = acx + sx * cos - sy * sin;
            float gy = acy + dp(4) + sx * sin + sy * cos;
            float scale = lerp(0.5f, 1.0f, enter) * perspective;

            final float collapseWithEnter = isOpening || enter >= 1f ? collapseProgress : Math.min(enter, collapseProgress);
            final float delay = (place % 3) * 0.8f * 0.2f;
            final float collapse = collapseWithEnter >= 1f - delay ? 1f : Utilities.clamp01((collapseWithEnter - 0.32f + delay) / 0.68f);
            if (collapse < 1f) {
                gx = lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = lerp(scale / 2f, scale, collapse);
            }

            gift.bubbleX = gx;
            gift.bubbleY = gy;
            gift.bubbleScale = scale;
            gift.bubbleDepth = depth;

            gift.bubbleAlpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha * lerp(0.75f, 1f, (depth + 1f) / 2f);
            sortedGifts.add(gift);
        }
        Collections.sort(sortedGifts, (a, b) -> Float.compare(a.bubbleDepth, b.bubbleDepth));
    }

    private void drawBubbles(Canvas canvas, boolean front) {
        if (!bubblesVisible) {
            return;
        }
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), expandY);
        for (int i = 0; i < sortedGifts.size(); ++i) {
            final Gift gift = sortedGifts.get(i);
            if (gift.bubbleDepth >= 0 == front) {
                gift.drawBubble(canvas);
            }
        }
        canvas.restore();
        if (!front && (LiteMode.isEnabled(LiteMode.FLAG_PARTICLES) || spinVelocity != 0 || spinDragging)) {

            postInvalidateOnAnimation();
        }
    }

    public Gift getGiftUnder(float x, float y) {
        if (bubbles) {

            for (int i = sortedGifts.size() - 1; i >= 0; --i) {
                final Gift gift = sortedGifts.get(i);
                if (gift.bubbleAlpha <= 0f || !gift.bounds.contains(x, y)) continue;
                if (gift.bubbleDepth < 0 && Math.hypot(x - avatarCX, y - avatarCY) < avatarR) continue;
                return gift;
            }
            return null;
        }
        for (int i = 0; i < gifts.size(); ++i) {
            if (gifts.get(i).bounds.contains(x, y))
                return gifts.get(i);
        }
        return null;
    }


    private double orbitTurn;
    private long orbitTime;
    private float spinVelocity;
    private float spinRadius = 1f;
    private float spinAreaCX, spinAreaCY, spinAreaHalfW, spinAreaHalfH;

    private boolean spinTracking, spinDragging;
    private float spinDownX, spinDownY, spinLastX;
    private long spinLastTime;

    private float dragSpeed;
    private float rollFactor = 1f;
    private VelocityTracker spinTracker;


    private double updateOrbitTurn() {
        final boolean moving = LiteMode.isEnabled(LiteMode.FLAG_PARTICLES);
        final long now = AnimationUtils.currentAnimationTimeMillis();
        if (orbitTime == 0) {
            orbitTurn = moving ? 2 * Math.PI * (now % ORBIT_PERIOD) / ORBIT_PERIOD : 0;
            orbitTime = now;
            return orbitTurn;
        }
        final long dt = Math.max(0, Math.min(now - orbitTime, 100));
        orbitTime = now;
        if (!spinDragging && dt > 0) {
            if (spinVelocity != 0) {

                final float fade = (float) Math.exp(-dt / SPIN_FADE);
                orbitTurn += spinVelocity * SPIN_FADE * (1f - fade);
                spinVelocity *= fade;
                if (Math.abs(spinVelocity) < ORBIT_SPEED * 0.005f) {
                    spinVelocity = 0;
                }
            }
            if (moving) {
                orbitTurn += ORBIT_SPEED * dt;
            }
        }
        orbitTurn %= 2 * Math.PI;

        if (spinDragging && dt > 0 && now - spinLastTime > 40) {

            dragSpeed *= (float) Math.exp(-dt / 80f);
        }
        final float speed = spinDragging ? dragSpeed : (moving ? ORBIT_SPEED : 0f) + spinVelocity;
        final float ratio = Math.abs(speed) / ORBIT_SPEED;
        final float targetRoll = 1f / (1f + ROLL_BY_SPEED * Math.max(0f, ratio - 1f));
        if (dt > 0) {
            rollFactor += (targetRoll - rollFactor) * (1f - (float) Math.exp(-dt / ROLL_EASE));
        }
        if (Math.abs(rollFactor - targetRoll) > 0.001f) {

            postInvalidateOnAnimation();
        } else {
            rollFactor = targetRoll;
        }
        return orbitTurn;
    }


    public boolean isInSpinArea(float x, float y) {
        if (!bubbles || !active || !bubblesVisible || getVisibility() != VISIBLE || getAlpha() < 1f || expandProgress > 0f || collapseProgress < 1f || y > expandY) {
            return false;
        }
        return Math.abs(x - spinAreaCX) <= spinAreaHalfW && Math.abs(y - spinAreaCY) <= spinAreaHalfH;
    }

    public boolean isSpinning() {
        return spinDragging;
    }


    public boolean onSpinTouchEvent(MotionEvent e, float x, float y) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                spinDragging = false;
                spinTracking = isInSpinArea(x, y);
                if (spinTracking) {
                    spinDownX = x;
                    spinDownY = y;
                    if (spinTracker == null) {
                        spinTracker = VelocityTracker.obtain();
                    } else {
                        spinTracker.clear();
                    }
                    spinTracker.addMovement(e);

                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!spinTracking) {
                    return false;
                }
                if (spinTracker != null) {
                    spinTracker.addMovement(e);
                }
                if (!spinDragging) {
                    final float dx = x - spinDownX, dy = y - spinDownY;
                    final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        spinDragging = true;
                        dragSpeed = (LiteMode.isEnabled(LiteMode.FLAG_PARTICLES) ? ORBIT_SPEED : 0f) + spinVelocity;
                        spinVelocity = 0;
                        spinLastX = x;
                        spinLastTime = e.getEventTime();
                        invalidate();
                        return true;
                    } else if (Math.abs(dy) > slop) {
                        spinTracking = false;
                    }
                    return false;
                }

                final float delta = -(x - spinLastX) / spinRadius;
                orbitTurn += delta;
                final long eventDt = e.getEventTime() - spinLastTime;
                if (eventDt > 0) {
                    dragSpeed = lerp(dragSpeed, delta / eventDt, Math.min(1f, eventDt / 60f));
                }
                spinLastX = x;
                spinLastTime = e.getEventTime();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                final boolean dragging = spinDragging;
                if (dragging) {
                    float speed = 0;
                    if (spinTracker != null && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        spinTracker.addMovement(e);
                        spinTracker.computeCurrentVelocity(1);
                        speed = -spinTracker.getXVelocity() / spinRadius;
                    }
                    final float usual = LiteMode.isEnabled(LiteMode.FLAG_PARTICLES) ? ORBIT_SPEED : 0f;
                    spinVelocity = Utilities.clamp(speed, SPIN_MAX, -SPIN_MAX) - usual;
                    orbitTime = AnimationUtils.currentAnimationTimeMillis();
                    invalidate();
                }
                spinDragging = false;
                spinTracking = false;
                if (spinTracker != null) {
                    spinTracker.recycle();
                    spinTracker = null;
                }
                return dragging;
        }
        return spinDragging;
    }

    private Gift pressedGift;

    private boolean dropsTouch(MotionEvent event, boolean allowSpin) {
        if (!bubbleStyle() || !com.th3nekit.finegram.profile.FGGiftDrops.available() || !frameValid) return false;
        final float ox = (event.getX() - frameCX) / frameUnit, oy = (event.getY() - frameCY) / frameUnit;
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            final boolean inRing = Math.hypot(ox, oy) < 200f && Math.hypot(ox, oy) > com.th3nekit.finegram.profile.FGGiftOrbit.AVATAR_RADIUS
                    && expandProgress <= 0f && collapseProgress >= 1f;
            if (!orbit.touchBegan(ox, oy, event.getEventTime(), allowSpin && inRing)) return false;
            if (dropVelocity != null) dropVelocity.recycle();
            dropVelocity = android.view.VelocityTracker.obtain();
            dropVelocity.addMovement(event);
            spinCandidate = orbit.isSpinning();
            spinClaimed = false;
            dropDownX = event.getX();
            dropDownY = event.getY();
            if (orbit.isHolding() && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            return true;
        }
        if (!orbit.isHolding() && !orbit.isSpinning()) return false;
        if (dropVelocity != null) dropVelocity.addMovement(event);
        if (action == MotionEvent.ACTION_MOVE) {
            if (spinCandidate && !spinClaimed) {
                final float dx = Math.abs(event.getX() - dropDownX), dy = Math.abs(event.getY() - dropDownY);
                final int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (dx > slop && dx > dy) {
                    spinClaimed = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                } else if (dy > slop) {
                    orbit.touchEnded(ox, oy, 0f, 0f, event.getEventTime(), true);
                    return false;
                }
            }
            orbit.touchMoved(ox, oy);
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float vx = 0f, vy = 0f;
            if (dropVelocity != null) {
                dropVelocity.computeCurrentVelocity(1000);
                vx = dropVelocity.getXVelocity() / frameUnit;
                vy = dropVelocity.getYVelocity() / frameUnit;
                dropVelocity.recycle();
                dropVelocity = null;
            }
            final boolean cancelled = action == MotionEvent.ACTION_CANCEL;
            final com.th3nekit.finegram.profile.FGGiftOrbit.Satellite tapped = orbit.touchEnded(ox, oy, vx, vy, event.getEventTime(), cancelled);
            if (tapped != null) {
                final Gift gift = orbitGifts.get(tapped.id);
                if (gift != null) onGiftClick(gift);
            }
            spinCandidate = spinClaimed = false;
            invalidate();
            return true;
        }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!active) return false;
        if (dropsTouch(event, true)) return true;
        final Gift hit = getGiftUnder(event.getX(), event.getY());
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            pressedGift = hit;
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(true);
            }
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (pressedGift != hit && pressedGift != null) {
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            if (pressedGift != null) {
                onGiftClick(pressedGift);
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        } else if (event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        }
        return pressedGift != null;
    }

    public void onGiftClick(Gift gift) {
        Browser.openUrl(getContext(), "https://t.me/nft/" + gift.slug);
    }
}
