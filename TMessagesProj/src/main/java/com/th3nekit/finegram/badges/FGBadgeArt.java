/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import static com.th3nekit.finegram.badges.FGBadgeShapes.*;

import android.graphics.Canvas;

final class FGBadgeArt extends FGBadgePen {

    static final int COUNT = 141;
    static final int[] GROUPS = {1, 16, 28, 41, 53, 65, 77, 97, 109, 117};

    private static final double GLYPH_PERIOD = 2.6;
    private static final double SPIN_PERIOD = 10;
    private static final double MORPH_PERIOD = 3.8;
    private static final double CHAIN_PERIOD = 7;
    private static final double ICON_OFFSET = 0.37;
    private static final String PLANE = "M20.1,4.1L21,4.1L21.4,4.4L21.5,5.6L19.6,17.8L19,19.4L18.5,19.9L17.8,19.9L16.6,19.3L10.8,15.2L11,14.3L16.9,8.5L16.7,8L16.3,8L9.1,12.9L7.7,13.6L6.3,13.6L5.2,13.3L3.5,12.8L2.5,12.2L2.6,11.5L3.9,10.8L15.3,5.9Z";

    static float span(int icon) {
        switch (icon) {
            case 109:
                return 36;
            case 110:
                return 37;
            case 111:
            case 112:
                return 42;
            case 113:
                return 43;
            case 114:
                return 29;
            case 115:
                return 39;
            case 116:
                return 33;
            case 140:
                return 64;
            case 141:
                return 48;
            default:
                return 24;
        }
    }

    void draw(Canvas canvas, int icon, int color, double seconds) {
        double t = 0;
        spin = morph = sequence = lap = 0;
        if (seconds > 0) {
            final double time = seconds + icon * ICON_OFFSET;
            spin = TAU * time / SPIN_PERIOD;
            morph = (1 - Math.cos(TAU * time / MORPH_PERIOD)) / 2;
            sequence = time / CHAIN_PERIOD % 1;
            lap = (int) (time / GLYPH_PERIOD) % 4;
            t = time / GLYPH_PERIOD % 1;
        }
        start(canvas, color);
        if (icon <= 15) {
            developer(icon, t);
        } else if (icon <= 27) {
            official(icon, t);
        } else if (icon <= 40) {
            supporter(icon, t);
        } else if (icon <= 52) {
            tester(icon, t);
        } else if (icon <= 64) {
            plugins(icon, t);
        } else if (icon <= 76) {
            helper(icon, t);
        } else if (icon <= 96) {
            plain(icon, t);
        } else if (icon <= 108) {
            faces(icon, t);
        } else if (icon <= 116) {
            labels(icon, t);
        } else {
            hunter(icon, t);
        }
    }

    private void developer(int icon, double t) {
        switch (icon) {
            case 1:
                shape(COOKIE9, 11.4, spin, COOKIE12, morph);
                cut();
                push(0, 0, 0.92, 0.92, 0);
                brackets(t);
                pop();
                pop();
                break;
            case 2:
                shape(SQUARE, 11.8, spin, COOKIE4, 0.7 * morph);
                cut();
                prompt(t);
                pop();
                break;
            case 3:
                shape(HEXAGON, 11.6, spin, SUNNY, morph);
                cut();
                push(0, 0, 1 + 0.2 * pulse(part(t, 0.2, 0.6)), 1 + 0.2 * pulse(part(t, 0.2, 0.6)), 0);
                bolt(t);
                pop();
                pop();
                break;
            case 4: {
                final double o = 0.9 + 1.5 * pulse(t);
                push(o * Math.cos(-Math.PI / 2), o * Math.sin(-Math.PI / 2), 1, 1, 0);
                poly(1, 0, -10, 8.6, -5, 0, 0, -8.6, -5);
                pop();
                push(o * Math.cos(Math.PI / 6), o * Math.sin(Math.PI / 6), 1, 1, 0);
                poly(1, 0, 0, 8.6, -5, 8.6, 4.6, 0, 9.6);
                pop();
                push(o * Math.cos(Math.PI * 5 / 6), o * Math.sin(Math.PI * 5 / 6), 1, 1, 0);
                poly(1, 0, 0, -8.6, -5, -8.6, 4.6, 0, 9.6);
                pop();
                break;
            }
            case 5:
                shape(GEAR, 11.6, spin);
                cut();
                shape(CIRCLE, 4.2, spin, COOKIE4, morph);
                pop();
                break;
            case 6:
                push(0, 0.4 - 1.4 * pulse(t), 1.62, 1.62, 0.16 * Math.sin(TAU * t) * (1 - t));
                crown();
                pop();
                break;
            case 7:
                for (int i = -1; i <= 1; i++) {
                    for (int k = 0; k < 4; k++) {
                        push(0, 0, 1, 1, k * Math.PI / 2);
                        final double g = 1.3 * pulse(part(t, 0.1 * (i + 1), 0.5 + 0.1 * (i + 1)));
                        line(2, i * 4.3, -7, i * 4.3, -9.6 - g);
                        pop();
                    }
                }
                box(-7.8, -7.8, 15.6, 15.6, 4);
                cut();
                shape(SQUARE, 4.4, spin, DIAMOND, 0);
                pop();
                break;
            case 8:
                outline(COOKIE7, 2.1, 10.4, spin);
                push(0, 0, 0.8, 0.8, 0);
                brackets(t, 2.7);
                pop();
                break;
            case 9:
                fade(0.38);
                shape(COOKIE6, 11.6, spin, CIRCLE, morph);
                pop();
                braces(t);
                break;
            case 10:
                push(0, 0, 1.42, 1.42, 0);
                brackets(t, 2.4);
                pop();
                break;
            case 11: {
                final double p = 2.6 * pulse(t);
                final double j = 0.7 * Math.sin(TAU * 5 * t) * pulse(t);
                push(p + j * 0.4, -p - j * 0.4, 1, 1, EIGHTH);
                fill("M0,-12.4C3.6,-9.4 4.8,-5.6 4.8,-1.6V4.4H-4.8V-1.6C-4.8,-5.6 -3.6,-9.4 0,-12.4Z");
                poly(1.2, -5.8, -1.4, -9.4, 3, -9.4, 7.4, -5.8, 5);
                poly(1.2, 5.8, -1.4, 9.4, 3, 9.4, 7.4, 5.8, 5);
                cut();
                dot(0, -3.6, 2.1);
                pop();
                line(2.5, 0, 7.4, 0, 9.4 + 3 * pulse(t));
                pop();
                break;
            }
            case 12: {
                final double k = t == 0 ? 1 : ease(part(t, 0.1, 0.7));
                line(2.4, -5.4, -5, -5.4, 5);
                stroke(2.4, "M-5.4,4.4C-5.4,-.4 5.8,2.4 5.8,-3");
                dot(-5.4, -7.6, 3);
                dot(-5.4, 7.6, 3);
                dot(5.8, -5.2, 3 + 1.2 * pulse(t));
                if (t > 0 && k < 1) {
                    dot(-5.4, mix(7.6, -7.6, k), 3.9 * pulse(k));
                }
                cut();
                dot(-5.4, -7.6, 1.1);
                dot(-5.4, 7.6, 1.1);
                dot(5.8, -5.2, 1.1);
                pop();
                break;
            }
            case 13: {
                final String d = "M0,0C-2.4,-3.4 -4.2,-4.8 -6.2,-4.8A4.8,4.8 0 0 0 -6.2,4.8C-4.2,4.8 -2.4,3.4 0,0C2.4,-3.4 4.2,-4.8 6.2,-4.8A4.8,4.8 0 0 1 6.2,4.8C4.2,4.8 2.4,3.4 0,0Z";
                push(0, 0, 0.95, 0.95, 0);
                stroke(3, d);
                if (t > 0) {
                    final double a = TAU * ease(t);
                    final double px = 9.2 * Math.sin(a);
                    final double py = 5 * Math.sin(2 * a) * 0.98;
                    cut();
                    dot(px, py, 3.3 * pulse(t));
                    pop();
                    dot(px, py, 2.1 * pulse(t));
                }
                pop();
                break;
            }
            case 14:
                shape(COOKIE9, 11.6, spin);
                cut();
                push(0, 0, 1, 1, EIGHTH + 1.2 * pulse(t));
                ring(2.3, 0, -3.6, 2.7, 0, TAU);
                line(2.3, 0, -0.6, 0, 6.6);
                line(2.1, 0, 6.2, 2.8, 6.2);
                line(2.1, 0, 3, 2.3, 3);
                pop();
                pop();
                break;
            case 15:
                box(-10.6, -9.2, 21.2, 18.4, 5);
                cut();
                dot(-6.4, -5.4, 1.15);
                dot(-2.9, -5.4, 1.15);
                push(-1, 2.4, 0.78, 0.78, 0);
                prompt(t);
                pop();
                pop();
                break;
        }
    }

