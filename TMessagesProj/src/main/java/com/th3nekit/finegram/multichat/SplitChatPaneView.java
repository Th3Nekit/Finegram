/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import org.telegram.messenger.AndroidUtilities;

public final class SplitChatPaneView extends ViewGroup {
    private View content;
    private int ime;
    private boolean headerOnly;

    public SplitChatPaneView(Context context) {
        super(context);
        setClipChildren(true);
        setClipToPadding(true);
    }

    public void setContent(View view) {
        content = view;
        if (view.getParent() != this) {
            if (view.getParent() instanceof ViewGroup) ((ViewGroup)view.getParent()).removeView(view);
            addView(view);
        }
    }

    public void setViewport(int overlap, boolean headerOnly) {
        ime = Math.max(0, overlap);
        this.headerOnly = headerOnly;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        if (content != null) {
            int safeHeight = SplitChatGeometry.safePaneHeight(height, ime, AndroidUtilities.dp(192), headerOnly);
            content.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(safeHeight, MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (content != null) content.layout(0, 0, getWidth(), content.getMeasuredHeight());
    }
}
