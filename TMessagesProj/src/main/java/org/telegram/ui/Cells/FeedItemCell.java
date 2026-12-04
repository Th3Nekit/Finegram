package org.telegram.ui.Cells;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextPaint;
import android.text.style.LineHeightSpan;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.SpannableStringBuilder;
import android.text.style.ClickableSpan;
import android.text.style.ParagraphStyle;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.R;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.utils.code.highlight.CodeHighlighting;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.CombinedDrawable;
import org.telegram.ui.Components.FormattedDateSpan;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.QuoteSpan;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.ForegroundColorSpanThemable;
import org.telegram.ui.Components.TextStyleSpan;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.URLSpanBrowser;
import org.telegram.ui.Components.URLSpanMono;
import org.telegram.ui.Components.URLSpanReplacement;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.spoilers.SpoilersTextView;

import java.util.ArrayList;
import java.util.Arrays;


public class FeedItemCell extends FrameLayout implements ItemOptions.ScrimView {

    private static final int PREVIEW_LINE = 19;
    public static final int HEIGHT = 42 + PREVIEW_LINE * 3;

    public static final int SWIPE_THRESHOLD = 88;

    private static final int MAX_LINES = 10;
    private static final int EXPANDED_COLUMN = 60, EXPANDED_BODY_TOP = 36;


    public interface Host {

        float getExpandProgress(MessageObject message);

        float getShowMoreProgress(MessageObject message);

        boolean onLink(MessageObject message, ClickableSpan span);
    }

    private final int currentAccount;
    private final Theme.ResourcesProvider resourcesProvider;
    private final BackupImageView avatar;
    private final BackupImageView[] thumbnails = new BackupImageView[3];
    private final TextView[] durations = new TextView[2];
    private final TextView date, views, more;
    private final FrameLayout bodyClip;
    private final FeedTextView title, preview, body;
    private final HorizontalScrollView gallery;
    private final FrameLayout strip;
    private final ArrayList<BackupImageView> galleryImages = new ArrayList<>();
    private final ArrayList<TextView> galleryDurations = new ArrayList<>();

    private final ArrayList<MessageObject> media = new ArrayList<>();
    private Host host;
    private MessageObject message;
    private boolean hasThumbnail, hasBody, galleryLoaded, radiiUniform;
    private int mediaCount;
    private boolean needDivider;
    private int nameColor;
    private float progress, moreProgress, previewAlpha = 1f;


    private int compactHeight, expandedHeight;
    private int previewLines, bodyFullHeight, bodyCutHeight, galleryHeight;
    private int[] itemX = new int[0], itemW = new int[0];
    private String[] galleryFilters = new String[0];
    private boolean thumbnailsUpgraded;

    private float swipeOffset;
    private boolean swipeExpands;
    private final Paint swipePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint swipeTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Drawable swipeIcon;
    private boolean swipeIconExpands;

    public FeedItemCell(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.currentAccount = currentAccount;
        this.resourcesProvider = resourcesProvider;
        setWillNotDraw(false);
        avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(8));
        addView(avatar);


