/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.ui;

public final class MessageMenuSession {
    private Runnable pending;
    private Runnable afterDismiss;
    private boolean ready;
    private boolean opened;
    private boolean cancelled;
    private boolean closing;
    private boolean closed;

    public void whenReady(Runnable action, boolean waiting) {
        if (cancelled || opened) {
            return;
        }
        pending = action;
        if (!waiting || ready) {
            ready();
        }
    }

    public void ready() {
        ready = true;
        if (cancelled || opened || pending == null) {
            return;
        }
        Runnable action = pending;
        pending = null;
        opened = true;
        action.run();
    }

    public void cancel() {
        cancelled = true;
        pending = null;
    }

    public boolean beginClose() {
        if (closing || closed) {
            return false;
        }
        cancel();
        closing = true;
        return true;
    }

    public boolean finishClose() {
        if (closed) {
            return false;
        }
        cancel();
        closing = false;
        closed = true;
        return true;
    }

    public void runAfterDismiss(Runnable action) {
        if (opened && !cancelled && afterDismiss == null) {
            afterDismiss = action;
        }
    }

    public void dispatchDismissed() {
        if (closed && afterDismiss != null) {
            Runnable action = afterDismiss;
            afterDismiss = null;
            action.run();
        }
    }

    public boolean isClosing() {
        return closing;
    }

    public boolean isClosed() {
        return closed;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public boolean isOpened() {
        return opened;
    }
}
