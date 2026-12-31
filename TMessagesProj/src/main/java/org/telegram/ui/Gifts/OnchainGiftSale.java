package org.telegram.ui.Gifts;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.AppGlobalConfig;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.BillingController;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.utils.tlutils.AmountUtils;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.tl.TL_wallet;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LoadingSpan;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;
import org.telegram.ui.Wallet.GramWallet;
import org.telegram.ui.TON.GramEarningsWithdraw;
import org.telegram.ui.Wallet.WalletActivity;

public class OnchainGiftSale {

    private static final long EARNINGS_FEE_RESERVE = 100_000_000L;

    public static boolean usesOnchainMarket(TL_stars.StarGift gift) {
        return gift instanceof TL_stars.TL_starGiftUnique && (((TL_stars.TL_starGiftUnique) gift).onchain_sale || ((TL_stars.TL_starGiftUnique) gift).fixed_sale);
    }

    public static boolean isOnchainLot(TL_stars.StarGift gift) {
        return usesOnchainMarket(gift) && gift.resell_amount != null && !gift.resell_amount.isEmpty();
    }

    public static long price(TL_stars.StarGift gift) {
        return gift == null ? 0 : gift.getResellAmount(AmountUtils.Currency.TON).asNano();
    }

    public static int feeBps(TL_stars.TL_starGiftUnique gift) {
        return gift != null && (gift.flags & org.telegram.tgnet.TLObject.FLAG_20) != 0 && gift.fee_bps >= 0 ? gift.fee_bps : -1;
    }

    public static long platformFee(long price, int feeBps) {
        if (price <= 0 || feeBps <= 0) return 0;
        return price / 10_000L * feeBps + price % 10_000L * feeBps / 10_000L;
    }

    public static long sellerAmount(long price, int feeBps) {
        return price - platformFee(price, feeBps);
    }

    public static String feePercent(int feeBps) {
        return new java.math.BigDecimal(feeBps).movePointLeft(2).stripTrailingZeros().toPlainString() + "%";
    }

    static void addSellerRows(OnchainGiftConfirmSheet sheet, long price, int feeBps, Theme.ResourcesProvider resourcesProvider) {
        if (feeBps < 0) return;
        if (feeBps > 0) {
            sheet.tableView.addRow(getString(R.string.GiftOnchainOfferRowPlatformFee), TextUtils.concat(gramPlain(platformFee(price, feeBps)), " ",
                org.telegram.ui.Components.ButtonSpan.make(feePercent(feeBps), null, resourcesProvider)));
        }
        sheet.tableView.addRow(getString(R.string.GiftOnchainRowYouReceive), gramPlain(sellerAmount(price, feeBps)));
    }

    public static void buy(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long recipientId, TLRPC.TL_textWithEntities caption, boolean showName,
                           Theme.ResourcesProvider resourcesProvider, Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent, Runnable onBought) {
        buy(context, currentAccount, gift, recipientId, caption, showName, resourcesProvider, setLoading, bulletins, onSent, onBought, null, null);
    }