    private void official(int icon, double t) {
        switch (icon) {
            case 16:
                shape(COOKIE9, 11.4, spin);
                cut();
                fly(t, 0.68);
                pop();
                break;
            case 17:
                shape(CLOVER4, 11.8, spin, COOKIE4, morph);
                cut();
                fly(t, 0.7);
                pop();
                break;
            case 18: {
                final double p = 1.5 * Math.sin(TAU * t) * (1 - t);
                push(p - 0.2, -p * 0.75, 1.06, 1.06, -0.12 * pulse(t));
                plane();
                pop();
                break;
            }
            case 19:
                fade(0.38);
                shape(SUNNY, 11.8, spin);
                pop();
                push(1.6 * pulse(t), -1.2 * pulse(t), 0.76, 0.76, 0);
                plane();
                pop();
                break;
            case 20:
                shape(SOFTBURST, 11.8, spin, COOKIE9, morph);
                cut();
                check(t);
                pop();
                break;
            case 21:
                shape(COOKIE4, 11.8, spin, CIRCLE, morph);
                cut();
                letterF(t);
                pop();
                break;
            case 22:
                shape(CIRCLE, 11.4, spin, COOKIE7, morph);
                cut();
                push(-1.1, 0, 0.86, 0.86, -0.14 * Math.sin(TAU * 2 * t) * (1 - t));
                mega(t);
                pop();
                pop();
                break;
            case 23:
                outline(COOKIE9, 2.2, 10.4, spin);
                push(0, 0, 0.95, 0.95, 0);
                check(t, 2.7);
                pop();
                break;
            case 24:
                push(0, -0.6, 1, 1, 0.34 * Math.sin(TAU * 2.5 * t) * (1 - t));
                fill("M0,-10.4C-5,-10.4 -7.2,-6.8 -7.2,-3V1.6L-9.4,5.2C-9.9,6.2 -9.4,7 -8.4,7H8.4C9.4,7 9.9,6.2 9.4,5.2L7.2,1.6V-3C7.2,-6.8 5,-10.4 0,-10.4Z");
                stroke(2.6, "M-2.4,10Q0,11.6 2.4,10");
                pop();
                break;
            case 25: {
                shape(CIRCLE, 11);
                final double k = Math.cos(spin * 2);
                cut();
                width(1.9);
                begin();
                ellipse(0, 0, 4.6 * Math.abs(k) + 0.01, 11.4, 0, 0, TAU);
                strokePath();
                line(1.9, -12, -3.6, 12, -3.6);
                line(1.9, -12, 3.6, 12, 3.6);
                pop();
                break;
            }
            case 26:
                push(0, -0.6 * pulse(t), 0.93, 0.93, 0.5 + 0.2 * Math.sin(TAU * t) * (1 - t));
                line(2.6, -4.6, -9.4, 4.6, -9.4);
                fill("M-3.6,-9.4H3.6L4.2,-2.4C6.4,-1.2 7.4,.8 7.4,2.2C7.4,3 7,3.4 6.2,3.4H-6.2C-7,3.4 -7.4,3 -7.4,2.2C-7.4,.8 -6.4,-1.2 -4.2,-2.4Z");
                line(2.4, 0, 3, 0, 10.6);
                pop();
                break;
            case 27:
                fade(0.38);
                shape(COOKIE4, 11.8, spin);
                pop();
                push(1.6 * pulse(t), -1.2 * pulse(t), 0.8, 0.8, 0);
                plane();
                pop();
                break;
        }
    }

    private void supporter(int icon, double t) {
        switch (icon) {
            case 28:
                push(0, 0.2, 1.46 * beat(t), 1.46 * beat(t), 0);
                heart();
                pop();
                break;
            case 29:
                shape(COOKIE7, 11.6, spin);
                cut();
                push(0, 0.5, 0.92 * beat(t), 0.92 * beat(t), 0);
                heart();
                pop();
                pop();
                break;
            case 30: {
                final double g = 0.5 + 1.1 * pulse(t);
                push(0, 0.5, 1, 1, 0);
                poly(0.9, -6, -9.4, -1.6 - g * 0.4, -9.4, -3.8, -3.6 - g * 0.4, -10.8, -3.6 - g * 0.4);
                poly(0.9, 6, -9.4, 1.6 + g * 0.4, -9.4, 3.8, -3.6 - g * 0.4, 10.8, -3.6 - g * 0.4);
                poly(0.8, 0, -9.2 - g * 0.6, 2.7, -3.6 - g * 0.4, -2.7, -3.6 - g * 0.4);
                poly(0.9, -10.6 - g * 0.3, -1.7 + g * 0.3, -3.9 - g * 0.3, -1.7 + g * 0.3, -1.2 - g * 0.3, 8.2);
                poly(0.9, 10.6 + g * 0.3, -1.7 + g * 0.3, 3.9 + g * 0.3, -1.7 + g * 0.3, 1.2 + g * 0.3, 8.2);
                poly(0.9, -2.7, -1.7 + g * 0.3, 2.7, -1.7 + g * 0.3, 0, 9.2);
                pop();
                break;
            }
            case 31:
                shape(COOKIE12, 11.4, spin);
                cut();
                push(0, 0.4, 0.96, 0.96, 0);
                cup(t);
                pop();
                pop();
                break;
            case 32:
                push(0, 0, 1.6 * (1 - 0.05 * Math.sin(TAU * 3 * t)), 1.6 * (1 + 0.06 * Math.sin(TAU * 3 * t)), 0.05 * Math.sin(TAU * 2 * t));
                flame();
                pop();
                cut();
                push(0, 5.6, 0.62, 0.62 + 0.12 * Math.sin(TAU * 3 * t), 0);
                flame();
                pop();
                pop();
                break;
            case 33:
                push(0, 0.7, 1.46, 1.46, 0);
                gift(t);
                pop();
                break;
            case 34:
                shape(STAR5, 11.8, spin, COOKIE6, 0.5 * morph);
                break;
            case 35:
                fade(0.38);
                shape(CLOVER8, 11.8, spin);
                pop();
                push(0, 0.4, 0.98 * beat(t), 0.98 * beat(t), 0);
                heart();
                pop();
                break;
            case 36:
                push(0, -1.2 * pulse(t), 1, 1, 0.1 * Math.sin(TAU * 2 * t) * (1 - t));
                stroke(2.2, "M-6,-7.4H-9.6C-9.6,-3 -8,-.6 -4.6,-.2M6,-7.4H9.6C9.6,-3 8,-.6 4.6,-.2");
                fill("M-6.4,-10.2H6.4V-3.4C6.4,1 3.6,3.2 0,3.2C-3.6,3.2 -6.4,1 -6.4,-3.4Z");
                line(2.8, 0, 2, 0, 8);
                line(3, -4.4, 9, 4.4, 9);
                cut();
                push(0, -3.8, 1 + 0.3 * pulse(t), 1 + 0.3 * pulse(t), 0);
                shape(STAR5, 3.1);
                pop();
                pop();
                pop();
                break;
            case 37:
                poly(1, -7.4, -11, -2.4, -11, 1.8, -3, -2.8, -1);
                poly(1, 7.4, -11, 2.4, -11, -1.8, -3, 2.8, -1);
                cut();
                dot(0, 3.8, 9.2);
                pop();
                push(0, 3.8, 1, 1, 0);
                shape(COOKIE9, 7.6, spin);
                cut();
                shape(STAR5, 4, -spin);
                pop();
                pop();
                break;
            case 38: {
                final double k = t == 0 ? 1 : Math.max(0.12, Math.abs(Math.cos(TAU * t)));
                push(0, -0.8 * pulse(t), k, 1, 0);
                shape(CIRCLE, 11);
                cut();
                shape(SPARK, 7.2);
                pop();
                pop();
                break;
            }
            case 39: {
                final double s = 1 - 0.22 * pulse(t);
                stroke(2.5, "M0,10.4V.4");
                push(0, 1.6, s, s, 0.12 * Math.sin(TAU * t));
                fill("M0,0C-7,.6 -10.4,-3.2 -10.4,-9.4C-4.2,-9.4 -.4,-6.4 0,0Z");
                pop();
                push(0, 4.4, s, s, -0.12 * Math.sin(TAU * t));
                fill("M0,0C6.6,.4 9.8,-3 9.8,-8.6C4,-8.6 .4,-6 0,0Z");
                pop();
                line(2.5, -5, 10.4, 5, 10.4);
                break;
            }
            case 40: {
                final double s = 0.2 * Math.sin(TAU * 1.5 * t) * (1 - t);
                push(1.4, -9, 1, 1, s);
                stroke(2, "M0,0C-1.6,4 -5,6.4 -7,9.6M0,0C1.6,4 3.6,7.4 4,11");
                dot(-7, 12.4, 4.6);
                dot(4.6, 14.4, 4.6);
                cut();
                dot(-8.4, 11, 1.1);
                dot(3.2, 13, 1.1);
                pop();
                fill("M0,-.4C3,-3.4 6.6,-2.8 8.8,-.2C5.8,2.2 2.4,2.2 0,-.4Z");
                pop();
                break;
            }
        }
    }

