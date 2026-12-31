package org.telegram.ui.Gifts;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.tl.TL_wallet;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Wallet.GramWallet;

public class OnchainGiftOffers {

    public static final int[] DURATIONS = { 21600, 43200, 86400, 129600, 172800, 259200 };
    public static final long MIN_AMOUNT = 1_000_000_000L;
    public static final long MAX_AMOUNT = 1_000_000L * 1_000_000_000L;

    private static final long INTENT_TTL_MS = 30 * 60 * 1000L;

    public static void intentRandomId(int currentAccount, String slug, long amount, int duration, Utilities.Callback<Long> done) {
        final long newRandomId = org.telegram.messenger.SendMessagesHelper.getInstance(currentAccount).getNextRandomId();
        org.telegram.messenger.MessagesStorage.getInstance(currentAccount).getOnchainOfferIntent(slug, amount, duration, INTENT_TTL_MS, newRandomId, done);
    }

    public static void forgetIntents(int currentAccount, String slug) {
        org.telegram.messenger.MessagesStorage.getInstance(currentAccount).removeOnchainOfferIntents(slug);
    }

    public static long minAmount(TL_stars.TL_starGiftUnique gift) {
        return gift != null && gift.offer_min_amount > 0 ? gift.offer_min_amount : MIN_AMOUNT;
    }

    public static long maxAmount(TL_stars.TL_starGiftUnique gift) {
        return MAX_AMOUNT;
    }

    private static final long ROW_UNIT = 100_000L;

    public static boolean canOffer(int currentAccount, TL_stars.TL_starGiftUnique gift, boolean inMyWallet) {
        if (gift == null || TextUtils.isEmpty(gift.gift_address) || TextUtils.isEmpty(gift.owner_address) || TextUtils.isEmpty(gift.slug) || inMyWallet) return false;
        if (gift.offer_min_amount <= 0) return false;
        if (gift.resell_amount != null && !gift.resell_amount.isEmpty()) return false;
        final MessagesController controller = MessagesController.getInstance(currentAccount);
        if (!controller.config.walletAvailable.get()) return false;
        final long ownerId = org.telegram.messenger.DialogObject.getPeerDialogId(gift.owner_id);
        if (ownerId != 0 && ownerId == org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId()) return false;
        if (!TextUtils.isEmpty(gift.owner_address)) {
            final String myAddress = GramWallet.getInstance(currentAccount).getAddress();
            if (myAddress != null && GramWallet.addressEquals(gift.owner_address, myAddress)) return false;
        }
        return true;
    }

    public static boolean canOfferOffchain(TL_stars.TL_starGiftUnique gift) {
        return gift != null && TextUtils.isEmpty(gift.owner_address) && gift.offer_min_stars > 0 && gift.owner_id != null;
    }

    public static boolean isPending(int currentAccount, TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        return !action.accepted && !action.declined && !action.cancelled && !action.expired && !action.settled && !action.cancelling
            && action.expires_at > ConnectionsManager.getInstance(currentAccount).getCurrentTime();
    }

    public static boolean canWithdraw(TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        return action.buyer && !action.accepted && !action.declined && !action.cancelled && !action.expired && !action.settled && !action.cancelling;
    }

    public static boolean hasAction(int currentAccount, TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        return action.buyer ? canWithdraw(action) : isPending(currentAccount, action);
    }

    private static final java.util.HashMap<Long, Long> busy = new java.util.HashMap<>();
    private static final long BUSY_REQUEST_MS = 30_000L;
    private static final long BUSY_QUEUED_MS = 5 * 60_000L;
    private static final long BUSY_SENT_MS = 60_000L;

    private static boolean begin(long offerId) {
        final long now = android.os.SystemClock.elapsedRealtime();
        final Long until = busy.get(offerId);
        if (until != null && until > now) return false;
        busy.put(offerId, now + BUSY_REQUEST_MS);
        busyChanged();
        return true;
    }

    private static void hold(long offerId, long ms) {
        busy.put(offerId, ms == Long.MAX_VALUE ? Long.MAX_VALUE : android.os.SystemClock.elapsedRealtime() + ms);
        busyChanged();
    }

    private static void end(long offerId) {
        busy.remove(offerId);
        sentOps.remove(offerId);
        busyChanged();
    }

