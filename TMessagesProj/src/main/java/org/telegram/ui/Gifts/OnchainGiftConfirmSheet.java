package org.telegram.ui.Gifts;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.BottomSheetLayouted;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.LoadingSpan;
import org.telegram.ui.Components.TableView;
import org.telegram.ui.Components.TextHelper;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;
import org.telegram.ui.Wallet.GramWallet;

public class OnchainGiftConfirmSheet extends BottomSheetLayouted {

    private final GramWallet wallet;
    private final TextView titleView;
    private final LinkSpanDrawable.LinksTextView textView;
    public final TableView tableView;
    private final LinkSpanDrawable.LinksTextView noteView;
    private final TextView feeView;
    private final ButtonWithCounterView cancelButton;
    private final ButtonWithCounterView confirmButton;

    private GramWallet.PreparedMessage message;
    private Runnable cancelEmulation;
    private long fee;
    private boolean sending;
    private boolean queued;
    private boolean handedOver;
    private boolean broadcastRan;
    private boolean confirmWhenEstimated;
    private final Runnable estimateTimeout = this::onEstimateTimeout;
    private static final long ESTIMATE_TIMEOUT_MS = 5000;

    private int deadline;
    private Runnable onDeadline;
    private final Runnable deadlineCheck = this::checkDeadline;

    private int notEnoughResId = R.string.GiftOnchainNotEnoughForFee;
    private Runnable onQueued;
    private Runnable onSent;
    private Utilities.Callback<Boolean> onCompleted;
    private Runnable onBroadcast;
    private Utilities.Callback<String> onError;