        title = feedText(context, 15, Theme.key_windowBackgroundWhiteBlackText, false, false);
        title.setTypeface(AndroidUtilities.bold());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        NotificationCenter.listenEmojiLoading(title);
        addView(title);
        date = text(context, 13, Theme.key_chats_date);
        date.setSingleLine(true);
        addView(date);
        views = text(context, 13, Theme.key_chats_date);
        views.setSingleLine(true);
        views.setCompoundDrawablePadding(dp(3));
        Drawable eye = ContextCompat.getDrawable(context, R.drawable.msg_views).mutate();
        eye.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_chats_date, resourcesProvider), PorterDuff.Mode.SRC_IN));
        eye.setBounds(0, 0, eye.getIntrinsicWidth(), eye.getIntrinsicHeight());
        views.setCompoundDrawables(eye, null, null, null);
        addView(views);
        preview = feedText(context, 15, Theme.key_chats_message, false, false);
        ThemeBind.linkTextColor(preview, Theme.key_chat_messageLinkIn, resourcesProvider);
        preview.setOnLinkPressListener(span -> {
            if (host == null || message == null || !host.onLink(message, span)) span.onClick(preview);
        });
        NotificationCenter.listenEmojiLoading(preview);
        preview.setMaxLines(3);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setGravity(Gravity.TOP | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        addView(preview);

        bodyClip = new FrameLayout(context) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
            }
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {}
        };
        body = feedText(context, 16, Theme.key_windowBackgroundWhiteBlackText, true, true);
        ThemeBind.linkTextColor(body, Theme.key_chat_messageLinkIn, resourcesProvider);
        body.setOnLinkPressListener(span -> {
            if (host == null || message == null || !host.onLink(message, span)) span.onClick(body);
        });
        body.setGravity(Gravity.TOP | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        NotificationCenter.listenEmojiLoading(body);
        bodyClip.addView(body);
        addView(bodyClip);
        more = text(context, 15, Theme.key_windowBackgroundWhiteBlueText);
        more.setText(LocaleController.getString(R.string.ShowMore));
        more.setSingleLine(true);
        addView(more);
        strip = new FrameLayout(context) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int width = galleryStart() + galleryEnd();
                for (int i = 0; i < itemW.length; i++) width += itemW[i] + (i > 0 ? dp(4) : 0);
                for (int i = 0; i < getChildCount(); i++) {
                    View child = getChildAt(i);
                    if (child.getVisibility() == GONE) continue;
                    int index = (int) child.getTag();
                    if (child instanceof BackupImageView) {
                        child.measure(MeasureSpec.makeMeasureSpec(itemW[index], MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(galleryHeight, MeasureSpec.EXACTLY));
                    } else {
                        child.measure(MeasureSpec.makeMeasureSpec(itemW[index], MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(16), MeasureSpec.EXACTLY));
                    }
                }
                setMeasuredDimension(width, galleryHeight);
            }
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                for (int i = 0; i < getChildCount(); i++) {
                    View child = getChildAt(i);
                    if (child.getVisibility() == GONE) continue;
                    int index = (int) child.getTag(), x = galleryStart() + itemX[index];
                    if (child instanceof BackupImageView) {
                        child.layout(x, 0, x + itemW[index], galleryHeight);
                    } else {
                        int right = x + itemW[index] - dp(6);
                        child.layout(right - child.getMeasuredWidth(), galleryHeight - dp(22), right, galleryHeight - dp(6));
                    }
                }
            }
        };
        gallery = new HorizontalScrollView(context);
        gallery.setHorizontalScrollBarEnabled(false);
        gallery.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        gallery.addView(strip, new HorizontalScrollView.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        gallery.setVisibility(INVISIBLE);

        gallery.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            if (progress > 0f && progress < 1f || hasLoadingStandIn()) requestLayout();
        });
        addView(gallery);
        for (int i = 0; i < thumbnails.length; i++) {
            BackupImageView thumbnail = thumbnails[i] = new BackupImageView(context);
            thumbnail.setRoundRadius(dp(8));
            thumbnail.getImageReceiver().setCrossfadeAlpha((byte) 1);
            addView(thumbnail);
        }
        for (int i = 0; i < durations.length; i++) {
            TextView duration = durations[i] = durationLabel(context);
            addView(duration);
        }
        swipeTextPaint.setTextSize(dp(12));
        swipeTextPaint.setTypeface(AndroidUtilities.bold());
        swipeTextPaint.setColor(0xffffffff);
    }


    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }


    private static class LineSpacingSpan implements LineHeightSpan {
        private final int ascent, top;

        LineSpacingSpan(Paint.FontMetricsInt font, int extra) {
            ascent = font.ascent - extra;
            top = font.top - extra;
        }


        @Override
        public void chooseHeight(CharSequence text, int start, int end, int spanstartv, int lineTop, Paint.FontMetricsInt fm) {
            if (lineTop == spanstartv) return;
            fm.ascent = ascent;
            fm.top = Math.min(top, fm.ascent);
        }
    }

    private static CharSequence withLineSpacing(CharSequence text, TextPaint paint, int extra) {
        if (text == null || extra <= 0) return text;
        Spannable spannable = text instanceof Spannable ? (Spannable) text : new SpannableStringBuilder(text);
        spannable.setSpan(new LineSpacingSpan(paint.getFontMetricsInt(), extra), 0, spannable.length(), Spannable.SPAN_INCLUSIVE_INCLUSIVE);
        return spannable;
    }

    private TextView durationLabel(Context context) {
        TextView duration = text(context, 12, Theme.key_windowBackgroundWhiteBlackText);
        duration.setTextColor(0xffffffff);
        duration.setGravity(Gravity.CENTER);
        duration.setPadding(dp(4), 0, dp(4), 0);
        duration.setBackground(Theme.createRoundRectDrawable(dp(4), 0x80000000));
        return duration;
    }


    private static int mediaLabelColorKey(MessageObject message, ArrayList<MessageObject> album) {
        TLRPC.MessageMedia media = message.messageOwner.media;
        if (media instanceof TLRPC.TL_messageMediaPoll || media instanceof TLRPC.TL_messageMediaToDo || media instanceof TLRPC.TL_messageMediaGame
                || media instanceof TLRPC.TL_messageMediaInvoice) {
            return Theme.key_chats_attachMessage;
        }
        if (message.type == MessageObject.TYPE_MUSIC && !(media instanceof TLRPC.TL_messageMediaPaidMedia) && (album == null || album.size() <= 1)) {
            return Theme.key_chats_attachMessage;
        }
        return Theme.key_chats_actionMessage;
    }


    private static CharSequence mediaLabel(MessageObject message, ArrayList<MessageObject> album) {
        if (album != null && album.size() > 1) {
            boolean video = false;
            for (MessageObject item : album) video |= item.isVideo() || item.isRoundVideo();
            return LocaleController.formatPluralString(video ? "Media" : "Photos", album.size());
        }
        if (message.type == MessageObject.TYPE_MUSIC) {
            return String.format("\uD83C\uDFA7 \u2068%s - %s\u2069", message.getMusicAuthor(), message.getMusicTitle());
        }
        return message.messageText;
    }

    private static boolean hasAnyPicture(MessageObject message, ArrayList<MessageObject> album) {
        if (album == null || album.isEmpty()) return hasPicture(message);
        for (MessageObject item : album) if (hasPicture(item)) return true;
        return false;
    }


    private static String captionEmoji(MessageObject message) {
        if (message.isVideo()) return "\uD83D\uDCF9 ";
        if (message.isVoice()) return "\uD83C\uDFA4 ";
        if (message.isMusic()) return "\uD83C\uDFA7 ";
        if (message.isPhoto()) return "\uD83D\uDDBC ";
        return "\uD83D\uDCCE ";
    }

    private static boolean hasPicture(MessageObject message) {
        if (message.strippedThumb != null) return true;
        TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
        TLRPC.Photo photo = media != null ? media.photo : null;
        if (photo == null && media != null && media.webpage != null) photo = media.webpage.photo;
        if (photo != null) return !photo.sizes.isEmpty();
        TLRPC.Document document = message.getDocument();
        return document != null && (!document.thumbs.isEmpty() || message.isSticker());
    }

    private static boolean setThumbnail(BackupImageView view, MessageObject message) {
        return setPicture(view, message, dp(72), true, "72_72", false);
    }

    private static boolean setPicture(BackupImageView view, MessageObject message, int side, boolean byMinSide, String filter) {
        return setPicture(view, message, side, byMinSide, filter, false);
    }


    private static boolean setPicture(BackupImageView view, MessageObject message, int side, boolean byMinSide, String filter, boolean overThumbnail) {
        ImageLocation location = null, smallLocation = null;
        Drawable placeholder = message.strippedThumb;
        TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
        TLRPC.Photo photo = media != null ? media.photo : null;
        TLRPC.Document document = message.getDocument();
        if (photo == null && media != null && media.webpage != null) photo = media.webpage.photo;
        if (photo != null) {
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, side, byMinSide, null, true);
            if (size != null) location = ImageLocation.getForPhoto(size, photo);
            if (placeholder == null) placeholder = ImageLoader.createStripedBitmap(photo.sizes);
            TLRPC.PhotoSize small = overThumbnail ? FileLoader.getClosestPhotoSizeWithSize(photo.sizes, dp(72), true, null, true) : FileLoader.getClosestPhotoSizeWithSize(photo.sizes, 40);
            if (small != null && small != size) smallLocation = ImageLocation.getForPhoto(small, photo);
        } else if (document != null) {
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, side, byMinSide, null, true);
            if (size != null) location = ImageLocation.getForDocument(size, document);
            else if (message.isSticker()) location = ImageLocation.getForDocument(document);
            if (placeholder == null) placeholder = ImageLoader.createStripedBitmap(document.thumbs);
            TLRPC.PhotoSize small = overThumbnail ? FileLoader.getClosestPhotoSizeWithSize(document.thumbs, dp(72), true, null, true) : FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 40);
            if (small != null && small != size) smallLocation = ImageLocation.getForDocument(small, document);
        }
        if (location == null && placeholder == null && smallLocation == null) return false;
        if (message.hasMediaSpoilers() || message.isHiddenSensitive()) {
            ImageLocation blurredLocation = smallLocation != null ? smallLocation : location;
            view.setImage(blurredLocation, filter + "_b", null, null, placeholder, null, 0, 1, message);
            return true;
        }
        view.setImage(location, filter, smallLocation, overThumbnail ? "72_72" : filter + "_b", placeholder, null, 0, 1, message);
        return true;
    }


    private static float aspectRatio(MessageObject message) {
        int w = 0, h = 0;
        TLRPC.Document document = message.getDocument();
        if (document != null) {
            for (TLRPC.DocumentAttribute attribute : document.attributes) {
                if (attribute instanceof TLRPC.TL_documentAttributeVideo || attribute instanceof TLRPC.TL_documentAttributeImageSize) {
                    w = attribute.w;
                    h = attribute.h;
                }
            }
        }
        if (w <= 0 || h <= 0) {
            TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
            TLRPC.Photo photo = media != null ? media.photo : null;
            if (photo == null && media != null && media.webpage != null) photo = media.webpage.photo;
            ArrayList<TLRPC.PhotoSize> sizes = photo != null ? photo.sizes : document != null ? document.thumbs : null;
            TLRPC.PhotoSize size = sizes != null ? FileLoader.getClosestPhotoSizeWithSize(sizes, AndroidUtilities.getPhotoSize()) : null;
            if (size != null) {
                w = size.w;
                h = size.h;
            }
        }
        return w > 0 && h > 0 ? (float) w / h : 1f;
    }

    private static String videoDuration(MessageObject message) {
        TLRPC.Document document = message.getDocument();
        if ((!message.isVideo() && !message.isRoundVideo()) || document == null) return null;
        for (TLRPC.DocumentAttribute attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeVideo) {
                return AndroidUtilities.formatShortDuration((int) attribute.duration);
            }
        }
        return null;
    }


    private static final int PAIR_WIDTH = 48;


    private int mediaWidth() {
        return mediaCount == 2 ? dp(PAIR_WIDTH + 4 + PAIR_WIDTH) : dp(72);
    }

    private static class FeedTextView extends SpoilersTextView {
        private final ArrayList<QuoteSpan.Block> quoteBlocks = new ArrayList<>();
        private final boolean renderQuotes;
        private final Theme.ResourcesProvider resourcesProvider;

        FeedTextView(Context context, boolean revealOnClick, boolean renderQuotes, Theme.ResourcesProvider resourcesProvider) {
            super(context, revealOnClick, resourcesProvider);
            this.renderQuotes = renderQuotes;
            this.resourcesProvider = resourcesProvider;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (getVisibility() != VISIBLE || getAlpha() <= 0.01f) return false;
            boolean handled = super.dispatchTouchEvent(event);
            if (handled && event.getAction() == MotionEvent.ACTION_DOWN && getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            return handled;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (renderQuotes) {
                QuoteSpan.updateQuoteBlocksSpanned(getLayout(), quoteBlocks);
            } else {
                quoteBlocks.clear();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (renderQuotes && !quoteBlocks.isEmpty()) {
                int quoteColor = Theme.getColor(Theme.key_chat_inQuote, resourcesProvider);
                canvas.save();
                canvas.translate(getPaddingLeft() + dp(3), getPaddingTop());
                int maxWidth = Math.max(0, getMeasuredWidth() - getPaddingLeft() - getPaddingRight() - dp(3));
                for (int i = 0; i < quoteBlocks.size(); i++) {
                    quoteBlocks.get(i).draw(canvas, 0f, maxWidth, quoteColor, 1f, getPaint());
                }
                canvas.restore();
            }
            getPaint().linkColor = Theme.getColor(Theme.key_chat_messageLinkIn, resourcesProvider);
            super.onDraw(canvas);
        }
    }

    private void configureText(TextView view, int size, int color) {
        view.setTextSize(size);
        ThemeBind.textColor(view, color, resourcesProvider);
        view.setIncludeFontPadding(false);
        view.setElegantTextHeight(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) view.setFallbackLineSpacing(false);
        if (Build.VERSION.SDK_INT >= 35) view.setLocalePreferredLineHeightForMinimumUsed(false);
        view.setGravity(Gravity.CENTER_VERTICAL);
    }

    private FeedTextView feedText(Context context, int size, int color, boolean revealOnClick, boolean renderQuotes) {
        FeedTextView view = new FeedTextView(context, revealOnClick, renderQuotes, resourcesProvider);
        configureText(view, size, color);
        return view;
    }

    private TextView text(Context context, int size, int color) {
        TextView view = new TextView(context);
        configureText(view, size, color);
        return view;
    }

    public MessageObject getMessage() {
        return message;
    }

    public void setHost(Host host) {
        this.host = host;
    }


    public void syncProgress() {
        if (host != null && message != null) setProgress(host.getExpandProgress(message), host.getShowMoreProgress(message));
    }

    public void setProgress(float progress, float moreProgress) {
        progress = Math.max(0f, Math.min(1f, progress));
        moreProgress = Math.max(0f, Math.min(1f, moreProgress));
        if (this.progress == progress && this.moreProgress == moreProgress) return;
        this.progress = progress;
        this.moreProgress = moreProgress;
        requestLayout();
        invalidate();
    }

    public float getProgress() {
        return progress;
    }


    public int getMorphHeight() {
        return Math.round(lerp(compactHeight, expandedHeight, progress));
    }


    public boolean isCut() {
        return progress > .5f && canShowMore() && moreProgress < 1f;
    }


    public boolean canShowMore() {
        return hasBody && bodyFullHeight > bodyCutHeight;
    }

    public void setSwipe(float offset, boolean expands) {
        if (swipeOffset == offset && swipeExpands == expands) return;
        swipeOffset = offset;
        swipeExpands = expands;
        invalidate();
    }

    public void setMessage(MessageObject message) {
        setMessage(message, null);
    }


    public void setMessage(MessageObject message, ArrayList<MessageObject> album) {
        this.message = message;
        TLRPC.Message owner = message.messageOwner;
        long dialogId = message.getDialogId();
        TLObject peer = dialogId < 0 ? MessagesController.getInstance(currentAccount).getChat(-dialogId)
                : MessagesController.getInstance(currentAccount).getUser(dialogId);
        AvatarDrawable drawable = new AvatarDrawable();
        String name = "";
        int colorId = 0;
        boolean verified = false;
        long emojiStatusDocId = 0;
        if (peer instanceof TLRPC.Chat) {
            TLRPC.Chat chat = (TLRPC.Chat) peer;
            drawable.setInfo(chat);
            name = chat.title;
            colorId = ChatObject.getColorId(chat);
            verified = chat.verified;
            emojiStatusDocId = DialogObject.getEmojiStatusDocumentId(chat.emoji_status);
        } else if (peer instanceof TLRPC.User) {
            TLRPC.User user = (TLRPC.User) peer;
            drawable.setInfo(user);
            name = UserObject.getUserName(user);
            colorId = UserObject.getColorId(user);
            verified = user.verified;
            emojiStatusDocId = DialogObject.getEmojiStatusDocumentId(user.emoji_status);
        }
        nameColor = nameColor(colorId);
        avatar.setForUserOrChat(peer, drawable);
        ArrayList<String> highlighted = message.highlightedWords;
        CharSequence titleText = name;
        if (highlighted != null && !highlighted.isEmpty()) {
            CharSequence highlightedTitle = AndroidUtilities.highlightText(name, highlighted, resourcesProvider);
            if (highlightedTitle != null) titleText = highlightedTitle;
        }
        SpannableStringBuilder titleBuilder = new SpannableStringBuilder(Emoji.replaceEmoji(titleText, title.getPaint().getFontMetricsInt(), false));
        if (verified) {
            if (Theme.dialogs_verifiedDrawable == null || Theme.dialogs_verifiedCheckDrawable == null) {
                Theme.createDialogsResources(getContext());
            }
            if (Theme.dialogs_verifiedDrawable != null && Theme.dialogs_verifiedCheckDrawable != null) {
                Drawable verifiedDrawable = new CombinedDrawable(Theme.dialogs_verifiedDrawable, Theme.dialogs_verifiedCheckDrawable);
                ColoredImageSpan verifiedSpan = new ColoredImageSpan(verifiedDrawable, ColoredImageSpan.ALIGN_CENTER);
                verifiedSpan.setCheckColorDelegate(() -> {});
                int spanStart = titleBuilder.length();
                titleBuilder.append(" \uFFFC");
                titleBuilder.setSpan(verifiedSpan, spanStart + 1, spanStart + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (emojiStatusDocId != 0) {
            AnimatedEmojiSpan statusSpan = new AnimatedEmojiSpan(emojiStatusDocId, 0.9f, title.getPaint().getFontMetricsInt());
            int spanStart = titleBuilder.length();
            titleBuilder.append(" \uFFFC");
            titleBuilder.setSpan(statusSpan, spanStart + 1, spanStart + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        title.setText(titleBuilder);
        date.setText(formatPostDate(owner.date));
        views.setText(owner.views > 0 ? LocaleController.formatShortNumber(owner.views, null) : null);
        views.setVisibility(owner.views > 0 ? VISIBLE : GONE);
        boolean serviceLabel = TextUtils.isEmpty(owner.message) && owner.rich_message == null;

        int labelColorKey = serviceLabel && owner.media != null && !message.isMediaEmpty() ? mediaLabelColorKey(message, album) : -1;
        ArrayList<TLRPC.MessageEntity> entities = message.getEntities();
        if (entities == null) entities = owner.entities;
        SpannableStringBuilder previewText;
        if (!TextUtils.isEmpty(owner.message)) {
            previewText = formatEntitiesText(owner.message.replace('\n', ' '), entities, preview.getPaint(), resourcesProvider);
            for (Object span : previewText.getSpans(0, previewText.length(), Object.class)) {
                if (span instanceof URLSpanMono || span instanceof TypefaceSpan || span instanceof CodeHighlighting.Span || span instanceof CodeHighlighting.ColorSpan || span instanceof QuoteSpan || span instanceof QuoteSpan.QuoteStyleSpan || span instanceof ParagraphStyle) {
                    previewText.removeSpan(span);
                } else if (span instanceof org.telegram.ui.Components.TypefaceSpan || span instanceof StyleSpan && ((StyleSpan) span).getStyle() == Typeface.BOLD) {
                    previewText.removeSpan(span);
                } else if (span instanceof TextStyleSpan && ((TextStyleSpan) span).isBold()) {
                    final int start = previewText.getSpanStart(span), end = previewText.getSpanEnd(span), flags = previewText.getSpanFlags(span);
                    final TextStyleSpan.TextStyleRun run = new TextStyleSpan.TextStyleRun(((TextStyleSpan) span).getTextStyleRun());
                    run.flags &= ~TextStyleSpan.FLAG_STYLE_BOLD;
                    previewText.removeSpan(span);
                    if (run.flags != 0) {
                        previewText.setSpan(new TextStyleSpan(run), start, end, flags);
                    }
                }
            }
            if (!serviceLabel && message.caption != null && !hasAnyPicture(message, album)) {
                previewText.insert(0, Emoji.replaceEmoji(captionEmoji(message), preview.getPaint().getFontMetricsInt(), false));
            }
        } else {
            previewText = buildCompactMediaPreview(owner, message, album, labelColorKey);
        }
        CharSequence previewHighlighted = previewText;
        if (highlighted != null && !highlighted.isEmpty()) {

            int index = previewText.toString().toLowerCase().indexOf(highlighted.get(0));
            if (index > 40) {
                int start = index - 20;
                while (start < index && !Character.isWhitespace(previewText.charAt(start))) start++;
                if (start < index) {
                    previewText.delete(0, start + 1);
                    previewText.insert(0, "…");
                }
            }
            CharSequence result = AndroidUtilities.highlightText(previewText, highlighted, resourcesProvider);
            if (result != null) previewHighlighted = result;
        }
        preview.setText(withLineSpacing(previewHighlighted, preview.getPaint(), (int) (dp(PREVIEW_LINE) - preview.getPaint().getFontSpacing())), TextView.BufferType.SPANNABLE);
        previewAlpha = 1f;
        if (album == null || album.size() <= 1) {
            album = new ArrayList<>(1);
            album.add(message);
        }
        media.clear();
        for (MessageObject item : album) if (hasPicture(item)) media.add(item);

        SpannableStringBuilder bodyBuilder = null;
        if (!TextUtils.isEmpty(owner.message)) {
            bodyBuilder = formatEntitiesText(owner.message, entities, body.getPaint(), resourcesProvider);
        } else if (owner.media instanceof TLRPC.TL_messageMediaPoll) {
            bodyBuilder = buildPollText((TLRPC.TL_messageMediaPoll) owner.media, body.getPaint(), resourcesProvider);
        } else if (owner.media instanceof TLRPC.TL_messageMediaToDo) {
            bodyBuilder = buildTodoText((TLRPC.TL_messageMediaToDo) owner.media, body.getPaint(), resourcesProvider);
        } else if (!serviceLabel || media.isEmpty()) {
            if (!TextUtils.isEmpty(message.messageText)) {
                CharSequence bodyReplaced = Emoji.replaceEmoji(message.messageText, body.getPaint().getFontMetricsInt(), false);
                bodyBuilder = bodyReplaced instanceof SpannableStringBuilder ? (SpannableStringBuilder) bodyReplaced : new SpannableStringBuilder(bodyReplaced);
                if (labelColorKey >= 0) {
                    bodyBuilder.setSpan(new ForegroundColorSpanThemable(labelColorKey, resourcesProvider), 0, bodyBuilder.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (owner.rich_message != null) {
                    styleLinks(bodyBuilder, resourcesProvider);
                }
            }
        }
        bodyBuilder = appendWebPageAndButtons(bodyBuilder, owner, body.getPaint(), resourcesProvider);
        CharSequence bodyText = bodyBuilder;
        hasBody = !TextUtils.isEmpty(bodyText);
        if (hasBody && highlighted != null && !highlighted.isEmpty()) {
            CharSequence result = AndroidUtilities.highlightText(bodyText, highlighted, resourcesProvider);
            if (result != null) bodyText = result;
        }
        body.setText(hasBody ? withLineSpacing(bodyText, body.getPaint(), dp(1)) : null, TextView.BufferType.SPANNABLE);
        body.setAlpha(1f);
        mediaCount = 0;
        for (int i = 0; i < album.size() && mediaCount < thumbnails.length; i++) {
            BackupImageView thumbnail = thumbnails[mediaCount];
            thumbnail.setImageDrawable(null);
            if (setThumbnail(thumbnail, album.get(i))) {
                if (mediaCount < durations.length) durations[mediaCount].setText(videoDuration(album.get(i)));
                mediaCount++;
            }
        }
        hasThumbnail = mediaCount > 0;
        for (int i = 0; i < thumbnails.length; i++) {
            thumbnails[i].setVisibility(i < mediaCount ? VISIBLE : GONE);
            if (i >= mediaCount) thumbnails[i].setImageDrawable(null);
        }
        radiiUniform = mediaCount < 3;
        applyThumbnailRadii(radiiUniform);
        for (int i = 0; i < durations.length; i++) {
            TextView duration = durations[i];
            duration.setVisibility(i < mediaCount && mediaCount <= 2 && !TextUtils.isEmpty(duration.getText()) ? VISIBLE : GONE);
        }
        bindGallery();
        setContentDescription(name + ", " + date.getText() + ", " + preview.getText());
        if (host != null) {
            progress = Math.max(0f, Math.min(1f, host.getExpandProgress(message)));
            moreProgress = Math.max(0f, Math.min(1f, host.getShowMoreProgress(message)));
        }
        requestLayout();
    }


    private static String formatPostDate(int date) {
        long age = System.currentTimeMillis() / 1000 - date;
        if (age >= 60 * 60 && age < 24 * 60 * 60) {
            return LocaleController.formatPluralString("ShortHoursAgo", (int) (age / (60 * 60)));
        }
        return LocaleController.formatShortDate(date);
    }

    private static void styleLinks(SpannableStringBuilder builder, Theme.ResourcesProvider resourcesProvider) {
        if (builder == null || builder.length() == 0) return;
        URLSpan[] urlSpans = builder.getSpans(0, builder.length(), URLSpan.class);
        if (urlSpans == null || urlSpans.length == 0) return;
        TextStyleSpan[] styleSpans = builder.getSpans(0, builder.length(), TextStyleSpan.class);
        for (URLSpan span : urlSpans) {
            if (span instanceof FormattedDateSpan) continue;
            int start = builder.getSpanStart(span);
            int end = builder.getSpanEnd(span);
            if (start < 0 || end <= start) continue;
            boolean insideSpoiler = false;
            if (styleSpans != null) {
                for (TextStyleSpan styleSpan : styleSpans) {
                    if (styleSpan.isSpoiler() && builder.getSpanStart(styleSpan) <= start && builder.getSpanEnd(styleSpan) >= end) {
                        insideSpoiler = true;
                        break;
                    }
                }
            }
            if (insideSpoiler) continue;
            builder.setSpan(new ForegroundColorSpanThemable(Theme.key_chat_messageLinkIn, resourcesProvider), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (span instanceof URLSpanReplacement || span instanceof URLSpanBrowser) {
                builder.setSpan(new UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static SpannableStringBuilder formatEntitiesText(CharSequence rawText, ArrayList<TLRPC.MessageEntity> entities, TextPaint paint, Theme.ResourcesProvider resourcesProvider) {
        if (TextUtils.isEmpty(rawText)) return new SpannableStringBuilder();
        SpannableStringBuilder builder = new SpannableStringBuilder(rawText);
        if (entities != null && !entities.isEmpty()) {
            MessageObject.addEntitiesToText(builder, entities, false, true, false, false);
            MessageObject.addPhoneLinks(builder);
        } else {
            MessageObject.addLinks(false, builder, true, true);
        }
        CharSequence replaced = Emoji.replaceEmoji(builder, paint.getFontMetricsInt(), false);
        if (entities != null && !entities.isEmpty()) {
            replaced = MessageObject.replaceAnimatedEmoji(replaced, entities, paint.getFontMetricsInt());
        }
        SpannableStringBuilder result = replaced instanceof SpannableStringBuilder ? (SpannableStringBuilder) replaced : new SpannableStringBuilder(replaced);
        styleLinks(result, resourcesProvider);
        return result;
    }

    private SpannableStringBuilder buildCompactMediaPreview(TLRPC.Message owner, MessageObject message, ArrayList<MessageObject> album, int labelColorKey) {
        if (owner.media instanceof TLRPC.TL_messageMediaPoll) {
            TLRPC.TL_messageMediaPoll mediaPoll = (TLRPC.TL_messageMediaPoll) owner.media;
            if (mediaPoll.poll != null && mediaPoll.poll.question != null && !TextUtils.isEmpty(mediaPoll.poll.question.text)) {
                SpannableStringBuilder pollPreview = formatEntitiesText(mediaPoll.poll.question.text, mediaPoll.poll.question.entities, preview.getPaint(), resourcesProvider);
                pollPreview.insert(0, Emoji.replaceEmoji("\uD83D\uDCCA ", preview.getPaint().getFontMetricsInt(), false));
                return pollPreview;
            }
        } else if (owner.media instanceof TLRPC.TL_messageMediaToDo) {
            TLRPC.TL_messageMediaToDo mediaToDo = (TLRPC.TL_messageMediaToDo) owner.media;
            if (mediaToDo.todo != null && mediaToDo.todo.title != null && !TextUtils.isEmpty(mediaToDo.todo.title.text)) {
                SpannableStringBuilder todoPreview = formatEntitiesText(mediaToDo.todo.title.text, mediaToDo.todo.title.entities, preview.getPaint(), resourcesProvider);
                todoPreview.insert(0, Emoji.replaceEmoji("\u2611\uFE0F ", preview.getPaint().getFontMetricsInt(), false));
                return todoPreview;
            }
        } else if (owner.rich_message != null && !TextUtils.isEmpty(message.messageText)) {
            SpannableStringBuilder rich = new SpannableStringBuilder(message.messageText);
            for (int i = 0; i < rich.length(); i++) {
                if (rich.charAt(i) == '\n') rich.replace(i, i + 1, " ");
            }
            CharSequence replaced = Emoji.replaceEmoji(rich, preview.getPaint().getFontMetricsInt(), false);
            SpannableStringBuilder out = replaced instanceof SpannableStringBuilder ? (SpannableStringBuilder) replaced : new SpannableStringBuilder(replaced);
            styleLinks(out, resourcesProvider);
            return out;
        } else if (owner.media instanceof TLRPC.TL_messageMediaWebPage) {
            TLRPC.WebPage webPage = ((TLRPC.TL_messageMediaWebPage) owner.media).webpage;
            if (webPage instanceof TLRPC.TL_webPage && !TextUtils.isEmpty(webPage.title)) {
                CharSequence replaced = Emoji.replaceEmoji(webPage.title, preview.getPaint().getFontMetricsInt(), false);
                SpannableStringBuilder wp = replaced instanceof SpannableStringBuilder ? (SpannableStringBuilder) replaced : new SpannableStringBuilder(replaced);
                if (!TextUtils.isEmpty(webPage.url)) {
                    wp.setSpan(new URLSpanReplacement(webPage.url), 0, wp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styleLinks(wp, resourcesProvider);
                }
                return wp;
            }
        }
        CharSequence source = mediaLabel(message, album);
        SpannableStringBuilder fallback = new SpannableStringBuilder(Emoji.replaceEmoji(source == null ? "" : source, preview.getPaint().getFontMetricsInt(), false));
        if (labelColorKey >= 0 && fallback.length() > 0) {
            fallback.setSpan(new ForegroundColorSpanThemable(labelColorKey, resourcesProvider), 0, fallback.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return fallback;
    }

    private static SpannableStringBuilder buildPollText(TLRPC.TL_messageMediaPoll mediaPoll, TextPaint paint, Theme.ResourcesProvider resourcesProvider) {
        if (mediaPoll.poll == null) return null;
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (mediaPoll.poll.question != null && !TextUtils.isEmpty(mediaPoll.poll.question.text)) {
            int qStart = out.length();
            out.append(Emoji.replaceEmoji("\uD83D\uDCCA ", paint.getFontMetricsInt(), false)).append(formatEntitiesText(mediaPoll.poll.question.text, mediaPoll.poll.question.entities, paint, resourcesProvider));
            out.setSpan(new StyleSpan(Typeface.BOLD), qStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int totalVoters = mediaPoll.results != null ? mediaPoll.results.total_voters : 0;
        if (mediaPoll.poll.answers != null) {
            for (int i = 0; i < mediaPoll.poll.answers.size(); i++) {
                TLRPC.PollAnswer answer = mediaPoll.poll.answers.get(i);
                if (answer == null || answer.text == null || TextUtils.isEmpty(answer.text.text)) continue;
                if (out.length() > 0) out.append('\n');
                out.append("\u2022 ").append(formatEntitiesText(answer.text.text, answer.text.entities, paint, resourcesProvider));
                if (mediaPoll.results != null && mediaPoll.results.results != null && totalVoters > 0) {
                    for (int j = 0; j < mediaPoll.results.results.size(); j++) {
                        TLRPC.PollAnswerVoters voter = mediaPoll.results.results.get(j);
                        if (voter != null && Arrays.equals(voter.option, answer.option)) {
                            int pct = Math.round(voter.voters * 100f / totalVoters);
                            out.append(" \u2014 ").append(String.valueOf(pct)).append('%');
                            break;
                        }
                    }
                }
            }
        }
        return out.length() > 0 ? out : null;
    }

    private static SpannableStringBuilder buildTodoText(TLRPC.TL_messageMediaToDo mediaToDo, TextPaint paint, Theme.ResourcesProvider resourcesProvider) {
        if (mediaToDo.todo == null) return null;
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (mediaToDo.todo.title != null && !TextUtils.isEmpty(mediaToDo.todo.title.text)) {
            int tStart = out.length();
            out.append(Emoji.replaceEmoji("\u2611\uFE0F ", paint.getFontMetricsInt(), false)).append(formatEntitiesText(mediaToDo.todo.title.text, mediaToDo.todo.title.entities, paint, resourcesProvider));
            out.setSpan(new StyleSpan(Typeface.BOLD), tStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (mediaToDo.todo.list != null) {
            for (int i = 0; i < mediaToDo.todo.list.size(); i++) {
                TLRPC.TodoItem item = mediaToDo.todo.list.get(i);
                if (item == null || item.title == null || TextUtils.isEmpty(item.title.text)) continue;
                if (out.length() > 0) out.append('\n');
                out.append("\u2610 ").append(formatEntitiesText(item.title.text, item.title.entities, paint, resourcesProvider));
            }
        }
        return out.length() > 0 ? out : null;
    }

    private static String inlineButtonUrl(TL_keyboard.KeyboardInlineButton button) {
        if (button == null || button.type == null) return null;
        if (button.type instanceof TL_keyboard.TL_inlineButtonTypeUrl) {
            return ((TL_keyboard.TL_inlineButtonTypeUrl) button.type).url;
        }
        if (button.type instanceof TL_keyboard.TL_inlineButtonTypeWebView) {
            return ((TL_keyboard.TL_inlineButtonTypeWebView) button.type).url;
        }
        if (button.type instanceof TL_keyboard.TL_inlineButtonTypeUrlAuth) {
            return ((TL_keyboard.TL_inlineButtonTypeUrlAuth) button.type).url;
        }
        return null;
    }

    private static SpannableStringBuilder appendWebPageAndButtons(SpannableStringBuilder out, TLRPC.Message owner, TextPaint paint, Theme.ResourcesProvider resourcesProvider) {
        boolean appendedLinks = false;
        if (owner.media instanceof TLRPC.TL_messageMediaWebPage) {
            TLRPC.WebPage webPage = ((TLRPC.TL_messageMediaWebPage) owner.media).webpage;
            if (webPage instanceof TLRPC.TL_webPage && (!TextUtils.isEmpty(webPage.title) || !TextUtils.isEmpty(webPage.description))) {
                if (out == null) out = new SpannableStringBuilder();
                if (out.length() > 0) out.append("\n\n");
                int quoteStart = out.length();
                if (!TextUtils.isEmpty(webPage.site_name)) {
                    int sStart = out.length();
                    out.append(Emoji.replaceEmoji(webPage.site_name, paint.getFontMetricsInt(), false));
                    out.setSpan(new StyleSpan(Typeface.BOLD), sStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!TextUtils.isEmpty(webPage.title)) {
                    if (out.length() > quoteStart) out.append('\n');
                    int tStart = out.length();
                    out.append(Emoji.replaceEmoji(webPage.title, paint.getFontMetricsInt(), false));
                    out.setSpan(new StyleSpan(Typeface.BOLD), tStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (!TextUtils.isEmpty(webPage.url)) {
                        out.setSpan(new URLSpanReplacement(webPage.url), tStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        appendedLinks = true;
                    }
                }
                if (!TextUtils.isEmpty(webPage.description)) {
                    if (out.length() > quoteStart) out.append('\n');
                    String desc = webPage.description.trim();
                    if (desc.length() > 180) {
                        desc = desc.substring(0, 180).trim() + "\u2026";
                    }
                    out.append(Emoji.replaceEmoji(desc, paint.getFontMetricsInt(), false));
                }
                if (out.length() > quoteStart) {
                    QuoteSpan.putQuote(out, quoteStart, out.length(), false);
                }
            }
        }
        if (owner.reply_markup instanceof TLRPC.TL_replyInlineMarkup) {
            TLRPC.TL_replyInlineMarkup markup = (TLRPC.TL_replyInlineMarkup) owner.reply_markup;
            boolean hasAddedButtons = false;
            if (markup.rows != null) {
                for (int r = 0; r < markup.rows.size(); r++) {
                    TL_keyboard.KeyboardInlineButtonRow row = markup.rows.get(r);
                    if (row == null || row.buttons == null) continue;
                    for (int b = 0; b < row.buttons.size(); b++) {
                        TL_keyboard.KeyboardInlineButton button = row.buttons.get(b);
                        String url = inlineButtonUrl(button);
                        if (button == null || TextUtils.isEmpty(button.text) || TextUtils.isEmpty(url)) continue;
                        if (out == null) out = new SpannableStringBuilder();
                        if (!hasAddedButtons) {
                            if (out.length() > 0) out.append("\n\n");
                            hasAddedButtons = true;
                        } else {
                            out.append("  \u00B7  ");
                        }
                        int bStart = out.length();
                        out.append(Emoji.replaceEmoji(button.text, paint.getFontMetricsInt(), false)).append(" \u2197");
                        out.setSpan(new URLSpanReplacement(url), bStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        appendedLinks = true;
                    }
                }
            }
        }
        if (appendedLinks) {
            styleLinks(out, resourcesProvider);
        }
        return out;
    }

    private int nameColor(int colorId) {
        if (colorId < 7) return Theme.getColor(Theme.keys_avatar_nameInMessage[colorId], resourcesProvider);
        MessagesController.PeerColors colors = MessagesController.getInstance(currentAccount).peerColors;
        MessagesController.PeerColor color = colors != null ? colors.getColor(colorId) : null;
        return color != null ? color.getColor(0, resourcesProvider) : Theme.getColor(Theme.keys_avatar_nameInMessage[0], resourcesProvider);
    }


    private void applyThumbnailRadii(boolean uniform) {
        int r = dp(8);
        if (!uniform) {
            thumbnails[0].getImageReceiver().setRoundRadius(r, 0, 0, r);
            thumbnails[1].getImageReceiver().setRoundRadius(0, r, 0, 0);
            thumbnails[2].getImageReceiver().setRoundRadius(0, 0, r, 0);
        } else {
            for (BackupImageView thumbnail : thumbnails) thumbnail.setRoundRadius(r);
        }
    }

    private void bindGallery() {
        galleryLoaded = false;
        thumbnailsUpgraded = false;
        gallery.scrollTo(0, 0);
        while (galleryImages.size() < media.size()) {
            BackupImageView image = new BackupImageView(getContext());
            image.setRoundRadius(dp(10));

            image.getImageReceiver().setCrossfadeAlpha((byte) 2);
            image.getImageReceiver().setDelegate((receiver, set, thumb, memCache) -> {
                if (set && !thumb && progress >= 1f) post(this::requestLayout);
            });
            image.setTag(galleryImages.size());
            galleryImages.add(image);
            strip.addView(image);
            TextView duration = durationLabel(getContext());
            duration.setTag(galleryDurations.size());
            galleryDurations.add(duration);
            strip.addView(duration);
        }
        for (int i = 0; i < galleryImages.size(); i++) {
            BackupImageView image = galleryImages.get(i);
            TextView duration = galleryDurations.get(i);
            image.setImageDrawable(null);
            boolean visible = i < media.size();
            image.setVisibility(visible ? VISIBLE : GONE);
            String text = visible ? videoDuration(media.get(i)) : null;
            duration.setText(text);
            duration.setVisibility(TextUtils.isEmpty(text) ? GONE : VISIBLE);
        }
    }


    private void loadGallery() {
        if (galleryLoaded || itemW.length != media.size()) return;
        galleryLoaded = true;
        float density = AndroidUtilities.density;
        if (galleryFilters.length != media.size()) galleryFilters = new String[media.size()];
        for (int i = 0; i < media.size(); i++) {
            galleryFilters[i] = (int) (itemW[i] / density) + "_" + (int) (galleryHeight / density);
            MessageObject item = media.get(i);
            if (canAutoplay(item)) {
                setVideo(galleryImages.get(i), item, galleryFilters[i]);
            } else {
                setPicture(galleryImages.get(i), item, AndroidUtilities.getPhotoSize(), false, galleryFilters[i]);
            }
        }
        for (int i = 0; i < mediaCount && i < media.size(); i++) {
            setPicture(thumbnails[i], media.get(i), AndroidUtilities.getPhotoSize(), false, galleryFilters[i], true);
        }
        thumbnailsUpgraded = true;
    }


    private boolean canAutoplay(MessageObject message) {
        return (message.isVideo() && !message.isRoundVideo() && SharedConfig.isAutoplayVideo()
                || message.isGif() && SharedConfig.isAutoplayGifs())
                && !message.isHiddenSensitive() && !message.hasMediaSpoilers() && (
            message.mediaExists || message.attachPathExists || message.canStreamVideo() && DownloadController.getInstance(currentAccount).canDownloadMedia(message)
        );
    }

    private static void setVideo(BackupImageView view, MessageObject message, String filter) {
        TLRPC.Document document = message.getDocument();
        TLRPC.PhotoSize poster = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, AndroidUtilities.getPhotoSize(), false, null, true);
        TLRPC.PhotoSize small = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 40);
        ImageReceiver receiver = view.getImageReceiver();
        receiver.setAllowDecodeSingleFrame(true);
        receiver.setAllowStartAnimation(true);
        receiver.setAutoRepeat(1);
        receiver.setImage(ImageLocation.getForDocument(document), ImageLoader.AUTOPLAY_FILTER,
            ImageLocation.getForDocument(poster, document), filter,
            small != null && small != poster ? ImageLocation.getForDocument(small, document) : null, filter + "_b",
            message.strippedThumb, document.size, null, message, 0);
        receiver.startAnimation();
    }


    public int getGalleryIndexAt(float x, float y) {
        if (progress < 1f || gallery.getVisibility() != VISIBLE || y < gallery.getTop() || y > gallery.getBottom()) return -1;
        float position = x + gallery.getScrollX() - galleryStart();
        for (int i = 0; i < itemX.length; i++) {
            if (position >= itemX[i] && position <= itemX[i] + itemW[i]) return i;
        }
        return -1;
    }

    public boolean isInGallery(float x, float y) {
        return progress > 0f && gallery.getVisibility() == VISIBLE && y >= gallery.getTop() && y <= gallery.getBottom();
    }

    public ArrayList<MessageObject> getMedia() {
        return media;
    }

    public BackupImageView getGalleryImage(int index) {
        return index >= 0 && index < galleryImages.size() ? galleryImages.get(index) : null;
    }

    private int galleryStart() {
        return LocaleController.isRTL ? dp(14) : dp(EXPANDED_COLUMN);
    }

    private int galleryEnd() {
        return LocaleController.isRTL ? dp(EXPANDED_COLUMN) : dp(14);
    }


    private void measureGallery(int columnWidth) {
        int count = media.size();
        if (itemX.length != count) {
            itemX = new int[count];
            itemW = new int[count];
        }
        if (count == 0) {
            galleryHeight = 0;
            return;
        }
        if (count == 1) {
            float aspect = aspectRatio(media.get(0));
            float height = Math.min(columnWidth / aspect, Math.min(dp(420), columnWidth * 1.25f));
            itemW[0] = (int) Math.min(columnWidth, height * aspect);
            galleryHeight = (int) Math.max(height, dp(120));
            return;
        }
        galleryHeight = (int) Math.min(dp(220), columnWidth * .75f);
        int x = 0;
        for (int i = 0; i < count; i++) {
            float aspect = aspectRatio(media.get(i));
            itemX[i] = x;
            itemW[i] = (int) Math.min(columnWidth, Math.max(galleryHeight * .5f, Math.min(galleryHeight * 1.6f, galleryHeight * aspect)));
            x += itemW[i] + dp(4);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        float p = progress;
        int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);


        int available = width - (hasThumbnail ? dp(40) + mediaWidth() : dp(25));
        int dateWidth = (int) Math.ceil(date.getPaint().measureText(date.getText().toString()));
        preview.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(PREVIEW_LINE * 3), MeasureSpec.AT_MOST));
        previewLines = Math.max(1, Math.min(3, preview.getLineCount()));
        preview.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(PREVIEW_LINE * previewLines), MeasureSpec.EXACTLY));
        int half = (dp(72) - dp(2)) / 2;

        compactHeight = Math.max(dp(42 + PREVIEW_LINE * previewLines), hasThumbnail ? dp(94) : 0);


        int column = width - dp(EXPANDED_COLUMN + 14);
        body.measure(MeasureSpec.makeMeasureSpec(column, MeasureSpec.EXACTLY), unspecified);
        bodyFullHeight = hasBody ? body.getMeasuredHeight() : 0;
        Layout layout = body.getLayout();
        bodyCutHeight = layout != null && layout.getLineCount() > MAX_LINES ? layout.getLineBottom(MAX_LINES - 1) : bodyFullHeight;
        boolean cut = bodyCutHeight < bodyFullHeight;
        int bodyVisible = Math.round(lerp(bodyCutHeight, bodyFullHeight, moreProgress));
        bodyClip.measure(MeasureSpec.makeMeasureSpec(column, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bodyVisible, MeasureSpec.EXACTLY));
        more.measure(unspecified, MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY));
        int moreHeight = cut ? Math.round(dp(24) * (1f - moreProgress)) : 0;
        measureGallery(column);
        gallery.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(galleryHeight, MeasureSpec.EXACTLY));
        int contentBottom = dp(EXPANDED_BODY_TOP) + (hasBody ? bodyVisible + moreHeight : 0);
        if (galleryHeight > 0) contentBottom = galleryTop(bodyVisible + moreHeight) + galleryHeight;
        expandedHeight = Math.max(dp(60), contentBottom + dp(12));

        views.measure(unspecified, MeasureSpec.makeMeasureSpec(dp(18), MeasureSpec.EXACTLY));
        date.measure(unspecified, MeasureSpec.makeMeasureSpec(dp(18), MeasureSpec.EXACTLY));
        int viewsWidth = views.getVisibility() == GONE ? 0 : views.getMeasuredWidth() + dp(10);
        float scale = titleScale();
        int compactTitle = available - dp(28) - dateWidth;
        int expandedTitle = column - dateWidth - viewsWidth - dp(8);
        int titleMax = Math.max(0, (int) (lerp(compactTitle, expandedTitle, p) / scale));
        title.measure(MeasureSpec.makeMeasureSpec(titleMax, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY));

        int avatarSize = Math.round(lerp(dp(16), dp(36), p));
        avatar.measure(MeasureSpec.makeMeasureSpec(avatarSize, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(avatarSize, MeasureSpec.EXACTLY));
        for (int i = 0; i < thumbnails.length; i++) {
            int w = mediaCount >= 3 ? half : mediaCount == 2 ? dp(PAIR_WIDTH) : dp(72), h = mediaCount >= 3 && i > 0 ? half : dp(72);
            if (i < mediaCount && i < itemW.length && p > 0) {
                w = Math.round(lerp(w, itemW[i], p));
                h = Math.round(lerp(h, galleryHeight, p));
            }
            thumbnails[i].measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
        for (TextView duration : durations) {
            duration.measure(MeasureSpec.makeMeasureSpec(mediaCount == 2 ? dp(PAIR_WIDTH - 8) : dp(64), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(16), MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, Math.round(lerp(compactHeight, expandedHeight, p)));
    }

    private int galleryTop(int textHeight) {
        return hasBody ? dp(EXPANDED_BODY_TOP) + textHeight + dp(8) : dp(EXPANDED_BODY_TOP + 4);
    }

    private float titleScale() {
        return lerp(13f / 15f, 1f, progress);
    }


    private void place(View view, float x, float y, float scale) {
        int w = view.getMeasuredWidth(), h = view.getMeasuredHeight();
        view.setPivotX(LocaleController.isRTL ? w : 0);
        view.setPivotY(0);
        view.setScaleX(scale);
        view.setScaleY(scale);
        int left = Math.round(LocaleController.isRTL ? getMeasuredWidth() - x - w : x), top = Math.round(y);
        view.layout(left, top, left + w, top + h);
    }

    private static float range(float value, float from, float to) {
        return Math.max(0f, Math.min(1f, (value - from) / (to - from)));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = getMeasuredWidth();
        float p = progress;
        boolean rtl = LocaleController.isRTL;

        float avatarSize = avatar.getMeasuredWidth();
        avatar.setRoundRadius((int) (avatarSize / 2));
        place(avatar, dp(14), lerp(dp(10), dp(12), p), 1f);

        float scale = titleScale();
        float titleWidth = title.getMeasuredWidth() * scale;
        title.setTextColor(ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider), nameColor, p));
        place(title, lerp(dp(36), dp(EXPANDED_COLUMN), p), lerp(dp(18), dp(22), p) - title.getMeasuredHeight() * scale / 2f, scale);
        float dateX = lerp(dp(36) + titleWidth + dp(6), width - dp(14) - date.getMeasuredWidth(), p);
        place(date, dateX, lerp(dp(18), dp(22), p) - date.getMeasuredHeight() / 2f, 1f);

        float dateY = lerp(dp(18), dp(22), p) - date.getMeasuredHeight() / 2f;
        float viewsScale = lerp(.7f, 1f, p);
        place(views, dateX - dp(10) - views.getMeasuredWidth(), dateY + (date.getMeasuredHeight() - views.getMeasuredHeight()) / 2f, 1f);
        views.setPivotX(LocaleController.isRTL ? 0 : views.getMeasuredWidth());
        views.setPivotY(views.getMeasuredHeight() / 2f);
        views.setScaleX(viewsScale);
        views.setScaleY(viewsScale);
        views.setAlpha(p);


        float textX = lerp(dp(14), dp(EXPANDED_COLUMN), p), textY = lerp(dp(31), dp(EXPANDED_BODY_TOP), p);
        float previewLeaving = range(p, 0f, .6f), bodyAlpha = range(p, .3f, 1f);
        place(preview, textX, textY, lerp(1f, 16f / 15f, p));
        preview.setVisibility(previewLeaving < 1f ? VISIBLE : INVISIBLE);
        preview.setAlpha(previewAlpha * (1f - previewLeaving));
        setBlur(preview, previewLeaving);
        float bodyScale = lerp(14f / 16f, 1f, p);
        place(bodyClip, textX, textY, bodyScale);
        body.layout(0, 0, body.getMeasuredWidth(), body.getMeasuredHeight());
        bodyClip.setAlpha(bodyAlpha);
        bodyClip.setVisibility(hasBody && bodyAlpha > 0 ? VISIBLE : INVISIBLE);
        setBlur(bodyClip, 1f - bodyAlpha);
        boolean cut = bodyCutHeight < bodyFullHeight;
        place(more, textX, textY + (bodyClip.getMeasuredHeight() + dp(4)) * bodyScale, 1f);
        float moreAlpha = cut ? bodyAlpha * (1f - moreProgress) : 0f;
        more.setAlpha(moreAlpha);
        more.setVisibility(moreAlpha > 0 ? VISIBLE : INVISIBLE);

        int moreHeight = cut ? Math.round(dp(24) * (1f - moreProgress)) : 0;
        int galleryTop = galleryTop(bodyClip.getMeasuredHeight() + moreHeight);
        gallery.layout(0, galleryTop, width, galleryTop + gallery.getMeasuredHeight());
        boolean galleryVisible = p > 0 && !media.isEmpty();
        gallery.setVisibility(galleryVisible ? VISIBLE : INVISIBLE);

        if (galleryVisible) loadGallery();
        for (int i = 0; i < galleryImages.size(); i++) {

            galleryImages.get(i).setAlpha(i < mediaCount ? (isLanded(i) ? 1f : 0f) : p);
            galleryDurations.get(i).setAlpha(i < mediaCount ? range(p, .6f, 1f) : p);
        }


        boolean uniform = p > 0 || mediaCount < 3;
        if (uniform != radiiUniform) applyThumbnailRadii(radiiUniform = uniform);
        if (p > 0) for (int i = 0; i < mediaCount; i++) thumbnails[i].setRoundRadius(Math.round(lerp(dp(8), dp(10), p)));
        int imageLeft = rtl ? dp(11) : width - dp(11) - mediaWidth();
        int top = dp(10), size = dp(72), halfSize = (dp(72) - dp(2)) / 2;
        for (int i = 0; i < mediaCount; i++) {
            float x, y = top;
            if (mediaCount >= 3) {
                x = i == 0 ? imageLeft : imageLeft + size - halfSize;
                if (i == 2) y = top + size - halfSize;
            } else {
                x = imageLeft + i * dp(PAIR_WIDTH + 4);
            }
            if (p > 0 && i < itemX.length) {
                float galleryX = galleryStart() + itemX[i] - gallery.getScrollX();
                x = lerp(x, galleryX, p);
                y = lerp(y, galleryTop, p);
            }
            BackupImageView thumbnail = thumbnails[i];
            int left = Math.round(x), tt = Math.round(y);
            thumbnail.layout(left, tt, left + thumbnail.getMeasuredWidth(), tt + thumbnail.getMeasuredHeight());
            thumbnail.setAlpha(isLanded(i) ? 0f : 1f);
        }
        for (int i = 0; i < durations.length; i++) {
            TextView duration = durations[i];
            BackupImageView thumbnail = thumbnails[i];
            int right = thumbnail.getRight() - dp(4), bottom = thumbnail.getBottom() - dp(4);
            duration.layout(right - duration.getMeasuredWidth(), bottom - dp(16), right, bottom);
            duration.setAlpha(1f - range(p, 0f, .4f));
        }
    }


    private boolean hasLoadingStandIn() {
        if (progress < 1f) return false;
        for (int i = 0; i < mediaCount; i++) if (!isLanded(i)) return true;
        return false;
    }

    private boolean isLanded(int index) {
        return progress >= 1f && index < galleryImages.size() && galleryImages.get(index).getImageReceiver().hasImageLoaded();
    }

    private static void setBlur(View view, float amount) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        float radius = dp(10) * amount;
        view.setRenderEffect(radius < 1 ? null : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        float offset = swipeOffset;
        if (offset == 0) {
            super.dispatchDraw(canvas);
            drawDivider(canvas);
            return;
        }
        boolean rtl = LocaleController.isRTL;
        int width = getWidth(), height = getHeight();
        float revealLeft = rtl ? width - offset : 0, revealRight = rtl ? width : offset;
        swipePaint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));
        canvas.drawRect(revealLeft, 0, revealRight, height, swipePaint);
        if (swipeIcon == null || swipeIconExpands != swipeExpands) {
            swipeIconExpands = swipeExpands;
            swipeIcon = ContextCompat.getDrawable(getContext(), swipeExpands ? R.drawable.news_expanded : R.drawable.news_compact).mutate();
            swipeIcon.setColorFilter(new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_IN));
        }
        String label = LocaleController.getString(swipeExpands ? R.string.NewsExpandPost : R.string.NewsCollapsePost);
        float reached = Math.min(1f, offset / dp(SWIPE_THRESHOLD));
        float cx = rtl ? width - dp(SWIPE_THRESHOLD) / 2f : dp(SWIPE_THRESHOLD) / 2f, cy = height / 2f;
        canvas.save();
        canvas.clipRect(revealLeft, 0, revealRight, height);
        float iconScale = lerp(.6f, 1f, reached) * (reached >= 1f ? 1.1f : 1f);
        int iconSize = dp(24);
        canvas.save();
        canvas.scale(iconScale, iconScale, cx, cy - dp(8));
        swipeIcon.setBounds((int) (cx - iconSize / 2f), (int) (cy - dp(8) - iconSize / 2f), (int) (cx + iconSize / 2f), (int) (cy - dp(8) + iconSize / 2f));
        swipeIcon.setAlpha((int) (255 * reached));
        swipeIcon.draw(canvas);
        canvas.restore();
        swipeTextPaint.setAlpha((int) (255 * reached));
        canvas.drawText(label, cx - swipeTextPaint.measureText(label) / 2f, cy + dp(18), swipeTextPaint);
        canvas.restore();
        canvas.save();
        canvas.translate(rtl ? -offset : offset, 0);
        swipePaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
        canvas.drawRect(0, 0, width, height, swipePaint);
        super.dispatchDraw(canvas);
        drawDivider(canvas);
        canvas.restore();
    }

    private boolean drawingScrim, scrimHidden;


    @Override
    public void setScrimHidden(boolean hidden) {
        if (scrimHidden == hidden) return;
        scrimHidden = hidden;
        if (getParent() instanceof View) ((View) getParent()).invalidate();
    }

    public boolean isScrimHidden() {
        return scrimHidden;
    }


    @Override
    public void drawScrim(Canvas canvas, float progress) {
        drawingScrim = true;
        draw(canvas);
        drawingScrim = false;
    }

    @Override
    public void getBounds(android.graphics.RectF bounds) {
        bounds.set(0, 0, getWidth(), getHeight());
    }

    private void drawDivider(Canvas canvas) {
        if (!needDivider || drawingScrim) return;
        float start = lerp(dp(14), dp(EXPANDED_COLUMN), progress);
        if (LocaleController.isRTL) canvas.drawLine(0, getHeight() - 1, getWidth() - start, getHeight() - 1, Theme.dividerPaint);
        else canvas.drawLine(start, getHeight() - 1, getWidth(), getHeight() - 1, Theme.dividerPaint);
    }

    public static class Factory extends UItem.UItemFactory<FeedItemCell> {
        static { setup(new Factory()); }
        @Override
        public FeedItemCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
            return new FeedItemCell(context, currentAccount, resourcesProvider);
        }
        @Override
        public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
            FeedItemCell cell = (FeedItemCell) view;
            cell.needDivider = divider;
            cell.setHost(listView instanceof Host ? (Host) listView : null);
            cell.setSwipe(0, false);
            cell.setScrimHidden(false);
            cell.setMessage((MessageObject) item.object, (ArrayList<MessageObject>) item.object2);
            cell.invalidate();
        }
        public static UItem of(MessageObject message) {
            return of(message, null);
        }
        public static UItem of(MessageObject message, ArrayList<MessageObject> album) {
            UItem item = UItem.ofFactory(Factory.class);
            item.object = message;
            item.object2 = album == null ? null : new ArrayList<>(album);
            item.id = message.getId();
            item.longValue = message.getDialogId();
            return item;
        }
        @Override
        public boolean equals(UItem a, UItem b) { return a.id == b.id && a.longValue == b.longValue; }
        @Override
        public boolean contentsEquals(UItem a, UItem b) { return a.object == b.object && java.util.Objects.equals(a.object2, b.object2) && a.hideDivider == b.hideDivider; }
    }
}
