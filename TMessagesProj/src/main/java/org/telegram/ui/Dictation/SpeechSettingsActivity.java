

package org.telegram.ui.Dictation;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CheckBox2;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

public class SpeechSettingsActivity extends UniversalFragment {

    private Theme.ResourcesProvider accentRp;

    private boolean nightPage() {
        return AndroidUtilities.computePerceivedBrightness(Theme.getColor(Theme.key_windowBackgroundWhite, super.getResourceProvider())) < .5f;
    }

    @Override
    public Theme.ResourcesProvider getResourceProvider() {
        if (accentRp == null) {
            final Theme.ResourcesProvider base = super.getResourceProvider();
            accentRp = key -> {
                if (nightPage() && key == Theme.key_switchTrackChecked) {
                    return Theme.getColor(Theme.key_featuredStickers_addButton, base);
                }
                if (nightPage() && key == Theme.key_windowBackgroundWhiteBlueHeader) {
                    return androidx.core.graphics.ColorUtils.blendARGB(Theme.getColor(Theme.key_featuredStickers_addButton, base), 0xFFFFFFFF, .28f);
                }
                return Theme.getColor(key, base);
            };
        }
        return accentRp;
    }

    public static final int ID_AUTO = 1;
    public static final int ID_LANGUAGES_HEADER = 2;
    public static final int ID_TRANSCRIPTION_HEADER = 3;
    public static final int ID_DELETE = 4;
    private static final int ID_DELETE_TRANSCRIPTIONS = 5;
    public static final int ID_LIVE_TEXT = 6;
    private static final int ID_SHOW_DETECTED = 8;
    private static final int ID_PARAGRAPHS = 13;
    private static final int ID_COMPACT = 12;
    public static final int ID_TRANSCRIBE_DEVICE = 10, ID_TRANSCRIBE_CLOUD = 11;
    private static final int ID_LANGUAGE = 100;
    private String[] serverLanguages;

    private Row autoRow;
    private Row[] languageRows = new Row[0];
    private String[] rowLanguages = new String[0];
    private String highlightLanguage;
    private int highlightItemId;
    private final Runnable onModelsChanged = this::onModelsChanged;

    public SpeechSettingsActivity() {}

    public SpeechSettingsActivity(String highlightLanguage) {
        this.highlightLanguage = highlightLanguage;
    }

