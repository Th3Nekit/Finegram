/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;

import java.util.ArrayList;
import java.util.Random;

public final class FGFireworksView extends View {

    private static final int[] COLORS = {0xFFFFD54F, 0xFFFF5252, 0xFF69F0AE, 0xFF40C4FF, 0xFFFF80AB, 0xFFB388FF, 0xFFFFFFFF};

    private static final class Spark {
        float x, y, vx, vy, life, age, size, spin, angle;
        int color;
        boolean confetti, trail;
    }

    private static final class Rocket {
        float x, y, vx, vy, targetY, delay;
        int color;
        boolean exploded;
    }

    private final ArrayList<Spark> sparks = new ArrayList<>();
    private final ArrayList<Rocket> rockets = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Random random = new Random();
    private long lastFrame;
    private boolean started;

    private FGFireworksView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    private static FGFireworksView attach(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.getWindow() == null) return null;
        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return null;
        FGFireworksView view = new FGFireworksView(activity);
        ((ViewGroup) decor).addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return view;
    }

    public static void show(Activity activity) {
        FGFireworksView view = attach(activity);
        if (view == null) return;
        view.post(() -> {
            int w = view.getWidth(), h = view.getHeight();
            for (int i = 0; i < 11; i++) {
                view.addRocket(w * (0.12f + 0.76f * view.random.nextFloat()), h, h * (0.12f + 0.3f * view.random.nextFloat()), i * 0.32f + view.random.nextFloat() * 0.2f);
            }
            view.start();
        });
    }

    public static void burst(Activity activity, View from) {
        FGFireworksView view = attach(activity);
        if (view == null) return;
        view.post(() -> {
            int[] at = new int[2];
            int[] own = new int[2];
            view.getLocationOnScreen(own);
            float x = view.getWidth() / 2f, y = view.getHeight() * 0.8f;
            if (from != null && from.isAttachedToWindow()) {
                from.getLocationOnScreen(at);
                x = at[0] - own[0] + from.getWidth() / 2f;
                y = at[1] - own[1] + from.getHeight() / 2f;
            }
            int h = view.getHeight();
            for (int i = 0; i < 4; i++) {
                float tx = view.getWidth() * (0.2f + 0.6f * view.random.nextFloat());
                view.addRocketFrom(x, y, tx, h * (0.18f + 0.22f * view.random.nextFloat()), i * 0.22f);
            }
            view.start();
        });
    }

    public static void confetti(Activity activity, View anchor, RectF area) {
        FGFireworksView view = attach(activity);
        if (view == null) return;
        view.post(() -> {
            int[] at = new int[2];
            int[] own = new int[2];
            view.getLocationOnScreen(own);
            float cx = view.getWidth() / 2f, cy = view.getHeight() / 2f;
            if (anchor != null && anchor.isAttachedToWindow()) {
                anchor.getLocationOnScreen(at);
                cx = at[0] - own[0] + (area != null ? area.centerX() : anchor.getWidth() / 2f);
                cy = at[1] - own[1] + (area != null ? area.centerY() : anchor.getHeight() / 2f);
            }
            for (int i = 0; i < 90; i++) {
                Spark s = new Spark();
                s.x = cx;
                s.y = cy;
                double angle = -Math.PI / 2 + (view.random.nextFloat() - 0.5f) * Math.PI * 1.4;
                float speed = AndroidUtilities.dp(260 + view.random.nextInt(420));
                s.vx = (float) Math.cos(angle) * speed;
                s.vy = (float) Math.sin(angle) * speed;
                s.life = 1.6f + view.random.nextFloat() * 0.9f;
                s.size = AndroidUtilities.dp(3 + view.random.nextInt(4));
                s.color = COLORS[view.random.nextInt(COLORS.length - 1)];
                s.confetti = true;
                s.spin = (view.random.nextFloat() - 0.5f) * 1400;
                s.angle = view.random.nextFloat() * 360;
                view.sparks.add(s);
            }
            view.start();
        });
    }

    private void addRocket(float x, float y, float targetY, float delay) {
        Rocket r = new Rocket();
        r.x = x;
        r.y = y;
        r.vx = (random.nextFloat() - 0.5f) * AndroidUtilities.dp(40);
        r.vy = -AndroidUtilities.dp(620 + random.nextInt(200));
        r.targetY = targetY;
        r.delay = delay;
        r.color = COLORS[random.nextInt(COLORS.length)];
        rockets.add(r);
    }

    private void addRocketFrom(float x, float y, float tx, float targetY, float delay) {
        Rocket r = new Rocket();
        r.x = x;
        r.y = y;
        float time = Math.max(0.35f, (y - targetY) / AndroidUtilities.dp(700));
        r.vx = (tx - x) / time;
        r.vy = -AndroidUtilities.dp(700);
        r.targetY = targetY;
        r.delay = delay;
        r.color = COLORS[random.nextInt(COLORS.length)];
        rockets.add(r);
    }

    private void explode(Rocket r) {
        int count = 46 + random.nextInt(24);
        int second = COLORS[random.nextInt(COLORS.length)];
        for (int i = 0; i < count; i++) {
            Spark s = new Spark();
            s.x = r.x;
            s.y = r.y;
            double angle = Math.PI * 2 * i / count + random.nextFloat() * 0.12;
            float speed = AndroidUtilities.dp(150 + random.nextInt(150));
            s.vx = (float) Math.cos(angle) * speed;
            s.vy = (float) Math.sin(angle) * speed;
            s.life = 1.1f + random.nextFloat() * 0.7f;
            s.size = AndroidUtilities.dp(1.6f + random.nextFloat() * 1.2f);
            s.color = random.nextFloat() < 0.75f ? r.color : second;
            s.trail = true;
            sparks.add(s);
        }
    }

    private void start() {
        if (started) return;
        started = true;
        lastFrame = System.nanoTime();
        AndroidUtilities.runOnUIThread(this::finish, 9000);
        invalidate();
    }

    private void finish() {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) parent.removeView(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        float gravity = AndroidUtilities.dp(420);
        for (int i = rockets.size() - 1; i >= 0; i--) {
            Rocket r = rockets.get(i);
            if (r.delay > 0) {
                r.delay -= dt;
                continue;
            }
            r.vy += gravity * 0.35f * dt;
            r.x += r.vx * dt;
            r.y += r.vy * dt;
            if (r.y <= r.targetY || r.vy >= 0) {
                explode(r);
                rockets.remove(i);
                continue;
            }
            paint.setColor(r.color);
            paint.setAlpha(230);
            canvas.drawCircle(r.x, r.y, AndroidUtilities.dp(2.4f), paint);
            paint.setAlpha(90);
            canvas.drawCircle(r.x - r.vx * 0.02f, r.y - r.vy * 0.02f, AndroidUtilities.dp(1.8f), paint);
            paint.setAlpha(40);
            canvas.drawCircle(r.x - r.vx * 0.04f, r.y - r.vy * 0.04f, AndroidUtilities.dp(1.4f), paint);
        }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.age += dt;
            if (s.age >= s.life) {
                sparks.remove(i);
                continue;
            }
            float drag = s.confetti ? 1.6f : 1.1f;
            s.vx -= s.vx * drag * dt;
            s.vy -= s.vy * drag * dt;
            s.vy += gravity * (s.confetti ? 0.9f : 0.45f) * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            float t = s.age / s.life;
            float alpha = t < 0.7f ? 1f : 1f - (t - 0.7f) / 0.3f;
            paint.setColor(s.color);
            if (s.confetti) {
                s.angle += s.spin * dt;
                paint.setAlpha((int) (255 * alpha));
                canvas.save();
                canvas.translate(s.x, s.y);
                canvas.rotate(s.angle);
                float squash = Math.abs((float) Math.cos(Math.toRadians(s.angle * 1.7f)));
                rect.set(-s.size, -s.size * 0.55f * squash, s.size, s.size * 0.55f * squash);
                canvas.drawRoundRect(rect, s.size * 0.25f, s.size * 0.25f, paint);
                canvas.restore();
            } else {
                float twinkle = t > 0.45f ? (0.55f + 0.45f * (float) Math.sin(s.age * 38 + s.x)) : 1f;
                paint.setAlpha((int) (255 * alpha * twinkle));
                canvas.drawCircle(s.x, s.y, s.size, paint);
                if (s.trail) {
                    paint.setAlpha((int) (70 * alpha));
                    canvas.drawCircle(s.x - s.vx * 0.03f, s.y - s.vy * 0.03f, s.size * 0.8f, paint);
                }
            }
        }
        if (rockets.isEmpty() && sparks.isEmpty()) {
            if (started) post(this::finish);
            return;
        }
        invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        return false;
    }
}