    private void tester(int icon, double t) {
        switch (icon) {
            case 41:
                shape(COOKIE6, 11.8, spin);
                cut();
                push(0, 0, 0.84, 0.84, 0.24 * Math.sin(TAU * t) * (1 - t));
                flask();
                pop();
                pop();
                break;
            case 42:
                push(0, 0, 1.55, 1.55, 0.16 * Math.sin(TAU * t) * (1 - t));
                flask();
                cut();
                if (t == 0) {
                    dot(-1.5, 3.6, 1.15);
                    dot(1.7, 2.2, 0.8);
                } else {
                    bubbles(t);
                }
                pop();
                pop();
                break;
            case 43:
                push(0, 0, 1.45, 1.45, 0.1 * Math.sin(TAU * 2 * t));
                beetle(t);
                cut();
                line(1.2, -2.6, -1.5, 2.6, -1.5);
                line(1.2, 0, -0.8, 0, 7);
                pop();
                pop();
                break;
            case 44:
                shape(PENTAGON, 11.8, spin);
                cut();
                push(0, 0.6, 0.84, 0.84, 0.18 * Math.sin(TAU * 2 * t));
                beetle(t);
                pop();
                pop();
                break;
            case 45:
                shape(SQUARE, 11.8, spin, CIRCLE, 0.8 * morph);
                cut();
                push(0, 0, 0.9, 0.9, -0.2 * pulse(t));
                beta();
                pop();
                pop();
                break;
            case 46:
                push(0, 0, 1.52, 1.52, 0);
                eyeShape(t);
                cut();
                dot(1.6 * Math.sin(TAU * part(t, 0.55, 1)), 0, 2.7);
                pop();
                dot(1.6 * Math.sin(TAU * part(t, 0.55, 1)), 0, 1.05);
                pop();
                break;
            case 47: {
                final double p = pulse(t);
                outline(CIRCLE, 2.4, 9.8 - 1.6 * p);
                dot(0, 0, 3.4 + 1.6 * p);
                for (int k = 0; k < 4; k++) {
                    push(0, 0, 1, 1, k * Math.PI / 2 + spin);
                    cut();
                    line(3.4, 0, -11.4, 0, -8);
                    pop();
                    line(2.2, 0, -10.6, 0, -7.6);
                    pop();
                }
                break;
            }
            case 48:
                push(-0.4, 0.3, 0.93, 0.93, 0.55 + 0.3 * Math.sin(TAU * t) * (1 - t));
                fade(0.38);
                box(-4, -8.4, 8, 18.8, 4);
                pop();
                line(2.6, -5, -9.2, 5, -9.2);
                begin();
                roundRect(-4, 0.4 - 2 * pulse(t), 8, 10 + 2 * pulse(t), 1, 1, 4, 4);
                fillPath();
                cut();
                dot(0.8, 4.4 - 3 * pulse(t), 1.2);
                pop();
                pop();
                break;
            case 49: {
                final double a = TAU * t;
                push(t != 0 ? 1.8 * Math.sin(a) * (1 - t) : 0, t != 0 ? 1.8 * (1 - Math.cos(a)) * -0.5 * (1 - t) : 0, 1, 1, 0);
                width(3);
                begin();
                arc(-2, -2, 7, 0, TAU);
                strokePath();
                line(3.8, 4, 4, 9.2, 9.2);
                ring(1.9, -2, -2, 3.2, Math.PI * 1.02, Math.PI * 1.5);
                pop();
                break;
            }
            case 50: {
                final double k = t == 0 ? 1 : 1 - 0.6 * pulse(part(t, 0.05, 0.2)) - 0.6 * pulse(part(t, 0.24, 0.4));
                fade(Math.max(0.35, k));
                fill("M0,-10.8C-4.8,-10.8 -7.9,-7.4 -7.9,-3.2C-7.9,-.2 -6.2,1.6 -4.8,3C-4,3.8 -3.8,4.8 -3.8,5.6H3.8C3.8,4.8 4,3.8 4.8,3C6.2,1.6 7.9,-.2 7.9,-3.2C7.9,-7.4 4.8,-10.8 0,-10.8Z");
                pop();
                line(2, -2.8, 8, 2.8, 8);
                line(1.9, -1.2, 10.9, 1.2, 10.9);
                cut();
                push(0, -2.6, 0.62, 0.62, 0);
                bolt(t);
                pop();
                pop();
                break;
            }
            case 51:
                push(0, 0, 1, 1, 0.16 * Math.sin(TAU * 2 * t) * (1 - t));
                poly(1.4, -2.1, -10.4, 2.1, -10.4, 6.8, 7, -6.8, 7);
                line(2.8, -9, 8.8, 9, 8.8);
                cut();
                poly(0, -7, -3.6, 7, -3.6, 7, -1.2, -7, -1.2);
                poly(0, -9, 1.8, 9, 1.8, 9, 4.2, -9, 4.2);
                pop();
                pop();
                break;
            case 52:
                push(0, 0, 0.93, 0.93, Math.PI * spring(part(t, 0.1, 0.8)));
                line(2.6, -6.6, -9.6, 6.6, -9.6);
                line(2.6, -6.6, 9.6, 6.6, 9.6);
                fill("M-6,-8.4H6C6,-3.6 2.4,-2.2 1.4,0C2.4,2.2 6,3.6 6,8.4H-6C-6,3.6 -2.4,2.2 -1.4,0C-2.4,-2.2 -6,-3.6 -6,-8.4Z");
                pop();
                break;
        }
    }

    private void plugins(int icon, double t) {
        switch (icon) {
            case 53:
                push(-1.2, 0, 1.52, 1.52, 0.35 * Math.sin(TAU * t) * (1 - t));
                puzzle();
                pop();
                break;
            case 54:
                shape(COOKIE9, 11.6, spin);
                cut();
                push(-0.8, 0.2, 0.86, 0.86, 0.4 * Math.sin(TAU * t) * (1 - t));
                puzzle();
                pop();
                pop();
                break;
            case 55: {
                final double g = spring(part(t, 0.1, 0.8));
                push(0, 0, 1, 1, 0);
                box(-10.2, -10.2, 9, 9, 2.8);
                box(-10.2, 1.2, 9, 9, 2.8);
                box(1.2, 1.2, 9, 9, 2.8);
                push(5.7, -5.7, 1, 1, TAU / 4 * g);
                shape(CIRCLE, 4.8, spin, COOKIE4, morph);
                pop();
                pop();
                break;
            }
            case 56:
                box(-10.2, -10.2, 9, 9, 2.8);
                box(-10.2, 1.2, 9, 9, 2.8);
                box(1.2, 1.2, 9, 9, 2.8);
                push(5.7, -5.7, 1 + 0.2 * pulse(t), 1 + 0.2 * pulse(t), TAU / 4 * spring(part(t, 0.1, 0.8)));
                line(2.7, -3.5, 0, 3.5, 0);
                line(2.7, 0, -3.5, 0, 3.5);
                pop();
                break;
            case 57:
                shape(CLOVER8, 11.8, spin);
                cut();
                push(0, 0.2, 0.9, 0.9, 0);
                plug(t);
                pop();
                pop();
                break;
            case 58:
                push(0, 0, 1, 1, 0.14 * Math.sin(TAU * t) * (1 - t));
                line(3.7, -8.4, 8.8, 1.6, -1.2);
                spark(4.6, -4.6, 5.6, spin);
                pop();
                spark(-5.6, -6, 3.2 * (1 - 0.7 * pulse(t)), 0);
                spark(8.4, 6.4, 3 * (1 - 0.7 * pulse(part(t, 0.2, 1))), 0);
                break;
            case 59: {
                final double o = 2 * pulse(t);
                fade(0.3);
                poly(1.6, 0, -1.2 + o, 10.6, 4.4 + o, 0, 10 + o, -10.6, 4.4 + o);
                pop();
                fade(0.6);
                poly(1.6, 0, -5.2, 10.6, 0.4, 0, 6, -10.6, 0.4);
                pop();
                poly(1.6, 0, -10 - o, 10.6, -4.4 - o, 0, 1.2 - o, -10.6, -4.4 - o);
                break;
            }
            case 60:
                outline(SQUARE, 2.2, 10.6, spin, COOKIE4, morph);
                push(0, 0, 1, 1, TAU / 4 * spring(part(t, 0.1, 0.85)));
                box(-4.6, -4.6, 4, 4, 1.1);
                box(-4.6, 0.6, 4, 4, 1.1);
                box(0.6, 0.6, 4, 4, 1.1);
                dot(2.6, -2.6, 2.1);
                pop();
                break;
            case 61: {
                push(0, 0, 1, 1, 0.4 * Math.sin(TAU * t) * (1 - t));
                fill("M0,-10.8C-6.4,-10.8 -11,-6 -11,0C-11,6 -6.4,10.8 -.6,10.8C1.4,10.8 2.4,9.4 2.4,8C2.4,6.4 1.4,6 1.4,4.8C1.4,3.4 2.6,2.8 4,2.8H6.6C9.4,2.8 11,1 11,-1.4C11,-7 6,-10.8 0,-10.8Z");
                cut();
                final double[][] items = {{-6.4, 1.2}, {-5, -4.6}, {0.4, -7}, {5.8, -4}};
                for (int i = 0; i < items.length; i++) {
                    final double[] p = items[i];
                    dot(p[0], p[1], 1.75 + 0.7 * pulse(part(t, i * 0.12, 0.4 + i * 0.12)));
                }
                pop();
                pop();
                break;
            }
            case 62:
                push(0, 0, 1, 1, EIGHTH + 0.35 * Math.sin(TAU * t) * (1 - t));
                box(-1.9, -12.6, 3.8, 12.6, 1.9);
                box(-3.4, -0.6, 6.8, 3.4, 0.8);
                fill("M-3.4,4H3.4C5.2,7.4 2.8,9 1.6,10.4C.8,11.4 .6,12.4 0,13.2C-3.6,12.2 -5.4,7.8 -3.4,4Z");
                pop();
                break;
            case 63:
                push(-1.2 * pulse(t), 1.2 * pulse(t), 0.94, 0.94, -EIGHTH);
                stroke(5, "M-6.2,-7V0A6.2,6.2 0 0 0 6.2,0V-7");
                cut();
                line(1.6, -10, -4.4, -2.4, -4.4);
                line(1.6, 2.4, -4.4, 10, -4.4);
                pop();
                if (t > 0) {
                    final double k = ease(part(t, 0.12, 0.6));
                    dot(0, mix(-9.5, -1.6, k), 2 * pulse(part(t, 0.04, 0.95)));
                }
                pop();
                break;
            case 64:
                shape(CLOVER4, 11.8, spin);
                cut();
                push(0, 0, 1, 1, -spin);
                line(3, -4, 0, 4, 0);
                line(3, 0, -4, 0, 4);
                pop();
                pop();
                break;
        }
    }