    public OnchainGiftConfirmSheet(Context context, int currentAccount, TL_stars.StarGift gift, Theme.ResourcesProvider resourcesProvider) {
        super(context, resourcesProvider);
        this.currentAccount = currentAccount;
        this.wallet = GramWallet.getInstance(currentAccount);
        fixNavigationBar();
        layout.setLayoutParams(new androidx.recyclerview.widget.RecyclerView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        topPadding = 0.1f;
        final float pad = (float) backgroundPaddingLeft / AndroidUtilities.density;

        final FrameLayout header = new FrameLayout(context);
        layout.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        closeButton = new ImageView(context);
        closeButton.setScaleType(ImageView.ScaleType.CENTER);
        closeButton.setImageResource(R.drawable.msg_close);
        ThemeBind.colorFilter(closeButton, Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider, android.graphics.PorterDuff.Mode.SRC_IN);
        closeButton.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), Theme.RIPPLE_MASK_CIRCLE_20DP));
        closeButton.setContentDescription(getString(R.string.Close));
        closeButton.setOnClickListener(v -> dismiss());
        closeButton.setVisibility(View.GONE);
        header.addView(closeButton, LayoutHelper.createFrame(40, 40, Gravity.LEFT | Gravity.TOP, pad + 8, 8, 0, 0));

        if (gift != null) {
            final GiftSheet.GiftCell giftCell = new GiftSheet.GiftCell(context, currentAccount, resourcesProvider) {
                @Override
                public boolean dispatchTouchEvent(MotionEvent ev) {
                    return false;
                }
            };
            final boolean hasBackdrop = org.telegram.ui.Stars.StarsController.findAttribute(gift.attributes, TLGen_StarGiftAttribute_starGiftAttributeBackdrop.class) != null;
            giftCell.setStarsGift(gift, false, false, false, hasBackdrop, false);
            giftCell.setImageSize(dp(90));
            giftCell.hidePrice();
            header.addView(giftCell, LayoutHelper.createFrame(120, 120, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 20, 0, 12));
        }

        titleView = TextHelper.makeTextView(context, 20, Theme.key_windowBackgroundWhiteBlackText, true);
        titleView.setGravity(Gravity.CENTER);
        layout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 32, gift == null ? 20 : 0, 32, 0));

        textView = new LinkSpanDrawable.LinksTextView(context, resourcesProvider);
        textView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 15);
        textView.setGravity(Gravity.CENTER);
        ThemeBind.textColor(textView, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        ThemeBind.linkTextColor(textView, Theme.key_windowBackgroundWhiteLinkText, resourcesProvider);
        layout.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 32, 8, 32, 0));

        tableView = new TableView(context, resourcesProvider);
        tableView.setMaxTitleWidth(.4f);
        layout.addView(tableView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL, pad + 14, 18, pad + 14, 0));

        noteView = new LinkSpanDrawable.LinksTextView(context, resourcesProvider);
        noteView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 15);
        noteView.setGravity(Gravity.CENTER);
        ThemeBind.textColor(noteView, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        noteView.setVisibility(View.GONE);
        layout.addView(noteView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 32, 16, 32, 0));

        feeView = TextHelper.makeTextView(context, 14, Theme.key_windowBackgroundWhiteGrayText, false);
        feeView.setGravity(Gravity.CENTER);
        layout.addView(feeView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 32, 14, 32, 12));

        final FrameLayout buttonContainer = new FrameLayout(context);
        ThemeBind.backgroundColor(buttonContainer, Theme.key_dialogBackground, resourcesProvider);
        final LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        cancelButton = new ButtonWithCounterView(context, false, resourcesProvider);
        cancelButton.setRound();
        cancelButton.setBackground(Theme.createRoundRectDrawable(dp(24), Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider), 0.07f)));
        cancelButton.setTextColorKey(Theme.key_windowBackgroundWhiteBlackText);
        cancelButton.setText(getString(R.string.Cancel), false);
        cancelButton.setOnClickListener(v -> {
            if (!sending) dismiss();
        });
        buttons.addView(cancelButton, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 6, 0));

        confirmButton = new ButtonWithCounterView(context, resourcesProvider);
        confirmButton.setRound();
        confirmButton.setText(getString(R.string.Confirm), false);
        confirmButton.setOnClickListener(v -> confirm());
        buttons.addView(confirmButton, LayoutHelper.createLinear(0, 48, 1f, 6, 0, 0, 0));

        buttonContainer.addView(buttons, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.FILL, pad + 16, 8, pad + 16, 16));
        containerView.addView(buttonContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL));
        bulletinContainer = new FrameLayout(context);
        bulletinContainer.setPadding(backgroundPaddingLeft + dp(6), 0, backgroundPaddingLeft + dp(6), 0);
        containerView.addView(bulletinContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 200, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL, 0, 0, 0, 8 + 48 + 16));
        recyclerListView.setPadding(recyclerListView.getPaddingLeft(), recyclerListView.getPaddingTop(), recyclerListView.getPaddingRight(), recyclerListView.getPaddingBottom() + dp(8 + 48 + 16));
    }

    private final ImageView closeButton;
    private final FrameLayout bulletinContainer;

    public OnchainGiftConfirmSheet showCloseButton() {
        closeButton.setVisibility(View.VISIBLE);
        return this;
    }

    public OnchainGiftConfirmSheet setNegativeAction(CharSequence text, Runnable action) {
        cancelButton.setText(text, false);
        cancelButton.setOnClickListener(v -> {
            if (!sending) action.run();
        });
        return this;
    }

    public OnchainGiftConfirmSheet setTexts(CharSequence title, CharSequence text) {
        titleView.setText(title);
        setTitle(title);
        textView.setText(text);
        textView.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
        return this;
    }

    public OnchainGiftConfirmSheet setDeadline(int unixTime, Runnable onPassed) {
        deadline = unixTime;
        onDeadline = onPassed;
        scheduleDeadline();
        return this;
    }

    private boolean deadlinePassed() {
        return deadline > 0 && org.telegram.tgnet.ConnectionsManager.getInstance(currentAccount).getCurrentTime() >= deadline;
    }

    private void scheduleDeadline() {
        AndroidUtilities.cancelRunOnUIThread(deadlineCheck);
        if (deadline <= 0) return;
        final long left = (deadline - (long) org.telegram.tgnet.ConnectionsManager.getInstance(currentAccount).getCurrentTime()) * 1000L;
        AndroidUtilities.runOnUIThread(deadlineCheck, Math.max(0, left));
    }

    private void checkDeadline() {
        if (sending || handedOver) return;
        if (!deadlinePassed()) {
            scheduleDeadline();
            return;
        }
        dismiss();
        if (onDeadline != null) onDeadline.run();
    }

    public OnchainGiftConfirmSheet setNote(CharSequence note) {
        noteView.setText(note);
        noteView.setVisibility(TextUtils.isEmpty(note) ? View.GONE : View.VISIBLE);
        return this;
    }

    public OnchainGiftConfirmSheet setConfirmText(CharSequence text) {
        confirmButton.setText(text, false);
        return this;
    }

    public OnchainGiftConfirmSheet setNotEnoughText(int resId) {
        notEnoughResId = resId;
        return this;
    }

    public OnchainGiftConfirmSheet setOnBroadcast(Runnable onBroadcast) {
        this.onBroadcast = onBroadcast;
        return this;
    }

    public BulletinFactory getBulletinFactory() {
        return BulletinFactory.of(bulletinContainer, resourcesProvider);
    }

    public OnchainGiftConfirmSheet setOnQueued(Runnable onQueued) {
        this.onQueued = onQueued;
        return this;
    }

    private Utilities.Callback<Utilities.Callback<GramWallet.PreparedMessage>> beforeSend;
    private boolean checkedBeforeSend;

    public OnchainGiftConfirmSheet setBeforeSend(Utilities.Callback<Utilities.Callback<GramWallet.PreparedMessage>> beforeSend) {
        this.beforeSend = beforeSend;
        return this;
    }

    public OnchainGiftConfirmSheet setCallbacks(Runnable onSent, Utilities.Callback<Boolean> onCompleted, Utilities.Callback<String> onError) {
        this.onSent = onSent;
        this.onCompleted = onCompleted;
        this.onError = onError;
        return this;
    }

    public OnchainGiftConfirmSheet setMessage(GramWallet.PreparedMessage message) {
        this.message = message;
        if (cancelEmulation != null) cancelEmulation.run();
        final SpannableStringBuilder loading = new SpannableStringBuilder(" ");
        loading.setSpan(new LoadingSpan(feeView, dp(140)), 0, loading.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        feeView.setText(loading);
        feeView.setVisibility(View.VISIBLE);
        fee = 0;
        cancelEmulation = wallet.emulatePreparedMessage(message, (transaction, error) -> {
            cancelEmulation = null;
            if (transaction == null || transaction.fee <= 0) {
                feeView.setVisibility(View.GONE);
            } else {
                fee = transaction.fee;
                feeView.setText(LocaleController.formatString(R.string.GiftOnchainNetworkFee, OnchainGiftSale.gramText(fee)));
            }
            if (confirmWhenEstimated) {
                confirmWhenEstimated = false;
                AndroidUtilities.cancelRunOnUIThread(estimateTimeout);
                confirmButton.setLoading(false);
                doConfirm();
            }
        });
        return this;
    }

    private void confirm() {
        if (sending || confirmWhenEstimated || message == null) return;
        if (cancelEmulation != null) {
            confirmWhenEstimated = true;
            confirmButton.setLoading(true);
            AndroidUtilities.runOnUIThread(estimateTimeout, ESTIMATE_TIMEOUT_MS);
            return;
        }
        doConfirm();
    }

    private void onEstimateTimeout() {
        if (!confirmWhenEstimated) return;
        confirmWhenEstimated = false;
        confirmButton.setLoading(false);
        doConfirm();
    }

    private void doConfirm() {
        if (sending || message == null) return;
        if (deadlinePassed()) {
            checkDeadline();
            return;
        }
        if (beforeSend != null && !checkedBeforeSend) {
            sending = true;
            confirmButton.setLoading(true);
            beforeSend.run(fresh -> {
                sending = false;
                confirmButton.setLoading(false);
                if (fresh == null || handedOver || isDismissed()) return;
                message = fresh;
                checkedBeforeSend = true;
                doConfirm();
                checkedBeforeSend = false;
            });
            return;
        }
        final boolean gasless = message.gasless != null && wallet.isGaslessAvailable();
        final long needed = gasless ? message.gasless.amount : message.amount + fee;
        if (wallet.getBalance() < needed) {
            OnchainGiftSale.showNotEnough(getContext(), currentAccount, resourcesProvider, BulletinFactory.of(container, resourcesProvider),
                formatString(notEnoughResId, GramWallet.formatGramCapital(needed)));
            return;
        }
        sending = true;
        confirmButton.setLoading(true);
        wallet.sendPreparedMessage(message, error -> {
            if (error != null) {
                sending = false;
                confirmButton.setLoading(false);
                if (onError != null && !GramWallet.isCancelled(error)) onError.run(error);
                return;
            }
            queued = true;
            if (onQueued != null) onQueued.run();
        }, success -> {
            if (queued) {
                if (!success) {
                    queued = false;
                    sending = false;
                    confirmButton.setLoading(false);
                    if (message.handedToServer) {
                        handedOver = true;
                        dismiss();
                        if (onError != null) onError.run(GramWallet.ERROR_SEND_UNCERTAIN);
                        return;
                    }
                    if (onError != null) onError.run(GramWallet.ERROR_SEND_FAILED);
                    return;
                }
                finishSent();
                runBroadcast();
            }
            if (onCompleted != null) onCompleted.run(success);
        }, () -> {
            finishSent();
            runBroadcast();
        });
    }

    private void finishSent() {
        if (handedOver) return;
        handedOver = true;
        queued = false;
        sending = false;
        dismiss();
        if (onSent != null) onSent.run();
    }

    private void runBroadcast() {
        if (broadcastRan) return;
        broadcastRan = true;
        if (onBroadcast != null) onBroadcast.run();
    }

    @Override
    public void dismiss() {
        if (queued && !handedOver) {
            handedOver = true;
            queued = false;
            if (onSent != null) onSent.run();
        }
        confirmWhenEstimated = false;
        AndroidUtilities.cancelRunOnUIThread(estimateTimeout);
        AndroidUtilities.cancelRunOnUIThread(deadlineCheck);
        if (cancelEmulation != null) {
            cancelEmulation.run();
            cancelEmulation = null;
        }
        super.dismiss();
    }

    public static void estimateFee(int currentAccount, GramWallet.PreparedMessage message, Utilities.Callback<Long> done) {
        final boolean[] finished = new boolean[1];
        final Runnable[] cancel = new Runnable[1];
        final Runnable timeout = () -> {
            if (finished[0]) return;
            finished[0] = true;
            if (cancel[0] != null) cancel[0].run();
            done.run(0L);
        };
        AndroidUtilities.runOnUIThread(timeout, ESTIMATE_TIMEOUT_MS);
        cancel[0] = GramWallet.getInstance(currentAccount).emulatePreparedMessage(message, (transaction, error) -> {
            if (finished[0]) return;
            finished[0] = true;
            AndroidUtilities.cancelRunOnUIThread(timeout);
            done.run(transaction != null && transaction.fee > 0 ? transaction.fee : 0L);
        });
    }

    public static boolean checkBalance(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, long amount, int notEnoughResId) {
        if (GramWallet.getInstance(currentAccount).getBalance() >= amount) return true;
        OnchainGiftSale.showNotEnough(context, currentAccount, resourcesProvider, bulletins, formatString(notEnoughResId, GramWallet.formatGramCapital(amount)));
        return false;
    }
}