    private static final java.util.HashSet<Long> sentOps = new java.util.HashSet<>();

    private static void holdSent(long offerId, long ms) {
        sentOps.add(offerId);
        hold(offerId, ms);
    }

    private static void busyChanged() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.onchainOfferBusyChanged);
    }

    private static final java.util.HashMap<String, Long> declineSent = new java.util.HashMap<>();

    private static boolean isDeclineSent(int currentAccount, long offerId) {
        final Long until = declineSent.get(acceptKey(currentAccount, offerId));
        if (until == null) return false;
        if (until > android.os.SystemClock.elapsedRealtime()) return true;
        declineSent.remove(acceptKey(currentAccount, offerId));
        return false;
    }

    public static boolean isBusy(int currentAccount, long offerId) {
        final Long until = busy.get(offerId);
        if (until != null && until > android.os.SystemClock.elapsedRealtime()) return true;
        return isAcceptSent(currentAccount, offerId) || isDeclineSent(currentAccount, offerId);
    }

    public static boolean isSent(int currentAccount, long offerId) {
        final Long until = busy.get(offerId);
        if (until != null && until > android.os.SystemClock.elapsedRealtime() && sentOps.contains(offerId)) return true;
        return isAcceptSent(currentAccount, offerId) || isDeclineSent(currentAccount, offerId);
    }

    private static final java.util.HashMap<String, Long> acceptSent = new java.util.HashMap<>();
    private static final long ACCEPT_SENT_MS = 10 * 60_000L;
    private static final int ACCEPT_SETTLE_MARGIN_S = 10;

    private static String acceptKey(int currentAccount, long offerId) {
        return currentAccount + ":" + offerId;
    }

    public static boolean isAcceptSent(int currentAccount, long offerId) {
        final Long until = acceptSent.get(acceptKey(currentAccount, offerId));
        if (until == null) return false;
        if (until > android.os.SystemClock.elapsedRealtime()) return true;
        acceptSent.remove(acceptKey(currentAccount, offerId));
        return false;
    }

    public static CharSequence summaryText(TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        final String giftName = nbsp(action.gift != null ? OnchainGiftSale.giftName(action.gift) : "");
        final String amount = nbsp(OnchainGiftSale.gramText(action.amount));
        final boolean accepted = action.accepted || action.settled;
        if (action.buyer) {
            if (accepted) return AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteAccepted, amount, giftName));
            if (action.declined) return AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteDeclined, amount, giftName));
            if (action.cancelled) return AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteWithdrawn, amount, giftName));
        } else if (accepted) {
            return AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteYouSold, giftName, amount));
        }
        final int summary = action.declined ? R.string.GiftOnchainOfferSummaryYouDeclined :
            action.cancelled ? R.string.GiftOnchainOfferSummaryWithdrawn :
            action.expired ? (action.buyer ? R.string.GiftOnchainOfferSummaryYourExpired : R.string.GiftOnchainOfferSummaryExpired) : 0;
        if (summary == 0) return cardText(action);
        return AndroidUtilities.replaceTags(formatString(summary, amount, giftName));
    }

    public static CharSequence cardText(TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        final String giftName = nbsp(action.gift != null ? OnchainGiftSale.giftName(action.gift) : "");
        final String amount = nbsp(OnchainGiftSale.gramText(action.amount));
        if (action.buyer) {
            return AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferOut, amount, giftName));
        }
        final String usd = nbsp(OnchainGiftSale.usd(action.amount));
        return AndroidUtilities.replaceTags(usd != null ?
            formatString(R.string.GiftOnchainOfferIn, amount, usd, giftName) :
            formatString(R.string.GiftOnchainOfferInNoUsd, amount, giftName));
    }

    private static String nbsp(String s) {
        return s == null ? null : s.replace(' ', '\u00A0');
    }

    public static CharSequence cardStatus(int currentAccount, TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        if (action.settled && !action.accepted) return getString(R.string.GiftOnchainOfferStatusSettled);
        if (action.accepted || action.declined) return null;
        if (action.cancelled) return getString(R.string.GiftOnchainOfferStatusWithdrawn);
        if (action.cancelling) return getString(R.string.GiftOnchainOfferStatusCancelling);
        final int remaining = remainingSeconds(currentAccount, action);
        if (action.expired) return getString(R.string.GiftOnchainOfferStatusExpired);
        if (remaining == 0) return getString(R.string.GiftOnchainOfferStatusExpiring);
        return AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferExpiresIn, formatCountdown(remaining)));
    }

    public static boolean isResolution(TLRPC.Message message) {
        return message != null && message.action instanceof TLGen_MessageAction_messageActionStarGiftOnchainOffer
            && message.reply_to != null && message.reply_to.reply_to_msg_id != 0;
    }

    public static CharSequence resolutionText(TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        final java.util.ArrayList<CharSequence> notes = outcomeNotes(action);
        if (notes.isEmpty()) return summaryText(action);
        final android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (int i = 0; i < notes.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(notes.get(i));
        }
        return sb;
    }

    private static java.util.ArrayList<CharSequence> outcomeNotes(TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        final java.util.ArrayList<CharSequence> notes = new java.util.ArrayList<>();
        final String giftName = nbsp(action.gift != null ? OnchainGiftSale.giftName(action.gift) : "");
        final String amount = nbsp(OnchainGiftSale.gramText(action.amount));
        final boolean accepted = action.accepted || action.settled;
        if (action.buyer) {
            if (accepted) {
                notes.add(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteAccepted, amount, giftName)));
            } else if (action.declined) {
                notes.add(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteDeclined, amount, giftName)));
            } else if (action.cancelled) {
                notes.add(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteWithdrawn, amount, giftName)));
            }
            if (!accepted && (action.flags & TLObject.FLAG_4) != 0) {
                notes.add(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteRefunded, nbsp(OnchainGiftSale.gramText(action.buyer_refund)))));
            }
            if (action.cancelled && (action.flags & TLObject.FLAG_5) != 0 && action.fine > 0) {
                notes.add(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteFine, nbsp(OnchainGiftSale.gramText(action.fine)))));
            }
        } else {
            if (accepted) {
                notes.add(getString(R.string.GiftOnchainOfferNoteYouAccepted));
                notes.add(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferNoteYouSold, giftName, amount)));
            } else if (action.declined) {
                notes.add(getString(R.string.GiftOnchainOfferNoteYouDeclined));
            }
        }
        return notes;
    }

    public static int remainingSeconds(int currentAccount, TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        return Math.max(0, action.expires_at - ConnectionsManager.getInstance(currentAccount).getCurrentTime());
    }

    private static String formatCountdown(int seconds) {
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    public static boolean isSold(TLGen_MessageAction_messageActionStarGiftOnchainOffer action) {
        return !action.buyer && (action.accepted || action.settled);
    }

    public static void send(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long ownerDialogId, long amount, int duration, long randomId,
                            Theme.ResourcesProvider resourcesProvider, Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent, Runnable onBroadcast) {
        final TLMethod_payments_sendStarGiftOnchainOffer req = new TLMethod_payments_sendStarGiftOnchainOffer();
        req.slug = gift.slug;
        req.amount = amount;
        req.duration = duration;
        req.random_id = randomId;
        final String giftName = OnchainGiftSale.giftName(gift);
        if (setLoading != null) setLoading.run(true);
        ConnectionsManager.getInstance(currentAccount).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (tx, error) -> {
            if (setLoading != null) setLoading.run(false);
            if (tx == null || tx.message == null) {
                if (error != null && "STARGIFT_ONCHAIN_OFFER_INTENT_CONFLICT".equals(error.text)) {
                    forgetIntents(currentAccount, gift.slug);
                }
                OnchainGiftSale.showError(context, currentAccount, resourcesProvider, bulletins, error);
                return;
            }
            final GramWallet.PreparedMessage message = prepared(context, resourcesProvider, bulletins, currentAccount, tx);
            if (message == null) return;

            showOfferConfirm(context, currentAccount, gift, ownerDialogId, amount, tx, message, resourcesProvider, bulletins, onSent, onBroadcast);
        });
    }

    public static void withdraw(Context context, int currentAccount, int msgId, TLGen_MessageAction_messageActionStarGiftOnchainOffer action,
                                Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins) {
        final long offerId = action.offer_id;
        if (!begin(offerId)) return;
        final TLMethod_payments_cancelStarGiftOnchainOffer req = new TLMethod_payments_cancelStarGiftOnchainOffer();
        req.offer_msg_id = msgId;
        ConnectionsManager.getInstance(currentAccount).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (tx, error) -> {
            if (tx == null || tx.message == null) {
                end(offerId);
                OnchainGiftSale.showError(context, currentAccount, resourcesProvider, bulletins, error);
                return;
            }
            final GramWallet.PreparedMessage message = prepared(context, resourcesProvider, bulletins, currentAccount, tx);
            if (message == null) {
                end(offerId);
                return;
            }
            OnchainGiftConfirmSheet.estimateFee(currentAccount, message, networkFee -> {
                showWithdrawAlert(context, currentAccount, action, tx, message, networkFee, resourcesProvider, bulletins);
            });
        });
    }

    public static void accept(Context context, int currentAccount, int msgId, TLGen_MessageAction_messageActionStarGiftOnchainOffer action,
                              Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins) {
        final long offerId = action.offer_id;
        if (isAcceptSent(currentAccount, offerId)) {
            showAcceptSent(bulletins);
            return;
        }
        if (!begin(offerId)) return;
        final TLMethod_payments_acceptStarGiftOnchainOffer req = new TLMethod_payments_acceptStarGiftOnchainOffer();
        req.offer_msg_id = msgId;
        ConnectionsManager.getInstance(currentAccount).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (tx, error) -> {
            if (tx == null || tx.message == null) {
                end(offerId);
                if (error != null && "STARGIFT_ONCHAIN_SALE_ACTIVE".equals(error.text)) {
                    OnchainGiftSale.showAlert(context, resourcesProvider, getString(R.string.GiftOnchainOfferUnlistFirst));
                    return;
                }
                OnchainGiftSale.showError(context, currentAccount, resourcesProvider, bulletins, error);
                return;
            }
            final GramWallet.PreparedMessage message = prepared(context, resourcesProvider, bulletins, currentAccount, tx);
            if (message == null) {
                end(offerId);
                return;
            }
            if (tx.gasless_message != null) {
                try {
                    message.withGasless(GramWallet.PreparedMessage.of(tx.gasless_message));
                } catch (Exception e) {
                    org.telegram.messenger.FileLog.e(e);
                }
            }

            showSaleConfirm(context, currentAccount, msgId, action, message, resourcesProvider, bulletins);
        });
    }

    private static void showOfferConfirm(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long ownerDialogId, long amount,
                                         TLGen_payments_StarGiftOnchainOfferTx tx, GramWallet.PreparedMessage message,
                                         Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, Runnable onSent, Runnable onBroadcast) {
        final String giftName = OnchainGiftSale.giftName(gift);
        final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, gift, resourcesProvider);
        final String ownerName = ownerDialogId != 0 ? org.telegram.messenger.DialogObject.getShortName(currentAccount, ownerDialogId) : null;
        sheet.setTexts(getString(R.string.GiftOnchainOfferConfirmTitle), AndroidUtilities.replaceTags(!TextUtils.isEmpty(ownerName) ?
            formatString(R.string.GiftOnchainOfferConfirmTextUser, ownerName, giftName) :
            formatString(R.string.GiftOnchainOfferConfirmText, giftName)));

        final int feeBps = OnchainGiftSale.feeBps(gift);
        final long service = OnchainGiftSale.platformFee(amount, feeBps);
        final long shownTotal = (message.amount + ROW_UNIT - 1) / ROW_UNIT * ROW_UNIT;
        final long shownContract = Math.max(0, shownTotal - amount);
        sheet.tableView.addRow(getString(R.string.GiftOnchainOfferRowYourOffer), OnchainGiftSale.gramPlain(amount - service));
        if (service > 0) {
            sheet.tableView.addRow(getString(R.string.GiftOnchainOfferRowPlatformFee), TextUtils.concat(OnchainGiftSale.gramPlain(service), " ",
                org.telegram.ui.Components.ButtonSpan.make(OnchainGiftSale.feePercent(feeBps), null, resourcesProvider)));
        }
        if (message.amount > amount) {
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowContractFee), OnchainGiftSale.gramPlain(shownContract));
        }
        sheet.tableView.addRow(getString(R.string.GiftOnchainOfferRowYouPay), OnchainGiftSale.gramPlain(shownTotal));
        sheet.tableView.addRow(getString(R.string.GiftOnchainRowYouReceive), giftName);
        final int expiresAt = tx.expires_at;
        if (expiresAt > 0) {
            sheet.tableView.addRow(getString(R.string.GiftOnchainOfferRowExpires), LocaleController.formatDateTime(expiresAt, true));
        }
        final TL_wallet.walletOnchainGiftActionOfferCreate pending = new TL_wallet.walletOnchainGiftActionOfferCreate();
        pending.offer_address = tx.offer_address;
        if (!TextUtils.isEmpty(gift.owner_address)) {
            pending.flags |= TLObject.FLAG_0;
            pending.counterparty_address = gift.owner_address;
        }
        pending.price = amount;
        pending.amount = message.amount;
        pending.service_fee = service;
        if (expiresAt > 0) {
            pending.flags |= TLObject.FLAG_1;
            pending.expires_at = expiresAt;
        }
        message.withPending(pending, gift);
        sheet.setNote(AndroidUtilities.replaceTags(getString(R.string.GiftOnchainOfferRefundNote)))
            .setNotEnoughText(R.string.GiftOnchainNotEnoughToBuy)
            .setMessage(message)
            .setOnBroadcast(() -> {
                if (onBroadcast != null) onBroadcast.run();
                final CharSequence text = AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferSentText,
                    OnchainGiftSale.gramText(message.amount), LocaleController.formatDateTime(expiresAt, true)));
                AndroidUtilities.runOnUIThread(() -> {
                    final BulletinFactory factory = globalBulletins();
                    factory.createSimpleBulletin(R.raw.contact_check, getString(R.string.GiftOnchainOfferSentTitle), text).ignoreDetach().show();
                });
            })
            .setCallbacks(() -> {
                if (onSent != null) onSent.run();
            }, success -> {
                if (!success) showFailed(gift, R.string.GiftOnchainOfferFailed);
            }, err -> OnchainGiftSale.showError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), err))
            .show();
    }

    private static void showWithdrawAlert(Context context, int currentAccount, TLGen_MessageAction_messageActionStarGiftOnchainOffer action,
                                          TLGen_payments_StarGiftOnchainOfferTx tx, GramWallet.PreparedMessage message, long networkFee,
                                          Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins) {
        final long fine = tx.fine > 0 ? tx.fine : 0;
        final long refund = Math.max(0, action.amount - fine);
        final CharSequence text = AndroidUtilities.replaceTags(fine > 0 ?
            formatString(R.string.GiftOnchainOfferWithdrawFee, OnchainGiftSale.gramText(fine), OnchainGiftSale.gramText(refund)) :
            formatString(R.string.GiftOnchainOfferWithdrawFree, OnchainGiftSale.gramText(refund)));
        final CharSequence button = fine > 0 ?
            formatString(R.string.GiftOnchainOfferWithdrawFor, OnchainGiftSale.gramText(fine)) :
            getString(R.string.GiftOnchainOfferWithdraw);
        final TL_wallet.walletOnchainGiftActionOfferCancel pending = new TL_wallet.walletOnchainGiftActionOfferCancel();
        pending.offer_address = action.offer_address;
        pending.flags |= TLObject.FLAG_1;
        pending.price = action.amount;
        pending.refund_amount = refund;
        if (tx.fine > 0) {
            pending.flags |= TLObject.FLAG_2;
            pending.fine = tx.fine;
        }
        message.withPending(pending, action.gift);
        final long offerId = action.offer_id;
        final boolean[] sent = new boolean[1];
        hold(offerId, Long.MAX_VALUE);
        new AlertDialog.Builder(context, resourcesProvider)
            .setOnDismissListener(d -> {
                if (!sent[0]) end(offerId);
            })
            .setTitle(getString(R.string.GiftOnchainOfferWithdrawTitle))
            .setMessage(text)
            .setNegativeButton(getString(R.string.Cancel), null)
            .setPositiveButton(button, (di, w) -> {
                if (!OnchainGiftConfirmSheet.checkBalance(context, currentAccount, resourcesProvider, bulletins, message.amount + networkFee, R.string.GiftOnchainNotEnoughForFee)) {
                    return;
                }
                final org.telegram.messenger.browser.Browser.Progress p = di.makeButtonLoading(w);
                p.init();
                final boolean[] closed = new boolean[1];
                final Runnable close = () -> {
                    if (closed[0]) return;
                    closed[0] = true;
                    p.end();
                    di.dismiss();
                };
                sent[0] = true;
                holdSent(offerId, BUSY_QUEUED_MS);
                GramWallet.getInstance(currentAccount).sendPreparedMessage(message, err -> {
                    if (err != null) {
                        end(offerId);
                        close.run();
                        OnchainGiftSale.showError(context, currentAccount, resourcesProvider, bulletins, err);
                    }
                }, success -> {
                    close.run();
                    if (!success) {
                        end(offerId);
                        showFailed(action.gift, R.string.GiftOnchainOfferWithdrawFailed);
                    }
                }, () -> {
                    holdSent(offerId, BUSY_SENT_MS);
                    close.run();
                    globalBulletins().createSimpleBulletin(R.raw.contact_check, getString(R.string.GiftOnchainOfferWithdrawSent)).ignoreDetach().show();
                });
            })
            .show();
    }

    private static void showSaleConfirm(Context context, int currentAccount, int msgId, TLGen_MessageAction_messageActionStarGiftOnchainOffer action, GramWallet.PreparedMessage message,
                                        Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins) {
        final String giftName = action.gift != null ? OnchainGiftSale.giftName(action.gift) : "";
        final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, action.gift, resourcesProvider);
        sheet.setTexts(getString(R.string.GiftOnchainOfferSellTitle), AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferSellText, giftName, OnchainGiftSale.gramText(action.amount))));
        sheet.tableView.addRow(getString(R.string.GiftOnchainRowPrice), OnchainGiftSale.gramWithUsd(action.amount));
        OnchainGiftSale.addSellerRows(sheet, action.amount, action.fee_bps, resourcesProvider);
        if (action.gift != null) {
            OnchainGiftSale.addAttributeRows(sheet, action.gift);
            if (action.gift.availability_total > 0) {
                sheet.tableView.addRow(getString(R.string.Gift2Availability),
                    LocaleController.formatPluralStringComma("Gift2QuantityIssued1", action.gift.availability_issued) + LocaleController.formatPluralStringComma("Gift2QuantityIssued2", action.gift.availability_total));
            }
        }
        final TL_wallet.walletOnchainGiftActionOfferAccept pending = new TL_wallet.walletOnchainGiftActionOfferAccept();
        pending.offer_address = action.offer_address;
        pending.price = action.amount;
        message.withPending(pending, action.gift);
        final long offerId = action.offer_id;
        final boolean[] sent = new boolean[1];
        hold(offerId, Long.MAX_VALUE);
        sheet.setOnDismissListener(d -> {
            if (!sent[0]) end(offerId);
        });
        sheet.showCloseButton()
            .setNegativeAction(getString(R.string.GiftOnchainOfferDecline), () ->
                decline(context, currentAccount, msgId, action, resourcesProvider, sheet.getBulletinFactory(), sheet::dismiss));
        sheet.setDeadline(action.expires_at - ACCEPT_SETTLE_MARGIN_S, () ->
            globalBulletins().createErrorBulletin(getString(R.string.GiftOnchainOfferStatusExpired)).ignoreDetach().show());
        sheet.setConfirmText(getString(R.string.GiftOnchainOfferSellButton))
            .setNotEnoughText(R.string.GiftOnchainNotEnoughForFee)
            .setMessage(message)
            .setCallbacks(() -> {
                    sent[0] = true;
                    holdSent(offerId, BUSY_SENT_MS);
                    acceptSent.put(acceptKey(currentAccount, offerId), android.os.SystemClock.elapsedRealtime() + ACCEPT_SENT_MS);
                    busyChanged();
                    globalBulletins().createSimpleBulletin(R.raw.contact_check, formatString(R.string.GiftOnchainOfferSellSent, giftName)).ignoreDetach().show();
                }, success -> {
                    if (success) {
                        globalBulletins().createSimpleBulletin(R.raw.contact_check, formatString(R.string.GiftOnchainOfferAcceptedToast, giftName), 3).ignoreDetach().show();
                    } else {
                        end(offerId);
                        acceptSent.remove(acceptKey(currentAccount, offerId));
                        busyChanged();
                        showFailed(action.gift, R.string.GiftOnchainOfferSellFailed);
                    }
                }, err -> OnchainGiftSale.showError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), err))
            .show();
    }

    public static void decline(Context context, int currentAccount, int msgId, TLGen_MessageAction_messageActionStarGiftOnchainOffer action,
                               Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins) {
        decline(context, currentAccount, msgId, action, resourcesProvider, bulletins, null);
    }

    public static void decline(Context context, int currentAccount, int msgId, TLGen_MessageAction_messageActionStarGiftOnchainOffer action,
                               Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, Runnable onDeclined) {
        if (isAcceptSent(currentAccount, action.offer_id)) {
            showAcceptSent(bulletins);
            return;
        }
        if (isDeclineSent(currentAccount, action.offer_id)) return;
        final String giftName = action.gift != null ? OnchainGiftSale.giftName(action.gift) : "";
        new AlertDialog.Builder(context, resourcesProvider)
            .setTitle(getString(R.string.GiftOnchainOfferDeclineTitle))
            .setMessage(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainOfferDeclineText, OnchainGiftSale.gramText(action.amount), giftName)))
            .setNegativeButton(getString(R.string.Cancel), null)
            .setPositiveButton(getString(R.string.GiftOnchainOfferDecline), (di, w) -> {
                if (isAcceptSent(currentAccount, action.offer_id)) {
                    showAcceptSent(bulletins);
                    return;
                }
                if (isDeclineSent(currentAccount, action.offer_id)) return;
                final String key = acceptKey(currentAccount, action.offer_id);
                declineSent.put(key, android.os.SystemClock.elapsedRealtime() + BUSY_REQUEST_MS);
                busyChanged();
                final TLMethod_payments_declineStarGiftOnchainOffer req = new TLMethod_payments_declineStarGiftOnchainOffer();
                req.offer_msg_id = msgId;
                ConnectionsManager.getInstance(currentAccount).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (updates, error) -> {
                    if (updates != null) {
                        declineSent.put(key, android.os.SystemClock.elapsedRealtime() + BUSY_SENT_MS);
                        busyChanged();
                        MessagesController.getInstance(currentAccount).processUpdates(updates, false);
                        if (onDeclined != null) onDeclined.run();
                        globalBulletins().createSimpleBulletin(R.raw.contact_check, getString(R.string.GiftOnchainOfferDeclined)).ignoreDetach().show();
                    } else {
                        declineSent.remove(key);
                        busyChanged();
                        OnchainGiftSale.showError(context, currentAccount, resourcesProvider, bulletins, error);
                    }
                });
            })
            .makeRed(AlertDialog.BUTTON_POSITIVE)
            .show();
    }

    private static void showAcceptSent(BulletinFactory bulletins) {
        (bulletins != null ? bulletins : globalBulletins()).createSimpleBulletin(R.raw.error, getString(R.string.GiftOnchainOfferAcceptSent)).show();
    }

    private static GramWallet.PreparedMessage prepared(Context context, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, int currentAccount, TLGen_payments_StarGiftOnchainOfferTx tx) {
        try {
            return GramWallet.PreparedMessage.of(tx.message);
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
            OnchainGiftSale.showError(context, currentAccount, resourcesProvider, bulletins, GramWallet.ERROR_UNSUPPORTED_SEND_MODE);
            return null;
        }
    }

    private static void showFailed(TL_stars.StarGift gift, int resId) {
        final String giftName = gift != null ? OnchainGiftSale.giftName(gift) : "";
        AndroidUtilities.runOnUIThread(() ->
            globalBulletins().createErrorBulletin(formatString(resId, giftName)).ignoreDetach().show());
    }

    private static BulletinFactory globalBulletins() {
        final org.telegram.ui.ActionBar.BaseFragment fragment = org.telegram.ui.LaunchActivity.getSafeLastFragment();
        return fragment != null ? BulletinFactory.of(fragment) : BulletinFactory.global();
    }
}