    private void helper(int icon, double t) {
        switch (icon) {
            case 65:
                shape(SPARK, 11.8, spin, COOKIE4, 0.35 * morph);
                break;
            case 66:
                spark(-2, 1.8, 9.6, spin);
                spark(7.4, -7, 4.4 * (1 - 0.75 * pulse(t)), 0);
                break;
            case 67:
                shape(COOKIE12, 11.4, spin);
                cut();
                shape(SPARK, 8.2, -spin);
                pop();
                break;
            case 68:
                push(0, 0, 1, 1, spin);
                outline(CIRCLE, 5.4, 8.4);
                cut();
                for (int k = 0; k < 4; k++) {
                    push(0, 0, 1, 1, k * Math.PI / 2 + EIGHTH);
                    line(1.3, -1.7, -12, -1.7, -5);
                    line(1.3, 1.7, -12, 1.7, -5);
                    pop();
                }
                pop();
                pop();
                break;
            case 69:
                push(0, 0, 1.56, 1.56, 0);
                shield();
                pop();
                cut();
                push(0, 0, 0.98, 0.98, 0);
                check(t, 2.8);
                pop();
                pop();
                break;
            case 70:
                push(0, -0.6, 1.52, 1.52, 0);
                bubble();
                cut();
                for (int i = 0; i < 3; i++) {
                    dot((i - 1) * 3.3, -0.8 - 1.5 * pulse(part(t, i * 0.14, 0.45 + i * 0.14)), 1.15);
                }
                pop();
                pop();
                break;
            case 71:
                shape(COOKIE7, 11.8, spin);
                cut();
                push(0, -0.2 + 0.6 * Math.sin(TAU * 2 * t) * (1 - t), 0.94, 0.94, 0);
                phones();
                pop();
                pop();
                break;
            case 72:
                fade(0.38);
                push(0, 0, 1.56, 1.56, 0);
                shield();
                pop();
                pop();
                push(0, -0.2, 0.95 * beat(t), 0.95 * beat(t), 0);
                shape(STAR5, 6.6, spin);
                pop();
                break;
            case 73:
                push(0, -1 * pulse(t), 1, 1, -0.28 * pulse(t));
                box(-10.8, -1.6, 4.8, 11.6, 1.8);
                fill("M-4.6,-.6L-.6,-9.4C-.2,-10.4 .6,-10.8 1.6,-10.6C3.4,-10.2 4,-8.8 3.6,-7L2.8,-3.4H8C10,-3.4 11.2,-1.8 10.8,0L9.2,7C8.8,8.8 7.6,10 5.8,10H-1.4C-3.4,10 -4.6,8.8 -4.6,7Z");
                pop();
                break;
            case 74: {
                final double[][] items = {{-8, -1.6, 2.5, 3.2}, {-3, -7, 2.6, 3.5}, {3, -7, 2.6, 3.5}, {8, -1.6, 2.5, 3.2}};
                for (int i = 0; i < items.length; i++) {
                    final double[] p = items[i];
                    oval(p[0], p[1], p[2] * (1 + 0.22 * pulse(part(t, i * 0.1, 0.4 + i * 0.1))), p[3] * (1 + 0.22 * pulse(part(t, i * 0.1, 0.4 + i * 0.1))));
                }
                fill("M0,-1.6C3.4,-1.6 6.8,2.8 6.8,6C6.8,8.4 5.2,9.6 3.2,9.4C2,9.2 1.2,8.8 0,8.8C-1.2,8.8 -2,9.2 -3.2,9.4C-5.2,9.6 -6.8,8.4 -6.8,6C-6.8,2.8 -3.4,-1.6 0,-1.6Z");
                break;
            }
            case 75:
                shape(CIRCLE, 11);
                cut();
                push(0, 0, 1, 1, EIGHTH + TAU * spring(part(t, 0.05, 0.9)));
                poly(0.6, 0, -8, 2.8, 0, 0, 8, -2.8, 0);
                pop();
                pop();
                dot(0, 0, 1.25);
                break;
            case 76: {
                final double k = 1 - 0.3 * pulse(t);
                for (int s : SIDES) {
                    push(0, 0, s * k, 1, 0);
                    fill("M1,-6.6C3.4,-8.6 7,-9 9.6,-8.4C10.4,-8.2 10.8,-7.6 10.8,-6.8V5.6C10.8,6.6 10,7 9.2,6.8C6.4,6.4 3.4,6.8 1,8.8Z");
                    pop();
                }
                break;
            }
        }
    }

    private void plain(int icon, double t) {
        switch (icon) {
            case 77:
                shape(COOKIE9, 11.6, spin);
                cut();
                shape(CLOVER4, 5.8, -spin);
                pop();
                break;
            case 78:
                shape(CLOVER8, 11.8, spin, COOKIE4, morph);
                cut();
                dot(0, 0, 3.6 + 1.2 * pulse(t));
                pop();
                break;
            case 79:
                chain();
                break;
            case 80:
                outline(COOKIE9, 2.4, 10.4, spin);
                shape(COOKIE6, 5.6, -spin, CIRCLE, morph);
                break;
            case 81: {
                final double o = 0.5 * pulse(t);
                for (int k = 0; k < 4; k++) {
                    push(0, 0, 1, 1, k * Math.PI / 2 + spin);
                    begin();
                    roundRect(0.7 + o, 0.7 + o, 9.2 - o * 1.6, 9.2 - o * 1.6, 1.4, 4.8, 4.8, 4.8);
                    fillPath();
                    pop();
                }
                break;
            }
            case 82: {
                final double[] q = {0, 1, 3, 2};
                for (int i = 0; i < q.length; i++) {
                    final double r = q[i];
                    final double px = i % 2 != 0 ? 5.5 : -5.5;
                    final double py = i > 1 ? 5.5 : -5.5;
                    final double u = spring(part(t, i * 0.12, 0.64 + i * 0.12));
                    push(px, py, 1, 1, (r + u + lap) * Math.PI / 2);
                    begin();
                    moveTo(-4.8, 4.8);
                    arc(-4.8, 4.8, 9.6, -Math.PI / 2, 0);
                    close();
                    fillPath();
                    pop();
                }
                break;
            }
            case 83:
                for (int i = 0; i < 9; i++) {
                    final double px = i % 3 - 1;
                    final double py = i / 3 - 1;
                    final double u = pulse(part(t, (px + py + 2) * 0.1, 0.5 + (px + py + 2) * 0.1));
                    final double r = px != 0 || py != 0 ? (px * py != 0 ? 2.2 : 3) : 3.8;
                    dot(px * 7.6, py * 7.6, mix(r, px * py != 0 ? 3.7 : px != 0 || py != 0 ? 2.4 : 1.8, u));
                }
                break;
            case 84: {
                final double a = -EIGHTH + 3 * spin;
                shape(COOKIE7, 5.9, -spin);
                width(2);
                begin();
                arc(0, 0, 9.2, a + 0.58, a + TAU - 0.58);
                strokePath();
                dot(9.2 * Math.cos(a), 9.2 * Math.sin(a), 2.7);
                break;
            }
            case 85:
                fade(0.42);
                shape(COOKIE4, 11.8, spin);
                pop();
                shape(COOKIE4, 8.6, EIGHTH - spin);
                break;
            case 86:
                shape(SUNNY, 11.8, spin, CIRCLE, morph);
                cut();
                shape(DIAMOND, 6, -spin, COOKIE4, morph);
                pop();
                break;
            case 87: {
                final double[] h = {9, 17, 21, 13};
                for (int i = 0; i < h.length; i++) {
                    final double v = h[i];
                    final double q = t == 0 ? v : v + (6 * Math.sin(TAU * (2 * t + i * 0.28)) - 6 * Math.sin(TAU * i * 0.28));
                    final double u = clamp(q, 6, 22);
                    box(-10.4 + i * 5.6, -u / 2, 4, u, 2);
                }
                break;
            }
            case 88: {
                final double p = pulse(t);
                for (int k = 0; k < 5; k++) {
                    push(0, 0, 1, 1, k * TAU / 5 + spin);
                    dot(0, -6.8 + 1.6 * p, 4.15 - 0.9 * p);
                    pop();
                }
                dot(0, 0, 1.6 + 3 * p);
                break;
            }
            case 89:
                push(0, 0, 1, 1, -0.4 + 0.5 * Math.sin(TAU * t) * (1 - t));
                dot(0, 0, 10.8);
                cut();
                dot(5.4, -3.4, 8.6);
                pop();
                spark(6.4, -4.4, 3.6 + 1.6 * pulse(t), 0);
                pop();
                break;
            case 90:
                for (int i = 0; i < 3; i++) {
                    final double u = spring(part(t, i * 0.1, 0.7 + i * 0.1));
                    push(0, 0, 1, 1, spin * (i == 0 ? 2 : i == 1 ? -1.5 : 1) + i * 0.9);
                    ring(2.5, 0, 0, 2.4 + i * 3.7, 0.35, Math.PI * 1.45);
                    pop();
                }
                break;
            case 91: {
                final double p = pulse(t);
                for (int k = 0; k < 3; k++) {
                    push(0, 1, 1, 1, k * TAU / 3 + spin);
                    dot(0, -5.8 + 2 * p, 5 + 0.6 * p);
                    pop();
                }
                break;
            }
            case 92: {
                final double[] items = {-6.4, 0, 6.4};
                for (int i = 0; i < items.length; i++) {
                    final double y = items[i];
                    final double o = t == 0 ? 0 : TAU * ease(t);
                    width(3.1);
                    begin();
                    for (double px = -9; px <= 9; px += 0.5) {
                        final double py = y + 2 * Math.sin(px / 9 * Math.PI * 1.5 + o + i * 0.6);
                        if (px == -9) {
                            moveTo(px, py);
                        } else {
                            lineTo(px, py);
                        }
                    }
                    strokePath();
                }
                break;
            }
            case 93:
                push(0, 0, 1, 1, spin * 1.5);
                for (int s : SIDES) {
                    push(0, 0, 1, 1, s < 0 ? Math.PI : 0);
                    begin();
                    arc(3.6, -0.9, 7.2, Math.PI, 0);
                    close();
                    fillPath();
                    pop();
                }
                pop();
                break;
            case 94:
                for (int k = 0; k < 6; k++) {
                    push(0, 0, 1, 1, k * TAU / 6 + spin);
                    line(4.4, 0, -2 + 1.2 * pulse(t), 0, -8.6 - 1 * pulse(part(t, k % 2 * 0.15, 0.7 + k % 2 * 0.15)));
                    pop();
                }
                break;
            case 95:
                outline(DIAMOND, 2.3, 10.4, spin);
                shape(DIAMOND, 5.2, -spin, CIRCLE, morph);
                break;
            case 96: {
                final double[][] p = {{0, -2}, {0, -1}, {-2, 0}, {-1, 0}, {0, 0}, {1, 0}, {2, 0}, {0, 1}, {0, 2}};
                for (double[] q : p) {
                    final double d = Math.abs(q[0]) + Math.abs(q[1]);
                    final double s = 4 * (1 - 0.45 * pulse(part(t, d * 0.14, 0.45 + d * 0.14)));
                    box(q[0] * 4.6 - s / 2, q[1] * 4.6 - s / 2, s, s, 1);
                }
                for (int a : SIDES) {
                    for (int b : SIDES) {
                        final double s = 2.2 + 1.8 * pulse(t);
                        box(a * 6.4 - s / 2, b * 6.4 - s / 2, s, s, 0.7);
                    }
                }
                break;
            }
        }
    }

