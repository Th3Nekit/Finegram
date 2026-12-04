package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.os.Build;
import android.os.SystemClock;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FeedReports;
import org.telegram.messenger.FeedTelemetry;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;

import org.telegram.messenger.Utilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_feed;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.SimpleActionBarMenu;
import org.telegram.ui.ActionBar.SimpleActionBarMenuItem;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.blur3.utils.Blur3Utils;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.FeedCategoriesCell;
import org.telegram.ui.Cells.FeedItemCell;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.FormattedDateSpan;
import org.telegram.ui.Components.URLSpanUserMention;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;
import org.telegram.ui.Components.FilterTabsView;
import org.telegram.ui.Components.FlickerLoadingView;
import org.telegram.ui.Components.FragmentSearchField;
import org.telegram.ui.Components.FeedRefreshLayout;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.RecyclerAnimationScrollHelper;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.inset.WindowAnimatedInsetsProvider;
import org.telegram.ui.Components.ViewPagerFixed;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.th3nekit.finegram.news.FGNewsManager;

public class NewsActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate, NotificationCenter.NotificationCenterDelegate, WindowAnimatedInsetsProvider.Listener {

    public NewsActivity() {
        super();
    }

    public NewsActivity(Bundle args) {
        super(args);
    }

    private boolean isStandalone() {
        return arguments != null && arguments.getBoolean("standalone", false);
    }

    private int mainTabsOffsetDp() {
        return isStandalone() ? 0 : DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS;
    }

    private boolean useOfficialFeed(FeedState state) {
        return !state.localMode && getMessagesController().isOfficialNewsFeedAllowed();
    }

