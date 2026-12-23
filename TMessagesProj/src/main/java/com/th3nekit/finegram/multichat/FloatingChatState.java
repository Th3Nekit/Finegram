/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

public final class FloatingChatState {
    public final int account;
    public final long owner, dialogId, topicId;
    private boolean alive = true;
    private boolean expanded = true;
    private boolean engaged;
    private boolean editing;
    private boolean atLatest = true;
    private boolean sending;
    private int inputGeneration;

    public FloatingChatState(int account, long owner, long dialogId, long topicId) {
        this.account = account;
        this.owner = owner;
        this.dialogId = dialogId;
        this.topicId = topicId;
    }

    public boolean matches(int account, long owner, long dialogId, long topicId) {
        return alive && this.account == account && this.owner == owner && owner != 0
                && this.dialogId == dialogId && this.topicId == topicId;
    }

    public boolean expanded() {
        return alive && expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
        releaseInput();
    }

    public void engage() {
        engaged = alive && expanded;
    }

    public void setAtLatest(boolean atLatest) {
        this.atLatest = atLatest;
    }

    public boolean canRead() {
        return alive && expanded && engaged && atLatest;
    }

    public boolean ownsInput() {
        return alive && expanded && editing;
    }

    public int beginEdit() {
        engage();
        editing = alive && expanded;
        return ++inputGeneration;
    }

    public boolean acceptIme(int generation, int account, long owner) {
        return ownsInput() && inputGeneration == generation
                && this.account == account && this.owner == owner;
    }

    public void releaseInput() {
        editing = false;
        engaged = false;
        inputGeneration++;
    }

    public boolean sending() {
        return sending;
    }

    public boolean beginSend(int account, long owner, long dialogId, long topicId,
                             int replyAccount, long replyDialog, long replyTopic, boolean allowed) {
        if (!allowed || sending || !expanded() || !matches(account, owner, dialogId, topicId)
                || replyAccount != account || replyDialog != dialogId || replyTopic != topicId) {
            return false;
        }
        sending = true;
        return true;
    }

    public void finishSend() {
        sending = false;
    }

    public void close() {
        alive = false;
        sending = false;
        releaseInput();
    }

    public static boolean acceptPermission(long request, long latest, long created, long now,
                                           long owner, long currentOwner) {
        return request != 0 && request == latest && owner != 0 && owner == currentOwner
                && now >= created && now - created <= 120000;
    }
}
