/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

public final class SplitChatGeometry {
    private SplitChatGeometry() {}

    public static int safePaneHeight(int height, int overlap, int minimum, boolean headerOnly) {
        return Math.max(Math.max(0, height), Math.max(0, minimum) + (headerOnly ? 0 : Math.max(0, overlap)));
    }

    public static int imeOverlap(int top, int height, int visibleBottom, int inset) {
        return Math.max(0, Math.min(Math.max(0, inset), Math.max(0, top + Math.max(0, height) - visibleBottom)));
    }

    public static int[] layout(int height, int imeHeight, int active, float ratio, int divider, int minimum, int header) {
        height = Math.max(0, height);
        imeHeight = Math.max(0, Math.min(height, imeHeight));
        int available = height - imeHeight;
        divider = Math.max(0, Math.min(divider, available / 3));
        int content = available - divider;
        minimum = Math.max(0, minimum);
        header = Math.max(0, Math.min(header, content / 2));
        if (Float.isNaN(ratio) || Float.isInfinite(ratio)) ratio = .5f;
        ratio = Math.max(0, Math.min(1, ratio));
        int top;
        if (imeHeight > 0 && content < minimum * 2) {
            top = active == 0 ? content - header : header;
        } else {
            int limit = Math.min(minimum, content / 2);
            top = Math.max(limit, Math.min(content - limit, Math.round(content * ratio)));
        }
        return new int[]{top, divider, height - divider - top};
    }
}