    private GlassSourceColor saveInterestsBlurSource;

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        try {
            if (saveInterestsBlurSource != null) {
                saveInterestsBlurSource.setColor(getThemedColor(Theme.key_windowBackgroundWhite));
            }
            if (searchField != null) searchField.updateColors();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
    private static final int PAGE_SIZE = 30;
    private static final int RETRY = -1;
    private static final int RETRY_CATEGORIES = -2;
    private static final int ADDED = 1, SEARCH = 2;
    private static final int MODE_TOGGLE = 1;
    private static final String EXPANDED_KEY = "news_expanded";
    private static final float MORPH_STIFFNESS = 460f;
    private final FeedState[] feeds = {new FeedState(), new FeedState(), new FeedState()};
    private final ArrayList<TL_feed.InterestCategory> categories = new ArrayList<>();
    private final HashSet<Integer> selectedCategories = new HashSet<>();
    private final HashSet<Integer> savedCategories = new HashSet<>();
    private boolean savingCategories, destroyed, categoriesLoading, categoriesError, categoriesSaved;
    private ViewPagerFixed pager;
    private FilterTabsView tabs;

    private FragmentSearchField searchField;
    private float searchFieldOpen;
    private ValueAnimator searchFieldAnimator;
    private int navigationBarHeight;
    private ProfileActivity.Button2 saveInterestsPill;
    private ButtonWithCounterView saveInterestsButton;
    private Boolean saveInterestsPillVisible;
    private View headerFade;
    private ActionBarMenuItem modeToggle;
    private boolean searching, searchResultsVisible;
    private int imeHeight, targetImeHeight;
    private String searchQuery = "";
    private Runnable searchRunnable;
    private SimpleActionBarMenu headerMenu;
    private boolean expandedMode = MessagesController.getGlobalMainSettings().getBoolean(EXPANDED_KEY, false);

    private final MorphValue mode = new MorphValue(expandedMode ? 1f : 0f, expandedMode ? 1f : 0f);

    private final HashMap<String, MorphValue> rowModes = new HashMap<>();

    private final HashMap<String, MorphValue> showMore = new HashMap<>();

    private final Anchor[] anchors = new Anchor[3];

    private final FeedReports.Reads[] reads = new FeedReports.Reads[3];
    private final Runnable telemetryTick = this::telemetryTick;
    private final FeedTelemetry.Timed timed = FeedReports.timed(currentAccount);
    private String timedLink;
    private boolean wasSelected;

    private static class FeedState {
        final ArrayList<Object> items = new ArrayList<>();
        final HashSet<String> messageKeys = new HashSet<>();

        final IdentityHashMap<MessageObject, ArrayList<MessageObject>> albums = new IdentityHashMap<>();


        final HashMap<String, FeedTelemetry.Attribution> recs = new HashMap<>();
        final HashMap<String, Integer> postIds = new HashMap<>();
        UniversalRecyclerView list;
        RecyclerAnimationScrollHelper scrollHelper;
        FeedRefreshLayout refreshLayout;
        View emptyView;
        int caughtUpMessage = Utilities.random.nextInt(3);
        boolean loading, loaded, endReached, error, refreshPending, refreshing, retryRefresh;
        TL_feed.FeedPosition offset, readPosition;
        Runnable readRunnable;
        boolean localMode;
        boolean waitingDialogsReload;
        int localRequestGen;
        int localOffsetRate;
        int localOffsetId;
        TLRPC.InputPeer localOffsetPeer;
        final ArrayList<Long> localChannels = new ArrayList<>();
        final HashMap<Long, Integer> localChannelOffsets = new HashMap<>();
        final HashSet<Long> localExhaustedChannels = new HashSet<>();
        int localChannelCursor;
    }

    @Override public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        getNotificationCenter().addWeakObserver(this, NotificationCenter.channelNewsUpdated);
        getNotificationCenter().addWeakObserver(this, NotificationCenter.didReceiveNewMessages);
        getNotificationCenter().addWeakObserver(this, NotificationCenter.dialogsNeedReload);
        for (int i = 0; i < reads.length; i++) reads[i] = new FeedReports.Reads(currentAccount, surface(i));
        if (getMessagesController().isOfficialNewsFeedAllowed()) {
            AndroidUtilities.runOnUIThread(telemetryTick, 100);
            FeedReports.resume(currentAccount);
        }
        return true;
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.channelNewsUpdated) {
            loadFeed(1, true);
        } else if (id == NotificationCenter.dialogsNeedReload) {
            if (feeds[1].waitingDialogsReload) {
                feeds[1].waitingDialogsReload = false;
                loadFeed(1, true);
            }
        } else if (id == NotificationCenter.didReceiveNewMessages) {
            long dialogId = (Long) args[0];
            if ((Boolean) args[2] || (Integer) args[3] != 0 || dialogId >= 0) return;

            TLRPC.Chat chat = getMessagesController().getChat(-dialogId);
            if (!ChatObject.isChannelAndNotMegaGroup(chat) || ChatObject.isNotInChat(chat)) return;
            FeedState state = feeds[1];

            if (!state.loaded || state.loading && state.refreshing) return;
            ArrayList<MessageObject> messages = (ArrayList<MessageObject>) args[1];

            boolean atTop = state.list != null && !state.list.canScrollVertically(-1);
            int added = 0;

            for (MessageObject messageObject : messages) {
                TLRPC.Message message = messageObject.messageOwner;
                if (message == null || message.id <= 0 || message instanceof TLRPC.TL_messageService) continue;
                if (addMessage(state, message, 0)) added++;
            }
            if (added > 0) {
                update(state);
                if (atTop) state.list.scrollToPosition(0);
            }
        }
    }

    @Override
    public View createView(Context context) {

        searching = searchResultsVisible = false;
        searchQuery = "";

        if (isStandalone()) {
            simpleActionBar.setBackButtonDrawable(new BackDrawable(false));
        }
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1 && isStandalone()) finishFragment();
                else if (id == MODE_TOGGLE) setExpandedMode(!expandedMode);
            }
        });
        SimpleActionBarMenu menu = simpleActionBar.createMenu();
        headerMenu = menu;

        modeToggle = menu.addItem(MODE_TOGGLE, expandedMode ? R.drawable.news_compact : R.drawable.news_expanded);
        updateModeToggle(false);
        FrameLayout root = new FrameLayout(context) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                updateListPaddings();
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }

            @Override public boolean dispatchTouchEvent(MotionEvent ev) {
                for (FeedReports.Reads r : reads) r.tracker.userActivity();
                timed.touch(ev.getDownTime());
                return super.dispatchTouchEvent(ev);
            }
            @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
                if (ev.getActionMasked() == MotionEvent.ACTION_SCROLL) for (FeedReports.Reads r : reads) r.tracker.userActivity();
                return super.dispatchGenericMotionEvent(ev);
            }
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                for (FeedReports.Reads r : reads) r.tracker.userActivity();
                return super.dispatchKeyEvent(event);
            }
        };
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets system = AndroidUtilities.getDefaultWindowInsets(insets, false);
            navigationBarHeight = system.bottom;
            targetImeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            view.setPadding(system.left, view.getPaddingTop(), system.right, 0);
            updateInterestsButton(false);

            view.post(() -> {
                WindowAnimatedInsetsProvider provider = LaunchActivity.instance != null ? LaunchActivity.instance.getRootAnimatedInsetsListener() : null;
                if (provider == null || !provider.hasActiveAnimations()) setImeHeight(targetImeHeight);
            });
            return WindowInsetsCompat.CONSUMED;
        });
        ThemeBind.backgroundColor(root, Theme.key_windowBackgroundWhite, getResourceProvider());
        fragmentView = root;
        if (LaunchActivity.instance != null) {
            LaunchActivity.instance.getRootAnimatedInsetsListener().subscribeToWindowInsetsAnimation(this);
        }
        pager = new ViewPagerFixed(context) {
            @Override public void onTabAnimationUpdate(boolean manual) {
                super.onTabAnimationUpdate(manual);
                syncTabs();
                updateSearchField();
            }
            @Override public void onStartTracking() {
                super.onStartTracking();
                closeEmptySearch();
            }

            @Override protected boolean canScrollForward(MotionEvent e) {
                return !isRowSwipeCandidate(true) && super.canScrollForward(e);
            }
            @Override protected boolean canScrollBackward(MotionEvent e) {
                return !isRowSwipeCandidate(false) && super.canScrollBackward(e);
            }
        };
        pager.setAllowDisallowInterceptTouch(false);
        pager.setAdapter(new ViewPagerFixed.Adapter() {
            @Override public int getItemCount() { return 2; }
            @Override public int getItemViewType(int position) { return position; }
            @Override public View createView(int viewType) {
                FeedState state = feeds[viewType];
                state.list = createFeedList(context, viewType);
                state.scrollHelper = null;
                state.refreshLayout = new FeedRefreshLayout(context, state.list, resourceProvider, () -> {
                    loadFeed(viewType, true);
                    if (viewType == 0) loadCategories();
                });

                state.refreshLayout.setIndicatorGlass(getBaseSimpleGlass().factory, BlurredBackgroundProviderImpl.topPanelTabs(resourceProvider));
                return state.refreshLayout;
            }
            @Override public void bindView(View view, int position, int viewType) {
                feeds[position].list.adapter.update(false);
                if (!feeds[position].loaded) loadFeed(position, false);
            }
        });
        root.addView(pager, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        feeds[SEARCH].list = createFeedList(context, SEARCH);
        feeds[SEARCH].list.setAlpha(0f);
        feeds[SEARCH].list.setVisibility(View.GONE);
        root.addView(feeds[SEARCH].list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        getBaseSimpleGlass().setViews(root, pager, simpleActionBar, resourceProvider);

        simpleActionBar.setButtonsGlassColorProvider(BlurredBackgroundProviderImpl.topPanel(resourceProvider));
        getBaseSimpleGlass().setCapture((canvas, position) -> {
            for (FeedState state : feeds) {
                UniversalRecyclerView list = state.list;
                if (list == null || !list.isAttachedToWindow() || list.getVisibility() != View.VISIBLE || list.getAlpha() <= 0f) continue;
                Blur3Utils.captureRelativeParent(list, canvas, position, list, root);
            }
        });
        getBaseSimpleGlass().setClipView(null);

        headerFade = new HeaderFade(context) {
            private final Paint fadePaint = new Paint();
            private int fadeColor, fadeHeight;
            @Override protected void onDraw(Canvas canvas) {
                int color = getThemedColor(Theme.key_windowBackgroundWhite);
                if (fadePaint.getShader() == null || fadeColor != color || fadeHeight != getHeight()) {
                    fadeColor = color;
                    fadeHeight = getHeight();
                    int alpha = Color.alpha(color);
                    fadePaint.setShader(new LinearGradient(0, Math.max(0, getHeight() - dp(60)), 0, getHeight(), new int[] {
                        ColorUtils.setAlphaComponent(color, 0xE8 * alpha / 285),
                        ColorUtils.setAlphaComponent(color, 0xB0 * alpha / 285),
                        ColorUtils.setAlphaComponent(color, 0x60 * alpha / 285),
                        ColorUtils.setAlphaComponent(color, 0),
                    }, null, Shader.TileMode.CLAMP));
                }
                canvas.drawRect(0, 0, getWidth(), getHeight(), fadePaint);
            }
        };
        headerFade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(headerFade, root.indexOfChild(simpleActionBar), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP));
        searchField = createSearchField(context);

        root.addView(searchField, root.indexOfChild(headerFade), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, DialogsActivity.SEARCH_FIELD_HEIGHT, Gravity.TOP, 7, 0, 7, 0));
        simpleActionBar.setBackground(null);
        tabs = createTabs(context);
        simpleActionBar.addView(tabs, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        GlassSourceColor source = saveInterestsBlurSource = new GlassSourceColor();
        source.setColor(getThemedColor(Theme.key_windowBackgroundWhite));
        BlurredBackgroundDrawableViewFactory factory = new BlurredBackgroundDrawableViewFactory(source);
        saveInterestsPill = new ProfileActivity.Button2(context);
        BlurredBackgroundDrawable background = factory.create(saveInterestsPill,
                new BlurredBackgroundColorProviderThemed(resourceProvider, Theme.key_windowBackgroundWhite));
        background.setPadding(dp(8));
        background.setRadius(dp(22));
        saveInterestsPill.setBackground(background);
        ScaleStateListAnimator.apply(saveInterestsPill, .02f, 1.2f);
        saveInterestsButton = new ButtonWithCounterView(context, resourceProvider);
        saveInterestsButton.setUseWrapContent(true);
        saveInterestsButton.setPadding(dp(16), 0, dp(16), 0);
        saveInterestsButton.setRoundRadius(19);
        saveInterestsButton.setText(getString(R.string.NewsSaveInterests), false);
        saveInterestsButton.setShowZero(true);
        saveInterestsButton.setStateListAnimator(null);
        saveInterestsPill.addView(saveInterestsButton, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));
        saveInterestsPill.setOnClickListener(v -> saveCategories());
        root.addView(saveInterestsPill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 60, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        updateInterestsButton(false);
        loadCategories();
        Bulletin.addDelegate(this, new Bulletin.Delegate() {
            @Override public int getBottomOffset(int tag) {
                return navigationBarHeight + dp(mainTabsOffsetDp() + (isInterestsButtonVisible() ? 60 : 0));
            }
        });
        return root;
    }

    private UniversalRecyclerView createFeedList(Context context, int page) {
        FeedState state = feeds[page];
        FeedList list = new FeedList(context, page, (items, adapter) -> {
            if (page == SEARCH && TextUtils.isEmpty(searchQuery)) return;
            for (Object object : state.items) {
                if (object instanceof MessageObject) {
                    MessageObject message = (MessageObject) object;
                    items.add(FeedItemCell.Factory.of(message, state.albums.get(message)));
                }
                else {
                    if (!categories.isEmpty()) items.add(FeedCategoriesCell.Factory.of(categories, selectedCategories, this::toggleCategory));
                    else if (categoriesError) items.add(UItem.asButton(RETRY_CATEGORIES, getString(R.string.Retry)));
                }
            }

            if ((page == SEARCH || !state.refreshing) && (state.loading || !state.loaded)) {
                for (int i = 0; i < (state.items.isEmpty() ? 3 : 1); i++) items.add(UItem.asFlicker(-10 - i, FlickerLoadingView.FEED_ITEM));
            } else if (state.error) {
                if (state.emptyView == null) state.emptyView = page == SEARCH ? createEmptySearchView(context) : createEmptyFeedView(context, state.caughtUpMessage);
                items.add(UItem.asFullscreenCustom(state.emptyView, 0, true));
            } else if (!state.loading && state.loaded && (items.isEmpty() || state.endReached && page != SEARCH)) {
                if (state.emptyView == null) state.emptyView = page == SEARCH ? createEmptySearchView(context) : createEmptyFeedView(context, state.caughtUpMessage);
                if (items.isEmpty()) {
                    items.add(UItem.asFullscreenCustom(state.emptyView, 0, true));
                } else {
                    items.get(items.size() - 1).hideDivider = true;
                    items.add(UItem.asCustom(state.emptyView, LayoutHelper.WRAP_CONTENT));
                }
            }
            if (!items.isEmpty()) {
                items.get(items.size() - 1).hideDivider = true;
            }
        }, (item, view, position, x, y) -> {
            if (item.object instanceof MessageObject) {
                MessageObject message = (MessageObject) item.object;
                FeedItemCell cell = view instanceof FeedItemCell ? (FeedItemCell) view : null;
                int galleryIndex = cell != null ? cell.getGalleryIndexAt(x, y) : -1;

                if (galleryIndex >= 0) openGallery(page, cell, galleryIndex);
                else if (cell != null && cell.isCut()) revealMore(page, message);
                else openMessage(page, message);
            }
            else if (item.id == RETRY) loadFeed(page, state.retryRefresh);
            else if (item.id == RETRY_CATEGORIES) loadCategories();
        }, (item, view, position, x, y) -> {
            if (!(item.object instanceof MessageObject) || !(view instanceof FeedItemCell)) return false;
            showPostMenu(page, (FeedItemCell) view, (MessageObject) item.object, (ArrayList<MessageObject>) item.object2);
            return true;
        });
        list.setClipToPadding(false);
        list.setPadding(0, getHeaderHeight(), 0, getListBottomPadding(page));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState != RecyclerView.SCROLL_STATE_DRAGGING) return;

                anchors[page] = null;
                if (page != SEARCH) closeEmptySearch();
                else if (getParentActivity() != null) AndroidUtilities.hideKeyboard(getParentActivity().getCurrentFocus());
            }
            @Override public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (page != SEARCH) updateSearchField();
                if (dy >= 0 && list.layoutManager.findLastVisibleItemPosition() >= list.adapter.getItemCount() - 5 && !state.error) loadFeed(page, false);
                if (page == 1) markVisibleRead(state);
                updateReads(page);
            }
        });
        return list;
    }

    private View createEmptySearchView(Context context) {
        RLottieImageView sticker = new RLottieImageView(context);
        sticker.setAnimation(R.raw.utyan_empty, 130, 130);
        sticker.playAnimation();

        TextView title = new TextView(context);
        title.setText(getString(R.string.SearchEmptyViewTitle2));
        title.setTextSize(20);
        title.setTypeface(AndroidUtilities.bold());
        ThemeBind.textColor(title, Theme.key_windowBackgroundWhiteBlackText, getResourceProvider());
        title.setGravity(Gravity.CENTER);

        TextView subtitle = new TextView(context);
        subtitle.setText(getString(R.string.SearchEmptyViewFilteredSubtitle2));
        subtitle.setTextSize(14);
        ThemeBind.textColor(subtitle, Theme.key_windowBackgroundWhiteGrayText, getResourceProvider());
        subtitle.setGravity(Gravity.CENTER);

        LinearLayout content = new LinearLayout(context) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {

                int available = MeasureSpec.getSize(heightMeasureSpec);
                if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                    int textWidth = MeasureSpec.makeMeasureSpec(Math.max(0, MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight()), MeasureSpec.AT_MOST);
                    int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                    title.measure(textWidth, unspecified);
                    subtitle.measure(textWidth, unspecified);
                    int size = Math.min(dp(130), available - getPaddingTop() - getPaddingBottom() - title.getMeasuredHeight() - subtitle.getMeasuredHeight() - dp(8 + 16));
                    LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) sticker.getLayoutParams();
                    int visibility = size < dp(56) ? View.GONE : View.VISIBLE;
                    if (sticker.getVisibility() != visibility) sticker.setVisibility(visibility);
                    params.width = params.height = Math.max(0, size);
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(24), dp(12), dp(24), dp(12));
        content.addView(sticker, LayoutHelper.createLinear(130, 130, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 16));
        content.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        content.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));
        return content;
    }

    private void setSearching(boolean value) {
        if (searching == value) return;
        searching = value;
        if (!value) search("");
        animateSearchField(value);
    }


    private void openSearch() {
        if (searchField == null) return;
        setSearching(true);
        searchField.setCloseButtonVisible(true);
        if (!searchField.editText.isFocused()) searchField.editText.requestFocus();
        AndroidUtilities.showKeyboard(searchField.editText);
    }

    private void closeSearch() {
        if (searchField == null || !searching) return;

        searchField.post(searchField::jumpDrawablesToCurrentState);
        searchField.editText.getText().clear();
        AndroidUtilities.hideKeyboard(searchField.editText);
        searchField.editText.clearFocus();
        searchField.setCloseButtonVisible(false);
        setSearching(false);
    }

    private org.telegram.ui.Components.RLottieDrawable toggleShrink, toggleEnlarge;


    private void updateModeToggle(boolean animated) {
        if (modeToggle == null) return;
        modeToggle.setContentDescription(getString(expandedMode ? R.string.NewsCompact : R.string.NewsExpanded));
        ImageView view = modeToggle.getIconView();
        if (view == null) return;
        if (toggleShrink == null) {
            toggleShrink = toggleLottie(R.raw.media_shrink, view);
            toggleEnlarge = toggleLottie(R.raw.media_enlarge, view);
        }
        org.telegram.ui.Components.RLottieDrawable current = expandedMode ? toggleEnlarge : toggleShrink;
        boolean play = animated && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled());

        if (play) {
            toggleShrink.setCurrentFrame(0);
            toggleEnlarge.setCurrentFrame(0);
            view.setImageDrawable(current);
            current.start();
        } else {
            current.stop();
            current.setCurrentFrame(current.getFramesCount() - 1, false);
            view.setImageDrawable(current);
        }
    }

    private static org.telegram.ui.Components.RLottieDrawable toggleLottie(int res, View parent) {
        org.telegram.ui.Components.RLottieDrawable drawable = new org.telegram.ui.Components.RLottieDrawable(res, dp(24), dp(24));
        drawable.setMasterParent(parent);
        drawable.setAllowDecodeSingleFrame(true);
        drawable.setPlayInDirectionOfCustomEndFrame(true);
        drawable.setAutoRepeat(0);
        return drawable;
    }

    private int getHeaderHeight() {
        if (simpleActionBar == null) return ActionBar.getCurrentActionBarHeight();
        return (simpleActionBar.getOccupyStatusBar() ? AndroidUtilities.statusBarHeight : 0) + ActionBar.getCurrentActionBarHeight() + simpleActionBar.getExtraHeight();
    }


    private void updateListPaddings() {
        int top = getHeaderHeight();
        for (int i = 0; i < feeds.length; i++) {
            FeedState state = feeds[i];

            int listTop = (i == SEARCH ? getSearchFieldOpenTop() : getSearchFieldTop()) + dp(DialogsActivity.SEARCH_FIELD_HEIGHT);
            if (state.list != null && state.list.getPaddingTop() != listTop) {
                state.list.setPadding(0, listTop, 0, state.list.getPaddingBottom());
            }
            if (state.refreshLayout != null) state.refreshLayout.setIndicatorTop(listTop);
        }
        updateSearchField();
        if (headerFade != null && headerFade.getLayoutParams().height != top + dp(8)) {
            headerFade.getLayoutParams().height = top + dp(8);
            headerFade.requestLayout();
        }
    }


    private void closeEmptySearch() {
        if (searching && TextUtils.isEmpty(searchQuery)) closeSearch();
    }

    private void setImeHeight(int height) {
        if (imeHeight == height) return;
        imeHeight = height;
        updateInterestsButton(false);
    }

    @Override public View getAnimatedInsetsTargetView() {
        return fragmentView;
    }

    @Override public void onAnimatedInsetsChanged(View view, WindowInsetsCompat insets) {
        setImeHeight(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
    }

    @Override public void onAnimatedInsetsFinished() {
        setImeHeight(targetImeHeight);
    }


    private void updateSearchResultsVisible() {
        boolean visible = searching && !TextUtils.isEmpty(searchQuery);
        if (searchResultsVisible == visible) return;
        searchResultsVisible = visible;
        UniversalRecyclerView results = feeds[SEARCH].list;
        animateVisible(pager, !visible, 1f);
        animateVisible(results, visible, 1f);
        if (visible) results.scrollToPosition(0);
    }

    private static void animateVisible(View view, boolean visible, float hiddenScale) {
        view.animate().cancel();
        if (visible) view.setVisibility(View.VISIBLE);
        view.animate().alpha(visible ? 1f : 0f).scaleX(visible ? 1f : hiddenScale).scaleY(visible ? 1f : hiddenScale)
                .setDuration(220).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .withEndAction(visible ? null : () -> view.setVisibility(View.GONE)).start();
    }

    private void search(String query) {
        if (query.equals(searchQuery)) return;
        searchQuery = query;
        FeedState state = feeds[SEARCH];
        if (searchRunnable != null) AndroidUtilities.cancelRunOnUIThread(searchRunnable);
        searchRunnable = null;
        state.items.clear();
        state.messageKeys.clear();
        state.albums.clear();
        state.recs.clear();
        state.postIds.clear();
        state.emptyView = null;
        state.loaded = false;
        state.error = false;
        state.endReached = false;
        state.refreshPending = false;
        update(state);
        updateSearchResultsVisible();
        if (TextUtils.isEmpty(query)) return;
        AndroidUtilities.runOnUIThread(searchRunnable = () -> {
            searchRunnable = null;
            loadFeed(SEARCH, true);
        }, 500);
    }

    @Override public boolean onBackPressed(boolean invoked) {
        if (searching) {
            if (invoked) closeSearch();
            return false;
        }
        return super.onBackPressed(invoked);
    }

    private View createEmptyFeedView(Context context, int message) {
        FrameLayout empty = new FrameLayout(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(24), dp(24), dp(24), dp(24));
        empty.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        BackupImageView sticker = new BackupImageView(context);
        content.addView(sticker, LayoutHelper.createLinear(130, 130, Gravity.CENTER_HORIZONTAL));
        MediaDataController.getInstance(currentAccount).setPlaceholderImage(sticker, "UtyaDuck", "😎", "130_130");

        TextView title = new TextView(context);
        title.setText(getString(message == 1 ? R.string.NewsCaughtUpTitleScroll : message == 2 ? R.string.NewsCaughtUpTitleHeadlines : R.string.NewsCaughtUpTitle));
        title.setTextSize(20);
        title.setTypeface(AndroidUtilities.bold());
        ThemeBind.textColor(title, Theme.key_windowBackgroundWhiteBlackText, getResourceProvider());
        title.setGravity(Gravity.CENTER);
        content.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));

        TextView subtitle = new TextView(context);
        subtitle.setText(getString(message == 1 ? R.string.NewsCaughtUpSubtitleScroll : message == 2 ? R.string.NewsCaughtUpSubtitleHeadlines : R.string.NewsCaughtUpSubtitle));
        subtitle.setTextSize(14);
        ThemeBind.textColor(subtitle, Theme.key_windowBackgroundWhiteGrayText, getResourceProvider());
        subtitle.setGravity(Gravity.CENTER);
        content.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));
        return empty;
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override protected boolean useSimpleActionBar() { return true; }


    @Override public boolean clipsScrimUnderOccluders() { return true; }

    @Override public GlassSourceRenderNode getGlassSource() {
        return getBaseSimpleGlass().getGlassSource();
    }

    @Override public GlassSourceRenderNode getFrostedGlassSource() {
        return getBaseSimpleGlass().getFrostedGlassSource();
    }

    private void update(FeedState state) {
        if (state.list != null) state.list.adapter.update(true);
    }

    private void loadFeed(int page, boolean refresh) {
        FeedState state = feeds[page];
        if (destroyed) return;
        if (state.loading) {
            state.refreshPending |= refresh;
            return;
        }
        if (!refresh && state.endReached) return;
        if (page == SEARCH && TextUtils.isEmpty(searchQuery)) return;

        if (page == SEARCH && !refresh && (searchRunnable != null || !state.loaded)) return;
        if (!useOfficialFeed(state)) {
            loadLocalFeed(page, refresh);
            return;
        }
        String query = searchQuery;
        state.refreshing = refresh;
        state.retryRefresh = refresh;
        if (refresh && state.refreshLayout != null) state.refreshLayout.setRefreshing(true);
        state.loading = true;
        state.error = false;
        update(state);
        TLObject request;
        if (page == 0 || page == SEARCH) {
            TL_feed.TL_feed_getForYou req = new TL_feed.TL_feed_getForYou();
            req.limit = PAGE_SIZE;
            if (page == SEARCH) req.query = query;
            request = req;
        } else {
            TL_feed.TL_feed_getFeed req = new TL_feed.TL_feed_getFeed();
            req.limit = PAGE_SIZE;
            req.offset_position = refresh ? null : state.offset;
            request = req;
        }
        int requestId = getConnectionsManager().sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (destroyed) return;
            state.loading = false;
            if (state.refreshPending) {
                state.refreshPending = false;
                loadFeed(page, true);
                return;
            }
            if (page == SEARCH && !query.equals(searchQuery)) {

                if (!TextUtils.isEmpty(searchQuery) && searchRunnable == null) loadFeed(page, true);
                else update(state);
                return;
            }
            if (!(response instanceof TL_feed.ForYouFeed)
                    && !(response instanceof TL_feed.TL_feedMessages)
                    && !(response instanceof TL_feed.TL_feedMessagesNotModified)) {
                state.localMode = true;
                state.refreshing = false;
                loadLocalFeed(page, refresh);
                return;
            }
            boolean cascade = refresh || !state.loaded;
            state.loaded = true;
            state.refreshing = false;
            if (refresh && (response instanceof TL_feed.ForYouFeed || response instanceof TL_feed.TL_feedMessages)) {
                state.items.clear();
                state.messageKeys.clear();
                state.albums.clear();
                state.recs.clear();
                state.postIds.clear();
                state.emptyView = null;
                state.caughtUpMessage = Utilities.random.nextInt(3);
                state.offset = null;
                state.endReached = false;
            }
            int count = 0, added = 0;
            if (response instanceof TL_feed.ForYouFeed) {
                TL_feed.ForYouFeed feed = (TL_feed.ForYouFeed) response;
                Long recommendation = (feed.flags & 1) != 0 ? feed.recommendation_id : null;
                cachePeers(feed.users, feed.chats);
                count = feed.items.size();
                int rank = 0;
                for (TL_feed.FeedItem item : feed.items) {
                    if (item instanceof TL_feed.TL_feedItemMessage) {
                        attribute(state, Collections.singletonList(((TL_feed.TL_feedItemMessage) item).message), new FeedTelemetry.Attribution(recommendation, ++rank, "preview"));
                        if (addMessage(state, ((TL_feed.TL_feedItemMessage) item).message)) added++;
                    } else if (item instanceof TL_feed.TL_feedItemMessageGroup) {
                        ArrayList<TLRPC.Message> group = ((TL_feed.TL_feedItemMessageGroup) item).messages;
                        if (group != null) attribute(state, group, new FeedTelemetry.Attribution(recommendation, ++rank, "preview"));
                        TLRPC.Message main = pickGroupMessage(group);
                        if (addMessage(state, main)) added++;
                        if (group != null) for (TLRPC.Message message : group) if (message != main) addMessage(state, message);
                    } else if (item instanceof TL_feed.TL_feedItemInterestCategories && page == 0 && !categoriesSaved && !hasCategories(state)) {
                        state.items.add(item);
                    }
                }
            } else if (response instanceof TL_feed.TL_feedMessages) {
                TL_feed.TL_feedMessages feed = (TL_feed.TL_feedMessages) response;
                cachePeers(feed.users, feed.chats);
                if (feed.read_max_position != null && isNewer(feed.read_max_position, state.readPosition)) state.readPosition = feed.read_max_position;
                count = feed.messages.size();
                for (TLRPC.Message message : feed.messages) if (addMessage(state, message)) added++;

                if (feed.min_position != null) {
                    state.offset = feed.min_position;
                } else if (!feed.messages.isEmpty()) {
                    TLRPC.Message last = feed.messages.get(feed.messages.size() - 1);
                    state.offset = new TL_feed.FeedPosition();
                    state.offset.date = last.date;
                    state.offset.peer = last.peer_id;
                    state.offset.id = last.id;
                }
            } else if (!(response instanceof TL_feed.TL_feedMessagesNotModified)) {
                state.error = true;
            }
            if (!state.error) {


                state.endReached = page == 0 || page == SEARCH ? count == 0 : count < PAGE_SIZE || added == 0;
            }
            cascade &= !state.error && state.list != null;

            if (cascade) state.list.adapter.update(false);
            else update(state);
            if (refresh && !state.error && state.list != null) state.list.scrollToPosition(0);
            if (cascade) cascade(state.list);
            if (refresh && state.refreshLayout != null) state.refreshLayout.setRefreshing(false);
            if (page == 1 && state.list != null) state.list.post(() -> markVisibleRead(state));
        }));
        getConnectionsManager().bindRequestToGuid(requestId, classGuid);
    }

    private void loadLocalFeed(int page, boolean refresh) {
        FeedState state = feeds[page];
        state.localMode = true;
        state.refreshing = refresh;
        state.retryRefresh = refresh;
        if (refresh && state.refreshLayout != null) state.refreshLayout.setRefreshing(true);
        state.loading = true;
        state.error = false;
        update(state);
        final int gen = ++state.localRequestGen;
        if (page == SEARCH) {
            loadLocalSearch(state, searchQuery, refresh, gen);
        } else if (page == ADDED) {
            loadLocalAdded(state, refresh, gen);
        } else {
            loadLocalForYou(state, refresh, gen);
        }
    }

    private void loadLocalSearch(FeedState state, String query, boolean refresh, int gen) {
        TLRPC.TL_messages_searchGlobal req = new TLRPC.TL_messages_searchGlobal();
        req.broadcasts_only = true;
        req.q = query;
        req.filter = new TLRPC.TL_inputMessagesFilterEmpty();
        req.limit = PAGE_SIZE;
        if (!refresh && !state.items.isEmpty() && state.localOffsetPeer != null) {
            req.offset_rate = state.localOffsetRate;
            req.offset_id = state.localOffsetId;
            req.offset_peer = state.localOffsetPeer;
        } else {
            req.offset_rate = 0;
            req.offset_id = 0;
            req.offset_peer = new TLRPC.TL_inputPeerEmpty();
        }
        int requestId = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (destroyed || gen != state.localRequestGen) return;
            state.loading = false;
            if (state.refreshPending) {
                state.refreshPending = false;
                loadFeed(SEARCH, true);
                return;
            }
            if (!query.equals(searchQuery)) {
                if (!TextUtils.isEmpty(searchQuery) && searchRunnable == null) loadFeed(SEARCH, true);
                else update(state);
                return;
            }
            boolean cascade = refresh || !state.loaded;
            state.loaded = true;
            state.refreshing = false;
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages feed = (TLRPC.messages_Messages) response;
                cachePeers(feed.users, feed.chats);
                if (refresh) {
                    clearFeedStateItems(state);
                    state.localOffsetRate = 0;
                    state.localOffsetId = 0;
                    state.localOffsetPeer = null;
                }
                for (TLRPC.Message message : feed.messages) {
                    if (message instanceof TLRPC.TL_messageService || message instanceof TLRPC.TL_messageEmpty) continue;
                    addMessage(state, message);
                }
                state.localOffsetRate = feed.next_rate;
                if (!feed.messages.isEmpty()) {
                    TLRPC.Message last = feed.messages.get(feed.messages.size() - 1);
                    state.localOffsetId = last.id;
                    TLRPC.InputPeer peer = getMessagesController().getInputPeer(last.peer_id);
                    state.localOffsetPeer = peer != null ? peer : new TLRPC.TL_inputPeerEmpty();
                }
                state.endReached = !(feed instanceof TLRPC.TL_messages_messagesSlice) || feed.messages.isEmpty();
            } else {
                if (state.items.isEmpty()) state.error = true;
                else state.endReached = true;
            }
            finishLocalUi(SEARCH, state, refresh, cascade);
        }));
        getConnectionsManager().bindRequestToGuid(requestId, classGuid);
    }

    private void loadLocalAdded(FeedState state, boolean refresh, int gen) {
        if (refresh || state.localChannels.isEmpty()) {
            state.localChannels.clear();
            state.localChannelOffsets.clear();
            state.localExhaustedChannels.clear();
            state.localChannelCursor = 0;
            collectSubscribedChannelIds(state.localChannels, false);
            if (state.localChannels.isEmpty() && !getMessagesController().dialogsLoaded) {
                state.waitingDialogsReload = true;
                getMessagesController().loadDialogs(0, 0, 100, true);
                state.loading = false;
                state.refreshing = false;
                update(state);
                if (refresh && state.refreshLayout != null) state.refreshLayout.setRefreshing(false);
                return;
            }
        }
        state.waitingDialogsReload = false;
        if (state.localChannels.isEmpty()) {
            state.loading = false;
            state.loaded = true;
            state.refreshing = false;
            state.endReached = true;
            if (refresh) clearFeedStateItems(state);
            finishLocalUi(ADDED, state, refresh, false);
            return;
        }
        ArrayList<Long> batch = takeNextLocalBatch(state, 12);
        if (batch.isEmpty()) {
            state.loading = false;
            state.loaded = true;
            state.refreshing = false;
            state.endReached = true;
            finishLocalUi(ADDED, state, refresh, false);
            return;
        }
        fetchLocalHistoryBatch(ADDED, state, batch, 8, 8, gen, refresh);
    }

    private void loadLocalForYou(FeedState state, boolean refresh, int gen) {
        if (!refresh && !state.localChannels.isEmpty()) {
            ArrayList<Long> batch = takeNextLocalBatch(state, 8);
            if (batch.isEmpty()) {
                state.loading = false;
                state.loaded = true;
                state.refreshing = false;
                state.endReached = true;
                finishLocalUi(0, state, false, false);
                return;
            }
            fetchLocalHistoryBatch(0, state, batch, 6, 3, gen, false);
            return;
        }
        state.localChannels.clear();
        state.localChannelOffsets.clear();
        state.localExhaustedChannels.clear();
        state.localChannelCursor = 0;

        ArrayList<TLObject> requests = new ArrayList<>();
        requests.add(new TLRPC.TL_channels_getChannelRecommendations());
        ArrayList<Long> seeds = new ArrayList<>();
        for (Long likedId : FGNewsManager.getLocalLikedIds(currentAccount)) {
            if (seeds.size() >= 2) break;
            TLRPC.Chat chat = getMessagesController().getChat(likedId);
            if (ChatObject.isChannelAndNotMegaGroup(chat) && chat.access_hash != 0 && !seeds.contains(chat.id)) {
                seeds.add(chat.id);
            }
        }
        if (seeds.size() < 2) {
            ArrayList<Long> subscribed = new ArrayList<>();
            collectSubscribedChannelIds(subscribed, true);
            for (Long subId : subscribed) {
                if (seeds.size() >= 2) break;
                if (!seeds.contains(subId)) seeds.add(subId);
            }
        }
        for (Long seedId : seeds) {
            TLRPC.TL_channels_getChannelRecommendations rec = new TLRPC.TL_channels_getChannelRecommendations();
            rec.flags |= 1;
            rec.channel = getMessagesController().getInputChannel(seedId);
            if (rec.channel != null) requests.add(rec);
        }

        final AtomicInteger pending = new AtomicInteger(requests.size());
        final ArrayList<TLRPC.Chat> unjoined = new ArrayList<>();
        final ArrayList<TLRPC.Chat> joined = new ArrayList<>();
        final HashSet<Long> seen = new HashSet<>();
        for (TLObject req : requests) {
            int reqId = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (destroyed || gen != state.localRequestGen) return;
                if (response instanceof TLRPC.messages_Chats) {
                    ArrayList<TLRPC.Chat> chats = ((TLRPC.messages_Chats) response).chats;
                    cachePeers(null, chats);
                    for (TLRPC.Chat chat : chats) {
                        if (chat == null || !ChatObject.isChannelAndNotMegaGroup(chat)
                                || chat.access_hash == 0
                                || FGNewsManager.isLocalDisliked(currentAccount, chat.id)
                                || !seen.add(chat.id)) {
                            continue;
                        }
                        TLRPC.Chat local = getMessagesController().getChat(chat.id);
                        boolean notIn = ChatObject.isNotInChat(chat) && (local == null || ChatObject.isNotInChat(local));
                        if (notIn) unjoined.add(chat);
                        else joined.add(chat);
                    }
                }
                if (pending.decrementAndGet() == 0) {
                    if (state.refreshPending) {
                        state.refreshPending = false;
                        state.loading = false;
                        loadFeed(0, true);
                        return;
                    }
                    for (TLRPC.Chat c : unjoined) state.localChannels.add(c.id);
                    for (TLRPC.Chat c : joined) state.localChannels.add(c.id);
                    if (state.localChannels.isEmpty()) {
                        ArrayList<Long> subscribed = new ArrayList<>();
                        collectSubscribedChannelIds(subscribed, true);
                        for (Long subId : subscribed) {
                            if (!FGNewsManager.isLocalDisliked(currentAccount, subId) && !state.localChannels.contains(subId)) {
                                state.localChannels.add(subId);
                            }
                        }
                    }
                    if (state.localChannels.isEmpty()) {
                        state.loading = false;
                        state.loaded = true;
                        state.refreshing = false;
                        state.endReached = true;
                        if (refresh) clearFeedStateItems(state);
                        finishLocalUi(0, state, refresh, false);
                        return;
                    }
                    ArrayList<Long> batch = takeNextLocalBatch(state, 8);
                    fetchLocalHistoryBatch(0, state, batch, 6, 3, gen, refresh);
                }
            }));
            getConnectionsManager().bindRequestToGuid(reqId, classGuid);
        }
    }

    private void fetchLocalHistoryBatch(
            int page,
            FeedState state,
            ArrayList<Long> batch,
            int perChannelLimit,
            int perChannelGroupCap,
            int gen,
            boolean refresh
    ) {
        if (batch.isEmpty()) {
            state.loading = false;
            state.loaded = true;
            state.refreshing = false;
            state.endReached = true;
            finishLocalUi(page, state, refresh, false);
            return;
        }
        final AtomicInteger pending = new AtomicInteger(batch.size());
        final ArrayList<TLRPC.Message> collected = new ArrayList<>();
        for (Long chatId : batch) {
            TLRPC.Chat chat = getMessagesController().getChat(chatId);
            if (chat == null || chat.access_hash == 0) {
                state.localExhaustedChannels.add(chatId);
                if (pending.decrementAndGet() == 0) {
                    onLocalHistoryBatchComplete(page, state, collected, refresh, gen);
                }
                continue;
            }
            TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
            TLRPC.TL_inputPeerChannel peer = new TLRPC.TL_inputPeerChannel();
            peer.channel_id = chat.id;
            peer.access_hash = chat.access_hash;
            req.peer = peer;
            Integer offsetId = state.localChannelOffsets.get(chatId);
            req.offset_id = offsetId != null ? offsetId : 0;
            req.limit = perChannelLimit;
            int reqId = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (destroyed || gen != state.localRequestGen) return;
                if (response instanceof TLRPC.messages_Messages) {
                    TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
                    cachePeers(res.users, res.chats);
                    LinkedHashSet<String> keptGroups = new LinkedHashSet<>();
                    int minKeptId = Integer.MAX_VALUE;
                    boolean capped = false;
                    for (TLRPC.Message m : res.messages) {
                        if (m == null) continue;
                        if (m instanceof TLRPC.TL_messageService || m instanceof TLRPC.TL_messageEmpty) {
                            if (m.id > 0 && !capped) minKeptId = Math.min(minKeptId, m.id);
                            continue;
                        }
                        String groupKey = m.grouped_id != 0 ? "g" + m.grouped_id : "m" + m.id;
                        if (!keptGroups.contains(groupKey) && keptGroups.size() >= perChannelGroupCap) {
                            capped = true;
                            continue;
                        }
                        keptGroups.add(groupKey);
                        if (m.id > 0) minKeptId = Math.min(minKeptId, m.id);
                        collected.add(m);
                    }
                    if (minKeptId != Integer.MAX_VALUE) {
                        state.localChannelOffsets.put(chatId, minKeptId);
                    }
                    if (!capped && (res.messages.size() < perChannelLimit || minKeptId <= 1)) {
                        state.localExhaustedChannels.add(chatId);
                    }
                } else {
                    state.localExhaustedChannels.add(chatId);
                }
                if (pending.decrementAndGet() == 0) {
                    onLocalHistoryBatchComplete(page, state, collected, refresh, gen);
                }
            }));
            getConnectionsManager().bindRequestToGuid(reqId, classGuid);
        }
    }

    private void onLocalHistoryBatchComplete(
            int page,
            FeedState state,
            ArrayList<TLRPC.Message> collected,
            boolean refresh,
            int gen
    ) {
        if (destroyed || gen != state.localRequestGen) return;
        if (state.refreshPending) {
            state.refreshPending = false;
            state.loading = false;
            loadFeed(page, true);
            return;
        }
        Collections.sort(collected, (a, b) -> {
            int cmp = Integer.compare(b.date, a.date);
            return cmp != 0 ? cmp : Integer.compare(b.id, a.id);
        });
        boolean cascade = refresh || !state.loaded;
        if (refresh) {
            clearFeedStateItems(state);
        }
        int added = 0;
        for (TLRPC.Message m : collected) {
            if (addMessage(state, m)) added++;
        }
        boolean hasMore = hasNonExhaustedLocalChannels(state);
        if (!refresh && added == 0 && hasMore) {
            ArrayList<Long> nextBatch = takeNextLocalBatch(state, page == ADDED ? 12 : 8);
            if (!nextBatch.isEmpty()) {
                fetchLocalHistoryBatch(page, state, nextBatch, page == ADDED ? 8 : 6, page == ADDED ? 8 : 3, gen, false);
                return;
            }
            hasMore = false;
        }
        state.loading = false;
        state.loaded = true;
        state.refreshing = false;
        state.endReached = !hasMore;
        finishLocalUi(page, state, refresh, cascade);
    }

    private void finishLocalUi(int page, FeedState state, boolean refresh, boolean cascade) {
        cascade &= !state.error && state.list != null;
        if (cascade) state.list.adapter.update(false);
        else update(state);
        if (refresh && !state.error && state.list != null) state.list.scrollToPosition(0);
        if (cascade) cascade(state.list);
        if (refresh && state.refreshLayout != null) state.refreshLayout.setRefreshing(false);
    }

    private void clearFeedStateItems(FeedState state) {
        state.items.clear();
        state.messageKeys.clear();
        state.albums.clear();
        state.recs.clear();
        state.postIds.clear();
        state.emptyView = null;
        state.caughtUpMessage = Utilities.random.nextInt(3);
        state.offset = null;
        state.endReached = false;
    }

    private boolean hasNonExhaustedLocalChannels(FeedState state) {
        return state.localExhaustedChannels.size() < state.localChannels.size();
    }

    private ArrayList<Long> takeNextLocalBatch(FeedState state, int maxCount) {
        ArrayList<Long> batch = new ArrayList<>();
        int total = state.localChannels.size();
        if (total == 0) return batch;
        int checked = 0;
        while (checked < total && batch.size() < maxCount) {
            int idx = state.localChannelCursor % total;
            state.localChannelCursor++;
            checked++;
            long chatId = state.localChannels.get(idx);
            if (!state.localExhaustedChannels.contains(chatId) && !batch.contains(chatId)) {
                batch.add(chatId);
            }
        }
        return batch;
    }

    private void collectSubscribedChannelIds(ArrayList<Long> out, boolean excludeNewsOnly) {
        ArrayList<TLRPC.Dialog> dialogs = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (int i = 0; i < getMessagesController().dialogs_dict.size(); i++) {
            TLRPC.Dialog d = getMessagesController().dialogs_dict.valueAt(i);
            if (d == null || d.id >= 0 || !seen.add(d.id)) continue;
            TLRPC.Chat chat = getMessagesController().getChat(-d.id);
            if (!ChatObject.isChannelAndNotMegaGroup(chat) || ChatObject.isNotInChat(chat) || chat.access_hash == 0) continue;
            if (excludeNewsOnly && getMessagesController().isNewsOnlyDialog(d.id)) continue;
            dialogs.add(d);
        }
        Collections.sort(dialogs, (a, b) -> {
            int cmp = Integer.compare(b.last_message_date, a.last_message_date);
            return cmp != 0 ? cmp : Integer.compare(b.top_message, a.top_message);
        });
        for (TLRPC.Dialog d : dialogs) {
            out.add(-d.id);
        }
    }

    private void cascade(UniversalRecyclerView list) {
        if (list == null) return;

        list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                list.getViewTreeObserver().removeOnPreDrawListener(this);
                ArrayList<View> children = new ArrayList<>();
                for (int i = 0; i < list.getChildCount(); i++) children.add(list.getChildAt(i));
                Collections.sort(children, (a, b) -> Integer.compare(a.getTop(), b.getTop()));
                for (int i = 0; i < children.size(); i++) {
                    View child = children.get(i);
                    child.animate().cancel();
                    child.setAlpha(0f);
                    child.setTranslationY(dp(24));
                    child.animate().alpha(1f).translationY(0).setStartDelay(i * 40L).setDuration(360).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
                }
                return true;
            }
        });
        list.invalidate();
    }

    @Override public void onParentTabAppear() {
        if (searchResultsVisible) cascade(feeds[SEARCH].list);
        else if (pager != null) cascade(feeds[pager.getCurrentPosition()].list);
    }

    private void markVisibleRead(FeedState state) {
        if (destroyed || state.list == null || !useOfficialFeed(state)) return;
        int first = state.list.layoutManager.findFirstVisibleItemPosition();
        int last = state.list.layoutManager.findLastVisibleItemPosition();
        if (first < 0) return;
        TLRPC.Message max = null;
        for (int i = first; i <= last; i++) {
            UItem item = state.list.adapter.getItem(i);
            if (item == null || !(item.object instanceof MessageObject)) continue;
            TLRPC.Message message = ((MessageObject) item.object).messageOwner;
            if (max == null || message.date > max.date || message.date == max.date && message.id > max.id) max = message;
        }
        if (max == null) return;
        TL_feed.FeedPosition position = new TL_feed.FeedPosition();
        position.date = max.date;
        position.peer = max.peer_id;
        position.id = max.id;
        if (!isNewer(position, state.readPosition)) return;
        state.readPosition = position;
        if (state.readRunnable != null) AndroidUtilities.cancelRunOnUIThread(state.readRunnable);
        AndroidUtilities.runOnUIThread(state.readRunnable = () -> {
            state.readRunnable = null;
            TL_feed.TL_feed_readFeed req = new TL_feed.TL_feed_readFeed();
            req.max_position = state.readPosition;
            getConnectionsManager().sendRequest(req, (response, error) -> {
                if (response instanceof TLRPC.Updates) getMessagesController().processUpdates((TLRPC.Updates) response, false);
            });
        }, 500);
    }

    private static boolean isNewer(TL_feed.FeedPosition a, TL_feed.FeedPosition b) {
        return b == null || a.date > b.date || a.date == b.date && a.id > b.id;
    }

    private boolean addMessage(FeedState state, TLRPC.Message message) {
        return addMessage(state, message, -1);
    }

    private boolean addMessage(FeedState state, TLRPC.Message message, int index) {
        if (message == null || message instanceof TLRPC.TL_messageEmpty || message.peer_id == null) return false;
        String key = MessageObject.getDialogId(message) + ":" + message.id;
        if (!state.messageKeys.add(key)) return false;
        MessageObject messageObject = new MessageObject(currentAccount, message, false, false);
        if (state == feeds[SEARCH]) messageObject.setQuery(searchQuery);
        FeedTelemetry.keepLowest(state.postIds, readKey(message), message.id);
        if (message.grouped_id != 0 && addToAlbum(state, messageObject)) return true;
        if (index < 0) state.items.add(messageObject);
        else state.items.add(index, messageObject);
        return true;
    }


    private boolean addToAlbum(FeedState state, MessageObject messageObject) {
        long dialogId = messageObject.getDialogId(), groupId = messageObject.messageOwner.grouped_id;
        for (int i = 0; i < state.items.size(); i++) {
            Object object = state.items.get(i);
            if (!(object instanceof MessageObject)) continue;
            MessageObject main = (MessageObject) object;
            if (main.messageOwner.grouped_id != groupId || main.getDialogId() != dialogId) continue;
            ArrayList<MessageObject> album = state.albums.get(main);
            if (album == null) {
                album = new ArrayList<>();
                album.add(main);
            }
            album.add(messageObject);
            Collections.sort(album, (a, b) -> Integer.compare(a.getId(), b.getId()));

            if (TextUtils.isEmpty(main.messageOwner.message) && !TextUtils.isEmpty(messageObject.messageOwner.message)) {
                state.albums.remove(main);
                state.items.set(i, main = messageObject);
            }
            state.albums.put(main, album);
            return true;
        }
        return false;
    }

    private static TLRPC.Message pickGroupMessage(ArrayList<TLRPC.Message> messages) {
        if (messages == null || messages.isEmpty()) return null;
        for (TLRPC.Message message : messages) {
            if (message != null && !TextUtils.isEmpty(message.message)) return message;
        }
        return messages.get(0);
    }

    private boolean hasCategories(FeedState state) {
        for (Object item : state.items) if (item instanceof TL_feed.TL_feedItemInterestCategories) return true;
        return false;
    }

    private void cachePeers(ArrayList<TLRPC.User> users, ArrayList<TLRPC.Chat> chats) {
        getMessagesController().putUsers(users, false);
        getMessagesController().putChats(chats, false);
        getMessagesStorage().putUsersAndChats(users, chats, true, true);
    }

    private void loadCategories() {
        if (categoriesLoading || destroyed || !getMessagesController().isOfficialNewsFeedAllowed()) return;
        categoriesLoading = true;
        categoriesError = false;
        int id = getConnectionsManager().sendRequest(new TL_feed.TL_feed_getInterestCategories(), (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (destroyed) return;
            categoriesLoading = false;
            if (!(response instanceof TL_feed.TL_interestCategories)) {
                categoriesError = true;
                update(feeds[0]);
                return;
            }
            TL_feed.TL_interestCategories result = (TL_feed.TL_interestCategories) response;
            categories.clear();
            categories.addAll(result.categories);

            if (!savingCategories && selectedCategories.equals(savedCategories)) {
                selectedCategories.clear();
                selectedCategories.addAll(result.selected);
                savedCategories.clear();
                savedCategories.addAll(result.selected);
            }
            updateInterestsButton(false);
            update(feeds[0]);
        }));
        getConnectionsManager().bindRequestToGuid(id, classGuid);
    }

    private void toggleCategory(int id) {
        if (!selectedCategories.remove(id)) selectedCategories.add(id);
        update(feeds[0]);
        updateInterestsButton(true);
    }

    private int getListBottomPadding(int page) {
        int padding = navigationBarHeight + dp(mainTabsOffsetDp() + (isInterestsButtonVisible() ? 60 : 0));
        return page == SEARCH ? Math.max(padding, imeHeight) : padding;
    }

    private boolean isInterestsButtonVisible() {
        return savingCategories || !selectedCategories.isEmpty() && !selectedCategories.equals(savedCategories);
    }

    private void updateInterestsButton(boolean animated) {
        boolean visible = isInterestsButtonVisible();
        if (saveInterestsPill != null) {
            if (saveInterestsPillVisible == null || saveInterestsPillVisible != visible) {
                saveInterestsPillVisible = visible;
                saveInterestsPill.animate().cancel();
                if (animated) {
                    if (visible) {
                        if (saveInterestsPill.getVisibility() != View.VISIBLE) {
                            saveInterestsPill.setAlpha(0f);
                            saveInterestsPill.setScaleX(.7f);
                            saveInterestsPill.setScaleY(.7f);
                            saveInterestsPill.setTranslationY(dp(10));
                        }
                        saveInterestsPill.setVisibility(View.VISIBLE);
                        saveInterestsPill.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0)
                            .setDuration(320).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).withEndAction(null).start();
                    } else {
                        saveInterestsPill.animate().alpha(0f).scaleX(.7f).scaleY(.7f).translationY(dp(10))
                            .setDuration(320).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                            .withEndAction(() -> saveInterestsPill.setVisibility(View.GONE)).start();
                    }
                } else {
                    saveInterestsPill.setAlpha(visible ? 1f : 0f);
                    saveInterestsPill.setScaleX(visible ? 1f : .7f);
                    saveInterestsPill.setScaleY(visible ? 1f : .7f);
                    saveInterestsPill.setTranslationY(visible ? 0 : dp(10));
                    saveInterestsPill.setVisibility(visible ? View.VISIBLE : View.GONE);
                }
            }
            saveInterestsPill.setEnabled(!savingCategories);
            saveInterestsButton.setLoading(savingCategories);
            saveInterestsButton.setCount(selectedCategories.size(), animated);
            saveInterestsPill.setContentDescription(getString(R.string.NewsSaveInterests) + ", " + selectedCategories.size());
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) saveInterestsPill.getLayoutParams();
            params.bottomMargin = navigationBarHeight + dp(mainTabsOffsetDp());
            saveInterestsPill.setLayoutParams(params);
        }
        for (int i = 0; i < feeds.length; i++) {
            FeedState state = feeds[i];
            if (state.list == null) continue;
            int padding = getListBottomPadding(i);
            if (state.list.getPaddingBottom() == padding) continue;
            state.list.setPadding(0, state.list.getPaddingTop(), 0, padding);

            if (state.emptyView != null) state.emptyView.requestLayout();
        }
    }

    private void saveCategories() {
        if (savingCategories || selectedCategories.isEmpty() || selectedCategories.equals(savedCategories)) return;
        savingCategories = true;
        updateInterestsButton(true);
        TL_feed.TL_feed_setInterestCategories req = new TL_feed.TL_feed_setInterestCategories();
        req.category_ids.addAll(selectedCategories);
        int id = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (destroyed) return;
            savingCategories = false;
            if (response instanceof TLRPC.TL_boolTrue) {
                savedCategories.clear();
                savedCategories.addAll(req.category_ids);
                categoriesSaved = true;
                for (int i = feeds[0].items.size() - 1; i >= 0; i--) {
                    if (feeds[0].items.get(i) instanceof TL_feed.TL_feedItemInterestCategories) feeds[0].items.remove(i);
                }
                update(feeds[0]);

                Bulletin saved = BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, getString(R.string.NewsInterestsSaved)).setPillStyle(true);
                if (saved.getLayout() instanceof Bulletin.LottieLayout) {


                    int tint = getThemedColor(Theme.key_undo_infoColor);
                    float third = 1f / 3f;
                    ((Bulletin.LottieLayout) saved.getLayout()).imageView.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[] {
                        0, 0, 0, 0, Color.red(tint),
                        0, 0, 0, 0, Color.green(tint),
                        0, 0, 0, 0, Color.blue(tint),
                        third, third, third, 0, 0,
                    }));
                }
                saved.show();
            } else {
                BulletinFactory.of(this).createErrorBulletin(getString(R.string.NewsInterestsError)).show();
            }
            updateInterestsButton(true);
        }));
        getConnectionsManager().bindRequestToGuid(id, classGuid);
    }

    private void openMessage(int page, MessageObject message) {
        Bundle args = new Bundle();
        long dialogId = message.getDialogId();
        args.putLong(dialogId < 0 ? "chat_id" : "user_id", Math.abs(dialogId));
        args.putInt("message_id", message.getId());
        args.putBoolean("from_news", true);
        args.putBoolean("for_news", true);
        if (getMessagesController().checkCanOpenChat(args, this)) {
            ChatActivity chatActivity = new ChatActivity(args);
            chatActivity.setNewsPreviewMessage(message);
            timed.end();
            prepareChat(page, message, chatActivity);
            presentFragment(chatActivity);
        }
    }


    private void prepareChat(int page, MessageObject message, ChatActivity chat) {
        if (!useOfficialFeed(feeds[page])) return;
        FeedTelemetry.Event event = feedEvent(page, message, "open_post", null);
        if (event.attr != null) chat.feedVisit = FeedReports.newVisit(event.attr, new int[] {event.msgId}, message.messageOwner.grouped_id);
        chat.feedOpenPost = event;
    }

    @Override public boolean canParentTabsSlide(MotionEvent event, boolean forward) {
        if (isRowSwipeCandidate(forward)) return false;
        if (searchResultsVisible) return true;
        if (pager == null || pager.isManualScrolling()) return false;
        int[] location = new int[2];
        simpleActionBar.getLocationOnScreen(location);

        return event.getRawY() < location[1] + simpleActionBar.getHeight() || !pager.canScrollHorizontally(forward ? 1 : -1);
    }

    @Override public void onParentScrollToTop() {
        int page = searchResultsVisible ? SEARCH : pager != null ? pager.getCurrentPosition() : -1;
        if (page < 0 || feeds[page].list == null) return;
        FeedState state = feeds[page];

        if (state.list.layoutManager.findFirstVisibleItemPosition() < 2) {
            state.list.smoothScrollToPosition(0);
            return;
        }
        anchors[page] = null;
        if (state.scrollHelper == null) state.scrollHelper = new RecyclerAnimationScrollHelper(state.list, state.list.layoutManager);
        state.scrollHelper.setScrollDirection(RecyclerAnimationScrollHelper.SCROLL_DIRECTION_UP);
        state.scrollHelper.scrollToPosition(0, 0, false, true);
    }
    @Override public void onFragmentDestroy() {
        destroyed = true;
        AndroidUtilities.cancelRunOnUIThread(telemetryTick);
        timed.close();
        for (FeedReports.Reads r : reads) r.finish();
        mode.cancel();
        for (MorphValue value : rowModes.values()) value.cancel();
        for (MorphValue value : showMore.values()) value.cancel();
        if (LaunchActivity.instance != null) {
            LaunchActivity.instance.getRootAnimatedInsetsListener().unsubscribeFromWindowInsetsAnimation(this);
        }
        if (searchRunnable != null) AndroidUtilities.cancelRunOnUIThread(searchRunnable);
        getNotificationCenter().removeObserver(this, NotificationCenter.channelNewsUpdated);
        getNotificationCenter().removeObserver(this, NotificationCenter.didReceiveNewMessages);
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogsNeedReload);
        Bulletin.removeDelegate(this);
        super.onFragmentDestroy();
        for (FeedState state : feeds) {
            if (state.readRunnable != null) {
                AndroidUtilities.cancelRunOnUIThread(state.readRunnable);
                state.readRunnable.run();
            }
            state.list = null;
            state.scrollHelper = null;
            state.refreshLayout = null;
            state.emptyView = null;
        }
    }


    private void showPostMenu(int page, FeedItemCell cell, MessageObject message, ArrayList<MessageObject> album) {
        if (isRowMorphing(page, message) || fragmentView == null) return;

        boolean recommended = page != 1;
        ArrayList<MessageObject> messages = album != null && !album.isEmpty() ? album : new ArrayList<>(Collections.singletonList(message));
        ItemOptions options = ItemOptions.makeOptions(this, cell);
        if (recommended) {
            options.add(R.drawable.msg_rate_up, getString(R.string.NewsInteresting), () -> sendFeedback(page, message, true));
            enlargeIcon(options);
            options.add(R.drawable.msg_rate_down, getString(R.string.NewsNotInterested), () -> sendFeedback(page, message, false));
            enlargeIcon(options);
            options.addGap();
        }
        options.add(R.drawable.msg_link2, getString(R.string.CopyLink), () -> {
                copyLink(message);
                report(feedEvent(page, message, "forward", "copy_link"));
            })
            .add(R.drawable.msg_forward, getString(R.string.Forward), () -> forward(page, message, messages));
        int items = (recommended ? 2 : 0) + 2;
        int gaps = recommended ? 1 : 0;
        int menuHeight = dp(48) * items + dp(8) * gaps + dp(16);

        int[] location = new int[2];
        fragmentView.getLocationInWindow(location);
        int insetTop = location[1] + getHeaderHeight();
        int insetBottom = fragmentView.getRootView().getHeight() - location[1] - fragmentView.getHeight() + navigationBarHeight + dp(mainTabsOffsetDp());
        int available = fragmentView.getRootView().getHeight() - insetTop - insetBottom;
        int width = cell.getWidth(), height = cell.getHeight();
        float scale = Math.min((width - dp(32)) / (float) width, (available - menuHeight - dp(32)) / (float) height);
        scale = Math.max(.3f, scale);
        float radius = dp(20) / scale;
        options.setScrimViewBackground(new CardBackground(getThemedColor(Theme.key_windowBackgroundWhite), radius))
            .setRoundRadius((int) radius)
            .setBlur(true)
            .allowMoveScrim()
            .setMoveScrimScale(scale)
            .setMoveScrimOpaque()
            .setMoveScrimInsets(insetTop, insetBottom)
            .forceBottom(true)
            .hideScrimUnder()
            .show();
    }


    private static class HeaderFade extends View implements ItemOptions.ScrimOverlay {
        HeaderFade(Context context) {
            super(context);
        }
    }


    private static class CardBackground extends android.graphics.drawable.Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radius;
        private float progress;

        CardBackground(int color, float radius) {
            paint.setColor(color);
            this.radius = radius;
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            canvas.drawRoundRect(rect, radius * progress, radius * progress, paint);
        }

        @Override public void setAlpha(int alpha) {
            progress = alpha / 255f;
        }

        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {}

        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }


    private static void enlargeIcon(ItemOptions options) {
        ActionBarMenuSubItem item = options.getLast();
        if (item == null || item.getImageView() == null) return;
        item.getImageView().setScaleX(1.25f);
        item.getImageView().setScaleY(1.25f);
    }

    private String postLink(MessageObject message) {
        TLRPC.Chat chat = getMessagesController().getChat(-message.getDialogId());
        String username = ChatObject.getPublicUsername(chat);
        String prefix = "https://" + getMessagesController().linkPrefix + "/";
        if (!TextUtils.isEmpty(username)) return prefix + username + "/" + message.getId();
        return prefix + "c/" + (-message.getDialogId()) + "/" + message.getId();
    }

    private void copyLink(MessageObject message) {
        AndroidUtilities.addToClipboard(postLink(message));
        BulletinFactory.of(this).createCopyLinkBulletin().show();
    }


    private void sendFeedback(int page, MessageObject message, boolean interesting) {
        if (useOfficialFeed(feeds[page])) {
            report(feedEvent(page, message, interesting ? FeedTelemetry.Event.LIKE : FeedTelemetry.Event.DISLIKE, null));
        } else {
            long channelId = -message.getDialogId();
            if (interesting) {
                FGNewsManager.addLocalLiked(currentAccount, channelId);
            } else {
                FGNewsManager.addLocalDisliked(currentAccount, channelId);
            }
        }
        if (interesting) {
            BulletinFactory.of(this).createSimpleBulletin(getContext().getResources().getDrawable(R.drawable.msg_rate_up).mutate(), getString(R.string.NewsInterestingDone)).show();
            return;
        }

        FeedState state = feeds[page];
        AndroidUtilities.runOnUIThread(() -> {
            if (destroyed) return;
            if (!useOfficialFeed(state)) {
                long dislikedDialog = message.getDialogId();
                boolean removed = false;
                for (int i = state.items.size() - 1; i >= 0; i--) {
                    Object item = state.items.get(i);
                    if (item instanceof MessageObject && ((MessageObject) item).getDialogId() == dislikedDialog) {
                        state.items.remove(i);
                        state.albums.remove(item);
                        removed = true;
                    }
                }
                if (removed) update(state);
                return;
            }
            if (!state.items.remove(message)) return;
            state.albums.remove(message);
            update(state);
        }, 420);
        BulletinFactory.of(this).createSimpleBulletin(getContext().getResources().getDrawable(R.drawable.msg_rate_down).mutate(), getString(R.string.NewsNotInterestedDone)).show();
    }

    private void forward(int page, MessageObject message, ArrayList<MessageObject> messages) {
        TLRPC.Chat chat = getMessagesController().getChat(-message.getDialogId());
        String link = TextUtils.isEmpty(ChatObject.getPublicUsername(chat)) ? null : postLink(message);
        ShareAlert alert = new ShareAlert(getParentActivity(), messages, null, ChatObject.isChannelAndNotMegaGroup(chat), link, false, resourceProvider);

        alert.setDelegate(new ShareAlert.ShareAlertDelegate() {
            @Override public boolean didCopy() {
                report(feedEvent(page, message, "forward", "copy_link"));
                return false;
            }
        });
        showDialog(alert);
    }


    private void openGallery(int page, FeedItemCell cell, int index) {
        ArrayList<MessageObject> media = new ArrayList<>(cell.getMedia());
        if (index >= media.size() || getParentActivity() == null) return;
        MessageObject item = media.get(index);
        String kind = FeedReports.mediaKind(item);
        MessageObject post = cell.getMessage();
        FeedTelemetry.Event event = kind != null ? feedEvent(page, post, "open_media", kind) : null;
        MessageObject first = media.get(0);
        PhotoViewer.getInstance().setParentActivity(this);
        boolean opened = PhotoViewer.getInstance().openPhoto(media, index, first.getDialogId(), 0, 0, new PhotoViewer.EmptyPhotoViewerProvider() {
            @Override
            public void willShowInChat(ChatActivity chat) {
                prepareChat(page, post, chat);
            }
            @Override
            public PhotoViewer.PlaceProviderObject getPlaceForPhoto(MessageObject messageObject, TLRPC.FileLocation fileLocation, int index, boolean needPreview, boolean closing) {
                if (messageObject == null) return null;
                for (FeedState state : feeds) {
                    UniversalRecyclerView list = state.list;
                    if (list == null || !list.isAttachedToWindow()) continue;
                    for (int i = 0; i < list.getChildCount(); i++) {
                        View child = list.getChildAt(i);
                        if (!(child instanceof FeedItemCell)) continue;
                        FeedItemCell feedCell = (FeedItemCell) child;
                        ArrayList<MessageObject> cellMedia = feedCell.getMedia();
                        for (int j = 0; j < cellMedia.size(); j++) {
                            MessageObject item = cellMedia.get(j);
                            if (item.getId() != messageObject.getId() || item.getDialogId() != messageObject.getDialogId()) continue;
                            BackupImageView image = feedCell.getGalleryImage(j);
                            if (image == null || !image.isAttachedToWindow() || image.getAlpha() <= 0f) return null;
                            int[] coords = new int[2];
                            image.getLocationInWindow(coords);
                            PhotoViewer.PlaceProviderObject object = new PhotoViewer.PlaceProviderObject();
                            object.viewX = coords[0];
                            object.viewY = coords[1];
                            object.parentView = list;
                            list.getLocationInWindow(coords);
                            object.animatingImageViewYOffset = -coords[1];
                            object.imageReceiver = image.getImageReceiver();
                            object.thumb = object.imageReceiver.getBitmapSafe();
                            object.radius = object.imageReceiver.getRoundRadius(true);
                            object.dialogId = messageObject.getDialogId();
                            object.clipTopAddition = getHeaderHeight();
                            return object;
                        }
                    }
                }
                return null;
            }
        });
        if (opened && event != null) beginTimed(event, true, null);
    }

    private void haptic() {
        try {
            if (fragmentView != null) fragmentView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Exception ignore) {}
    }


    private void setExpandedMode(boolean expanded) {
        if (expandedMode == expanded) return;
        expandedMode = expanded;
        updateModeToggle(true);
        MessagesController.getGlobalMainSettings().edit().putBoolean(EXPANDED_KEY, expanded).apply();
        haptic();
        for (int page = 0; page < feeds.length; page++) anchors[page] = captureCentredAnchor(page);
        float target = expanded ? 1f : 0f;
        for (MorphValue row : rowModes.values()) row.animateTo(target);
        mode.animateTo(target);
    }


    private void toggleRow(int page, FeedItemCell cell) {
        MessageObject message = cell.getMessage();
        FeedState state = feeds[page];
        if (message == null || state.list == null) return;
        String key = postKey(page, message);
        MorphValue row = rowModes.get(key);
        if (row == null) rowModes.put(key, row = new MorphValue(mode.value, mode.target));
        int position = state.list.getChildAdapterPosition(cell);
        if (position != RecyclerView.NO_POSITION) {
            Anchor anchor = new Anchor();
            anchor.position = position;
            anchor.top = cell.getTop();
            anchor.row = row;
            anchor.from = row.value;
            anchors[page] = anchor;
        }
        haptic();
        if (row.target <= .5f) report(feedEvent(page, message, "expand", null));
        row.animateTo(row.target > .5f ? 0f : 1f);
    }

    private void revealMore(int page, MessageObject message) {
        String key = postKey(page, message);
        MorphValue value = showMore.get(key);
        if (value == null || value.target < 1f) report(feedEvent(page, message, "expand", null));
        if (value == null) showMore.put(key, value = new MorphValue(0f, 0f));
        value.animateTo(1f);
    }

    private static String postKey(int page, MessageObject message) {
        return page + "_" + message.getDialogId() + "_" + message.getId();
    }

    private float expandProgress(int page, MessageObject message) {
        MorphValue row = rowModes.get(postKey(page, message));
        return row != null ? row.value : mode.value;
    }

    private boolean isRowExpanded(int page, MessageObject message) {
        MorphValue row = rowModes.get(postKey(page, message));
        return (row != null ? row.target : mode.target) > .5f;
    }

    private boolean isRowMorphing(int page, MessageObject message) {
        MorphValue row = rowModes.get(postKey(page, message));
        return row != null ? row.isRunning() : mode.isRunning();
    }


    private Anchor captureCentredAnchor(int page) {
        UniversalRecyclerView list = feeds[page].list;
        if (list == null || list.getChildCount() == 0 || !list.canScrollVertically(-1)) return null;
        float centre = (list.getHeight() - list.getPaddingBottom()) / 2f;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child.getTop() > centre || child.getBottom() < centre) continue;
            int position = list.getChildAdapterPosition(child);
            if (position == RecyclerView.NO_POSITION) continue;
            Anchor anchor = new Anchor();
            anchor.position = position;
            anchor.centre = centre;
            anchor.midOffset = (child.getTop() + child.getBottom()) / 2f - centre;
            return anchor;
        }
        return null;
    }

    private void applyAnchor(int page) {
        Anchor anchor = anchors[page];
        UniversalRecyclerView list = feeds[page].list;
        if (anchor == null || list == null) return;
        View view = list.layoutManager.findViewByPosition(anchor.position);
        if (view == null) return;
        int top;
        if (anchor.row != null) {
            MorphValue row = anchor.row;
            float travelled = row.target == anchor.from ? 1f : Math.max(0f, Math.min(1f, (row.value - anchor.from) / (row.target - anchor.from)));
            top = Math.round(AndroidUtilities.lerp(anchor.top, Math.max(0, anchor.top), travelled));
        } else {
            int height = view instanceof FeedItemCell ? ((FeedItemCell) view).getMorphHeight() : view.getHeight();
            top = Math.round(anchor.centre + anchor.midOffset - height / 2f);
        }
        list.layoutManager.scrollToPositionWithOffset(anchor.position, top);
    }

    private void onMorphFrame() {
        for (int page = 0; page < feeds.length; page++) {
            UniversalRecyclerView list = feeds[page].list;
            if (list == null) continue;
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                if (child instanceof FeedItemCell) ((FeedItemCell) child).syncProgress();
            }
            applyAnchor(page);
        }
    }

    private void onMorphEnd() {
        if (destroyed) return;
        onMorphFrame();
        if (mode.isRunning()) return;
        boolean running = false;
        for (Iterator<MorphValue> it = rowModes.values().iterator(); it.hasNext(); ) {
            MorphValue row = it.next();
            if (row.isRunning()) running = true;
            else if (row.target == mode.target) it.remove();
        }
        for (MorphValue value : showMore.values()) running |= value.isRunning();
        if (!running) Arrays.fill(anchors, null);
    }

    private boolean isRowSwipeCandidate(boolean forward) {

        if (LocaleController.isRTL != forward) return false;
        UniversalRecyclerView list = searchResultsVisible ? feeds[SEARCH].list : pager != null ? feeds[pager.getCurrentPosition()].list : null;
        return list instanceof FeedList && ((FeedList) list).isSwipeCandidate();
    }


    private void telemetryTick() {
        MainTabsActivity tabs = null;
        if (getParentLayout() != null) for (BaseFragment f : getParentLayout().getFragmentStack()) if (f instanceof MainTabsActivity) tabs = (MainTabsActivity) f;
        boolean selected = tabs != null && tabs.getCurrentVisibleFragment() == this;
        boolean visible = FeedReports.isVisible(tabs) && !FeedReports.hasDialog(this), active = selected && visible;
        boolean viewer = PhotoViewer.hasInstance() && PhotoViewer.getInstance().isVisible();
        timed.tick(visible, active, viewer, FeedReports.top(this));
        if (!selected && wasSelected) timed.end();
        wasSelected = selected;
        boolean counting = false;
        for (int page = 0; page < reads.length; page++) {
            boolean on = visible && FeedReports.isHalfOnScreen(feeds[page].list);
            counting |= on;
            updateReads(page);
            reads[page].tracker.setActive(on);
            reads[page].tracker.tick();
        }
        AndroidUtilities.runOnUIThread(telemetryTick, counting || active ? 100 : 400);
    }


    private void updateReads(int page) {
        if (!useOfficialFeed(feeds[page])) return;
        FeedState state = feeds[page];
        ArrayList<FeedTelemetry.Entry> entries = new ArrayList<>();
        UniversalRecyclerView list = state.list;
        for (int i = 0; list != null && i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);

            if (!(child instanceof FeedItemCell) || ((FeedItemCell) child).getMessage() == null || child.getAlpha() < .5f) continue;
            FeedItemCell cell = (FeedItemCell) child;
            MessageObject post = cell.getMessage();
            float top = list.getTranslationY() + child.getY();
            FeedTelemetry.Attribution rec = slate(state, post);
            FeedTelemetry.Entry entry = FeedTelemetry.inView(post.getDialogId(), postId(state, post), post.messageOwner.grouped_id, top, top + child.getHeight(),
                list.getPaddingTop(), list.getHeight() - Math.max(list.getPaddingBottom(), imeHeight), (rec != null ? rec : NO_SLATE).with(layout(page, cell)));
            if (entry != null) entries.add(entry);
        }
        reads[page].tracker.update(entries);
    }


    private String layout(int page, FeedItemCell cell) {
        MessageObject message = cell.getMessage();
        if (!isRowExpanded(page, message)) return "card";
        MorphValue more = showMore.get(postKey(page, message));
        return cell.canShowMore() && (more == null || more.target < 1f) ? "cut" : "whole";
    }


    private static final FeedTelemetry.Attribution NO_SLATE = new FeedTelemetry.Attribution(null, 0, null);


    private static FeedTelemetry.Attribution slate(FeedState state, MessageObject message) {
        return state.recs.get(readKey(message.messageOwner));
    }


    private static String readKey(TLRPC.Message message) {
        return MessageObject.getDialogId(message) + ":" + (message.grouped_id != 0 ? "g" + message.grouped_id : message.id);
    }


    private static void attribute(FeedState state, List<TLRPC.Message> item, FeedTelemetry.Attribution attribution) {
        if (attribution.id == null) return;
        for (TLRPC.Message m : item) if (m != null && m.peer_id != null && !state.recs.containsKey(readKey(m))) state.recs.put(readKey(m), attribution);
    }


    private static int postId(FeedState state, MessageObject message) {
        Integer id = state.postIds.get(readKey(message.messageOwner));
        return id != null ? id : message.getId();
    }

    private FeedTelemetry.Event feedEvent(int page, MessageObject message, String action, String kind) {
        TLRPC.Chat chat = getMessagesController().getChat(-message.getDialogId());
        return new FeedTelemetry.Event(message.getDialogId(), chat != null && !chat.min ? chat.access_hash : 0, postId(feeds[page], message), action, kind,
            surface(page), slate(feeds[page], message), FeedReports.now(currentAccount), Utilities.random.nextLong());
    }


    private static String surface(int page) {
        return page == SEARCH ? "search" : page == ADDED ? "added" : "feed";
    }


    private void report(FeedTelemetry.Event event) {
        timed.end();
        if (!getMessagesController().isOfficialNewsFeedAllowed()) return;
        FeedReports.event(currentAccount, event);
    }


    private void beginTimed(FeedTelemetry.Event event, boolean media, String ivUrl) {
        if (!getMessagesController().isOfficialNewsFeedAllowed()) return;
        timed.begin(event, media, PhotoViewer.hasInstance() && PhotoViewer.getInstance().isVisible());
        FeedReports.hold(currentAccount, event, ivUrl);
    }

    private static class Anchor {
        int position;

        float centre, midOffset;

        MorphValue row;
        int top;
        float from;
    }


    private final class MorphValue {
        float value, target;
        private SpringAnimation spring;

        MorphValue(float value, float target) {
            this.value = value;
            this.target = target;
        }

        boolean isRunning() {
            return spring != null && spring.isRunning();
        }

        void animateTo(float to) {
            target = to;
            if (spring == null) {
                spring = new SpringAnimation(new FloatValueHolder(value));
                spring.setSpring(new SpringForce(to).setStiffness(MORPH_STIFFNESS).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY));
                spring.setMinimumVisibleChange(1f / 1000f);
                spring.addUpdateListener((animation, v, velocity) -> {
                    value = v;
                    onMorphFrame();
                });
                spring.addEndListener((animation, canceled, v, velocity) -> {
                    value = v;
                    onMorphEnd();
                });
            }
            if (!spring.isRunning()) {
                if (value == to) return;
                spring.setStartValue(value);
            }
            spring.animateToFinalPosition(to);
        }

        void cancel() {
            if (spring != null) spring.cancel();
        }
    }


    private class FeedList extends UniversalRecyclerView implements FeedItemCell.Host {
        private final int page;
        private final int touchSlop;
        private FeedItemCell swipeCell;
        private float swipeDownX, swipeDownY, swipeOffset;
        private boolean swipeCandidate, swiping, swipeReached, swipeExpands;
        private ValueAnimator swipeReturn;

        FeedList(Context context, int page, Utilities.Callback2<ArrayList<UItem>, UniversalAdapter> fillItems, Utilities.Callback5<UItem, View, Integer, Float, Float> onClick, Utilities.Callback5Return<UItem, View, Integer, Float, Float, Boolean> onLongClick) {
            super(context, currentAccount, classGuid, fillItems, onClick, onLongClick, resourceProvider);
            this.page = page;
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override public float getExpandProgress(MessageObject message) {
            return expandProgress(page, message);
        }

        @Override public float getShowMoreProgress(MessageObject message) {
            MorphValue value = showMore.get(postKey(page, message));
            return value != null ? value.value : 0f;
        }

        @Override public boolean onLink(MessageObject message, ClickableSpan span) {


            boolean mention = span instanceof URLSpanUserMention;
            TLRPC.User user = mention ? getMessagesController().getUser(Utilities.parseLong(((URLSpanUserMention) span).getURL())) : null;
            if (mention && user == null) return true;

            String url = mention ? "@" : span instanceof URLSpan && !(span instanceof FormattedDateSpan) ? ((URLSpan) span).getURL() : null;
            String kind = FeedTelemetry.linkKind(url, url != null && Browser.isInternalUrl(url, null));

            boolean repeat = kind != null && timed.event != null && url.equals(timedLink) && SystemClock.uptimeMillis() - timed.start < 1000;
            if (kind != null && !repeat) {
                boolean iv = kind.equals("iv");
                beginTimed(feedEvent(page, message, iv ? "open_iv" : "open_link", iv ? null : kind), false,
                    iv ? Browser.withoutWebAuthTokens(Uri.parse(url)).toString() : null);
                timedLink = url;
            }
            if (!mention) {
                if (url != null && url.startsWith("#")) {
                    if (!repeat) {
                        openSearch();
                        if (searchField != null) {
                            searchField.editText.setText(url);
                            searchField.editText.setSelection(url.length());
                        }
                    }
                    return true;
                }
                return false;
            }
            if (!repeat) getMessagesController().openChatOrProfileWith(user, null, NewsActivity.this, 0, false);
            return true;
        }


        private boolean capturing;

        @Override protected void captureChild(Canvas canvas, View child, long drawingTime) {
            capturing = true;
            super.captureChild(canvas, child, drawingTime);
            capturing = false;
        }

        @Override public boolean drawChild(Canvas canvas, View child, long drawingTime) {
            if (!capturing && child instanceof FeedItemCell && ((FeedItemCell) child).isScrimHidden()) return false;
            return super.drawChild(canvas, child, drawingTime);
        }


        @Override protected boolean canHighlightChildAt(View child, float x, float y) {
            return !(child instanceof FeedItemCell && ((FeedItemCell) child).isInGallery(x, y)) && super.canHighlightChildAt(child, x, y);
        }

        @Override public void onChildAttachedToWindow(View child) {
            super.onChildAttachedToWindow(child);

            if (child instanceof FeedItemCell) ((FeedItemCell) child).syncProgress();
        }

        boolean isSwipeCandidate() {
            return swipeCandidate || swiping;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (handleSwipe(e)) return true;
            return super.onInterceptTouchEvent(e);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (swiping) {
                handleSwipe(e);
                return true;
            }
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN && handleSwipe(e)) {

                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);
                cancel.recycle();
                return true;
            }
            return super.onTouchEvent(e);
        }


        private boolean handleSwipe(MotionEvent e) {
            int action = e.getActionMasked();
            float direction = LocaleController.isRTL ? -1 : 1;
            if (action == MotionEvent.ACTION_DOWN) {
                swipeCandidate = swiping = false;

                float zone = getWidth() * .35f;
                boolean inZone = LocaleController.isRTL ? e.getX() > getWidth() - zone : e.getX() < zone;
                View child = findChildViewUnder(e.getX(), e.getY());
                if (inZone && child instanceof FeedItemCell && getScrollState() == SCROLL_STATE_IDLE && (swipeReturn == null || !swipeReturn.isRunning())) {
                    FeedItemCell cell = (FeedItemCell) child;
                    if (cell.getMessage() != null && !isRowMorphing(page, cell.getMessage())) {
                        swipeCell = cell;
                        swipeCandidate = true;
                        swipeDownX = e.getX();
                        swipeDownY = e.getY();
                    }
                }
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                float dx = (e.getX() - swipeDownX) * direction, dy = e.getY() - swipeDownY;
                if (swiping) {
                    setSwipeOffset(dx);
                    return true;
                }
                if (!swipeCandidate) return false;
                if (dx < -touchSlop || Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                    swipeCandidate = false;
                    return false;
                }
                if (dx > touchSlop && dx > Math.abs(dy) * 1.5f) {
                    swipeCandidate = false;
                    swiping = true;
                    swipeReached = false;
                    swipeExpands = !isRowExpanded(page, swipeCell.getMessage());

                    swipeDownX = e.getX() - touchSlop * direction;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    cancelClickRunnables(true);
                    setSwipeOffset(touchSlop);
                    return true;
                }
                return false;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                swipeCandidate = false;
                if (!swiping) return false;
                swiping = false;
                finishSwipe(action == MotionEvent.ACTION_UP && swipeReached);
                return true;
            }
            return false;
        }

        private void setSwipeOffset(float dx) {
            float threshold = dp(FeedItemCell.SWIPE_THRESHOLD);
            float offset = Math.max(0, dx);
            if (offset > threshold) offset = threshold + (offset - threshold) * .3f;
            swipeOffset = offset;
            boolean reached = offset >= threshold;
            if (reached != swipeReached) {
                swipeReached = reached;
                if (reached) haptic();
            }
            swipeCell.setSwipe(offset, swipeExpands);
        }


        private void finishSwipe(boolean commit) {
            FeedItemCell cell = swipeCell;
            MessageObject message = cell.getMessage();
            boolean expands = swipeExpands;
            if (commit) toggleRow(page, cell);
            if (swipeReturn != null) swipeReturn.cancel();
            swipeReturn = ValueAnimator.ofFloat(swipeOffset, 0f);
            swipeReturn.addUpdateListener(a -> {

                if (cell.getMessage() == message) cell.setSwipe((float) a.getAnimatedValue(), expands);
            });
            swipeReturn.setDuration(commit ? 315 : 300);
            swipeReturn.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            swipeReturn.start();
        }
    }


    private FragmentSearchField createSearchField(Context context) {
        FragmentSearchField field = new FragmentSearchField(context, resourceProvider) {
            @Override public boolean dispatchTouchEvent(MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN && getAlpha() < 0.25f) return false;
                return super.dispatchTouchEvent(ev);
            }
        };
        field.setPadding(dp(4), dp(4), dp(4), dp(4));
        field.setPivotX(0);
        field.setPivotY(0);
        field.editText.setHint(getString(R.string.Search));
        field.editText.setContentDescription(getString(R.string.Search));

        field.setupBlurredBackground(getBaseSimpleGlass().factory.create(field).setColorProvider(BlurredBackgroundProviderImpl.topPanel(resourceProvider)));
        field.setBlurredBackgroundVisibility(0f);
        field.editText.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) openSearch();
        });
        field.setCloseButtonOnClickListener(this::closeSearch);

        field.setCloseButtonHideDuration(80);
        field.editText.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (searching) search(s.toString().trim());
            }
        });
        return field;
    }


    private int getSearchFieldOpenTop() {
        int row = simpleActionBar != null && simpleActionBar.getOccupyStatusBar() ? AndroidUtilities.statusBarHeight : 0;
        return row + (ActionBar.getCurrentActionBarHeight() - dp(DialogsActivity.SEARCH_FIELD_HEIGHT)) / 2;
    }


    private int getSearchFieldTop() {
        return getHeaderHeight() - dp(5);
    }


    private float searchFieldCollapse(int page) {
        int max = dp(DialogsActivity.SEARCH_FIELD_HEIGHT);
        if (page < 0 || page >= SEARCH) return 0;
        UniversalRecyclerView list = feeds[page].list;
        if (list == null || list.getChildCount() == 0) return 0;
        if (list.layoutManager.findFirstVisibleItemPosition() > 0) return max;
        View first = list.layoutManager.findViewByPosition(0);
        if (first == null) return max;
        return Math.max(0, Math.min(max, list.getPaddingTop() - first.getTop()));
    }


    private void updateSearchField() {
        if (searchField == null || pager == null) return;
        int current = pager.getCurrentPosition();
        float position = pager.getPositionAnimated();
        float offset = Math.abs(position - current);
        int next = position > current ? current + 1 : current - 1;
        float collapse = AndroidUtilities.lerp(searchFieldCollapse(current), searchFieldCollapse(next), offset);
        float height = dp(DialogsActivity.SEARCH_FIELD_HEIGHT);
        float top = getSearchFieldTop() - collapse;

        float rowTop = getSearchFieldOpenTop();
        searchField.setTranslationY(AndroidUtilities.lerp(top, rowTop, searchFieldOpen));


        pager.setTranslationY((rowTop - top) * searchFieldOpen);
        float alpha = AndroidUtilities.lerp(1f - collapse / height, 1f, searchFieldOpen);
        searchField.setAlpha(alpha);
        searchField.setVisibility(alpha > 0 ? View.VISIBLE : View.INVISIBLE);
        searchField.setBlurredBackgroundVisibility(searchFieldOpen);

        searchField.setTranslationZ(searchFieldOpen > 0 ? dp(1) : 0);
        float header = 1f - searchFieldOpen;
        if (tabs != null) {


            tabs.setAlpha(header);
        }
        if (headerMenu != null) {
            headerMenu.setAlpha(header);
            headerMenu.setVisibility(header > 0 ? View.VISIBLE : View.INVISIBLE);
            simpleActionBar.setMenuPillAlpha(header);
        }
    }

    private void animateSearchField(boolean open) {
        if (searchFieldAnimator != null) searchFieldAnimator.cancel();
        searchFieldAnimator = ValueAnimator.ofFloat(searchFieldOpen, open ? 1f : 0f);
        searchFieldAnimator.addUpdateListener(a -> {
            searchFieldOpen = (float) a.getAnimatedValue();
            updateSearchField();
        });
        searchFieldAnimator.setDuration(350);
        searchFieldAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        searchFieldAnimator.start();
    }


    private FilterTabsView createTabs(Context context) {
        FilterTabsView view = new FilterTabsView(context, resourceProvider) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int width = 2 * dp(23.5f - 12) + getPaddingLeft() + getPaddingRight(), tabs = 0;
                for (int i = 0; i < getTabsCount(); i++) tabs += getTab(i).getWidth(false) + dp(24);

                final int extra = getTabsCount() > 0 ? Math.round(tabs * .25f / getTabsCount()) : 0;
                int maxAllowed = MeasureSpec.getSize(widthMeasureSpec) - dp(isStandalone() ? 124 : 116);
                if (maxAllowed > 0 && width + tabs + extra * getTabsCount() > maxAllowed && getTabsCount() > 0) {
                    int clampedExtra = Math.max(0, (maxAllowed - width - tabs) / getTabsCount());
                    setExtraTabWidth(clampedExtra);
                    width = Math.min(maxAllowed, width + tabs + clampedExtra * getTabsCount());
                } else {
                    setExtraTabWidth(extra);
                    width += tabs + extra * getTabsCount();
                }
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
            }
            @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
                getParent().requestDisallowInterceptTouchEvent(true);
                return super.onInterceptTouchEvent(ev);
            }
        };
        view.setVerticalIconTabs(true);
        view.setBlurredBackground(getBaseSimpleGlass().factory.create(view)
            .setColorProvider(BlurredBackgroundProviderImpl.topPanelTabs(resourceProvider))
            .setRadius(dp(22))
            .setPadding(dp(6)));
        view.setPadding(0, dp(6), 0, dp(6));
        view.setDelegate(new FilterTabsView.FilterTabsViewDelegate() {
            @Override public void onPageSelected(FilterTabsView.Tab tab, boolean forward) {
                if (pager != null) pager.scrollToPosition(tab.id);
            }
            @Override public void onPageScrolled(float progress) {}
            @Override public void onSamePageSelected() {
                onParentScrollToTop();
            }
            @Override public int getTabCounter(int tabId) {
                return 0;
            }
            @Override public boolean didSelectTab(FilterTabsView.TabView tabView, boolean selected) {
                return false;
            }
            @Override public boolean isTabMenuVisible() {
                return false;
            }
            @Override public void onDeletePressed(int id) {}
            @Override public void onPageReorder(int fromId, int toId) {}
            @Override public boolean canPerformActions() {
                return !searching;
            }
        });
        view.addTab(0, 0, getString(R.string.NewsForYou), false, false, false, "\uD83D\uDC64");
        view.addTab(1, 1, getString(R.string.Added), false, false, false, "\uD83D\uDCF0");
        view.finishAddingTabs(false);
        view.selectTabWithId(0, 1f);
        return view;
    }


    private void syncTabs() {
        if (tabs == null || pager == null || tabs.isAnimatingIndicator()) return;
        int current = pager.getCurrentPosition();
        float position = pager.getPositionAnimated();
        float offset = Math.abs(position - current);
        if (offset < .001f) {
            tabs.selectTabWithId(current, 1f);
        } else {
            tabs.selectTabWithId(position > current ? current + 1 : current - 1, offset);
        }
    }
}