    private void faces(int icon, double t) {
        switch (icon) {
            case 97:
                shape(COOKIE9, 11.6, spin);
                cut();
                eyes(t, 3.4, -2, 1.5);
                stroke(2, "M-4.4,3Q0,7.4 4.4,3");
                pop();
                break;
            case 98: {
                push(0, 0.8 * Math.sin(TAU * t), 1, 1, 0);
                final double w = 1.4 * Math.sin(TAU * 2 * t);
                begin();
                moveTo(-9, 9.4);
                lineTo(-9, -1.6);
                cubicTo(-9, -13.6, 9, -13.6, 9, -1.6);
                lineTo(9, 9.4);
                quadTo(7.4, 11.6, 5.8, 9.4 + w);
                quadTo(4.4, 7.4, 2.9, 9.4 - w);
                quadTo(0, 12, -2.9, 9.4 + w);
                quadTo(-4.4, 7.4, -5.8, 9.4 - w);
                quadTo(-7.4, 11.6, -9, 9.4);
                fillPath();
                cut();
                eyes(t, 3.4, -1.8, 1.7);
                pop();
                pop();
                break;
            }
            case 99: {
                push(0, 0.6, 1, 1, 0.08 * Math.sin(TAU * t));
                final double e = 0.25 * pulse(part(t, 0.4, 0.7));
                poly(1.4, -10.4, -10.6 - e * 4, -1, -6, -9.6, 1.6);
                poly(1.4, 10.4, -10.6 - e * 4, 1, -6, 9.6, 1.6);
                box(-10.4, -7, 20.8, 17, 8.4);
                cut();
                eyes(t, 4.2, 0.4, 1.55);
                poly(0.5, -1.5, 3.4, 1.5, 3.4, 0, 5.2);
                pop();
                pop();
                break;
            }
            case 100: {
                shape(CLOVER8, 11.8, spin);
                cut();
                dot(-3.4, -2, 1.7);
                final double k = hold(t);
                if (k < 0.5) {
                    dot(3.4, -2, 1.7 * (1 - k * 1.6));
                } else {
                    line(1.9, 2, -2, 5, -2);
                }
                stroke(2, "M-4,3Q0,6.6 4,3");
                pop();
                break;
            }
            case 101:
                line(2, 0, -9, 0, -6);
                dot(0, -10, 1.8 + 0.2 * pulse(t));
                box(-10, -6.8, 20, 17, 5.4);
                cut();
                box(-7, -3.4, 14, 7.2, 3.6);
                pop();
                push(2 * Math.sin(TAU * t), 0, 1, 1, 0);
                dot(-3, 0.2, 1.5);
                dot(3, 0.2, 1.5);
                pop();
                cut();
                line(1.7, -2.8, 7, 2.8, 7);
                pop();
                break;
            case 102:
                shape(CIRCLE, 7.4);
                push(0, 0, 0.96, 0.96, -0.42);
                cut();
                width(5);
                begin();
                ellipse(0, 0, 11, 3.6, 0, -0.15, Math.PI + 0.15);
                strokePath();
                pop();
                width(2.1);
                begin();
                ellipse(0, 0, 10.6, 3.5, 0, -0.42, Math.PI + 0.42);
                strokePath();
                if (t > 0) {
                    final double a = TAU * ease(t);
                    if (Math.sin(a) > -0.3) {
                        dot(10.6 * Math.cos(a), 3.5 * Math.sin(a), 2.2 * pulse(t));
                    }
                }
                pop();
                break;
            case 103:
                push(0, 0, 1, 1, 0.08 * Math.sin(TAU * 2 * t));
                fill("M0,-11C-6.6,-11 -10,-6.6 -10,-1.8C-10,4 -4.4,11 0,11C4.4,11 10,4 10,-1.8C10,-6.6 6.6,-11 0,-11Z");
                cut();
                for (int s : SIDES) {
                    push(s * 4.2, -0.2, 1, 1 - 0.9 * pulse(part(t, 0.4, 0.6)), s * 0.6);
                    oval(0, 0, 2.1, 3.7);
                    pop();
                }
                pop();
                pop();
                break;
            case 104: {
                final String rows = "..#...#..|...#.#...|..#####..|.##.#.##.|#########|#.#####.#|#.#...#.#|...#.#...";
                final boolean up = t > 0 && t * 4 % 1 < 0.5;
                final String mood = up ? "..#...#..|#..#.#..#|#.#####.#|###.#.###|#########|.#######.|..#...#..|.#.....#." : rows;
                push(0, up ? -0.8 : 0, 1, 1, 0);
                pixels(mood);
                pop();
                break;
            }
            case 105:
                push(0, 0.4, 1, 1, 0.09 * Math.sin(TAU * t));
                poly(1.3, -10.6, -10, -3.4, -5.8, 3.4, -5.8, 10.6, -10, 10, 1.6, 0, 10.6, -10, 1.6);
                cut();
                eyes(t, 4.1, -0.6, 1.35);
                poly(0.7, -1.9, 5.2, 1.9, 5.2, 0, 7.8);
                pop();
                pop();
                break;
            case 106:
                push(0, 0, 1 + 0.08 * Math.sin(TAU * 2 * t) * (1 - t), 1 - 0.08 * Math.sin(TAU * 2 * t) * (1 - t), 0);
                fill("M0,-10.6C-6.8,-10.6 -11,-6.2 -11,-1.2C-11,.6 -9.8,1.4 -8.2,1.4H8.2C9.8,1.4 11,.6 11,-1.2C11,-6.2 6.8,-10.6 0,-10.6Z");
                begin();
                roundRect(-5, 2.8, 10, 7.8, 1, 1, 4, 4);
                fillPath();
                cut();
                dot(-5.6, -3.4, 1.9);
                dot(0.6, -6.2, 2.1);
                dot(5.8, -2.6, 1.7);
                push(0, 6, 1, 1, 0);
                eyes(t, 2, 0, 0.95);
                pop();
                pop();
                pop();
                break;
            case 107:
                fill("M0,-11C-6.4,-11 -10.2,-7 -10.2,-1.8C-10.2,1.6 -8.6,3.8 -6.2,5.2V8.2C-6.2,9.8 -5.4,10.6 -4,10.6H4C5.4,10.6 6.2,9.8 6.2,8.2V5.2C8.6,3.8 10.2,1.6 10.2,-1.8C10.2,-7 6.4,-11 0,-11Z");
                cut();
                for (int s : SIDES) {
                    dot(s * 4.2, -1.2, 2.6 - 1.1 * pulse(t));
                }
                poly(0.4, 0, 2, 1.4, 4.6, -1.4, 4.6);
                line(1.4, -2.1, 8, -2.1, 12);
                line(1.4, 2.1, 8, 2.1, 12);
                pop();
                break;
            case 108:
                shape(COOKIE7, 11.8, spin);
                cut();
                push(0, -3.4 * pulse(t), 1, 1, 0);
                fill("M-8,-4.2H8L7.4,-.6C7,1.4 5.8,2.2 4.2,2.2C2.2,2.2 1.4,.6 .8,-1.6H-.8C-1.4,.6 -2.2,2.2 -4.2,2.2C-5.8,2.2 -7,1.4 -7.4,-.6Z");
                pop();
                pop();
                cut();
                stroke(1.9, "M-3.2,5.2Q0,7.4 3.4,4.6");
                if (t > 0) {
                    fade(clamp(pulse(t) * 2));
                    dot(-3.6, -0.8, 1.2);
                    dot(3.6, -0.8, 1.2);
                    pop();
                }
                pop();
                break;
        }
    }