    public static void buy(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long recipientId, TLRPC.TL_textWithEntities caption, boolean showName,
                           Theme.ResourcesProvider resourcesProvider, Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent, Runnable onBought, Runnable onFailed,
                           Utilities.Callback0Return<BulletinFactory> resultBulletins) {
        if (gift == null || TextUtils.isEmpty(gift.slug)) return;
        final long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
        final long toId = recipientId != 0 && recipientId != selfId ? recipientId : 0;
        final TLGen_InputPeer peer = toId != 0 ? MessagesController.getInstance(currentAccount).getInputPeer(toId) : null;
        if (toId != 0 && peer == null) return;
        final GramWallet wallet = GramWallet.getInstance(currentAccount);
        if (!wallet.isStateLoaded()) {
            if (setLoading != null) setLoading.run(true);
            wallet.whenStateLoaded(() -> {
                if (setLoading != null) setLoading.run(false);
                if (wallet.isStateLoaded()) {
                    buy(context, currentAccount, gift, recipientId, caption, showName, resourcesProvider, setLoading, bulletins, onSent, onBought, onFailed, resultBulletins);
                } else if (bulletins != null) {
                    bulletins.makeForError(null).show();
                }
            });
            return;
        }
        final long expectedAmount = price(gift);
        final long walletBalance = wallet.getBalance();
        if (walletBalance < expectedAmount && GramEarningsWithdraw.isAvailable(currentAccount)) {
            if (setLoading != null) setLoading.run(true);
            GramEarningsWithdraw.loadForPurchase(currentAccount, (earnings, err) -> {
                if (setLoading != null) setLoading.run(false);
                if (earnings > 0 && walletBalance + earnings >= expectedAmount + EARNINGS_FEE_RESERVE) {
                    GramEarningsWithdraw.showUseForPurchase(context, currentAccount, earnings, expectedAmount, resourcesProvider, setLoading,
                        () -> buy(context, currentAccount, gift, recipientId, caption, showName, resourcesProvider, setLoading, bulletins, onSent, onBought, onFailed, resultBulletins));
                } else {
                    OnchainGiftConfirmSheet.checkBalance(context, currentAccount, resourcesProvider, bulletins, expectedAmount, R.string.GiftOnchainNotEnoughToBuy);
                }
            });
            return;
        }
        if (!OnchainGiftConfirmSheet.checkBalance(context, currentAccount, resourcesProvider, bulletins, expectedAmount, R.string.GiftOnchainNotEnoughToBuy)) {
            return;
        }
        final TLMethod_payments_buyStarGiftOnchain req = new TLMethod_payments_buyStarGiftOnchain();
        req.slug = gift.slug;
        req.expected_amount = expectedAmount;
        req.peer = peer;
        req.message = caption;
        req.show_name = showName;
        final String name = giftName(gift);
        final Runnable reprice = () -> confirmNewPrice(context, currentAccount, gift, expectedAmount, resourcesProvider, setLoading, bulletins,
            fresh -> buy(context, currentAccount, fresh, recipientId, caption, showName, resourcesProvider, setLoading, bulletins, onSent, onBought, onFailed, resultBulletins));
        prepare(context, currentAccount, req, gift.fixed_sale, resourcesProvider, setLoading, bulletins, (message, fixed) -> {
            if (!fixed && message.amount != expectedAmount) {
                reprice.run();
                return;
            }
            message.withPending(new TL_wallet.walletOnchainGiftActionBuy(), gift);
            final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, gift, resourcesProvider);
            sheet.setTexts(getString(R.string.GiftOnchainBuyConfirmTitle), AndroidUtilities.replaceTags(formatString(fixed ? R.string.GiftOnchainBuyConfirmTextFixed : R.string.GiftOnchainBuyConfirmText, name,
                formatString(R.string.GiftOnchainGramAmount, AmountUtils.Amount.fromNano(expectedAmount, AmountUtils.Currency.TON).asFormatString()))));
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowPrice), gramWithUsd(expectedAmount));
            if (message.amount > expectedAmount) {
                sheet.tableView.addRow(getString(R.string.GiftOnchainRowContractFee), gramPlain(message.amount - expectedAmount));
            }
            if (toId != 0) {
                sheet.tableView.addRow(getString(R.string.WalletRecipient), DialogObject.getName(currentAccount, toId));
                if (caption != null && !TextUtils.isEmpty(caption.text)) {
                    final CharSequence text = new SpannableStringBuilder(caption.text);
                    org.telegram.messenger.MessageObject.addEntitiesToText(text, caption.entities, false, false, false, false);
                    sheet.tableView.addRow(getString(R.string.Message), org.telegram.messenger.Emoji.replaceEmoji(text, null, false));
                }
            } else {
                sheet.tableView.addRow(getString(R.string.GiftOnchainRowYouReceive), name);
            }
            addAttributeRows(sheet, gift);
            sheet.setConfirmText(getString(R.string.GiftOnchainBuyConfirmButton))
                .setNotEnoughText(R.string.GiftOnchainNotEnoughToBuy)
                .setMessage(message)
                .setCallbacks(() -> {
                    if (onSent != null) onSent.run();
                    showGlobalBulletin(gift, toId != 0 ?
                        formatString(R.string.GiftOnchainBuySentTo, name, DialogObject.getShortName(currentAccount, toId)) :
                        formatString(R.string.GiftOnchainBuySent, name), resultBulletins);
                }, success -> {
                    if (!success) {
                        if (onFailed != null) onFailed.run();
                        showGlobalBulletin(gift, formatString(R.string.GiftOnchainFailed, name), resultBulletins);
                        return;
                    }
                    if (onBought != null) onBought.run();
                    StarsController.getInstance(currentAccount).invalidateProfileGiftsWith(gift.slug);
                    if (toId != 0) {
                        StarsController.getInstance(currentAccount).invalidateProfileGifts(toId);
                        showGlobalBulletin(gift, formatString(R.string.GiftOnchainBoughtTo, name, DialogObject.getShortName(currentAccount, toId)), resultBulletins);
                    } else {
                        StarsController.getInstance(currentAccount).invalidateProfileGifts(selfId);
                        GramWallet.getInstance(currentAccount).onCollectibleReceived(gift.gift_address);
                        showGlobalBulletin(gift, formatString(R.string.GiftOnchainBought, name), resultBulletins);
                    }
                }, error -> showError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), error, fixed))
                .show();
        }, error -> {
            if (!"STARGIFT_ONCHAIN_PRICE_CHANGED".equals(error)) return false;
            reprice.run();
            return true;
        });
    }

    private static void confirmNewPrice(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long oldPrice, Theme.ResourcesProvider resourcesProvider,
                                        Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Utilities.Callback<TL_stars.TL_starGiftUnique> buyAgain) {
        final Boolean kind = gift.fixed_sale;
        if (setLoading != null) setLoading.run(true);
        final TLMethod_payments_getUniqueStarGift req = new TLMethod_payments_getUniqueStarGift();
        req.slug = gift.slug;
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            if (setLoading != null) setLoading.run(false);
            TL_stars.TL_starGiftUnique fresh = null;
            if (res instanceof TLGen_payments_UniqueStarGift) {
                final TLGen_payments_UniqueStarGift r = (TLGen_payments_UniqueStarGift) res;
                MessagesController.getInstance(currentAccount).putUsers(r.users, false);
                MessagesController.getInstance(currentAccount).putChats(r.chats, false);
                if (r.gift instanceof TL_stars.TL_starGiftUnique) {
                    fresh = (TL_stars.TL_starGiftUnique) r.gift;
                }
            }
            if (fresh == null) {
                showError(context, currentAccount, resourcesProvider, bulletins, "STARGIFT_ONCHAIN_PRICE_CHANGED", kind);
                return;
            }
            StarsController.getInstance(currentAccount).replaceUniqueGiftLocally(fresh);
            ResaleGiftsFragment.onLotSynced(currentAccount, fresh);
            if (!isOnchainLot(fresh)) {
                showAlert(context, resourcesProvider, getString(byKind(kind, R.string.GiftOnchainErrorNotForSale, R.string.GiftOnchainErrorNotForSaleFixed, R.string.GiftOnchainErrorNotForSaleFixed)), kind);
                return;
            }
            final long newPrice = price(fresh);
            if (newPrice <= 0 || newPrice == oldPrice) {
                showError(context, currentAccount, resourcesProvider, bulletins, "STARGIFT_ONCHAIN_PRICE_CHANGED", kind);
                return;
            }
            final TL_stars.TL_starGiftUnique lot = fresh;
            new AlertDialog.Builder(context, resourcesProvider)
                .setTitle(getString(R.string.GiftOnchainNewPriceTitle))
                .setMessage(AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainNewPriceText, giftName(lot), gramExact(oldPrice), gramExact(newPrice))))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(formatString(R.string.GiftOnchainNewPriceButton, gramExact(newPrice)), (di, w) -> buyAgain.run(lot))
                .show();
        }));
    }

    private static String gramExact(long nano) {
        return formatString(R.string.GiftOnchainGramAmount, AmountUtils.Amount.fromNano(nano, AmountUtils.Currency.TON).asFormatString());
    }

    public static boolean canPayStarsLotFromWallet(int currentAccount, TL_stars.TL_starGiftUnique gift, long recipientId) {
        if (gift == null || TextUtils.isEmpty(gift.slug) || gift.resale_ton_only || isOnchainLot(gift) || gift.onchain_sale || gift.fixed_sale) {
            return false;
        }
        if (recipientId < 0) return false;
        final AppGlobalConfig config = MessagesController.getInstance(currentAccount).config;
        return config.starsResaleTonTopupEnabled.get() && config.walletAvailable.get()
            && gift.getResellAmount(AmountUtils.Currency.STARS).asDecimal() > 0;
    }

    public static void buyStarsLot(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long recipientId, TLRPC.TL_textWithEntities caption, boolean showName,
                                   Theme.ResourcesProvider resourcesProvider, Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent, Runnable onPaid) {
        if (gift == null || TextUtils.isEmpty(gift.slug) || recipientId < 0) return;
        final long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
        final long toId = recipientId != 0 && recipientId != selfId ? recipientId : 0;
        final TLGen_InputPeer peer = toId != 0 ? MessagesController.getInstance(currentAccount).getInputPeer(toId) : null;
        if (toId != 0 && peer == null) return;
        if (isStarsLotPaymentInFlight(currentAccount, gift.slug)) {
            showAlert(context, resourcesProvider, getString(R.string.GiftStarsLotErrorInProgress));
            return;
        }
        final long stars = (long) gift.getResellAmount(AmountUtils.Currency.STARS).asDecimal();
        final String name = giftName(gift);
        quoteStarsLot(currentAccount, gift, peer, caption, showName, 0, setLoading, (message, error) -> {
            if (message == null) {
                showStarsLotError(context, currentAccount, resourcesProvider, bulletins, error, toId);
                return;
            }
            if (!OnchainGiftConfirmSheet.checkBalance(context, currentAccount, resourcesProvider, bulletins, message.amount, R.string.GiftOnchainNotEnoughToBuy)) {
                return;
            }
            final long quoted = message.amount;
            final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, gift, resourcesProvider);
            final String starsText = LocaleController.formatPluralStringComma("Stars", (int) stars);
            final String gramsText = formatString(R.string.GiftOnchainGramAmount, AmountUtils.Amount.fromNano(quoted, AmountUtils.Currency.TON).asFormatString());
            sheet.setTexts(getString(R.string.GiftStarsLotConfirmTitle), AndroidUtilities.replaceTags(toId != 0 ?
                formatString(R.string.GiftStarsLotConfirmTextTo, name, starsText, gramsText, DialogObject.getShortName(currentAccount, toId)) :
                formatString(R.string.GiftStarsLotConfirmText, name, starsText, gramsText)));
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowPrice), StarsIntroActivity.replaceStarsWithPlain("⭐️ " + LocaleController.formatNumber(stars, ','), .8f));
            sheet.tableView.addRow(getString(R.string.GiftStarsLotRowPay), gramWithUsd(quoted));
            if (toId != 0) {
                sheet.tableView.addRow(getString(R.string.WalletRecipient), DialogObject.getName(currentAccount, toId));
                if (caption != null && !TextUtils.isEmpty(caption.text)) {
                    final CharSequence text = new SpannableStringBuilder(caption.text);
                    org.telegram.messenger.MessageObject.addEntitiesToText(text, caption.entities, false, false, false, false);
                    sheet.tableView.addRow(getString(R.string.Message), org.telegram.messenger.Emoji.replaceEmoji(text, null, false));
                }
            } else {
                sheet.tableView.addRow(getString(R.string.GiftOnchainRowYouReceive), name);
            }
            addAttributeRows(sheet, gift);
            sheet.setNote(formatString(R.string.GiftStarsLotNote, starsText))
                .setConfirmText(formatString(R.string.GiftStarsLotPayButton, gramsText))
                .setNotEnoughText(R.string.GiftOnchainNotEnoughToBuy)
                .setMessage(message)
                .setBeforeSend(done -> quoteStarsLot(currentAccount, gift, peer, caption, showName, quoted, null, (fresh, err) -> {
                    if (fresh != null && fresh.amount == quoted) {
                        done.run(fresh);
                        return;
                    }
                    done.run(null);
                    if (fresh != null || err != null && "STARGIFT_ONCHAIN_PRICE_CHANGED".equals(err.text)) {
                        sheet.dismiss();
                        showGlobalBulletin(gift, getString(R.string.GiftStarsLotErrorPriceChanged));
                        buyStarsLot(context, currentAccount, gift, recipientId, caption, showName, resourcesProvider, setLoading, bulletins, onSent, onPaid);
                    } else {
                        showStarsLotError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), err, toId);
                    }
                }))
                .setCallbacks(() -> {
                    markStarsLotPayment(currentAccount, gift.slug, true);
                    watchStarsLotPurchase(currentAccount, gift.slug, toId != 0 ? toId : selfId);
                    if (onSent != null) onSent.run();
                    showGlobalBulletin(gift, formatString(R.string.GiftStarsLotSent, name));
                }, success -> {
                    if (!success) {
                        markStarsLotPayment(currentAccount, gift.slug, false);
                        showGlobalBulletin(gift, formatString(R.string.GiftOnchainFailed, name));
                        return;
                    }
                    StarsController.getInstance(currentAccount).invalidateProfileGiftsWith(gift.slug);
                    if (onPaid != null) onPaid.run();
                    showGlobalBulletin(gift, formatString(R.string.GiftStarsLotPaid, name));
                }, sendError -> {
                    if (GramWallet.ERROR_SEND_UNCERTAIN.equals(sendError)) {
                        markStarsLotPayment(currentAccount, gift.slug, true);
                        watchStarsLotPurchase(currentAccount, gift.slug, toId != 0 ? toId : selfId);
                    }
                    showStarsLotError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), sendError, toId);
                })
                .show();
        });
    }

    private static final long STARS_LOT_PAYMENT_HOLD_MS = 10 * 60 * 1000L;
    private static final java.util.HashMap<String, Long> starsLotPayments = new java.util.HashMap<>();

    private static boolean isStarsLotPaymentInFlight(int currentAccount, String slug) {
        final Long sent = starsLotPayments.get(currentAccount + "_" + slug);
        if (sent == null) return false;
        if (android.os.SystemClock.elapsedRealtime() - sent > STARS_LOT_PAYMENT_HOLD_MS) {
            starsLotPayments.remove(currentAccount + "_" + slug);
            return false;
        }
        return true;
    }

    private static void markStarsLotPayment(int currentAccount, String slug, boolean sent) {
        if (sent) {
            starsLotPayments.put(currentAccount + "_" + slug, android.os.SystemClock.elapsedRealtime());
        } else {
            starsLotPayments.remove(currentAccount + "_" + slug);
        }
    }

    private static void watchStarsLotPurchase(int currentAccount, String slug, long ownerId) {
        final NotificationCenter center = NotificationCenter.getInstance(currentAccount);
        final NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
        final Runnable stop = () -> {
            if (observer[0] != null) {
                center.removeObserver(observer[0], NotificationCenter.didReceiveNewMessages);
                observer[0] = null;
            }
        };
        observer[0] = (id, account, args) -> {
            if (id != NotificationCenter.didReceiveNewMessages || args.length < 2 || !(args[1] instanceof java.util.ArrayList)) return;
            for (Object o : (java.util.ArrayList<?>) args[1]) {
                if (!(o instanceof org.telegram.messenger.MessageObject)) continue;
                final TLRPC.Message message = ((org.telegram.messenger.MessageObject) o).messageOwner;
                if (message == null || !(message.action instanceof TLGen_MessageAction_messageActionStarGiftUnique)) continue;
                final TL_stars.StarGift bought = ((TLGen_MessageAction_messageActionStarGiftUnique) message.action).gift;
                if (!(bought instanceof TL_stars.TL_starGiftUnique) || !TextUtils.equals(slug, ((TL_stars.TL_starGiftUnique) bought).slug)) continue;
                final StarsController stars = StarsController.getInstance(currentAccount);
                stars.invalidateProfileGiftsWith(slug);
                stars.invalidateProfileGifts(ownerId);
                stop.run();
                return;
            }
        };
        center.addObserver(observer[0], NotificationCenter.didReceiveNewMessages);
        AndroidUtilities.runOnUIThread(stop, STARS_LOT_PAYMENT_HOLD_MS);
    }

    private static void quoteStarsLot(int currentAccount, TL_stars.TL_starGiftUnique gift, TLGen_InputPeer peer, TLRPC.TL_textWithEntities caption, boolean showName,
                                      long expectedAmount, Utilities.Callback<Boolean> setLoading, Utilities.Callback2<GramWallet.PreparedMessage, TLRPC.TL_error> done) {
        final TLMethod_payments_buyStarGiftOnchain req = new TLMethod_payments_buyStarGiftOnchain();
        req.slug = gift.slug;
        req.expected_amount = expectedAmount;
        req.peer = peer;
        req.message = caption;
        req.show_name = showName;
        if (setLoading != null) setLoading.run(true);
        ConnectionsManager.getInstance(currentAccount).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (response, error) -> {
            if (setLoading != null) setLoading.run(false);
            GramWallet.PreparedMessage message = null;
            if (response instanceof TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainSalePayload) {
                final TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainSalePayload payload = (TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainSalePayload) response;
                if (!TextUtils.isEmpty(payload.nft_address) && payload.amount > 0 && payload.payload != null && payload.payload.length > 0 && !payload.gasless_available) {
                    message = GramWallet.PreparedMessage.of(payload);
                }
            }
            if (message == null) {
                if (error == null) {
                    error = new TLRPC.TL_error();
                    error.text = GramWallet.ERROR_UNSUPPORTED_SEND_MODE;
                }
                done.run(null, error);
                return;
            }
            message.withPending(new TL_wallet.walletOnchainGiftActionBuy(), gift).asTopUp();
            done.run(message, null);
        }, ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private static void showStarsLotError(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, Object error, long toId) {
        final String text = error instanceof TLRPC.TL_error ? ((TLRPC.TL_error) error).text : error instanceof String ? (String) error : null;
        if (text == null) {
            showError(context, currentAccount, resourcesProvider, bulletins, (TLRPC.TL_error) null);
            return;
        }
        switch (text) {
            case "STARGIFT_ONCHAIN_SALE_DISABLED":
                showAlert(context, resourcesProvider, getString(R.string.GiftStarsLotErrorDisabled));
                return;
            case "STARGIFT_ONCHAIN_PRICE_CHANGED":
                showAlert(context, resourcesProvider, getString(R.string.GiftStarsLotErrorPriceChanged));
                return;
            case "STARGIFT_NOT_FOUND":
            case "STARGIFT_RESELL_NOT_ALLOWED":
                if (bulletins != null) {
                    bulletins.createErrorBulletin(getString(R.string.GiftStarsLotErrorGone), resourcesProvider).show();
                } else {
                    showAlert(context, resourcesProvider, getString(R.string.GiftStarsLotErrorGone));
                }
                return;
            case "USER_DISALLOWED_STARGIFTS":
                showAlert(context, resourcesProvider, formatString(R.string.GiftStarsLotErrorDisallowed, toId != 0 ? DialogObject.getShortName(currentAccount, toId) : ""));
                return;
            case "STARGIFT_MESSAGE_INVALID":
                showAlert(context, resourcesProvider, getString(R.string.GiftStarsLotErrorMessage));
                return;
            case "PEER_INVALID":
                showAlert(context, resourcesProvider, getString(R.string.GiftStarsLotErrorRecipient));
                return;
        }
        showError(context, currentAccount, resourcesProvider, bulletins, text, null);
    }

    public static void list(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long amount, Theme.ResourcesProvider resourcesProvider,
                            Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent) {
        if (gift == null || TextUtils.isEmpty(gift.slug)) return;
        final TLMethod_payments_updateStarGiftOnchainPrice req = new TLMethod_payments_updateStarGiftOnchainPrice();
        req.slug = gift.slug;
        req.amount = amount;
        final String name = giftName(gift);
        prepare(context, currentAccount, req, gift.onchain_sale ? (Boolean) gift.fixed_sale : null, resourcesProvider, setLoading, bulletins, (message, fixed) -> {
            final TL_wallet.walletOnchainGiftActionChangePrice listing = new TL_wallet.walletOnchainGiftActionChangePrice();
            listing.new_price = amount;
            message.withPending(listing, gift);
            final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, gift, resourcesProvider);
            sheet.setTexts(getString(fixed ? R.string.GiftOnchainSellFixed : R.string.GiftOnchainSellTitle),
                AndroidUtilities.replaceTags(formatString(fixed ? R.string.GiftOnchainSellFixedConfirmText : R.string.GiftOnchainSellConfirmText, name, gramText(amount))));
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowPrice), gramWithUsd(amount));
            addSellerRows(sheet, amount, feeBps(gift), resourcesProvider);
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowContractFee), gramPlain(message.amount));
            addAttributeRows(sheet, gift);
            sheet.setNote(getString(fixed ? R.string.GiftOnchainSellNoteFixed : R.string.GiftOnchainSellHint))
                .setConfirmText(getString(R.string.GiftOnchainSellButton))
                .setNotEnoughText(R.string.GiftOnchainNotEnoughForFee)
                .setMessage(message)
                .setCallbacks(() -> {
                    if (onSent != null) onSent.run();
                    showGlobalBulletin(gift, formatString(fixed ? R.string.GiftOnchainSellSentFixed : R.string.GiftOnchainSellSent, name));
                    syncGiftState(currentAccount, gift.slug, true, amount);
                }, success -> showGlobalBulletin(gift, formatString(!success ? R.string.GiftOnchainFailed : fixed ? R.string.GiftOnchainListedFixed : R.string.GiftOnchainListed, name)),
                    error -> showError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), error, fixed))
                .show();
        });
    }

    public static void changePrice(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, long amount, Theme.ResourcesProvider resourcesProvider,
                                   Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent) {
        if (gift == null || TextUtils.isEmpty(gift.slug)) return;
        final TLMethod_payments_updateStarGiftOnchainPrice req = new TLMethod_payments_updateStarGiftOnchainPrice();
        req.slug = gift.slug;
        req.amount = amount;
        final String name = giftName(gift);
        prepare(context, currentAccount, req, true, resourcesProvider, setLoading, bulletins, (message, fixed) -> {
            final TL_wallet.walletOnchainGiftActionChangePrice reprice = new TL_wallet.walletOnchainGiftActionChangePrice();
            final long oldPrice = gift.getResellAmount(AmountUtils.Currency.TON).asNano();
            if (oldPrice > 0) {
                reprice.flags |= org.telegram.tgnet.TLObject.FLAG_0;
                reprice.old_price = oldPrice;
            }
            reprice.new_price = amount;
            message.withPending(reprice, gift);
            final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, gift, resourcesProvider);
            sheet.setTexts(getString(R.string.Gift2ChangePrice), AndroidUtilities.replaceTags(formatString(R.string.GiftOnchainChangePriceConfirmText, name, gramText(amount))));
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowPrice), gramWithUsd(amount));
            addSellerRows(sheet, amount, feeBps(gift), resourcesProvider);
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowContractFee), gramPlain(message.amount));
            sheet.setConfirmText(getString(R.string.Gift2ChangePrice))
                .setNotEnoughText(R.string.GiftOnchainNotEnoughForFee)
                .setMessage(message)
                .setCallbacks(() -> {
                    if (onSent != null) onSent.run();
                    showGlobalBulletin(gift, formatString(R.string.GiftOnchainChangePriceSent, name));
                    syncGiftState(currentAccount, gift.slug, true, amount);
                }, success -> showGlobalBulletin(gift, success ? formatString(R.string.GiftOnchainPriceChanged, name, gramText(amount)) : formatString(R.string.GiftOnchainFailed, name)),
                    error -> showError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), error, fixed))
                .show();
        });
    }

    public static void cancel(Context context, int currentAccount, TL_stars.TL_starGiftUnique gift, Theme.ResourcesProvider resourcesProvider,
                              Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Runnable onSent) {
        if (gift == null || TextUtils.isEmpty(gift.slug)) return;
        final TLMethod_payments_cancelStarGiftOnchainSale req = new TLMethod_payments_cancelStarGiftOnchainSale();
        req.slug = gift.slug;
        final String name = giftName(gift);
        prepare(context, currentAccount, req, gift.fixed_sale, resourcesProvider, setLoading, bulletins, (message, fixed) -> {
            message.withPending(new TL_wallet.walletOnchainGiftActionDelist(), gift);
            final OnchainGiftConfirmSheet sheet = new OnchainGiftConfirmSheet(context, currentAccount, gift, resourcesProvider);
            sheet.setTexts(formatString(R.string.Gift2UnlistTitle, name), getString(fixed ? R.string.GiftOnchainUnlistConfirmTextFixed : R.string.GiftOnchainUnlistConfirmText));
            sheet.tableView.addRow(getString(R.string.GiftOnchainRowContractFee), gramPlain(message.amount));
            sheet.setConfirmText(getString(R.string.Gift2ActionUnlist))
                .setNotEnoughText(R.string.GiftOnchainNotEnoughForFee)
                .setMessage(message)
                .setCallbacks(() -> {
                    if (onSent != null) onSent.run();
                    showGlobalBulletin(gift, formatString(R.string.GiftOnchainUnlistSent, name));
                    syncGiftState(currentAccount, gift.slug, false, 0);
                }, success -> showGlobalBulletin(gift, formatString(success ? R.string.GiftOnchainUnlisted : R.string.GiftOnchainFailed, name)),
                    error -> showError(context, currentAccount, resourcesProvider, sheet.getBulletinFactory(), error, fixed))
                .show();
        });
    }

    private static final int[] SYNC_DELAYS_MS = { 3_000, 3_000, 4_000, 5_000, 10_000, 15_000, 30_000, 60_000 };

    public static void syncGiftState(int currentAccount, String slug, boolean onSale, long price) {
        if (TextUtils.isEmpty(slug)) return;
        syncGiftState(currentAccount, slug, onSale, price, 0);
    }

    private static void syncGiftState(int currentAccount, String slug, boolean onSale, long price, int attempt) {
        AndroidUtilities.runOnUIThread(() -> {
            final TLMethod_payments_getUniqueStarGift req = new TLMethod_payments_getUniqueStarGift();
            req.slug = slug;
            ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                TL_stars.TL_starGiftUnique fresh = null;
                if (res instanceof TLGen_payments_UniqueStarGift) {
                    final TLGen_payments_UniqueStarGift r = (TLGen_payments_UniqueStarGift) res;
                    MessagesController.getInstance(currentAccount).putUsers(r.users, false);
                    MessagesController.getInstance(currentAccount).putChats(r.chats, false);
                    if (r.gift instanceof TL_stars.TL_starGiftUnique) {
                        fresh = (TL_stars.TL_starGiftUnique) r.gift;
                    }
                }
                final boolean settled = fresh != null && isOnchainLot(fresh) == onSale
                    && (!onSale || price == 0 || fresh.getResellAmount(AmountUtils.Currency.TON).asNano() == price);
                if (!settled && attempt + 1 < SYNC_DELAYS_MS.length) {
                    syncGiftState(currentAccount, slug, onSale, price, attempt + 1);
                    return;
                }
                if (fresh != null) {
                    GramWallet.getInstance(currentAccount).getCollectibles().replaceGift(fresh);
                    StarsController.getInstance(currentAccount).replaceUniqueGiftLocally(fresh);
                    ResaleGiftsFragment.onLotSynced(currentAccount, fresh);
                }
            }));
        }, SYNC_DELAYS_MS[attempt]);
    }

    private static final int[] OWNER_SYNC_DELAYS_MS = { 5_000, 10_000, 15_000, 30_000, 60_000, 120_000, 180_000, 300_000 };

    public static void syncGiftOwner(int currentAccount, String slug, boolean toWallet) {
        syncGiftOwner(currentAccount, slug, toWallet, null);
    }

    public static void syncGiftOwner(int currentAccount, String slug, boolean toWallet, Utilities.Callback<Boolean> onSettled) {
        if (TextUtils.isEmpty(slug)) {
            if (onSettled != null) onSettled.run(false);
            return;
        }
        syncGiftOwner(currentAccount, slug, toWallet, 0, onSettled);
    }

    private static void syncGiftOwner(int currentAccount, String slug, boolean toWallet, int attempt, Utilities.Callback<Boolean> onSettled) {
        AndroidUtilities.runOnUIThread(() -> {
            final TLMethod_payments_getUniqueStarGift req = new TLMethod_payments_getUniqueStarGift();
            req.slug = slug;
            ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                TL_stars.TL_starGiftUnique fresh = null;
                if (res instanceof TLGen_payments_UniqueStarGift) {
                    final TLGen_payments_UniqueStarGift r = (TLGen_payments_UniqueStarGift) res;
                    MessagesController.getInstance(currentAccount).putUsers(r.users, false);
                    MessagesController.getInstance(currentAccount).putChats(r.chats, false);
                    if (r.gift instanceof TL_stars.TL_starGiftUnique) {
                        fresh = (TL_stars.TL_starGiftUnique) r.gift;
                    }
                }
                final boolean settled = fresh != null && (toWallet ?
                    GramWallet.addressEquals(fresh.owner_address, GramWallet.getInstance(currentAccount).getAddress()) :
                    TextUtils.isEmpty(fresh.owner_address));
                if (!settled) {
                    if (attempt + 1 < OWNER_SYNC_DELAYS_MS.length) {
                        syncGiftOwner(currentAccount, slug, toWallet, attempt + 1, onSettled);
                    } else if (onSettled != null) {
                        onSettled.run(false);
                    }
                    return;
                }
                if (toWallet) {
                    GramWallet.getInstance(currentAccount).getCollectibles().replaceGift(fresh);
                }
                StarsController.getInstance(currentAccount).replaceUniqueGiftLocally(fresh);
                StarsController.getInstance(currentAccount).invalidateProfileGifts(UserConfig.getInstance(currentAccount).getClientUserId());
                if (onSettled != null) onSettled.run(true);
            }));
        }, OWNER_SYNC_DELAYS_MS[attempt]);
    }

    public static void addAttributeRows(OnchainGiftConfirmSheet sheet, TL_stars.StarGift gift) {
        final TLGen_StarGiftAttribute_starGiftAttributeModel model = StarsController.findAttribute(gift.attributes, TLGen_StarGiftAttribute_starGiftAttributeModel.class);
        final TLGen_StarGiftAttribute_starGiftAttributePattern pattern = StarsController.findAttribute(gift.attributes, TLGen_StarGiftAttribute_starGiftAttributePattern.class);
        final TLGen_StarGiftAttribute_starGiftAttributeBackdrop backdrop = StarsController.findAttribute(gift.attributes, TLGen_StarGiftAttribute_starGiftAttributeBackdrop.class);
        addAttributeRow(sheet, getString(R.string.Gift2AttributeModel), model);
        addAttributeRow(sheet, getString(R.string.Gift2AttributeSymbol), pattern);
        addAttributeRow(sheet, getString(R.string.Gift2AttributeBackdrop), backdrop);
    }

    private static void addAttributeRow(OnchainGiftConfirmSheet sheet, CharSequence title, TLGen_StarGiftAttribute attribute) {
        if (attribute == null) return;
        final Integer[] color = new Integer[1];
        final CharSequence rarity = org.telegram.ui.Stars.StarGiftSheet.getRarityName(attribute.rarity, color);
        sheet.tableView.addRow(title, attribute.name, TextUtils.isEmpty(rarity) ? null : rarity, null, color[0]);
    }

    public static String gramText(long nano) {
        return LocaleController.formatString(R.string.GiftOnchainGramAmount, GramWallet.formatGrams(nano));
    }

    public static CharSequence gramPlain(long nano) {
        return StarsIntroActivity.replaceStarsWithPlain(true, "⭐️ " + AmountUtils.Amount.fromNano(nano, AmountUtils.Currency.TON).asFormatString(), .8f);
    }

    public static CharSequence gramStruck(long nano) {
        final SpannableStringBuilder sb = new SpannableStringBuilder(gramPlain(nano));
        sb.setSpan(new android.text.style.StrikethroughSpan(), TextUtils.indexOf(sb, ' ') + 1, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    public static CharSequence gramWithUsd(long nano) {
        final SpannableStringBuilder sb = new SpannableStringBuilder(gramPlain(nano));
        final String usd = usd(nano);
        if (usd != null) sb.append(" (~").append(usd).append(")");
        return sb;
    }

    public static String usd(long nano) {
        final double usd = AmountUtils.Amount.fromNano(nano, AmountUtils.Currency.TON).convertToUsd();
        if (usd <= 0) return null;
        return BillingController.getInstance().formatCurrency((long) (usd * 100), "USD", 2);
    }

    private static void prepare(Context context, int currentAccount, TLMethod<TLGen_payments_StarGiftOnchainSalePayload> req, Boolean kind, Theme.ResourcesProvider resourcesProvider,
                                Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Utilities.Callback2<GramWallet.PreparedMessage, Boolean> whenPrepared) {
        prepare(context, currentAccount, req, kind, resourcesProvider, setLoading, bulletins, whenPrepared, null);
    }

    private static void prepare(Context context, int currentAccount, TLMethod<TLGen_payments_StarGiftOnchainSalePayload> req, Boolean kind, Theme.ResourcesProvider resourcesProvider,
                                Utilities.Callback<Boolean> setLoading, BulletinFactory bulletins, Utilities.Callback2<GramWallet.PreparedMessage, Boolean> whenPrepared,
                                Utilities.CallbackReturn<String, Boolean> onError) {
        if (setLoading != null) setLoading.run(true);
        ConnectionsManager.getInstance(currentAccount).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (response, error) -> {
            if (setLoading != null) setLoading.run(false);
            GramWallet.PreparedMessage message = null;
            final boolean fixed = response instanceof TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainFixedSalePayload;
            try {
                if (fixed) {
                    final TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainFixedSalePayload payload = (TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainFixedSalePayload) response;
                    if (payload.messages != null && !payload.messages.isEmpty()) {
                        message = GramWallet.PreparedMessage.of(payload);
                    }
                } else if (response instanceof TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainSalePayload) {
                    final TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainSalePayload payload = (TLGen_payments_StarGiftOnchainSalePayload_starGiftOnchainSalePayload) response;
                    if (!TextUtils.isEmpty(payload.nft_address)) {
                        message = GramWallet.PreparedMessage.of(payload);
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
                showError(context, currentAccount, resourcesProvider, bulletins, GramWallet.ERROR_UNSUPPORTED_SEND_MODE, fixed);
                return;
            }
            if (message == null) {
                if (onError != null && error != null && error.text != null && onError.run(error.text)) return;
                showError(context, currentAccount, resourcesProvider, bulletins, error, kind);
                return;
            }
            if (!message.isSignable()) {
                showError(context, currentAccount, resourcesProvider, bulletins, GramWallet.ERROR_UNSUPPORTED_SEND_MODE, fixed);
                return;
            }
            whenPrepared.run(message, fixed);
        });
    }

    public static void showNotEnough(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, CharSequence text) {
        new AlertDialog.Builder(context, resourcesProvider)
            .setTitle(getString(R.string.WalletNotEnoughGram))
            .setMessage(text)
            .setNegativeButton(getString(R.string.WalletNotNow), null)
            .setPositiveButton(getString(R.string.WalletTopUp), (di, w) -> WalletActivity.openWalletQRAlert(context, currentAccount, resourcesProvider))
            .show();
    }

    public static void showError(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, TLRPC.TL_error error) {
        showError(context, currentAccount, resourcesProvider, bulletins, error, null);
    }

    public static void showError(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, TLRPC.TL_error error, Boolean fixed) {
        showError(context, currentAccount, resourcesProvider, bulletins, error == null || error.text == null ? "NULL_ERROR" : error.text, fixed);
    }

    public static void showError(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, String error) {
        showError(context, currentAccount, resourcesProvider, bulletins, error, null);
    }

    public static void showError(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider, BulletinFactory bulletins, String error, Boolean fixed) {
        final CharSequence text;
        boolean toast = false;
        switch (error) {
            case "STARGIFT_ONCHAIN_SALE_DISABLED":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorSaleDisabled, R.string.GiftOnchainErrorSaleDisabledFixed, R.string.GiftOnchainErrorSaleDisabledFixed));
                break;
            case "STARGIFT_ONCHAIN_PRICE_CHANGED":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorPriceChanged, R.string.GiftOnchainErrorPriceChangedFixed, R.string.GiftOnchainErrorPriceChangedFixed));
                break;
            case "STARGIFT_ONCHAIN_PRICE_INVALID": {
                final AppGlobalConfig config = MessagesController.getInstance(currentAccount).config;
                final long min = config.tonStarGiftResaleAmountMin.get(), max = config.tonStarGiftResaleAmountMax.get();
                text = min > 0 && max > min ? formatString(R.string.GiftOnchainErrorPriceInvalidRange, gramText(min), gramText(max)) : getString(R.string.GiftOnchainErrorPriceInvalid);
                break;
            }
            case "STARGIFT_ONCHAIN_NOT_MINTED":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorNotMinted, R.string.GiftOnchainErrorNotMintedFixed, R.string.GiftOnchainErrorNotMintedFixed));
                break;
            case "STARGIFT_ONCHAIN_NOT_OWNER":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorNotOwner, R.string.GiftOnchainErrorNotOwnerFixed, R.string.GiftOnchainErrorNotOwner));
                break;
            case "STARGIFT_ONCHAIN_SELF_PURCHASE":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorSelfPurchase, R.string.GiftOnchainErrorSelfPurchaseFixed, R.string.GiftOnchainErrorSelfPurchaseFixed));
                break;
            case GramWallet.ERROR_UNSUPPORTED_SEND_MODE:
                text = getString(R.string.GiftOnchainErrorUnsupported);
                break;
            case GramWallet.ERROR_SEND_FAILED:
            case "WALLET_TRANSFER_SEND_FAILED":
                text = getString(R.string.GiftOnchainErrorSendFailed);
                break;
            case GramWallet.ERROR_SEND_UNCERTAIN:
                text = getString(R.string.GiftOnchainErrorSendUncertain);
                break;
            case GramWallet.ERROR_CANCELLED:
            case "PASSCODE_FAILED":
                return;
            case "STARGIFT_ONCHAIN_NOT_FOR_SALE":
            case "STARGIFT_ONCHAIN_ITEM_NOT_FOUND":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorNotForSale, R.string.GiftOnchainErrorNotForSaleFixed, R.string.GiftOnchainErrorNotForSaleFixed));
                toast = true;
                break;
            case "STARGIFT_ONCHAIN_SALE_ACTIVE":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorSaleActive, R.string.GiftOnchainErrorSaleActiveFixed, R.string.GiftOnchainErrorSaleActiveFixed));
                toast = true;
                break;
            case "STARGIFT_ONCHAIN_SALE_INACTIVE":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorSaleInactive, R.string.GiftOnchainErrorSaleInactiveFixed, R.string.GiftOnchainErrorSaleInactiveFixed));
                toast = true;
                break;
            case "WALLET_CREATING":
                text = getString(R.string.GiftOnchainErrorWalletCreating);
                toast = true;
                break;
            case GramWallet.ERROR_UNLOCK_FAILED:
            case "LOCAL_STORAGE_ERROR":
                text = getString(R.string.WalletErrorUnlockFailed);
                toast = true;
                break;
            case "TRANSACTION_CREATION_FAILED":
                text = getString(R.string.GiftOnchainErrorTransactionFailed);
                toast = true;
                break;
            case "STARGIFT_ONCHAIN_OFFER_NOT_ACTIVE":
                text = getString(R.string.GiftOnchainErrorOfferNotActive);
                toast = true;
                break;
            case "STARGIFT_ONCHAIN_OFFER_ALREADY_ACTIVE":
                text = getString(R.string.GiftOnchainOfferErrorAlreadyActive);
                toast = true;
                break;
            case "STARGIFT_ONCHAIN_OFFER_INTENT_CONFLICT":
                text = getString(R.string.GiftOnchainOfferErrorTryAgain);
                toast = true;
                break;
            case "PEER_INVALID":
                text = getString(byKind(fixed, R.string.GiftOnchainErrorBuyForSelfOnly, R.string.GiftOnchainErrorBuyRecipient, R.string.GiftOnchainErrorBuyRecipient));
                break;
            case "WALLET_UNAVAILABLE": {
                new AlertDialog.Builder(context, resourcesProvider)
                    .setTitle(getString(R.string.GiftOnchainWalletTitle))
                    .setMessage(getString(byKind(fixed, R.string.GiftOnchainErrorWalletUnavailable, R.string.GiftOnchainErrorWalletUnavailableFixed, R.string.GiftOnchainErrorWalletUnavailableFixed)))
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.GiftOnchainOpenWallet), (di, w) -> {
                        final BaseFragment last = LaunchActivity.getSafeLastFragment();
                        if (last != null) {
                            last.presentFragment(new WalletActivity());
                        }
                    })
                    .show();
                return;
            }
            default: {
                if (bulletins != null) {
                    bulletins.showForError(error);
                } else {
                    BulletinFactory.showError(error);
                }
                return;
            }
        }
        if (toast && bulletins != null) {
            bulletins.createErrorBulletin(text, resourcesProvider).show();
        } else {
            showAlert(context, resourcesProvider, text, fixed);
        }
    }

    private static int byKind(Boolean fixed, int fragment, int fixedSale, int unknown) {
        return fixed == null ? unknown : fixed ? fixedSale : fragment;
    }

    public static void showAlert(Context context, Theme.ResourcesProvider resourcesProvider, CharSequence text) {
        showAlert(context, resourcesProvider, text, null);
    }

    public static void showAlert(Context context, Theme.ResourcesProvider resourcesProvider, CharSequence text, Boolean fixed) {
        new AlertDialog.Builder(context, resourcesProvider)
            .setTitle(getString(fixed == null ? R.string.AppName : fixed ? R.string.GiftOnchainErrorTitleFixed : R.string.GiftOnchainErrorTitle))
            .setMessage(text)
            .setPositiveButton(getString(R.string.OK), null)
            .show();
    }

    public static String giftName(TL_stars.StarGift gift) {
        return gift.title + " #" + LocaleController.formatNumber(gift.num, ',');
    }

    public static void showGlobalBulletin(TL_stars.StarGift gift, CharSequence text) {
        showGlobalBulletin(gift, text, null);
    }

    private static void showGlobalBulletin(TL_stars.StarGift gift, CharSequence text, Utilities.Callback0Return<BulletinFactory> target) {
        AndroidUtilities.runOnUIThread(() -> {
            final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
            final BulletinFactory targetFactory = target != null ? target.run() : null;
            final BulletinFactory factory = targetFactory != null ? targetFactory : fragment != null ? BulletinFactory.of(fragment) : BulletinFactory.global();
            final TLRPC.Document document = gift.getDocument();
            final Bulletin bulletin = document != null ?
                factory.createEmojiBulletin(document, text) :
                factory.createSimpleBulletin(R.raw.contact_check, text);
            bulletin.ignoreDetach().show();
        });
    }
}