    public SpeechSettingsActivity scrollToItemId(int itemId) {
        this.highlightItemId = itemId;
        highlightTargetItem();
        return this;
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        autoRow = new Row(context, null, org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextAutoDetect), false, true);
        autoRow.setOnClickListener(v -> {
            DictationAsr.setAutoDetect(!DictationAsr.isAutoDetect());
            updateRows();
        });
        createLanguageRows(context);
        fragmentView = super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        DictationAsr.addListener(onModelsChanged);
        DictationModels.refresh();
        highlightLanguageRow();
        highlightTargetItem();
        return fragmentView;
    }

    private void highlightTargetItem() {
        if (highlightItemId == 0 || listView == null) return;
        final int itemId = highlightItemId;
        final int pos = listView.findPositionByItemId(itemId);
        if (pos < 0) return;
        highlightItemId = 0;
        if (listView.getLayoutManager() instanceof androidx.recyclerview.widget.LinearLayoutManager) {
            ((androidx.recyclerview.widget.LinearLayoutManager) listView.getLayoutManager()).scrollToPositionWithOffset(pos, dp(120));
        } else {
            listView.scrollToPosition(pos);
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (listView != null) {
                listView.highlightRow(() -> listView.findPositionByItemId(itemId));
            }
        }, 200);
    }

    private void highlightLanguageRow() {
        if (highlightLanguage == null || listView == null) return;
        int match = -1;
        for (int i = 0; i < rowLanguages.length; i++) {
            if (DictationLanguages.sameLanguage(rowLanguages[i], highlightLanguage)) {
                match = i;
                break;
            }
        }
        if (match < 0) return;
        final int itemId = ID_LANGUAGE + match;
        final int pos = listView.findPositionByItemId(itemId);
        if (pos < 0) return;
        highlightLanguage = null;
        if (listView.getLayoutManager() instanceof androidx.recyclerview.widget.LinearLayoutManager) {
            ((androidx.recyclerview.widget.LinearLayoutManager) listView.getLayoutManager()).scrollToPositionWithOffset(pos, dp(120));
        } else {
            listView.scrollToPosition(pos);
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (listView != null) {
                listView.highlightRow(() -> listView.findPositionByItemId(itemId));
            }
        }, 200);
    }

    private static boolean showDelete() {
        return DictationAsr.anyDownloaded();
    }

    private boolean deleteShown;

    private String[] orderLanguages(Context context, String[] server) {
        final ArrayList<String> out = new ArrayList<>(server.length);
        for (String pref : DictationLanguages.preferred(context, currentAccount)) {
            for (String l : server) {
                if (DictationLanguages.sameLanguage(l, pref) && !containsLanguage(out, l)) {
                    out.add(l);
                    break;
                }
            }
        }
        for (String l : server) {
            if (!containsLanguage(out, l)) out.add(l);
        }
        return out.toArray(new String[0]);
    }

    private static boolean containsLanguage(ArrayList<String> list, String lang) {
        for (String s : list) {
            if (s.equalsIgnoreCase(lang) || DictationLanguages.sameLanguage(s, lang)) return true;
        }
        return false;
    }

    private void createLanguageRows(Context context) {
        serverLanguages = DictationAsr.languages();
        final String[] langs = orderLanguages(context, serverLanguages);
        rowLanguages = langs;
        languageRows = new Row[langs.length];
        final java.util.HashSet<DictationAsr.Model> sized = new java.util.HashSet<>();
        for (int i = 0; i < langs.length; i++) {
            final DictationAsr.Model m = DictationAsr.modelOf(langs[i]);
            final boolean firstOfModel = sized.add(m);
            final boolean lastOfModel = i < langs.length - 1;
            final String name = DictationController.languageName(langs[i]);
            final Row row = languageRows[i] = new Row(context, langs[i], name != null ? name : langs[i], firstOfModel, lastOfModel);
            row.onName = () -> showVariants(row);
            row.onChanged = this::updateRows;
            row.setOnClickListener(v -> {
                row.onClick();
                updateRows();
            });
        }
    }

    private void showVariants(Row row) {
        if (!(fragmentView instanceof android.view.ViewGroup) || row.anchor == null) return;
        final android.view.ViewGroup container = (android.view.ViewGroup) fragmentView;
        final org.telegram.ui.Gifts.GiftMarketMorphMenu menu = new org.telegram.ui.Gifts.GiftMarketMorphMenu(getContext(), row.anchor, getResourceProvider(), c -> {
            c.save();
            c.translate(listView.getX(), listView.getY());
            listView.draw(c);
            c.restore();
        });
        menu.setMinWidth(220).setMaxHeight(6 + 44 * 6 + 22).setAnchorFill(0).setKeepAnchorBackground(true);
        final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider());
        final String current = DictationAsr.variant(row.model, row.lang);
        for (String tag : row.variants) {
            menu.addRow(DictationController.makeCheckRow(getContext(), DictationController.variantFullName(tag), textColor, tag.equals(current)), 44, () -> {
                DictationAsr.setVariant(row.lang, tag);
                row.update();
            });
        }
        menu.setFocusableInTouchMode(true);
        menu.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) menu.close(null);
            return true;
        });
        container.addView(menu, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        menu.requestFocus();
        menu.open();
    }

    private void onModelsChanged() {
        if (!java.util.Arrays.equals(serverLanguages, DictationAsr.languages()) && getContext() != null && listView != null) {
            createLanguageRows(getContext());
            listView.adapter.update(true);
            highlightLanguageRow();
            highlightTargetItem();
            return;
        }
        if (deleteShown != showDelete() && listView != null && listView.adapter != null) {
            listView.adapter.update(true);
            highlightTargetItem();
            return;
        }
        updateRows();
    }

    @Override
    public void onFragmentDestroy() {
        DictationAsr.removeListener(onModelsChanged);
        super.onFragmentDestroy();
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextPageTitle);
    }

    private View compactView;

    private View compactRow(int icon, CharSequence title, CharSequence text) {
        final android.content.Context ctx = getContext();
        final FrameLayout row = new FrameLayout(ctx);
        final android.widget.ImageView iv = new android.widget.ImageView(ctx);
        iv.setImageResource(icon);
        iv.setColorFilter(new android.graphics.PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()), android.graphics.PorterDuff.Mode.SRC_IN));
        row.addView(iv, org.telegram.ui.Components.LayoutHelper.createFrame(26, 26, android.view.Gravity.LEFT | android.view.Gravity.TOP, -1, 5, 0, 0));
        final android.widget.LinearLayout texts = new android.widget.LinearLayout(ctx);
        texts.setOrientation(android.widget.LinearLayout.VERTICAL);
        final android.widget.TextView t1 = new android.widget.TextView(ctx);
        t1.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
        t1.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 15);
        t1.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
        t1.setText(title);
        texts.addView(t1);
        final android.widget.TextView t2 = new org.telegram.ui.Components.LinkSpanDrawable.LinksTextView(ctx, getResourceProvider());
        t2.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14);
        t2.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText4, getResourceProvider()));
        t2.setLineSpacing(dp(1.5f), 1f);
        t2.setText(text);
        texts.addView(t2, org.telegram.ui.Components.LayoutHelper.createLinear(org.telegram.ui.Components.LayoutHelper.MATCH_PARENT, org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        texts.setClipChildren(false);
        texts.setClipToPadding(false);
        row.setClipChildren(false);
        row.addView(texts, org.telegram.ui.Components.LayoutHelper.createFrame(org.telegram.ui.Components.LayoutHelper.MATCH_PARENT, org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT, android.view.Gravity.TOP, 41, 0, 0, 0));
        return row;
    }

    private android.widget.TextView createLearnMore() {
        final android.widget.TextView link = new android.widget.TextView(getContext());
        link.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14);
        final int blue = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, getResourceProvider());
        link.setTextColor(blue);
        final android.text.SpannableStringBuilder lt = new android.text.SpannableStringBuilder(LocaleController.getString(R.string.SpeechToTextLearnMorePlain)).append(" >");
        final org.telegram.ui.Components.ColoredImageSpan arrow = new org.telegram.ui.Components.ColoredImageSpan(R.drawable.msg_arrowright);
        arrow.setColorKey(Theme.key_windowBackgroundWhiteBlueText4);
        arrow.setSize(dp(16));
        arrow.setWidth(dp(10));
        arrow.setTranslateX(-dp(4.5f));
        arrow.setTranslateY(dp(1));
        lt.setSpan(arrow, lt.length() - 1, lt.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        link.setText(lt);
        link.setPadding(dp(6.75f), dp(3), dp(5), dp(3));
        final android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(8));
        link.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Theme.multAlpha(blue, .14f)), null, mask));
        link.setOnClickListener(v -> SpeechPrivacySheet.show(getContext(), getResourceProvider(), Theme.key_switchTrackChecked));
        return link;
    }

    private View getCompactView() {
        if (compactView == null) {
            final android.widget.LinearLayout col = new android.widget.LinearLayout(getContext());
            col.setOrientation(android.widget.LinearLayout.VERTICAL);
            col.setPadding(dp(21), dp(16), dp(21), dp(13));
            final View priv = compactRow(R.drawable.speech_row_lock, LocaleController.getString(R.string.SpeechToTextInformerPrivateTitle), LocaleController.getString(R.string.SpeechToTextInformerPrivateText));
            final android.widget.LinearLayout privTexts = (android.widget.LinearLayout) ((FrameLayout) priv).getChildAt(1);
            privTexts.addView(createLearnMore(), org.telegram.ui.Components.LayoutHelper.createLinear(org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT, org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT, android.view.Gravity.LEFT, -6.75f, -1, 0, 0));
            col.addView(compactRow(R.drawable.speech_row_mic, LocaleController.getString(R.string.SpeechToTextPlateTitle), LocaleController.getString(R.string.SpeechToTextInformerDictationText)));
            col.addView(compactRow(R.drawable.speech_row_captions, LocaleController.getString(R.string.SpeechToTextCaptionsPlateTitle), LocaleController.getString(R.string.SpeechToTextInformerCaptionsText)),
                org.telegram.ui.Components.LayoutHelper.createLinear(org.telegram.ui.Components.LayoutHelper.MATCH_PARENT, org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));
            col.addView(priv,
                org.telegram.ui.Components.LayoutHelper.createLinear(org.telegram.ui.Components.LayoutHelper.MATCH_PARENT, org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));
            col.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider()));
            compactView = col;
        }
        return compactView;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asCustom(ID_COMPACT, getCompactView()));
        items.add(UItem.asShadow(null));
        items.add(UItem.asCheck(ID_LIVE_TEXT, LocaleController.getString(R.string.SpeechToTextLiveText)).setChecked(org.telegram.ui.VoiceLive.VoiceLive.isEnabled()));
        items.add(UItem.asShadow(LocaleController.getString(R.string.SpeechToTextLiveTextInfo)));
        final boolean local = DictationAsr.isLocalTranscription(currentAccount);
        adapter.whiteSectionStart();
        items.add(UItem.asHeader(ID_TRANSCRIPTION_HEADER, LocaleController.getString(R.string.SpeechToTextTranscriptionHeader)));
        items.add(UItem.asRadio(ID_TRANSCRIBE_DEVICE, LocaleController.getString(R.string.SpeechToTextTranscriptionOnDevice)).setChecked(local));
        final android.text.SpannableStringBuilder cloud = new android.text.SpannableStringBuilder(LocaleController.getString(R.string.SpeechToTextTranscriptionCloud)).append("  *");
        final android.graphics.drawable.Drawable star = org.telegram.ui.Components.Premium.PremiumGradient.getInstance().premiumStarMenuDrawable;
        if (star != null) {
            final android.graphics.drawable.Drawable s = new org.telegram.ui.Components.AnimatedEmojiDrawable.WrapSizeDrawable(star, dp(18), dp(18));
            s.setBounds(0, 0, dp(18), dp(18));
            cloud.setSpan(new android.text.style.ImageSpan(s, android.text.style.DynamicDrawableSpan.ALIGN_CENTER), cloud.length() - 1, cloud.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        items.add(UItem.asRadio(ID_TRANSCRIBE_CLOUD, cloud).setChecked(!local));
        adapter.whiteSectionEnd();
        items.add(UItem.asShadow(LocaleController.getString(R.string.SpeechToTextTranscriptionInfo)));
        adapter.whiteSectionStart();
        items.add(UItem.asHeader(ID_LANGUAGES_HEADER, org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextLanguages)));
        if (autoRow != null) items.add(UItem.asCustom(ID_AUTO, autoRow));
        for (int i = 0; i < languageRows.length; i++) {
            if (languageRows[i] != null) items.add(UItem.asCustom(ID_LANGUAGE + i, languageRows[i]));
        }
        final boolean beta = BuildVars.DEBUG_VERSION || BuildVars.isBetaApp();
        deleteShown = showDelete();
        if (languageRows.length > 0 && languageRows[languageRows.length - 1] != null) languageRows[languageRows.length - 1].setDivider(deleteShown || beta);
        if (deleteShown) items.add(UItem.asButton(ID_DELETE, LocaleController.getString(R.string.SpeechToTextDeleteModels)).red());
        if (beta) items.add(UItem.asButton(ID_DELETE_TRANSCRIPTIONS, LocaleController.getString(R.string.SpeechToTextDeleteTranscriptions)).red());
        adapter.whiteSectionEnd();
        items.add(UItem.asShadow(null));
        if (BuildVars.DEBUG_VERSION || BuildVars.isBetaApp()) {
            items.add(UItem.asCheck(ID_SHOW_DETECTED, "Show Detected Languages").setChecked(DictationAsr.isShowDetected()));
            items.add(UItem.asShadow(null));
        }
        items.add(UItem.asCheck(ID_PARAGRAPHS, LocaleController.getString(R.string.SpeechToTextParagraphs)).setChecked(DictationAsr.isParagraphs()));
        items.add(UItem.asShadow(LocaleController.getString(R.string.SpeechToTextParagraphsInfo)));
        updateRows();
    }

    private void updateRows() {
        if (autoRow != null) autoRow.update();
        for (Row r : languageRows) {
            if (r != null) r.update();
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_TRANSCRIBE_DEVICE:
            case ID_TRANSCRIBE_CLOUD: {
                final boolean local = item.id == ID_TRANSCRIBE_DEVICE;
                if (!local && !UserConfig.getInstance(currentAccount).isPremium()) {
                    final org.telegram.ui.Components.Bulletin bulletin = org.telegram.ui.Components.BulletinFactory.of(this).createSimpleBulletin(R.raw.star_premium_2,
                        AndroidUtilities.replaceTags(LocaleController.getString(R.string.SpeechToTextTranscriptionCloudPremium)),
                        LocaleController.getString(R.string.ViewAction), org.telegram.ui.Components.Bulletin.DURATION_LONG,
                        () -> showDialog(new org.telegram.ui.Components.Premium.PremiumFeatureBottomSheet(this, org.telegram.ui.PremiumPreviewFragment.PREMIUM_FEATURE_VOICE_TO_TEXT, true)));
                    if (bulletin.getLayout() instanceof org.telegram.ui.Components.Bulletin.LottieLayout) {
                        ((org.telegram.ui.Components.Bulletin.LottieLayout) bulletin.getLayout()).textView.setMaxLines(5);
                    }
                    bulletin.show();
                    return;
                }
                if (local == DictationAsr.isLocalTranscription(currentAccount)) return;
                DictationAsr.setLocalTranscription(currentAccount, local);
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (UserConfig.getInstance(a).isClientActivated()) {
                        NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateTranscriptionLock);
                    }
                }
                break;
            }
            case ID_LIVE_TEXT:
                org.telegram.ui.VoiceLive.VoiceLive.setEnabled(!org.telegram.ui.VoiceLive.VoiceLive.isEnabled());
                break;
            case ID_SHOW_DETECTED:
                DictationAsr.setShowDetected(!DictationAsr.isShowDetected());
                break;
            case ID_PARAGRAPHS:
                DictationAsr.setParagraphs(!DictationAsr.isParagraphs());
                break;
            case ID_DELETE:
                DictationAsr.deleteAll();
                break;
            case ID_DELETE_TRANSCRIPTIONS:
                org.telegram.ui.Components.VideoPlayerCaptions.forgetHeard();
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (!UserConfig.getInstance(a).isClientActivated()) continue;
                    final boolean current = a == currentAccount;
                    org.telegram.messenger.MessagesStorage.getInstance(a).deleteLocalVoiceTranscriptions(count -> {
                        if (current) {
                            org.telegram.ui.Components.BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete, org.telegram.messenger.LocaleController.formatPluralString("SpeechToTextTranscriptionsDeleted", count)).show();
                        }
                    });
                }
                return;
            default:
                return;
        }
        listView.adapter.update(true);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private static class Row extends FrameLayout {

        private final String lang;
        private String name;
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private android.graphics.drawable.Drawable arrowDrawable;
        private String flag;
        private org.telegram.messenger.Emoji.EmojiDrawable oldFlag;
        private final AnimatedFloat flagSwapT = new AnimatedFloat(this, 0, 400, CubicBezierInterpolator.EASE_OUT_QUINT);
        private org.telegram.messenger.Emoji.EmojiDrawable flagDrawable, pendingFlag;
        private final TextPaint metricsPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private int subLayoutBaseline = -1, nameCap;
        private float nameCy, nameBaseline, subBaseline;
        private final boolean showSize;
        private String size;
        private boolean divider;
        private final DictationAsr.Model model;
        private final CheckBox2 check;
        private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pillTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint sizePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final org.telegram.ui.Components.AnimatedTextView.AnimatedTextDrawable subText = new org.telegram.ui.Components.AnimatedTextView.AnimatedTextDrawable(false, false, false, true, true) {
            @Override public void invalidateSelf() { Row.this.invalidate(); }
        };
        private final AnimatedFloat sizeT = new AnimatedFloat(this, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
        private final String DOWNLOAD = org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextDownload),
            SELECT = org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextSelect),
            UPDATE = org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextUpdate);
        private String label = DOWNLOAD;
        private final RectF arc = new RectF();
        private final RectF pill = new RectF();
        private final android.graphics.Path pillClip = new android.graphics.Path();
        private final AnimatedFloat progressT = new AnimatedFloat(this, 0, 300, CubicBezierInterpolator.EASE_OUT_QUINT);
        private final AnimatedFloat downloadedT = new AnimatedFloat(this, 0, 420, CubicBezierInterpolator.EASE_OUT_QUINT);
        private final AnimatedFloat downloadingT = new AnimatedFloat(this, 0, 420, CubicBezierInterpolator.EASE_OUT_QUINT);
        private static final long SUCCESS_HOLD = 1800;
        private final AnimatedFloat successT = new AnimatedFloat(this, 0, 380, CubicBezierInterpolator.EASE_OUT_QUINT);
        private final android.graphics.Path checkPath = new android.graphics.Path();
        private final android.graphics.PathMeasure checkMeasure = new android.graphics.PathMeasure();
        private final android.graphics.Path checkPart = new android.graphics.Path();
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long successAt;
        private final org.telegram.ui.Components.ButtonBounce pillBounce = new org.telegram.ui.Components.ButtonBounce(this);
        private float spinAngle;
        private long spinLast;
        private boolean downloaded, modelDownloaded, downloading, updatable, updating, on, hadSpinner;
        private float progress;

        final String[] variants;
        View anchor;
        Runnable onName;
        Runnable onChanged;

        Row(Context context, String lang, String name, boolean showSize, boolean divider) {
            super(context);
            setWillNotDraw(false);
            this.lang = lang;
            this.name = name;
            this.showSize = showSize;
            this.divider = divider;
            model = lang != null ? DictationAsr.modelOf(lang) : null;
            variants = model != null ? model.variants(lang) : new String[0];
            if (variants.length > 1) {
                anchor = new View(context);
                addView(anchor, new FrameLayout.LayoutParams(0, 0));
                this.name = DictationController.variantFullName(DictationAsr.variant(model, lang));
                arrowPaint.setStyle(Paint.Style.STROKE);
                arrowPaint.setStrokeWidth(dpf2(1.66f));
                arrowPaint.setStrokeCap(Paint.Cap.ROUND);
                arrowPaint.setStrokeJoin(Paint.Join.ROUND);
            }
            namePaint.setTextSize(dp(16));
            updateFlag();
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeCap(Paint.Cap.ROUND);
            ringPaint.setStrokeWidth(dpf2(2));
            pillTextPaint.setTextSize(dp(14));
            subText.setTextSize(dp(14));
            subText.setAnimationProperties(.3f, 0, 400, 6f, CubicBezierInterpolator.EASE_OUT_QUINT);
            subText.setScaleProperty(.2f);
            subText.setAllowCancel(true);
            subText.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            pillTextPaint.setTypeface(AndroidUtilities.bold());
            check = new CheckBox2(context, 26);
            check.setDrawUnchecked(false);
            check.setColor(-1, -1, Theme.key_featuredStickers_addButton);
            check.setDrawBackgroundAsArc(-1);
            addView(check, LayoutHelper.createFrame(26, 26, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT), 20, 0, 20, 0));
            check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (anchor != null) anchor.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setFocusable(true);
            update();
            progressT.force(progress);
            sizeT.force(downloaded ? 0 : 1);
            downloadedT.force(pill() ? 0 : 1);
            downloadingT.force(busy() ? 1 : 0);
        }

        void setDivider(boolean divider) {
            if (this.divider == divider) return;
            this.divider = divider;
            requestLayout();
            invalidate();
        }

        void update() {
            if (anchor != null) {
                final String n = DictationController.variantFullName(DictationAsr.variant(model, lang));
                if (!n.equals(name)) {
                    name = n;
                    updateFlag();
                    requestLayout();
                    invalidate();
                }
            }
            final boolean wasDownloading = downloading, wasDownloaded = downloaded;
            if (model == null) {
                downloaded = true;
                modelDownloaded = true;
                on = DictationAsr.isAutoDetect();
            } else {
                modelDownloaded = DictationAsr.isLanguageDownloaded(lang);
                downloaded = DictationAsr.isLanguageUserDownloaded(lang);
                on = downloaded && !DictationAsr.isAutoDetect() && DictationAsr.isLanguageEnabled(lang);
            }
            final boolean loading = model != null && (updating ? DictationAsr.isLanguageDownloading(lang) : DictationAsr.isLanguageUserDownloading(lang));
            if (!loading) updating = false;
            downloading = loading && (!downloaded || updating);
            updatable = downloaded && !downloading && DictationAsr.updatableModel(lang) != null;
            if (pill() && !downloading) label = downloaded ? UPDATE : modelDownloaded ? SELECT : DOWNLOAD;
            size = showSize && model != null && model.bytes > 0 ? model.size() : null;
            progress = model != null ? (updating ? DictationAsr.languageProgress(lang) : DictationAsr.userLanguageProgress(lang)) : 0;
            if (wasDownloading && !downloading && downloaded && isAttachedToWindow()) {
                successAt = android.os.SystemClock.uptimeMillis();
                postDelayed(this::update, SUCCESS_HOLD + 20);
            }
            if (downloading) successAt = 0;
            if (wasDownloaded && !downloaded && !downloading) {
                successAt = 0;
                hadSpinner = false;
                successT.force(0);
                downloadingT.force(0);
            }
            if (downloading || success()) {
                hadSpinner = true;
            } else if (pill()) {
                hadSpinner = false;
            }
            check.setChecked(on, isAttachedToWindow() && !success());
            final CharSequence sub = subtitle();
            subText.setText(sub != null ? sub : "", isAttachedToWindow() && !LocaleController.isRTL);
            if (wasDownloading && !downloading && downloaded && isAttachedToWindow() && AndroidUtilities.isAccessibilityTouchExplorationEnabled()) {
                announceForAccessibility(LocaleController.formatString(R.string.SpeechToTextAccDownloaded, name));
            }
            final boolean ripple = downloaded;
            if (ripple != (getBackground() != null)) setBackground(ripple ? Theme.getSelectorDrawable(false) : null);
            invalidate();
        }

        private CharSequence subtitle() {
            if (model == null) return null;
            if (downloading) {
                return LocaleController.formatString(R.string.SpeechToTextLangDownloading, Math.round(progress * 100));
            }
            if (downloaded || modelDownloaded) return LocaleController.getString(R.string.SpeechToTextLangDownloaded);
            return model.bytes > 0 ? model.size() : null;
        }

        private boolean pill() {
            return !downloaded || updatable || downloading || success();
        }

        private boolean success() {
            return successAt != 0 && android.os.SystemClock.uptimeMillis() - successAt < SUCCESS_HOLD;
        }

        private boolean busy() {
            return downloading || success() || (!pill() && hadSpinner);
        }

        private void selectDownloaded() {
            DictationAsr.markLanguageDownloaded(lang);
            if (DictationAsr.isAutoDetect()) {
                DictationAsr.selectLanguage(lang);
            } else {
                DictationAsr.setLanguageEnabled(lang, true);
            }
        }

        private void onPillClick() {
            if (downloading) return;
            if (!downloaded) {
                if (modelDownloaded) {
                    selectDownloaded();
                } else {
                    DictationAsr.download(model, lang);
                }
            } else if (updatable) {
                updating = true;
                DictationAsr.update(DictationAsr.updatableModel(lang));
            }
            if (onChanged != null) onChanged.run();
            else update();
        }

        void onClick() {
            if (!downloaded) {
                if (!downloading) {
                    if (modelDownloaded) {
                        selectDownloaded();
                    } else {
                        DictationAsr.download(model, lang);
                    }
                }
            } else if (DictationAsr.isAutoDetect()) {
                DictationAsr.selectLanguage(lang);
            } else {
                DictationAsr.setLanguageEnabled(lang, !DictationAsr.isLanguageEnabled(lang));
            }
            update();
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            final StringBuilder text = new StringBuilder(name);
            if (size != null && !modelDownloaded) text.append(", ").append(size);
            if (downloading) {
                text.append(", ").append(LocaleController.formatString(R.string.SpeechToTextAccDownloading, Math.round(progress * 100)));
            } else if (!downloaded) {
                text.append(", ").append(LocaleController.getString(modelDownloaded ? R.string.SpeechToTextLangDownloaded : R.string.SpeechToTextAccNotDownloaded));
            } else if (updatable) {
                text.append(", ").append(LocaleController.getString(R.string.SpeechToTextAccUpdateAvailable));
            }
            info.setText(text);
            info.setClassName(downloaded ? "android.widget.CheckBox" : "android.widget.Button");
            info.setCheckable(downloaded);
            info.setChecked(downloaded && on);
            if (!downloaded && !downloading) {
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, modelDownloaded ? SELECT : DOWNLOAD));
            }
            if (updatable) {
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.acc_action_speech_update, UPDATE));
            }
            if (anchor != null && onName != null) {
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.acc_action_speech_variants, LocaleController.getString(R.string.SpeechToTextAccVariants)));
            }
        }

        @Override
        public boolean performAccessibilityAction(int action, android.os.Bundle arguments) {
            if (action == R.id.acc_action_speech_update && updatable) {
                onPillClick();
                return true;
            }
            if (action == R.id.acc_action_speech_variants && anchor != null && onName != null) {
                onName.run();
                return true;
            }
            return super.performAccessibilityAction(action, arguments);
        }

        private void updateFlag() {
            final String f = model == null ? null : DictationController.languageFlag(anchor != null ? DictationAsr.variant(model, lang) : lang);
            if (f != null && f.equals(flag)) return;
            flag = f;
            final org.telegram.messenger.Emoji.EmojiDrawable d = f != null ? org.telegram.messenger.Emoji.getEmojiDrawable(f) : null;
            if (f != null) org.telegram.messenger.Emoji.preloadEmoji(f);
            if (flagDrawable == null || d == null || d.isLoaded()) {
                if (flagDrawable != null && d != null && isAttachedToWindow()) {
                    oldFlag = flagDrawable;
                    flagSwapT.set(0, true);
                }
                flagDrawable = d;
                pendingFlag = null;
            } else {
                pendingFlag = d;
                org.telegram.messenger.Emoji.preloadEmoji(f);
                invalidate();
            }
        }

        private int lead() {
            return flagDrawable != null ? dp(26) : 0;
        }

        private void measureLines() {
            final float rowH = dp(model == null ? 50 : 64);
            metricsPaint.setTextSize(dp(16));
            final Paint.FontMetrics fn = metricsPaint.getFontMetrics();
            if (model == null) {
                nameBaseline = (rowH - (fn.descent - fn.ascent)) / 2f - fn.ascent;
                nameCy = rowH / 2f;
                return;
            }
            final Paint.FontMetricsInt fs = subText.getPaint().getFontMetricsInt();
            final int subOff = (dp(43) - dp(12)) - (dp(21.5f) + dp(5.5f));
            if (subLayoutBaseline < 0) {
                subLayoutBaseline = new android.text.StaticLayout("0", subText.getPaint(), dp(100), android.text.Layout.Alignment.ALIGN_NORMAL, 1, 0, true).getLineBaseline(0);
                final android.graphics.Rect cap = new android.graphics.Rect();
                metricsPaint.getTextBounds("H", 0, 1, cap);
                nameCap = -cap.top;
            }
            final float visible = nameCap + subOff + subLayoutBaseline;
            nameBaseline = (rowH - visible) / 2f + nameCap;
            nameCy = nameBaseline + (fn.ascent + fn.descent) / 2f;
            subBaseline = nameBaseline + subOff;
        }

        private float fitName() {
            namePaint.setTextSize(dp(16));
            sizePaint.setTextSize(dp(14));
            float nameW = namePaint.measureText(name);
            if (getWidth() <= 0) return nameW;
            final float pillW = Math.max(Math.max(pillTextPaint.measureText(DOWNLOAD), pillTextPaint.measureText(UPDATE)), pillTextPaint.measureText(SELECT)) + dp(28);
            final float avail = getWidth() - dp(21) - lead() - (anchor != null ? dp(18) : 0) - dp(21) - pillW - dp(17);
            if (nameW > avail && avail > 0) {
                namePaint.setTextSize(dp(16) * Math.max(.6f, avail / nameW));
                nameW = namePaint.measureText(name);
            }
            return nameW;
        }

        private boolean onNameArea(float x) {
            if (anchor == null || onName == null) return false;
            return x >= anchor.getLeft() - dp(8) && x <= anchor.getRight() + dp(8);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (anchor != null) {
                measureLines();
                final int w = (int) (fitName() + dp(6 + 12)), h = dp(34), y = Math.round(nameCy - h / 2f);
                final int x = LocaleController.isRTL ? getWidth() - dp(21) - lead() - w : dp(21) + lead();
                anchor.layout(x - dp(6), y, x + w + dp(6), y + h);
            }
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            final int a = e.getAction();
            if (a == android.view.MotionEvent.ACTION_UP && onNameArea(e.getX()) && !pillBounce.isPressed()) {
                final android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
                cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);
                cancel.recycle();
                onName.run();
                return true;
            }
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                final boolean onPill = pill() && !downloading && pill.contains(e.getX(), e.getY());
                pillBounce.setPressed(onPill);
                if (onPill) return true;
            } else if (a == android.view.MotionEvent.ACTION_MOVE) {
                if (pillBounce.isPressed() && !pill.contains(e.getX(), e.getY())) pillBounce.setPressed(false);
                if (pillBounce.isPressed()) return true;
            } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                final boolean was = pillBounce.isPressed();
                pillBounce.setPressed(false);
                if (was) {
                    if (a == android.view.MotionEvent.ACTION_UP) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                        onPillClick();
                    }
                    return true;
                }
            }
            return pillBounce.isPressed() || super.onTouchEvent(e);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(model == null ? 50 : 64) + (divider ? 1 : 0), MeasureSpec.EXACTLY));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final boolean rtl = LocaleController.isRTL;
            final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
            final float cy = model == null ? dp(25) : dp(32);
            measureLines();
            namePaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            sizePaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
            float nameW = fitName();
            final float baseline = nameCy + (nameBaseline - nameCy) * namePaint.getTextSize() / dp(16);
            final int lead = lead();
            if (pendingFlag != null) {
                if (pendingFlag.isLoaded()) {
                    oldFlag = flagDrawable;
                    flagSwapT.set(0, true);
                    flagDrawable = pendingFlag;
                    pendingFlag = null;
                } else {
                    postInvalidateDelayed(50);
                }
            }
            if (flagDrawable != null) {
                final int fs = dp(20), fx = rtl ? getWidth() - dp(21) - fs : dp(21), fy = Math.round(nameCy - fs / 2f);
                final float t = oldFlag != null ? flagSwapT.set(1) : 1f;
                if (oldFlag != null && t < 1f) {
                    canvas.save();
                    canvas.scale(1f - t, 1f - t, fx + fs / 2f, fy + fs / 2f);
                    oldFlag.setBounds(fx, fy, fx + fs, fy + fs);
                    oldFlag.setAlpha((int) (255 * (1f - t)));
                    oldFlag.draw(canvas);
                    oldFlag.setAlpha(255);
                    canvas.restore();
                } else {
                    oldFlag = null;
                }
                canvas.save();
                canvas.scale(t, t, fx + fs / 2f, fy + fs / 2f);
                flagDrawable.setBounds(fx, fy, fx + fs, fy + fs);
                flagDrawable.setAlpha((int) (255 * t));
                flagDrawable.draw(canvas);
                flagDrawable.setAlpha(255);
                canvas.restore();
                if (!flagDrawable.isLoaded()) postInvalidateDelayed(100);
            }
            canvas.drawText(name, rtl ? getWidth() - dp(21) - lead - nameW : dp(21) + lead, baseline, namePaint);
            if (anchor != null) {
                if (arrowDrawable == null) arrowDrawable = getContext().getResources().getDrawable(R.drawable.arrow_more).mutate();
                arrowDrawable.setColorFilter(new android.graphics.PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), android.graphics.PorterDuff.Mode.MULTIPLY));
                final float ax = rtl ? getWidth() - dp(21) - lead - nameW - dp(11) : dp(21) + lead + nameW + dp(11);
                final int as = dp(16);
                arrowDrawable.setBounds(Math.round(ax - as / 2f), Math.round(nameCy - as / 2f), Math.round(ax - as / 2f) + as, Math.round(nameCy - as / 2f) + as);
                arrowDrawable.draw(canvas);
                nameW += dp(18);
            }
            final float subRoom = pill() ? dp(130) : dp(64);
            subText.setTextColor(sizePaint.getColor());
            final int subTop = (int) Math.floor(subBaseline);
            subText.setBounds(rtl ? subRoom : dp(21), subTop, rtl ? getWidth() - dp(21) : getWidth() - subRoom, subTop + dp(24));
            canvas.save();
            canvas.translate(0, subBaseline - subTop);
            subText.draw(canvas);
            canvas.restore();

            final float done = downloadedT.set(!pill());
            final float busy = downloadingT.set(busy());
            final float p = progressT.set(progress);
            final float ok = successT.set(successAt != 0);
            check.setAlpha(done);
            if (done < 1f) {
                final float textW = pillTextPaint.measureText(label);
                final float h = dp(30);
                final float w = AndroidUtilities.lerp(textW + dp(28), h, busy);
                final float right = rtl ? dp(17) + w : getWidth() - dp(17);
                pill.set(right - w, cy - h / 2f, right, cy + h / 2f);
                final float a = 1f - done * done;
                final float sc = (1f - done) * pillBounce.getScale(.08f);
                canvas.save();
                canvas.scale(sc, sc, pill.centerX(), pill.centerY());
                pillPaint.setColor(Theme.multAlpha(accent, a));
                canvas.drawRoundRect(pill, h / 2f, h / 2f, pillPaint);
                final int onAccent = Theme.getColor(Theme.key_featuredStickers_buttonText);
                canvas.save();
                pillClip.rewind();
                pillClip.addRoundRect(pill, h / 2f, h / 2f, android.graphics.Path.Direction.CW);
                canvas.clipPath(pillClip);
                final float shift = dp(16);
                if (busy < 1f) {
                    pillTextPaint.setColor(Theme.multAlpha(onAccent, a * (1f - busy)));
                    canvas.save();
                    canvas.translate(0, -busy * shift);
                    canvas.scale(1f, 1f - .4f * busy, pill.centerX(), pill.centerY());
                    canvas.drawText(label, pill.centerX() - textW / 2f, pill.centerY() + dp(5), pillTextPaint);
                    canvas.restore();
                }
                if (busy > 0f) {
                    final long now = android.os.SystemClock.uptimeMillis();
                    if (spinLast != 0) spinAngle = (spinAngle + (now - spinLast) * .36f) % 360f;
                    spinLast = now;
                    final float r = dp(8);
                    final float scy = pill.centerY() + (1f - busy) * shift;
                    arc.set(pill.centerX() - r, scy - r, pill.centerX() + r, scy + r);
                    if (ok < 1f) {
                        canvas.save();
                        final float ss = 1f - .5f * ok;
                        canvas.scale(ss, ss, arc.centerX(), arc.centerY());
                        ringPaint.setColor(Theme.multAlpha(onAccent, a * busy * (1f - ok)));
                        canvas.drawArc(arc, spinAngle - 90, 360f * Math.max(.1f, Math.min(.9f, p)), false, ringPaint);
                        canvas.restore();
                    }
                    if (ok > 0f) {
                        final float cx = pill.centerX(), ccy = pill.centerY();
                        checkPath.rewind();
                        checkPath.moveTo(cx - dp(5.5f), ccy + dp(.5f));
                        checkPath.lineTo(cx - dp(1.75f), ccy + dp(4.25f));
                        checkPath.lineTo(cx + dp(5.75f), ccy - dp(3.75f));
                        checkMeasure.setPath(checkPath, false);
                        checkPart.rewind();
                        checkMeasure.getSegment(0, checkMeasure.getLength() * ok, checkPart, true);
                        checkPaint.setStyle(Paint.Style.STROKE);
                        checkPaint.setStrokeWidth(dpf2(2.33f));
                        checkPaint.setStrokeCap(Paint.Cap.ROUND);
                        checkPaint.setStrokeJoin(Paint.Join.ROUND);
                        checkPaint.setColor(Theme.multAlpha(onAccent, a));
                        canvas.drawPath(checkPart, checkPaint);
                    }
                }
                canvas.restore();
                canvas.restore();
                if (busy > 0f || done > 0f || ok > 0f) invalidate();
            } else {
                spinLast = 0;
            }
            if (divider) {
                canvas.drawLine(rtl ? 0 : dp(21), getHeight() - 1, rtl ? getWidth() - dp(21) : getWidth(), getHeight() - 1, Theme.dividerPaint);
            }
        }
    }
}
