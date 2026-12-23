/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Adapters.DialogsAdapter;
import org.telegram.ui.Cells.DialogCell;

import java.util.ArrayList;

public class FGChatListCardDecoration extends RecyclerView.ItemDecoration {

    public interface PositionGroupProvider {
        int groupAt(int position);
    }

    private final int currentAccount;
    private final Theme.ResourcesProvider resourcesProvider;
    private final boolean forTopics;
    private final PositionGroupProvider positionGroupProvider;
    private final Paint grayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint();
    private final RectF cardRect = new RectF();
    private final Path cornerMaskPath = new Path();
    private final ArrayList<View> sortedChildren = new ArrayList<>();
    private int[] childGroups = new int[32];
    private int[] childPositions = new int[32];
    private MessagesController cachedMessagesController;
    private int lastConfigSig = -1;
    private boolean decorInvalidatePosted = false;
    private boolean collectedInDraw = false;

    public FGChatListCardDecoration(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        this(currentAccount, resourcesProvider, false, null);
    }

    public FGChatListCardDecoration(int currentAccount, Theme.ResourcesProvider resourcesProvider, boolean forTopics) {
        this(currentAccount, resourcesProvider, forTopics, null);
    }

    public FGChatListCardDecoration(int currentAccount, Theme.ResourcesProvider resourcesProvider, boolean forTopics, PositionGroupProvider positionGroupProvider) {
        this.currentAccount = currentAccount;
        this.resourcesProvider = resourcesProvider;
        this.forTopics = forTopics;
        this.positionGroupProvider = positionGroupProvider;
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(0.66f));
        cornerMaskPath.setFillType(Path.FillType.EVEN_ODD);
    }

    public static int groupForFlags(boolean pinned, boolean unread) {
        if (FinegramChatsConfig.INSTANCE.getChatListSectionPinned() && pinned) {
            return 1;
        }
        if (FinegramChatsConfig.INSTANCE.getChatListSectionUnread() && unread) {
            return 2;
        }
        return 3;
    }

    private boolean isActive() {
        return FinegramChatsConfig.INSTANCE.getChatListSections()
                && (!forTopics || FinegramChatsConfig.INSTANCE.getChatListSectionsInTopics());
    }

    private int configSignature() {
        if (!isActive()) {
            return 0;
        }
        int sig = 1;
        if (FinegramChatsConfig.INSTANCE.getChatListSectionPinned()) {
            sig |= 2;
        }
        if (FinegramChatsConfig.INSTANCE.getChatListSectionUnread()) {
            sig |= 4;
        }
        sig |= (FinegramChatsConfig.INSTANCE.getChatListSectionMargins() & 3) << 3;
        sig |= (FinegramChatsConfig.INSTANCE.getChatListSectionRadius() & 31) << 5;
        return sig;
    }

    private void postInvalidateDecorations(RecyclerView parent) {
        if (decorInvalidatePosted) {
            return;
        }
        decorInvalidatePosted = true;
        parent.post(() -> {
            decorInvalidatePosted = false;
            parent.invalidateItemDecorations();
        });
    }

    private int horizontalInset() {
        int m = FinegramChatsConfig.INSTANCE.getChatListSectionMargins();
        return m == 0 ? 0 : (m == 2 ? dp(12) : dp(8));
    }

    private MessagesController getMessagesController() {
        MessagesController mc = cachedMessagesController;
        if (mc == null) {
            mc = MessagesController.getInstance(currentAccount);
            cachedMessagesController = mc;
        }
        return mc;
    }

    private int groupOf(View view) {
        if (!(view instanceof DialogCell)) {
            return -1;
        }
        DialogCell cell = (DialogCell) view;
        boolean pinned;
        boolean unread;
        if (cell.forumTopic != null) {
            pinned = cell.forumTopic.pinned;
            unread = cell.forumTopic.unread_count > 0 || cell.forumTopic.unread_mentions_count > 0;
        } else {
            TLRPC.Dialog dialog = getMessagesController().dialogs_dict.get(cell.getDialogId());
            if (dialog != null && dialog.isFolder) {
                return 0;
            }
            pinned = dialog != null && dialog.pinned;
            unread = dialog != null && (dialog.unread_count > 0 || dialog.unread_mark);
        }
        return groupForFlags(pinned, unread);
    }

    private int groupAtPosition(RecyclerView parent, int pos, View view) {
        if (pos < 0) {
            return -1;
        }
        if (positionGroupProvider != null) {
            return positionGroupProvider.groupAt(pos);
        }
        RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (adapter instanceof DialogsAdapter) {
            int state = ((DialogsAdapter) adapter).getDialogSectionState(pos);
            if (state < 0) {
                return -1;
            }
            if (state == 0) {
                return 0;
            }
            return groupForFlags((state & 2) != 0, (state & 4) != 0);
        }
        return view != null ? groupOf(view) : -1;
    }

    private void collectSortedChildren(RecyclerView parent) {
        sortedChildren.clear();
        int count = parent.getChildCount();
        if (count > childGroups.length) {
            childGroups = new int[count];
            childPositions = new int[count];
        }
        for (int i = 0; i < count; i++) {
            View child = parent.getChildAt(i);
            if (child != null && child.getVisibility() == View.VISIBLE && child instanceof DialogCell) {
                sortedChildren.add(child);
            }
        }
        int n = sortedChildren.size();
        for (int i = 1; i < n; i++) {
            View key = sortedChildren.get(i);
            float keyY = key.getY();
            int j = i - 1;
            while (j >= 0 && sortedChildren.get(j).getY() > keyY) {
                sortedChildren.set(j + 1, sortedChildren.get(j));
                j--;
            }
            sortedChildren.set(j + 1, key);
        }
        for (int i = 0; i < n; i++) {
            View child = sortedChildren.get(i);
            int pos = parent.getChildAdapterPosition(child);
            childPositions[i] = pos;
            childGroups[i] = pos != RecyclerView.NO_POSITION ? groupAtPosition(parent, pos, child) : groupOf(child);
        }
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (!isActive() || !(view instanceof DialogCell)) {
            return;
        }
        int pos = parent.getChildAdapterPosition(view);
        if (pos == RecyclerView.NO_POSITION) {
            return;
        }
        int curGroup = groupAtPosition(parent, pos, view);
        if (curGroup < 0) {
            return;
        }
        int inset = horizontalInset();
        outRect.left = inset;
        outRect.right = inset;
        int prevGroup = pos > 0 ? groupAtPosition(parent, pos - 1, null) : -1;
        if (prevGroup < 0) {
            outRect.top = dp(6);
        } else if (prevGroup != curGroup) {
            outRect.top = dp(8);
        }
        int nextGroup = groupAtPosition(parent, pos + 1, null);
        if (nextGroup < 0) {
            outRect.bottom = dp(6);
        }
    }

    @Override
    public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int sig = configSignature();
        if (sig != lastConfigSig) {
            if (lastConfigSig != -1) {
                postInvalidateDecorations(parent);
            }
            lastConfigSig = sig;
        }
        if ((sig & 1) == 0) {
            return;
        }
        int grayColor = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider);
        int cardColor = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        grayPaint.setColor(grayColor);
        cardPaint.setColor(cardColor);
        canvas.drawRect(0, 0, parent.getWidth(), parent.getHeight(), grayPaint);

        collectSortedChildren(parent);
        collectedInDraw = true;
        int n = sortedChildren.size();
        if (n == 0) {
            return;
        }
        float inset = horizontalInset();
        float radius = dp(FinegramChatsConfig.INSTANCE.getChatListSectionRadius());
        float maxGap = dp(4);
        int parentWidth = parent.getWidth();
        int parentHeight = parent.getHeight();
        boolean foundInsetMismatch = false;
        int i = 0;
        while (i < n) {
            int g = childGroups[i];
            int j = i;
            while (j + 1 < n && childGroups[j + 1] == g) {
                int pCur = childPositions[j];
                int pNxt = childPositions[j + 1];
                if (pCur >= 0 && pNxt >= 0 && pNxt != pCur + 1) {
                    break;
                }
                View cur = sortedChildren.get(j);
                View nxt = sortedChildren.get(j + 1);
                if (nxt.getY() - (cur.getY() + cur.getHeight()) > maxGap) {
                    foundInsetMismatch = true;
                    break;
                }
                j++;
            }
            View first = sortedChildren.get(i);
            View last = sortedChildren.get(j);
            int firstPos = childPositions[i];
            int lastPos = childPositions[j];
            float top = first.getY();
            float bottom = last.getY() + last.getHeight();
            boolean continuesAbove = firstPos > 0 && top <= maxGap && groupAtPosition(parent, firstPos - 1, null) == g;
            boolean continuesBelow = lastPos >= 0 && bottom >= parentHeight - maxGap && groupAtPosition(parent, lastPos + 1, null) == g;
            float drawTop = continuesAbove ? top - radius - dp(2) : top;
            float drawBottom = continuesBelow ? bottom + radius + dp(2) : bottom;
            cardRect.set(inset, drawTop, parentWidth - inset, drawBottom);
            canvas.drawRoundRect(cardRect, radius, radius, cardPaint);
            i = j + 1;
        }
        if (foundInsetMismatch && !parent.isAnimating()) {
            postInvalidateDecorations(parent);
        }
    }

    @Override
    public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (!isActive()) {
            collectedInDraw = false;
            return;
        }
        if (!collectedInDraw) {
            collectSortedChildren(parent);
        }
        collectedInDraw = false;
        int n = sortedChildren.size();
        if (n == 0) {
            return;
        }
        int grayColor = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider);
        grayPaint.setColor(grayColor);
        rimPaint.setColor(Theme.isCurrentThemeDark() ? 0x1AFFFFFF : 0x16000000);
        dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
        float inset = horizontalInset();
        float radius = dp(FinegramChatsConfig.INSTANCE.getChatListSectionRadius());
        float maxGap = dp(4);
        int parentWidth = parent.getWidth();
        int parentHeight = parent.getHeight();
        boolean isRtl = LocaleController.isRTL;
        int i = 0;
        while (i < n) {
            int g = childGroups[i];
            int j = i;
            while (j + 1 < n && childGroups[j + 1] == g) {
                int pCur = childPositions[j];
                int pNxt = childPositions[j + 1];
                if (pCur >= 0 && pNxt >= 0 && pNxt != pCur + 1) {
                    break;
                }
                View cur = sortedChildren.get(j);
                View nxt = sortedChildren.get(j + 1);
                if (nxt.getY() - (cur.getY() + cur.getHeight()) > maxGap) {
                    break;
                }
                j++;
            }
            for (int k = i; k <= j; k++) {
                View row = sortedChildren.get(k);
                int pos = childPositions[k];
                if (g < 0 || pos < 0 || groupAtPosition(parent, pos + 1, null) != g
                        || Math.abs(row.getTranslationX()) >= 1f || row.getAlpha() < 0.05f) {
                    continue;
                }
                if (k + 1 < n && childPositions[k + 1] == pos + 1) {
                    View next = sortedChildren.get(k + 1);
                    if (Math.abs(next.getTranslationX()) >= 1f || next.getAlpha() < 0.05f
                            || next.getY() - row.getY() - row.getHeight() > maxGap) {
                        continue;
                    }
                }
                float padStart = dp(((DialogCell) row).messagePaddingStart);
                int bottom = Math.round(row.getY() + row.getHeight());
                float left = isRtl ? inset : inset + padStart;
                float right = isRtl ? parentWidth - inset - padStart : parentWidth - inset;
                canvas.drawRect(left, bottom - 1, right, bottom, dividerPaint);
            }
            View first = sortedChildren.get(i);
            View last = sortedChildren.get(j);
            int firstPos = childPositions[i];
            int lastPos = childPositions[j];
            float top = first.getY();
            float bottom = last.getY() + last.getHeight();
            boolean continuesAbove = firstPos > 0 && top <= maxGap && groupAtPosition(parent, firstPos - 1, null) == g;
            boolean continuesBelow = lastPos >= 0 && bottom >= parentHeight - maxGap && groupAtPosition(parent, lastPos + 1, null) == g;
            float drawTop = continuesAbove ? top - radius - dp(2) : top;
            float drawBottom = continuesBelow ? bottom + radius + dp(2) : bottom;
            cardRect.set(inset, drawTop, parentWidth - inset, drawBottom);
            cornerMaskPath.reset();
            cornerMaskPath.addRect(inset - dp(1), drawTop - dp(1), parentWidth - inset + dp(1), drawBottom + dp(1), Path.Direction.CW);
            cornerMaskPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
            canvas.drawPath(cornerMaskPath, grayPaint);
            canvas.drawRoundRect(cardRect, radius, radius, rimPaint);
            i = j + 1;
        }
    }
}