    private void labels(int icon, double t) {
        switch (icon) {
            case 109:
                pill("DEV", 36, "solid", t);
                break;
            case 110:
                pill("DEV", 37, "line", t);
                break;
            case 111:
                pill("BETA", 42, "solid", t);
                break;
            case 112:
                pill("BETA", 42, "duo", t);
                break;
            case 113:
                pill("TEAM", 43, "sq", t);
                break;
            case 114:
                pill("OG", 29, "solid", t);
                break;
            case 115:
                pill("FINE", 39, "sq", t);
                break;
            case 116:
                pill("VIP", 33, "solid", t);
                break;
        }
    }

    private void hunter(int icon, double t) {
        switch (icon) {
            case 117:
                net(t, 0.93, false);
                break;
            case 118:
                shape(COOKIE9, 11.6, spin, COOKIE12, morph);
                cut();
                net(t, 0.7, true);
                pop();
                break;
            case 119:
                shape(DIAMOND, 11.8, spin, COOKIE4, morph);
                cut();
                net(t, 0.64, true);
                pop();
                break;
            case 120:
                shape(CLOVER4, 11.8, -spin, CIRCLE, morph);
                cut();
                net(t, 0.68, true);
                pop();
                break;
            case 121:
                fade(0.38);
                shape(SUNNY, 11.8, spin, COOKIE6, morph);
                pop();
                net(t, 0.76, false);
                break;
            case 122:
                outline(COOKIE7, 2, 10.6, spin, COOKIE9, morph);
                net(t, 0.58, false);
                break;
            case 123: {
                final double a = pulse(part(t, 0.08, 0.8));
                final double c = part(t, 0.34, 0.42);
                if (c < 1 || t > 0.86) {
                    final double k = t > 0.86 ? clamp(spring(part(t, 0.86, 1))) : 1 - c;
                    push(7 + 0.5 * Math.sin(TAU * 2 * t), 7.2, 0.58 * k, 0.58 * k, -0.5);
                    bug(t, 1.2);
                    pop();
                }
                push(-2.2 + a * 2.4, -1.8 + a * 2.6, 0.74, 0.74, 0.5 * a);
                netBody(t, false, -0.7 * Math.sin(TAU * t), true);
                pop();
                break;
            }
            case 124:
                push(1.9, -1.9, 1, 1, 0);
                outline(CIRCLE, 2.6, 8.2);
                push(0, 0, 1, 1, 0.5 * wave(t));
                push(0, 0.1, 0.82, 0.82, 0);
                bug(t, 1.1);
                pop();
                pop();
                pop();
                line(3.4, -5.2, 5.2, -9.6, 9.6);
                break;
            case 125: {
                push(2, -2, 1, 1, 0);
                dot(0, 0, 9.2);
                cut();
                begin();
                arc(0, 0, 6.9, 0, TAU);
                clip();
                final double o = t * 4.6 % 4.6;
                for (int i = -3; i <= 3; i++) {
                    line(1.1, -9, i * 4.6 + o - 9, 9, i * 4.6 + o + 9);
                    line(1.1, -9, i * 4.6 - o + 9, 9, i * 4.6 - o - 9);
                }
                pop();
                cut();
                dot(0, 0, 4.7);
                pop();
                push(0, -0.2, 0.62, 0.62, 0.35 * wave(t));
                bug(t, 1.25);
                pop();
                pop();
                line(3.4, -5, 5, -9.6, 9.6);
                break;
            }
            case 126:
                push(0, 0, 0.96, 0.96, 0.13 * wave(t));
                netBody(t, false, 0.8 * wave(t - 0.16), false);
                cut();
                push(4 + 0.7 * wave(t - 0.16), 2.6, 0.55, 0.55, 0.3 * Math.sin(TAU * 2 * t));
                bug(t, 1.25);
                pop();
                pop();
                pop();
                break;
            case 127:
                net(t, 0.78, false, 1.6, 1.8);
                push(-6.1 + 0.7 * wave(t), -5.7 + 0.7 * Math.sin(TAU * 2 * t), 0.62, 0.62, -0.35 + 0.2 * wave(t));
                butterfly(t);
                pop();
                break;
            case 128:
                net(t, 0.8, false, 1.5, 1.6);
                spark(-7, -6.6, 4.7 * (0.74 + 0.26 * Math.cos(TAU * t)), spin * 2);
                break;
            case 129:
                net(t, 0.8, false, 1.5, 1.6);
                push(-6.8 + 0.9 * wave(t), -6 + 0.9 * Math.sin(TAU * 2 * t), 0.62, 0.62, -0.6 + 0.3 * wave(t));
                bug(t, 1.2);
                pop();
                break;
            case 130:
                net(t, 0.8, false, 1.5, 1.8);
                push(-6.2, -6.6 - 0.9 * pulse(t), 0.72, 0.72, -0.3 + 0.12 * Math.sin(TAU * 2 * t) * (1 - t));
                crown();
                pop();
                break;
            case 131:
                push(0, 0, 1.56, 1.56, 0);
                shield();
                pop();
                cut();
                net(t, 0.62, true, 0, -0.8);
                pop();
                break;
            case 132:
                push(0, 0, 1, 1, spin);
                outline(COOKIE4, 2.4, 9.4 + 0.7 * morph);
                for (int k = 0; k < 4; k++) {
                    push(0, 0, 1, 1, k * Math.PI / 2);
                    line(2.4, 0, -10.6, 0, -6.9);
                    pop();
                }
                pop();
                push(0, 0, 0.74 + 0.06 * Math.cos(TAU * t), 0.74 + 0.06 * Math.cos(TAU * t), 0.2 * wave(t));
                bug(t, 1.1);
                pop();
                break;
            case 133: {
                final double px = 1.1 * wave(t);
                final double py = 0.8 * Math.cos(TAU * t);
                push(-1.6 + px * 0.5, -1.6 + py * 0.5, 1, 1, 0);
                line(3.8, 6.4, 6.4, 10, 10);
                dot(0, 0, 9);
                cut();
                dot(0, 0, 6.7);
                pop();
                push(-px * 0.5, -py * 0.5, 0.72, 0.72, 0.2 * wave(t));
                bug(t, 1.15);
                pop();
                pop();
                break;
            }
            case 134:
                box(-6.6, -11.2, 13.2, 3.8, 1.6);
                begin();
                roundRect(-8.4, -6, 16.8, 17, 4, 4, 5, 5);
                fillPath();
                cut();
                push(1.6 * wave(t), 2.6 - 1.2 * Math.abs(Math.sin(TAU * 2 * t)), 0.86, 0.86, 0.3 * wave(t));
                bug(t, 1.05);
                pop();
                pop();
                break;
            case 135: {
                final double h = pulse(part(t, 0.1, 0.6));
                final double sq = h > 0.85 ? 0.45 : 1;
                push(5.8, 7.6, 0.6 / Math.sqrt(sq), 0.6 * sq, 0);
                bug(t, 1.2);
                pop();
                push(-9.6, 9.6, 1, 1, -0.42 + 0.5 * h);
                line(2.4, 0, 0, 7.4, -7.4);
                push(11.4, -11.4, 0.94, 0.94, EIGHTH);
                box(-5, -6.4, 10, 11.4, 2.8);
                cut();
                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        box(i * 3 - 0.75, -1 + j * 3.2 - 0.75, 1.5, 1.5, 0.5);
                    }
                }
                pop();
                pop();
                pop();
                break;
            }
            case 136:
                push(0, 0, 1.08, 1.08, 0.2 * wave(t));
                bug(t, 1.1);
                pop();
                cut();
                line(4.6, -7.2, -7.2, 7.2, 7.2);
                pop();
                outline(CIRCLE, 2.3, 9.9);
                line(2.1, -6.9, -6.9, 6.9, 6.9);
                break;
            case 137:
                push(0, 0, 1, 1, spin * 0.6);
                for (int k = 0; k < 6; k++) {
                    push(0, 0, 1, 1, k * TAU / 6);
                    line(1.7, 0, 0, 0, -10.8);
                    pop();
                }
                for (double r : new double[]{5.2, 9.2}) {
                    width(1.7);
                    begin();
                    for (int k = 0; k <= 6; k++) {
                        final double a = k * TAU / 6 - Math.PI / 2;
                        final double b = a - TAU / 12;
                        if (k > 0) {
                            quadTo(r * 0.72 * Math.cos(b), r * 0.72 * Math.sin(b), r * Math.cos(a), r * Math.sin(a));
                        } else {
                            moveTo(r * Math.cos(a), r * Math.sin(a));
                        }
                    }
                    strokePath();
                }
                pop();
                cut();
                dot(0, 0, 6.3);
                pop();
                push(0, 0, 0.86, 0.86, 0.14 * Math.sin(TAU * 3 * t));
                bug(t, 1.1);
                pop();
                break;
            case 138:
                shape(COOKIE12, 11.6, spin, CLOVER8, morph);
                cut();
                push(0, 0.4, 0.98, 0.98, 0.24 * wave(t));
                begin();
                arc(0, -4.4, 2.7, Math.PI, TAU);
                fillPath();
                dot(0, 1, 5.9);
                for (int q : SIDES) {
                    line(1.3, q * 1.2, -6.4, q * 2.6, -8);
                }
                pop();
                pop();
                push(0, 0.4, 0.98, 0.98, 0.24 * wave(t));
                line(1.3, 0, -3.4, 0, 6);
                for (int q : SIDES) {
                    dot(q * 3, -0.6, 1.25);
                    dot(q * 2.6, 3.6, 1.1);
                }
                pop();
                break;
            case 139: {
                final boolean f = t * 4 % 1 < 0.5 && spin != 0;
                final String r = f ? "..#...#..|...###...|#.#####.#|.##.#.##.|.###.###.|###.#.###|.###.###.|#.#####.#" : ".#.....#.|...###...|..#####..|###.#.###|..##.##..|###.#.###|..##.##..|.#.###.#.";
                pixels(r);
                break;
            }
            case 140: {
                final double w = 64;
                final double h = 8.6;
                begin();
                roundRect(-w / 2 + 0.4, -h, w - 0.8, h * 2, mix(8.6, 3.8, morph));
                fillPath();
                cut();
                push(-20, 0, 0.68, 0.68, 0.17 * wave(t));
                netBody(t, true, wave(t - 0.16), true);
                pop();
                word("HUNT", -9.6, 0.3, t);
                pop();
                break;
            }
            case 141: {
                final double w = 48;
                final double h = 8.6;
                begin();
                roundRect(-w / 2 + 0.4, -h, w - 0.8, h * 2, mix(8.6, 3.8, morph));
                fillPath();
                cut();
                push(-14.6, 0, 0.86, 0.86, 0.24 * wave(t));
                bug(t, 1.05);
                pop();
                word("BUG", -7, 0.4, t);
                pop();
                break;
            }
        }
    }

    private void brackets(double t) {
        brackets(t, 2.3);
    }

    private void letterF(double t) {
        letterF(t, 3);
    }

    private void net(double t, double scale, boolean solid) {
        net(t, scale, solid, 0, 0);
    }

    private void net(double t, double scale, boolean solid, double x, double y) {
        net(t, scale, solid, x, y, 0);
    }

    private void check(double t) {
        check(t, 2.7);
    }

    private void check(double t, double width) {
        final double k = t == 0 ? 1 : t < 0.2 ? 1 - ease(t / 0.2) : ease(part(t, 0.25, 0.65));
        if (k <= 0.02) return;
        if (k < 0.35) {
            line(width, -4.7, 0.4, mix(-4.7, -1.4, k / 0.35), mix(0.4, 3.7, k / 0.35));
        } else {
            line(width, -4.7, 0.4, -1.4, 3.7, mix(-1.4, 4.9, (k - 0.35) / 0.65), mix(3.7, -3.4, (k - 0.35) / 0.65));
        }
    }

    private void chain() {
        final double position = sequence * (CHAIN.length - 1);
        final int index = Math.min(CHAIN.length - 2, (int) position);
        final double k = position - index;
        shape(CHAIN[index], 11.6, spin, CHAIN[index + 1], k * k * (3 - 2 * k));
    }

    private void plane() {
        push(-12.1, -12, 1, 1, 0);
        fill(PLANE);
        pop();
    }

    private void brackets(double t, double w) {
        final double o = 1.3 * hold(t);
        line(w, -2.7 - o, -3.5, -6 - o, 0, -2.7 - o, 3.5);
        line(w, 2.7 + o, -3.5, 6 + o, 0, 2.7 + o, 3.5);
        if (o > 0.15) {
            push(0, 0, 1, Math.min(1, o), 0);
            line(w * 0.9, 1, -3.4, -1, 3.4);
            pop();
        }
    }

    private void prompt(double t) {
        final double s = 2 * pulse(part(t, 0, 0.35));
        line(2.4, -5 + s, -3.7, -1.3 + s, 0, -5 + s, 3.7);
        if (t == 0 || t * 3 % 1 < 0.5 || t > 0.95) {
            line(2.4, 1.4, 3.7, 5.2, 3.7);
        }
    }

    private void braces(double t) {
        final double o = hold(t);
        push(-o, 0, 1, 1, 0);
        stroke(2.1, "M-2.4,-5.2C-5.4,-5.2 -3.2,-1 -6,0C-3.2,1 -5.4,5.2 -2.4,5.2");
        pop();
        push(o, 0, 1, 1, 0);
        stroke(2.1, "M2.4,-5.2C5.4,-5.2 3.2,-1 6,0C3.2,1 5.4,5.2 2.4,5.2");
        pop();
        dot(0, -2.2 * Math.abs(Math.sin(TAU * t)), 1.45);
    }

    private void bolt(double t) {
        poly(0.8, 1.8, -7, -4.8, 1.2, -0.7, 1.2, -1.8, 7, 4.8, -1.2, 0.7, -1.2);
    }

    private void crown() {
        poly(0.9, -6.6, -3.6, -3.3, -0.4, 0, -5.6, 3.3, -0.4, 6.6, -3.6, 5.2, 3.2, -5.2, 3.2);
        line(1.9, -4.2, 5.6, 4.2, 5.6);
    }

    private void letterF(double t, double w) {
        line(w, -2.5, 5, -2.5, -4.7, mix(3.6, 5, pulse(t)), -4.7);
        line(w, -2.5, 0.4, mix(2.4, -1, pulse(t)), 0.4);
    }

    private void heart() {
        fill("M0,6C-2.3,4.2 -6.6,1.1 -6.6,-2.3C-6.6,-4.6 -4.9,-5.9 -3.2,-5.9C-1.8,-5.9 -.6,-5.1 0,-3.9C.6,-5.1 1.8,-5.9 3.2,-5.9C4.9,-5.9 6.6,-4.6 6.6,-2.3C6.6,1.1 2.3,4.2 0,6Z");
    }

    private void flame() {
        fill("M.6,-7C1.6,-3.9 5.3,-2.3 5.3,1.8C5.3,4.9 2.9,6.8 0,6.8C-2.9,6.8 -5.3,4.8 -5.3,1.6C-5.3,-.5 -4.1,-2.1 -2.8,-3.3C-2.6,-2 -2,-1.3 -1.2,-1.1C-1.6,-3.3 -.9,-5.6 .6,-7Z");
    }

    private void cup(double t) {
        begin();
        roundRect(-5.6, -1.4, 8.6, 7.2, 1, 1, 3.4, 3.4);
        fillPath();
        stroke(1.8, "M3,.2H4C6.8,.2 6.8,3.8 4,3.8H2.8");
        for (int i : PAIR) {
            final double u = (t * 2 + i * 0.4) % 1;
            final double k = t == 0 ? 1 : 0.35 + 0.65 * pulse(u);
            fade(k);
            push(-3 + i * 3.3, -1.2 * (t != 0 ? u - 0.5 : 0), 1, 1, 0);
            stroke(1.6, "M0,-3.6C-1.1,-4.6 1.1,-5.6 0,-6.8");
            pop();
            pop();
        }
    }

    private void flask() {
        line(2, -2.6, -6, 2.6, -6);
        fill("M-1.6,-6L-1.6,-1.6L-5.5,3.9C-6.5,5.4 -5.7,6.6 -4.2,6.6H4.2C5.7,6.6 6.5,5.4 5.5,3.9L1.6,-1.6L1.6,-6Z");
    }

    private void beetle(double t) {
        final double s = 0.7 * Math.sin(TAU * 3 * t);
        for (int k : SIDES) {
            line(1.6, k * 2.6, -1.4, k * 6, -3.4 + s * k);
            line(1.6, k * 3, 1.4, k * 6.4, 1.4 - s * k);
            line(1.6, k * 2.6, 3.8, k * 5.8, 6 + s * k);
            line(1.5, k * 1.2, -4.6, k * 2.8, -6.6);
        }
        box(-3.7, -3.1, 7.4, 9.6, 3.7);
        begin();
        arc(0, -3.4, 2.7, Math.PI, TAU);
        fillPath();
    }

    private void beta() {
        stroke(2.5, "M-3.3,6.6V-2.6C-3.3,-6.8 3.3,-6.8 3.3,-3.2C3.3,-1 1.2,-.5 -.2,-.5C2.4,-.5 4.4,.6 4.4,2.7C4.4,5.6 -.6,5.9 -3,3.8");
    }

    private void puzzle() {
        fill("M-5.4,-2.2Q-5.4,-3.6 -4,-3.6H-1.7C-2.9,-5 -2,-7.2 -.1,-7.2S2.7,-5 1.5,-3.6H3Q4.2,-3.6 4.2,-2.2V-.4C5.6,-1.6 7.6,-.6 7.6,1.2S5.6,4 4.2,2.8V5Q4.2,6.4 2.8,6.4H1.3C2.3,5 1.4,3.5 -.1,3.5S-2.5,5 -1.5,6.4H-4Q-5.4,6.4 -5.4,5V2.7C-3.9,3.6 -2.5,2.6 -2.5,1.2S-3.9,-1.2 -5.4,-.3Z");
    }

    private void plug(double t) {
        final double s = -1.4 * pulse(t);
        push(0, s, 1, 1, 0);
        line(2.1, -2.3, -6.4, -2.3, -2.4);
        line(2.1, 2.3, -6.4, 2.3, -2.4);
        begin();
        roundRect(-5, -3, 10, 6.6, 1.2, 1.2, 4.6, 4.6);
        fillPath();
        pop();
        line(2.3, 0, 3, 0, 7);
    }

    private void shield() {
        fill("M0,-7L6,-4.8V.1C6,3.9 3.4,6.1 0,7.3C-3.4,6.1 -6,3.9 -6,.1V-4.8Z");
    }

    private void bubble() {
        box(-6.6, -5.8, 13.2, 10, 4.4);
        poly(0.6, -4.6, 2, -0.4, 3.4, -4.8, 7.2);
    }

    private void phones() {
        stroke(2.2, "M-5.4,2V-.6A5.4,5.4 0 0 1 5.4,-.6V2");
        box(-6.6, 0.6, 3.7, 6, 1.7);
        box(2.9, 0.6, 3.7, 6, 1.7);
    }

    private void mega(double t) {
        poly(1, -1.8, -2.8, 3.4, -5.8, 3.4, 5.8, -1.8, 2.8);
        box(-6.6, -2.8, 5.4, 5.6, 1.8);
        line(2.2, -3.9, 3, -3, 6);
        for (int i : PAIR) {
            final double k = t == 0 ? 1 : clamp(pulse(part(t, 0.08 + i * 0.16, 0.6 + i * 0.16)) * 1.2);
            if (i == 0 || t > 0) {
                fade(k);
                stroke(1.8, i != 0 ? "M6.9,-4.6Q9.4,0 6.9,4.6" : "M5.8,-2.4Q7.2,0 5.8,2.4");
                pop();
            }
        }
    }

    private void gift(double t) {
        final double u = -1.1 * pulse(t);
        box(-5.2, 0.9, 4.5, 5.7, 1.1);
        box(0.7, 0.9, 4.5, 5.7, 1.1);
        push(0, u, 1, 1, u * 0.05);
        box(-6.4, -3, 5.7, 2.9, 1);
        box(0.7, -3, 5.7, 2.9, 1);
        stroke(1.7, "M0,-3.4C-1.2,-6.8 -4.6,-7 -4.2,-4.9C-4,-3.6 -1.4,-3.6 0,-3.4C1.4,-3.6 4,-3.6 4.2,-4.9C4.6,-7 1.2,-6.8 0,-3.4");
        pop();
    }

    private void eyeShape(double t) {
        push(0, 0, 1, 1 - 0.92 * (pulse(part(t, 0.1, 0.3)) + pulse(part(t, 0.34, 0.54))), 0);
        fill("M-7.4,0C-5,-4 -2.6,-5.4 0,-5.4S5,-4 7.4,0C5,4 2.6,5.4 0,5.4S-5,4 -7.4,0Z");
        pop();
    }

    private void fly(double t, double k) {
        final double a = ease(part(t, 0.05, 0.42));
        final double b = spring(part(t, 0.46, 0.95));
        final double p = t == 0 ? 0 : t < 0.44 ? a * 17 : (b - 1) * 17;
        push(p, -p * 0.75, 1, 1, 0);
        push(-0.2, 0, k, k, 0);
        plane();
        pop();
        pop();
    }

    private static double beat(double t) {
        return 1 + 0.17 * (pulse(part(t, 0, 0.25)) + 1.2 * pulse(part(t, 0.25, 0.55)));
    }

    private void bubbles(double t) {
        for (double[] item : new double[][]{{0, -1.8, 1.5}, {0.3, 1.9, 1.1}, {0.55, 0.2, 1.3}}) {
            final double a = item[0];
            final double px = item[1];
            final double r = item[2];
            if (t == 0) continue;
            final double u = part(t, a * 0.8, a * 0.8 + 0.55);
            if (u > 0 && u < 1) {
                dot(px, 5 - u * 8, r * pulse(u * 0.8 + 0.1));
            }
        }
    }

    private void spark(double px, double py, double r, double rot) {
        push(px, py, 1, 1, rot);
        shape(SPARK, r);
        pop();
    }

    private void eyes(double t, double px, double py, double r) {
        final double k = 1 - 0.9 * pulse(part(t, 0.15, 0.35));
        for (int s : SIDES) {
            push(s * px, py, 1, k, 0);
            box(-r * 0.8, -r * 1.25, r * 1.6, r * 2.5, r * 0.8);
            pop();
        }
    }

    private void ring(double w, double cx, double cy, double r, double a, double b) {
        width(w);
        begin();
        arc(cx, cy, r, a, b);
        strokePath();
    }

    private void oval(double cx, double cy, double a, double b) {
        begin();
        ellipse(cx, cy, a, b, 0, 0, TAU);
        fillPath();
    }

    private void bag(double px, double py) {
        begin();
        moveTo(-2.2, -1.2);
        cubicTo(-2, 4, px - 4.6, py - 2, px - 1.6, py);
        quadTo(px, py + 1, px + 1.7, py - 0.4);
        cubicTo(9.8, 5.4, 10.4, -2, 8.2, -9);
        close();
    }

    private void netBody(double t, boolean solid, double sw, boolean mesh) {
        final double px = 5.2 + sw * 2.6;
        final double py = 10.6 - Math.abs(sw);
        line(2.9, -10.6, 5.7, -2.4, -1);
        bag(px, py);
        fillPath();
        if (mesh) {
            hole(solid);
            translate(4.3, 1.6);
            scale(0.76, 0.8);
            translate(-4.3, -1.6);
            bag(px, py);
            clip();
            for (int i = -4; i < 5; i++) {
                for (int j = -4; j < 5; j++) {
                    push(4.4 + (i - j) * 3.15 + sw * (j + i) * 0.25, 2.2 + (i + j) * 3.3, 1, 1, EIGHTH);
                    box(-1.62, -1.62, 3.24, 3.24, 0.7);
                    pop();
                }
            }
            pop();
        }
        push(2.9, -5.2, 1, 1, -0.665);
        begin();
        ellipse(0, 0, 7.3, 3.2, 0, 0, TAU);
        fillPath();
        hole(solid);
        begin();
        ellipse(0, 0, 5.1, 1.35, 0, 0, TAU);
        fillPath();
        pop();
        pop();
    }

    private static double wave(double t) {
        return Math.sin(TAU * t);
    }

    private void net(double t, double s, boolean solid, double px, double py, double a) {
        push(px, py, s, s, a + 0.17 * wave(t));
        netBody(t, solid, wave(t - 0.16), true);
        pop();
    }

    private void bug(double t, double k) {
        final double s = 0.6 * Math.sin(TAU * 4 * t);
        for (int q : SIDES) {
            line(1.7 * k, q * 2, -1.2, q * 5, -2.8 + s * q);
            line(1.7 * k, q * 2.4, 1.4, q * 5.4, 1.4 - s * q);
            line(1.7 * k, q * 2, 3.6, q * 4.8, 5.4 + s * q);
        }
        oval(0, 1.4, 3.3, 4.6);
        dot(0, -3.4, 2.3);
    }

    private void butterfly(double t) {
        final double k = 0.35 + 0.65 * Math.abs(Math.cos(TAU * 2 * t));
        for (int q : SIDES) {
            push(0, 0, q * k, 1, 0);
            fill("M.4,.4C1.6,-4.4 5.6,-6.4 7,-5C8.2,-3.6 6.6,.6 .4,.4Z");
            fill("M.4,.2C5,.4 6.4,2.4 5.4,4.2C4.2,6 1.2,4.6 .4,.2Z");
            pop();
        }
        line(1.5, 0, -2.6, 0, 3.4);
    }
}
