/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.ProxyRotationController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.proxy.ProxySettings;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.SimpleActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CheckBox2;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.th3nekit.finegram.core.ui.ProxySettingsSheet25;
import com.th3nekit.finegram.net.bypass.FGBypassConfig;
import com.th3nekit.finegram.net.bypass.FGBypassController;
import com.th3nekit.finegram.preferences.NetworkPreferencesEntry;
import com.th3nekit.finegram.net.outbound.FGSubscription;
import com.th3nekit.finegram.net.outbound.FGSubscriptionManager;
import com.th3nekit.finegram.net.outbound.FGSubscriptionOrbitCell;
import com.th3nekit.finegram.net.outbound.FGSubscriptionUi;

public class ProxyListActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private final static boolean IS_PROXY_ROTATION_AVAILABLE = true;
    private static final int MENU_DELETE = 0;
    private static final int MENU_SHARE = 1;
    private static final int MENU_IMPORT_CLIPBOARD = 10;
    private static final int MENU_EXPORT_CLIPBOARD = 11;
    private static final int MENU_DELETE_UNAVAILABLE = 12;
    private static final int MENU_CHECK_ALL = 13;
    private static final int MENU_ADD_MANUAL = 14;
    private static final int MENU_ADD_LINK = 15;
    private static final int MENU_ADD_SUBSCRIPTION = 16;

    private ListAdapter listAdapter;
    private RecyclerListView listView;
    private boolean rowsUpdatePending;
    private final Runnable deferredRowsUpdate = () -> {
        rowsUpdatePending = false;
        updateRows();
    };
    @SuppressWarnings("FieldCanBeLocal")
    private LinearLayoutManager layoutManager;

    private int currentConnectionState;

    private boolean useProxySettings;

    private int rowCount;
    private int routeRow;
    private int panelBottomRow;
    @Keep
    private int useProxyRow;
    private int connectionsHeaderRow;
    private int proxyStartRow;
    private int proxyEndRow;
    @Keep
    private int proxyAddRow;
    private int subscriptionHeaderRow;
    private int subscriptionStartRow;
    private int subscriptionEndRow;
    private List<FGSubscription> subscriptions = Collections.emptyList();
    private final Set<String> expandedSubscriptions = new HashSet<>();
    private final Set<String> busySubscriptions = new HashSet<>();
    private final Map<String, Integer> subscriptionServerOffset = new HashMap<>();
    private int proxyShadowRow;
    private int rotationRow;
    private int rotationTimeoutRow;
    private int rotationTimeoutInfoRow;
    private int deleteAllRow;

    private ActionBarMenuItem addMenuItem;
    private ActionBarMenuItem shareMenuItem;
    private ActionBarMenuItem deleteMenuItem;

    private List<SharedConfig.ProxyInfo> selectedItems = new ArrayList<>();
    private List<SharedConfig.ProxyInfo> proxyList = new ArrayList<>();
    private boolean wasCheckedAllList;

    public class TextDetailProxyCell extends FrameLayout implements Theme.Colorable {

        @Override
        public void updateColors() {
            try {
                if (valueTextView != null && valueTextView.getTag() instanceof Integer) {
                    final int newColor = Theme.getColor((Integer) valueTextView.getTag());
                    if (newColor == color) {
                        return;
                    }
                    color = newColor;
                    valueTextView.setTextColor(color);
                    if (checkDrawable != null) {
                        checkDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        private TextView textView;
        private TextView valueTextView;
        private ImageView checkImageView;
        private SharedConfig.ProxyInfo currentInfo;
        private Drawable checkDrawable;

        private CheckBox2 checkBox;
        private boolean isSelected;
        private boolean isSelectionEnabled;
        private ValueAnimator selectionAnimator;

        private int color;
        private final Paint surfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF surfaceBounds = new RectF();

        public TextDetailProxyCell(Context context) {
            super(context);

            textView = new TextView(context);
            ThemeBind.textColor(textView, Theme.key_windowBackgroundWhiteBlackText);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            textView.setTypeface(AndroidUtilities.bold());
            textView.setIncludeFontPadding(false);
            textView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            textView.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
            textView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            textView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, (LocaleController.isRTL ? 56 : 21), 10, (LocaleController.isRTL ? 21 : 56), 0));

            valueTextView = new TextView(context);
            valueTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            valueTextView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            valueTextView.setIncludeFontPadding(false);
            valueTextView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            valueTextView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            valueTextView.setCompoundDrawablePadding(AndroidUtilities.dp(6));
            valueTextView.setPadding(0, 0, 0, 0);
            addView(valueTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, (LocaleController.isRTL ? 56 : 21), 35, (LocaleController.isRTL ? 21 : 56), 0));

            checkImageView = new ImageView(context);
            checkImageView.setImageDrawable(new ProxySettingsSheet25.Glyph(ProxySettingsSheet25.Glyph.EDIT));
            ThemeBind.colorFilter(checkImageView, Theme.key_windowBackgroundWhiteGrayText3, PorterDuff.Mode.MULTIPLY);
            checkImageView.setScaleType(ImageView.ScaleType.CENTER);
            checkImageView.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), 1));
            checkImageView.setContentDescription(getString(R.string.Edit));
            addView(checkImageView, LayoutHelper.createFrame(48, 48, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, 8, 8, 8, 0));
            checkImageView.setOnClickListener(v -> {
                if (isOwnBypass(currentInfo)) {
                    presentFragment(new NetworkPreferencesEntry());
                } else if (currentInfo.settings.getType() == ProxySettings.Type.OUTBOUND) {
                    com.th3nekit.finegram.net.outbound.FGOutboundUi.editName(ProxyListActivity.this, currentInfo);
                } else {
                    presentFragment(new ProxySettingsActivity(currentInfo));
                }
            });

            checkBox = new CheckBox2(context, 21);
            checkBox.setColor(Theme.key_checkbox, Theme.key_radioBackground, Theme.key_checkboxCheck);
            checkBox.setDrawBackgroundAsArc(14);
            checkBox.setVisibility(GONE);
            checkBox.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(checkBox, LayoutHelper.createFrame(24, 24, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL, 16, 0, 8, 0));

            setWillNotDraw(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int textWidth = Math.max(0, width - AndroidUtilities.dp(isSelectionEnabled ? 120 : 88));
            int textSpec = MeasureSpec.makeMeasureSpec(textWidth, MeasureSpec.EXACTLY);
            int wrapSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            textView.measure(textSpec, wrapSpec);
            valueTextView.measure(textSpec, wrapSpec);
            checkImageView.measure(MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(48), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(48), MeasureSpec.EXACTLY));
            checkBox.measure(MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(24), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(24), MeasureSpec.EXACTLY));
            setMeasuredDimension(width, Math.max(AndroidUtilities.dp(76), textView.getMeasuredHeight() + valueTextView.getMeasuredHeight() + AndroidUtilities.dp(32)));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            int height = bottom - top;
            int leading = AndroidUtilities.dp(isSelectionEnabled ? 56 : 24);
            int textLeft = LocaleController.isRTL ? width - leading - textView.getMeasuredWidth() : leading;
            int textTop = (height - textView.getMeasuredHeight() - valueTextView.getMeasuredHeight() - AndroidUtilities.dp(6)) / 2;
            textView.layout(textLeft, textTop, textLeft + textView.getMeasuredWidth(), textTop + textView.getMeasuredHeight());
            int valueTop = textTop + textView.getMeasuredHeight() + AndroidUtilities.dp(6);
            valueTextView.layout(textLeft, valueTop, textLeft + valueTextView.getMeasuredWidth(), valueTop + valueTextView.getMeasuredHeight());
            int editLeft = LocaleController.isRTL ? AndroidUtilities.dp(16) : width - AndroidUtilities.dp(64);
            int editTop = (height - AndroidUtilities.dp(48)) / 2;
            checkImageView.layout(editLeft, editTop, editLeft + AndroidUtilities.dp(48), editTop + AndroidUtilities.dp(48));
            int checkLeft = LocaleController.isRTL ? width - AndroidUtilities.dp(48) : AndroidUtilities.dp(24);
            int checkTop = (height - AndroidUtilities.dp(24)) / 2;
            checkBox.layout(checkLeft, checkTop, checkLeft + AndroidUtilities.dp(24), checkTop + AndroidUtilities.dp(24));
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setCheckable(true);
            info.setChecked(isSelectionEnabled ? isSelected : currentInfo == SharedConfig.currentProxy);
            info.setText(textView.getText() + ". " + valueTextView.getText());
        }

        public void setProxy(SharedConfig.ProxyInfo proxyInfo) {

            textView.setText(com.exteragram.messenger.proxy.ProxyController.getDisplayName(proxyInfo));
            checkImageView.setContentDescription(getString(isOwnBypass(proxyInfo) ? R.string.Settings : R.string.Edit) + ": " + textView.getText());
            currentInfo = proxyInfo;
            updateStatus();
        }

        public void updateStatus() {
            if (currentInfo == null) {
                return;
            }
            textView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            checkImageView.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText3), PorterDuff.Mode.MULTIPLY));
            Theme.setSelectorDrawableColor(checkImageView.getBackground(), Theme.getColor(Theme.key_listSelector), true);
            boolean current = SharedConfig.currentProxy == currentInfo && useProxySettings;
            boolean dimmed = false;
            CharSequence status = null;
            int colorKey = Theme.key_windowBackgroundWhiteGrayText2;
            if (current) {
                if (isConnected()) {
                    colorKey = Theme.key_windowBackgroundWhiteBlueText6;
                    status = withPing(getString(R.string.Connected));
                    if (!currentInfo.checking && !currentInfo.available) {
                        currentInfo.availableCheckTime = 0;
                    }
                } else {
                    status = getString(currentConnectionState == ConnectionsManager.ConnectionStateWaitingForNetwork ? R.string.WaitingForNetwork : R.string.Connecting);
                }
            } else if (currentInfo.checking) {
                status = getString(R.string.Checking);
            } else if (currentInfo.availableCheckTime != 0) {
                if (currentInfo.available) {
                    colorKey = Theme.key_windowBackgroundWhiteGreenText;
                    status = withPing(getString(R.string.Available));
                } else {
                    colorKey = Theme.key_text_RedRegular;
                    status = getString(R.string.Unavailable);
                    dimmed = true;
                }
            }
            String type = com.exteragram.messenger.proxy.ProxyController.getProxyTypeName(currentInfo);
            if (TextUtils.equals(type, textView.getText())) {
                valueTextView.setText(status);
            } else {
                valueTextView.setText(status == null ? type : type + " · " + status);
            }
            textView.setAlpha(dimmed ? 0.6f : 1f);
            color = Theme.getColor(colorKey);
            valueTextView.setTag(colorKey);
            valueTextView.setTextColor(color);
            if (checkDrawable != null) {
                checkDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
            }
        }

        private String withPing(String status) {
            return hasMeasuredPing(currentInfo) ? status + ", " + LocaleController.formatString("Ping", R.string.Ping, currentInfo.ping) : status;
        }

        public void setSelectionEnabled(boolean enabled, boolean animated) {
            if (selectionAnimator != null) {
                selectionAnimator.cancel();
                selectionAnimator = null;
            }
            isSelectionEnabled = enabled;
            checkImageView.setEnabled(!enabled);
            requestLayout();
            checkBox.setVisibility(enabled || animated ? VISIBLE : GONE);
            checkImageView.setVisibility(!enabled || animated ? VISIBLE : GONE);
            if (!animated) {
                checkBox.setAlpha(enabled ? 1f : 0f);
                checkImageView.setAlpha(enabled ? 0f : 1f);
            } else {
                selectionAnimator = ValueAnimator.ofFloat(checkBox.getAlpha(), enabled ? 1f : 0f);
                selectionAnimator.setDuration(150);
                selectionAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
                selectionAnimator.addUpdateListener(animation -> {
                    float value = (float) animation.getAnimatedValue();
                    checkBox.setAlpha(value);
                    checkImageView.setAlpha(1f - value);
                });
                selectionAnimator.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        checkBox.setVisibility(isSelectionEnabled ? VISIBLE : GONE);
                        checkImageView.setVisibility(isSelectionEnabled ? GONE : VISIBLE);
                    }
                });
                selectionAnimator.start();
            }
            invalidate();
        }

        public void setItemSelected(boolean selected, boolean animated) {
            if (selected == isSelected && animated) {
                return;
            }
            isSelected = selected;
            checkBox.setChecked(selected, animated);
        }

        public void setChecked(boolean checked) {
            if (checked) {
                if (checkDrawable == null) {
                    checkDrawable = getResources().getDrawable(R.drawable.proxy_check).mutate();
                }
                if (checkDrawable != null) {
                    int checkSize = Math.min(AndroidUtilities.dp(11), Math.round(valueTextView.getTextSize() * .72f));
                    checkDrawable.setBounds(0, 0, checkSize, checkSize);
                    checkDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
                }
                if (LocaleController.isRTL) {
                    valueTextView.setCompoundDrawables(null, null, checkDrawable, null);
                } else {
                    valueTextView.setCompoundDrawables(checkDrawable, null, null, null);
                }
            } else {
                valueTextView.setCompoundDrawables(null, null, null, null);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            updateStatus();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (selectionAnimator != null) {
                selectionAnimator.cancel();
                selectionAnimator = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean active = currentInfo != null && currentInfo == SharedConfig.currentProxy && useProxySettings && !isSelectionEnabled;
            float side = AndroidUtilities.dp(14);
            float gap = AndroidUtilities.dp(3);
            float radius = AndroidUtilities.dp(20);
            surfaceBounds.set(side, gap, getMeasuredWidth() - side, getMeasuredHeight() - gap);
            surfacePaint.setStyle(Paint.Style.FILL);
            surfacePaint.setColor(active
                    ? com.th3nekit.finegram.preferences.helpers.FGM3Expressive.primaryContainer(null)
                    : com.th3nekit.finegram.preferences.helpers.FGM3Expressive.container(null));
            canvas.drawRoundRect(surfaceBounds, radius, radius, surfacePaint);
            if (active) {
                float stroke = AndroidUtilities.dpf2(2f);
                surfaceBounds.inset(stroke / 2f, stroke / 2f);
                surfacePaint.setStyle(Paint.Style.STROKE);
                surfacePaint.setStrokeWidth(stroke);
                surfacePaint.setColor(com.th3nekit.finegram.preferences.helpers.FGM3Expressive.primary(null));
                canvas.drawRoundRect(surfaceBounds, radius - stroke / 2f, radius - stroke / 2f, surfacePaint);
                surfacePaint.setStyle(Paint.Style.FILL);
            }
        }
    }

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();

        SharedConfig.loadProxyList();
        currentConnectionState = ConnectionsManager.getInstance(currentAccount).getConnectionState();

        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.proxyChangedByRotation);
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.proxySettingsChanged);
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.proxyCheckDone);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.didUpdateConnectionState);

        final SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        useProxySettings = preferences.getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();

        updateRows();

        if (com.th3nekit.finegram.net.outbound.FGOutboundUi.isAvailable()) {
            FGSubscriptionManager.getInstance().load(result -> {
                if (isFinished) return;
                updateRows();
                if (!result.success && fragmentView != null) FGSubscriptionUi.report(this, result);
            });
        }

        return true;
    }

    @Override
    public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(deferredRowsUpdate);
        rowsUpdatePending = false;
        super.onFragmentDestroy();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.proxyChangedByRotation);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.proxySettingsChanged);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.proxyCheckDone);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.didUpdateConnectionState);
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(getString(R.string.ProxySettings));
        if (parentLayout != null && parentLayout.isLayersLayout()) {
            simpleActionBar.setOccupyStatusBar(false);
        }

        listAdapter = new ListAdapter(context);

        fragmentView = new FrameLayout(context);
        FrameLayout frameLayout = (FrameLayout) fragmentView;
        fragmentView.setBackgroundColor(com.th3nekit.finegram.preferences.helpers.FGM3Expressive.canvas(null));

        listView = new RecyclerListView(context);
        listView.setSelectorRadius(AndroidUtilities.dp(18));
        listView.setClipToPadding(false);
        ((DefaultItemAnimator) listView.getItemAnimator()).setDelayAnimations(false);
        ((DefaultItemAnimator) listView.getItemAnimator()).setTranslationInterpolator(CubicBezierInterpolator.DEFAULT);
        listView.setVerticalScrollBarEnabled(false);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));
        listView.setAdapter(listAdapter);
        updateRows();
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE && rowsUpdatePending) {
                    AndroidUtilities.cancelRunOnUIThread(deferredRowsUpdate);
                    AndroidUtilities.runOnUIThread(deferredRowsUpdate);
                }
            }
        });
        listView.setOnItemClickListener((view, position) -> {
            if (position == routeRow) {
                openConnection(SharedConfig.currentProxy);
            } else if (position == rotationRow) {
                SharedConfig.proxyRotationEnabled = !SharedConfig.proxyRotationEnabled;
                ProxySettingsSheet25.ToggleCell textCheckCell = (ProxySettingsSheet25.ToggleCell) view;
                textCheckCell.setChecked(SharedConfig.proxyRotationEnabled, true);
                SharedConfig.saveConfig();

                updateRows();
            } else if (position >= proxyStartRow && position < proxyEndRow) {
                SharedConfig.ProxyInfo info = proxyList.get(position - proxyStartRow);
                if (!selectedItems.isEmpty()) {
                    listAdapter.toggleSelected(position);
                } else {
                    selectProxy(info);
                }
            } else if (position == rotationTimeoutRow) {
                ArrayList<Integer> options = new ArrayList<>(ProxyRotationController.ROTATION_TIMEOUTS);
                String[] values = new String[options.size()];
                for (int i = 0; i < options.size(); i++) {
                    values[i] = LocaleController.formatString(R.string.ProxyRotationTimeoutSeconds, options.get(i));
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle(getString(R.string.UseProxyRotation));
                builder.setItems(values, (dialog, which) -> {
                    SharedConfig.proxyRotationTimeout = which;
                    SharedConfig.saveConfig();
                    listAdapter.notifyItemChanged(rotationTimeoutRow);
                });
                showDialog(builder.create());
            } else if (position == proxyAddRow) {
                addMenuItem.toggleSubMenu();
            } else if (position == deleteAllRow) {
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setMessage(subscriptions.isEmpty() ? getString(R.string.DeleteAllProxiesConfirm) : FGSubscriptionUi.text("FG_Subscription_DeleteManualInfo"));
                builder.setNegativeButton(getString(R.string.Cancel), null);
                builder.setTitle(getString(R.string.DeleteProxyTitle));
                builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
                    for (SharedConfig.ProxyInfo info : proxyList) {
                        SharedConfig.deleteProxy(info);
                    }
                    useProxySettings = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();
                    notifyProxySettingsChanged();
                    updateRows();
                    if (listAdapter != null) {
                        listAdapter.notifyItemChanged(useProxyRow, ListAdapter.PAYLOAD_CHECKED_CHANGED);
                        listAdapter.clearSelected();
                    }
                });
                AlertDialog dialog = builder.create();
                showDialog(dialog);
                TextView button = (TextView) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
                if (button != null) {
                    ThemeBind.textColor(button, Theme.key_text_RedBold);
                }
            }
        });
        listView.setOnItemLongClickListener((view, position) -> {
            if (position >= proxyStartRow && position < proxyEndRow) {
                listAdapter.toggleSelected(position);
                return true;
            }
            return false;
        });

        SimpleActionBarMenu menu = simpleActionBar.createMenu();
        addMenuItem = menu.addItem(0, R.drawable.msg_add);
        addMenuItem.setContentDescription(getString(R.string.AddProxy));
        addMenuItem.addSubItem(MENU_ADD_MANUAL, R.drawable.msg_edit, getString(R.string.FG_ProxyAddManual));
        if (com.th3nekit.finegram.net.outbound.FGOutboundUi.isAvailable()) {
            addMenuItem.addSubItem(MENU_ADD_LINK, R.drawable.msg_link, getString(R.string.FG_ProxyAddLink));
            addMenuItem.addSubItem(MENU_ADD_SUBSCRIPTION, R.drawable.msg_retry, FGSubscriptionUi.text("FG_Subscription_Add"));
        }
        addMenuItem.addSubItem(MENU_IMPORT_CLIPBOARD, R.drawable.msg_copy, getString(R.string.FG_ProxyImportClipboard));

        ActionBarMenuItem toolsMenuItem = menu.addItem(0, R.drawable.ic_ab_other);
        toolsMenuItem.setContentDescription(getString(R.string.AccDescrMoreOptions));
        toolsMenuItem.addSubItem(MENU_CHECK_ALL, R.drawable.msg_retry, getString(R.string.FG_ProxyCheckAll));
        toolsMenuItem.addSubItem(MENU_EXPORT_CLIPBOARD, R.drawable.msg_share, getString(R.string.FG_ProxyExportClipboard));
        toolsMenuItem.addSubItem(MENU_DELETE_UNAVAILABLE, R.drawable.msg_delete, getString(R.string.FG_ProxyDeleteUnavailable));

        SimpleActionBarMenu actionMode = simpleActionBar.createActionMode();

        shareMenuItem = actionMode.addItemWithWidth(MENU_SHARE, R.drawable.msg_share, AndroidUtilities.dp(54));
        shareMenuItem.setContentDescription(getString(R.string.StickersShare));
        deleteMenuItem = actionMode.addItemWithWidth(MENU_DELETE, R.drawable.msg_delete, AndroidUtilities.dp(54));
        deleteMenuItem.setContentDescription(getString(R.string.Delete));

        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                switch (id) {
                    case MENU_ADD_MANUAL:
                        presentFragment(new ProxySettingsActivity());
                        break;
                    case MENU_ADD_LINK:
                        com.th3nekit.finegram.net.outbound.FGOutboundUi.askForLink(ProxyListActivity.this);
                        break;
                    case MENU_ADD_SUBSCRIPTION:
                        FGSubscriptionUi.add(ProxyListActivity.this, ProxyListActivity.this::subscriptionsChanged);
                        break;
                    case MENU_CHECK_ALL:
                        checkAllProxies();
                        break;
                    case MENU_IMPORT_CLIPBOARD:
                        importProxiesFromClipboard();
                        break;
                    case MENU_EXPORT_CLIPBOARD:
                        exportProxiesToClipboard();
                        break;
                    case MENU_DELETE_UNAVAILABLE:
                        deleteUnavailableProxies();
                        break;
                    case -1:
                        if (selectedItems.isEmpty()) {
                            finishFragment();
                        } else {
                            listAdapter.clearSelected();
                        }
                        break;
                    case MENU_DELETE:
                        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                        builder.setMessage(getString(selectedItems.size() > 1 ? R.string.DeleteProxyMultiConfirm : R.string.DeleteProxyConfirm));
                        builder.setNegativeButton(getString(R.string.Cancel), null);
                        builder.setTitle(getString(R.string.DeleteProxyTitle));
                        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
                            for (SharedConfig.ProxyInfo info : selectedItems) {
                                SharedConfig.deleteProxy(info);
                            }
                            if (SharedConfig.currentProxy == null) {
                                useProxySettings = false;
                            }
                            notifyProxySettingsChanged();
                            updateRows();
                            if (listAdapter != null) {
                                if (SharedConfig.currentProxy == null) {
                                    listAdapter.notifyItemChanged(useProxyRow, ListAdapter.PAYLOAD_CHECKED_CHANGED);
                                }
                                listAdapter.clearSelected();
                            }
                        });
                        AlertDialog dialog = builder.create();
                        showDialog(dialog);
                        TextView button = (TextView) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
                        if (button != null) {
                            ThemeBind.textColor(button, Theme.key_text_RedBold);
                        }
                        break;
                    case MENU_SHARE:
                        if (selectedItems.isEmpty()) break;
                        boolean canShare = true;
                        for (SharedConfig.ProxyInfo info : selectedItems) {
                            if (!com.exteragram.messenger.proxy.ProxyController.canShareProxy(info)) {
                                canShare = false;
                                break;
                            }
                        }
                        if (!canShare) break;
                        StringBuilder links = new StringBuilder();
                        for (SharedConfig.ProxyInfo info : selectedItems) {
                            if (links.length() > 0) {
                                links.append("\n\n");
                            }
                            links.append(info.settings.getLink());
                        }

                        Intent shareIntent = new Intent(Intent.ACTION_SEND);
                        shareIntent.setType("text/plain");
                        shareIntent.putExtra(Intent.EXTRA_TEXT, links.toString());
                        Intent chooserIntent = Intent.createChooser(shareIntent, getString(selectedItems.size() > 1 ? R.string.ShareLinks : R.string.ShareLink));
                        chooserIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(chooserIntent);

                        if (listAdapter != null) {
                            listAdapter.clearSelected();
                        }
                        break;
                }
            }
        });

        return fragmentView;
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (!selectedItems.isEmpty()) {
            if (invoked) listAdapter.clearSelected();
            return false;
        }
        return super.onBackPressed(invoked);
    }

    private void updateRows() {
        if (isFinished) return;
        if (listView != null && (listView.isComputingLayout()
                || listView.getScrollState() != RecyclerView.SCROLL_STATE_IDLE)) {
            if (!rowsUpdatePending) {
                rowsUpdatePending = true;
                if (listView.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                    AndroidUtilities.runOnUIThread(deferredRowsUpdate, 16);
                }
            }
            return;
        }
        if (rowsUpdatePending) {
            AndroidUtilities.cancelRunOnUIThread(deferredRowsUpdate);
            rowsUpdatePending = false;
        }
        long[] previousRows = listAdapter == null ? null : listAdapter.snapshot();
        subscriptions = com.th3nekit.finegram.net.outbound.FGOutboundUi.isAvailable()
                ? new ArrayList<>(FGSubscriptionManager.getInstance().list()) : Collections.emptyList();
        rowCount = 0;
        routeRow = rowCount++;
        useProxyRow = rowCount++;
        connectionsHeaderRow = rowCount++;

        proxyList.clear();
        for (SharedConfig.ProxyInfo info : SharedConfig.proxyList) {
            if (!FGSubscriptionManager.getInstance().isManaged(info)) proxyList.add(info);
        }

        boolean checking = false;
        if (!wasCheckedAllList) {
            for (SharedConfig.ProxyInfo info : proxyList) {
                if (info.checking || info.availableCheckTime == 0) {
                    checking = true;
                    break;
                }
            }
            if (!checking) {
                wasCheckedAllList = true;
            }
        }

        boolean isChecking = checking;
        Collections.sort(proxyList, (o1, o2) -> {
            long bias1 = SharedConfig.currentProxy == o1 ? -200000 : 0;
            if (!o1.available) {
                bias1 += 100000;
            }
            long bias2 = SharedConfig.currentProxy == o2 ? -200000 : 0;
            if (!o2.available) {
                bias2 += 100000;
            }
            return Long.compare(isChecking && o1 != SharedConfig.currentProxy ? SharedConfig.proxyList.indexOf(o1) * 10000L : o1.ping + bias1,
                    isChecking && o2 != SharedConfig.currentProxy ? SharedConfig.proxyList.indexOf(o2) * 10000L : o2.ping + bias2);
        });

        if (!proxyList.isEmpty()) {
            proxyStartRow = rowCount;
            rowCount += proxyList.size();
            proxyEndRow = rowCount;
        } else {
            proxyStartRow = -1;
            proxyEndRow = -1;
        }
        if (useProxySettings && SharedConfig.currentProxy != null && SharedConfig.proxyList.size() > 1 && IS_PROXY_ROTATION_AVAILABLE) {
            rotationRow = rowCount++;
            if (SharedConfig.proxyRotationEnabled) {
                rotationTimeoutRow = rowCount++;
                rotationTimeoutInfoRow = rowCount++;
            } else {
                rotationTimeoutRow = -1;
                rotationTimeoutInfoRow = -1;
            }
        } else {
            rotationRow = -1;
            rotationTimeoutRow = -1;
            rotationTimeoutInfoRow = -1;
        }
        proxyShadowRow = rowCount++;
        subscriptionHeaderRow = subscriptions.isEmpty() ? -1 : rowCount++;
        subscriptionStartRow = rowCount;
        rowCount += subscriptions.size();
        subscriptionEndRow = rowCount;
        proxyAddRow = proxyList.isEmpty() && subscriptions.isEmpty() ? rowCount++ : -1;
        if (proxyList.size() >= 10) {
            deleteAllRow = rowCount++;
        } else {
            deleteAllRow = -1;
        }
        panelBottomRow = rowCount++;
        checkProxyList();
        if (previousRows != null) {
            listAdapter.applyChanges(previousRows);
        }
    }

    private void notifyProxySettingsChanged() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.proxySettingsChanged);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.proxySettingsChanged);
    }

    private boolean isConnected() {
        return currentConnectionState == ConnectionsManager.ConnectionStateConnected || currentConnectionState == ConnectionsManager.ConnectionStateUpdating;
    }

    private void checkAllProxies() {
        for (SharedConfig.ProxyInfo info : SharedConfig.proxyList) {
            if (!info.checking) info.availableCheckTime = 0;
        }
        wasCheckedAllList = false;
        checkProxyList();
        updateProxyStatus(null);
    }

    private void openConnection(SharedConfig.ProxyInfo info) {
        if (info == null) return;
        if (isOwnBypass(info)) {
            presentFragment(new NetworkPreferencesEntry());
        } else {
            presentFragment(new com.th3nekit.finegram.core.ui.proxy.ProxyConnectionActivity(currentAccount, info));
        }
    }

    private void checkProxyList() {
        List<SharedConfig.ProxyInfo> all = new ArrayList<>(SharedConfig.proxyList);
        for (SharedConfig.ProxyInfo proxyInfo : all) {
            if (proxyInfo.checking || (proxyInfo.availableCheckTime != 0
                    && SystemClock.elapsedRealtime() - proxyInfo.availableCheckTime < 2 * 60 * 1000)) {
                continue;
            }
            proxyInfo.checking = true;
            final ProxySettings settings = proxyInfo.settings;
            final long generation = ++proxyInfo.proxyCheckGeneration;
            ConnectionsManager.getInstance(currentAccount).checkProxy(settings, time -> AndroidUtilities.runOnUIThread(() -> {
                if (proxyInfo.settings != settings || proxyInfo.proxyCheckGeneration != generation) return;
                proxyInfo.availableCheckTime = SystemClock.elapsedRealtime();
                proxyInfo.checking = false;
                if (time == -1) {
                    proxyInfo.available = false;
                    proxyInfo.ping = 0;
                } else {
                    proxyInfo.ping = time;
                    proxyInfo.available = true;
                }
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyCheckDone, proxyInfo);
            }));
        }
    }

    private void toggleProxy() {
        if (isFinished) return;
        if (SharedConfig.currentProxy == null) {
            if (!SharedConfig.proxyList.isEmpty()) {
                SharedConfig.currentProxy = SharedConfig.proxyList.get(0);

                if (!useProxySettings) {
                    SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
                    SharedConfig.currentProxy.settings.toSharedPreferences(editor);
                    editor.commit();
                }
            } else {
                presentFragment(new ProxySettingsActivity());
                return;
            }
        }
        if (isOwnBypass(SharedConfig.currentProxy)) {
            setBypassEnabled(!useProxySettings);
            return;
        }
        useProxySettings = !useProxySettings;
        updateRows();

        synchronized (SharedConfig.getProxyListSync()) {
            SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
            editor.putBoolean("proxy_enabled", useProxySettings);
            editor.apply();
            ConnectionsManager.setProxySettings(useProxySettings, SharedConfig.currentProxy.settings);
        }
        notifyProxySettingsChanged();

        updateProxyStatus(null);
    }

    private void bindToggles(ProxySettingsSheet25.TogglePairCell cell) {
        cell.bind(useProxySettings, FGBypassConfig.enabled, this::toggleProxy, () -> {
            if (!isFinished) setBypassEnabled(!FGBypassConfig.enabled);
        });
    }

    private void subscriptionsChanged() {
        if (!isFinished) {
            useProxySettings = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();
            updateRows();
        }
    }

    private void refreshSubscription(FGSubscription source) {
        if (!busySubscriptions.add(source.id)) return;
        updateRows();
        FGSubscriptionManager.getInstance().refresh(source.id, result -> {
            busySubscriptions.remove(source.id);
            subscriptionsChanged();
            FGSubscriptionUi.report(this, result);
        });
    }

    private void selectProxy(SharedConfig.ProxyInfo info) {
        if (isFinished || !SharedConfig.proxyList.contains(info)) return;
        if (isOwnBypass(info) || useProxySettings && info == SharedConfig.currentProxy) {
            openConnection(info);
            return;
        }
        if (!selectedItems.isEmpty()) listAdapter.clearSelected();
        useProxySettings = true;
        synchronized (SharedConfig.getProxyListSync()) {
            SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
            info.settings.toSharedPreferences(editor);
            editor.putBoolean("proxy_enabled", true);
            editor.apply();
            SharedConfig.currentProxy = info;
            ConnectionsManager.setProxySettings(true, info.settings);
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        updateRows();
        updateProxyStatus(null);
    }

    private void bindSubscription(FGSubscriptionOrbitCell cell, FGSubscription source) {
        boolean expanded = expandedSubscriptions.contains(source.id);
        cell.bind(source, expanded, busySubscriptions.contains(source.id), () -> refreshSubscription(source),
                () -> FGSubscriptionUi.edit(this, source, this::subscriptionsChanged),
                () -> FGSubscriptionUi.confirmRemove(this, source, this::subscriptionsChanged), () -> {
                    if (!expandedSubscriptions.remove(source.id)) expandedSubscriptions.add(source.id);
                    updateRows();
                });
        List<View> views = new ArrayList<>();
        List<SharedConfig.ProxyInfo> servers = expanded ? FGSubscriptionManager.getInstance().servers(source.id) : Collections.emptyList();
        int offset = subscriptionServerOffset.getOrDefault(source.id, 0);
        int start = offset < servers.size() ? offset : 0;
        int limit = Math.min(servers.size(), start + 8);
        for (int i = start; i < limit; i++) {
            SharedConfig.ProxyInfo server = servers.get(i);
            TextDetailProxyCell row = new TextDetailProxyCell(cell.getContext());
            row.setProxy(server);
            row.setChecked(server == SharedConfig.currentProxy);
            row.setOnClickListener(v -> selectProxy(server));
            views.add(row);
        }
        if (start > 0) {
            TextView previous = new TextView(cell.getContext());
            previous.setText(FGSubscriptionUi.text("FG_Subscription_PreviousServers"));
            previous.setTextSize(14);
            previous.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText6));
            previous.setGravity(Gravity.CENTER);
            previous.setMinHeight(AndroidUtilities.dp(48));
            previous.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), 2));
            previous.setOnClickListener(v -> {
                subscriptionServerOffset.put(source.id, Math.max(0, start - 8));
                updateRows();
            });
            views.add(previous);
        }
        cell.setServerViews(views, limit < servers.size(), () -> {
            subscriptionServerOffset.put(source.id, limit);
            updateRows();
        });
    }

    private void importProxiesFromClipboard() {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        ClipboardManager clipboard = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        String clipText = null;
        if (clipboard != null && clipboard.hasPrimaryClip()) {
            ClipData clip = clipboard.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence cs = clip.getItemAt(0).coerceToText(ctx);
                if (cs != null) clipText = cs.toString();
            }
        }
        if (TextUtils.isEmpty(clipText)) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.FG_ProxyImportEmpty)).show();
            return;
        }
        Pattern pattern = Pattern.compile("(?:tg://|https?://t\\.me/)(?:proxy|socks)\\?[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(clipText);
        int added = 0;
        while (matcher.find()) {
            try {
                Uri uri = Uri.parse(matcher.group());
                String host = uri.getHost();
                String path = uri.getPath();
                boolean isSocks = "socks".equalsIgnoreCase(host) || (path != null && path.toLowerCase(Locale.ROOT).startsWith("/socks"));
                boolean isProxy = "proxy".equalsIgnoreCase(host) || (path != null && path.toLowerCase(Locale.ROOT).startsWith("/proxy"));
                if (!isSocks && !isProxy) continue;

                String server = uri.getQueryParameter("server");
                String portStr = uri.getQueryParameter("port");
                if (TextUtils.isEmpty(server)) continue;
                server = server.trim();
                int port = isSocks ? 1080 : 443;
                if (!TextUtils.isEmpty(portStr)) {
                    try {
                        port = Integer.parseInt(portStr.trim());
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                }
                if (port <= 0 || port > 65535) continue;

                String user = isSocks ? uri.getQueryParameter("user") : "";
                String pass = isSocks ? uri.getQueryParameter("pass") : "";
                String secret = isProxy ? uri.getQueryParameter("secret") : "";
                if (user == null) user = "";
                if (pass == null) pass = "";
                if (secret == null) secret = "";
                if (isProxy && TextUtils.isEmpty(secret)) continue;

                int before = SharedConfig.proxyList.size();
                SharedConfig.addProxy(new SharedConfig.ProxyInfo(server, port, user, pass, secret));
                if (SharedConfig.proxyList.size() > before) {
                    added++;
                }
            } catch (Exception ignored) {
            }
        }
        if (added > 0) {
            SharedConfig.saveProxyList();
            updateRows();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, LocaleController.formatString(R.string.FG_ProxyImportDone, added)).show();
        } else {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.FG_ProxyImportEmpty)).show();
        }
    }

    private void exportProxiesToClipboard() {
        StringBuilder sb = new StringBuilder();
        for (SharedConfig.ProxyInfo info : proxyList) {
            if (!com.exteragram.messenger.proxy.ProxyController.canShareProxy(info)) continue;
            String link = info.getLink();
            if (TextUtils.isEmpty(link)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(link);
        }
        if (sb.length() == 0) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.FG_ProxyImportEmpty)).show();
            return;
        }
        AndroidUtilities.addToClipboard(sb.toString());
        BulletinFactory.of(this).createSimpleBulletin(R.raw.copy, getString(R.string.FG_ProxyExportDone)).show();
    }

    private void deleteUnavailableProxies() {
        ArrayList<SharedConfig.ProxyInfo> toRemove = new ArrayList<>();
        for (SharedConfig.ProxyInfo info : proxyList) {
            if (isOwnBypass(info)) continue;
            if (info.availableCheckTime != 0 && !info.available) {
                toRemove.add(info);
            }
        }
        if (toRemove.isEmpty()) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.FG_ProxyDeleteUnavailableNone)).show();
            return;
        }
        for (SharedConfig.ProxyInfo info : toRemove) {
            SharedConfig.deleteProxy(info);
        }
        if (SharedConfig.currentProxy == null) {
            useProxySettings = false;
        }
        notifyProxySettingsChanged();
        updateRows();
        if (listAdapter != null) {
            listAdapter.clearSelected();
        }
        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete, LocaleController.formatString(R.string.FG_ProxyDeleteUnavailableDone, toRemove.size())).show();
    }

    private void setBypassEnabled(boolean enabled) {
        FGBypassController.getInstance().setEnabled(enabled);
        useProxySettings = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();
        updateRows();
    }

    private static boolean isOwnBypass(SharedConfig.ProxyInfo proxy) {
        return proxy != null
                && com.th3nekit.finegram.net.bypass.ProxyApplier.isOwnedProxy(proxy.settings);
    }

    @Override
    protected void onDialogDismiss(Dialog dialog) {
        DownloadController.getInstance(currentAccount).checkAutodownloadSettings();
    }

    @Override
    public void onResume() {
        super.onResume();
        useProxySettings = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();
        currentConnectionState = ConnectionsManager.getInstance(currentAccount).getConnectionState();
        updateRows();
    }

    public void appendNavigationDiagnostics(StringBuilder state) {
        if (listView != null) {
            state.append("{rows=").append(rowCount)
                    .append(" list=").append(listView.getWidth()).append('x').append(listView.getHeight())
                    .append(" children=").append(listView.getChildCount())
                    .append(" layout=").append(listView.isComputingLayout())
                    .append(" suppressed=").append(listView.isLayoutSuppressed())
                    .append(" scroll=").append(listView.getScrollState())
                    .append(" canScroll=").append(listView.canScrollVertically(-1)).append('/').append(listView.canScrollVertically(1))
                    .append('}');
        }
    }

    private static boolean hasMeasuredPing(SharedConfig.ProxyInfo info) {
        return info != null && !info.checking && info.available && info.availableCheckTime != 0 && info.ping >= 0;
    }

    private void bindRoute(ProxySettingsSheet25.RouteHeader header) {
        SharedConfig.ProxyInfo info = SharedConfig.currentProxy;
        boolean connected = isConnected();
        boolean enabled = useProxySettings && info != null;
        CharSequence title = info == null ? getString(R.string.FG_Proxy_HeroTitle) : com.exteragram.messenger.proxy.ProxyController.getDisplayName(info);
        String status = getString(currentConnectionState == ConnectionsManager.ConnectionStateWaitingForNetwork ? R.string.WaitingForNetwork : connected ? R.string.FG_ProxyOnline : R.string.Connecting);
        if (!enabled) {
            status = getString(R.string.MenuProxyDisabled) + " · " + status;
        } else if (connected && hasMeasuredPing(info)) {
            status = status + " · " + LocaleController.formatString("Ping", R.string.Ping, info.ping);
        }
        int colorKey = connected ? Theme.key_windowBackgroundWhiteBlueText6 : Theme.key_windowBackgroundWhiteGrayText2;
        header.bind(title, status, colorKey, enabled, connected);
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        updateProxyTheme();
    }

    private void updateProxyTheme() {
        if (listView == null) {
            return;
        }
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (child instanceof ProxySettingsSheet25.Themed) {
                ((ProxySettingsSheet25.Themed) child).updateColors();
            } else if (child instanceof TextDetailProxyCell) {
                ((TextDetailProxyCell) child).updateStatus();
                child.invalidate();
            }
        }
        updateProxyStatus(null);
        listView.invalidate();
    }

    private void updateProxyStatus(SharedConfig.ProxyInfo proxyInfo) {
        currentConnectionState = ConnectionsManager.getInstance(currentAccount).getConnectionState();
        if (listView == null) {
            return;
        }
        for (int i = 0; i < listView.getChildCount(); i++) {
            View view = listView.getChildAt(i);
            if (view instanceof ProxySettingsSheet25.RouteHeader) {
                bindRoute((ProxySettingsSheet25.RouteHeader) view);
            }
            updateProxyCell(view, proxyInfo);
        }
    }

    private void updateProxyCell(View view, SharedConfig.ProxyInfo proxyInfo) {
        if (view instanceof TextDetailProxyCell) {
            TextDetailProxyCell cell = (TextDetailProxyCell) view;
            if (cell.currentInfo == null || proxyInfo != null && cell.currentInfo != proxyInfo) return;
            cell.setChecked(cell.currentInfo == SharedConfig.currentProxy);
            cell.updateStatus();
            cell.invalidate();
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) updateProxyCell(group.getChildAt(i), proxyInfo);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxyChangedByRotation) {
            useProxySettings = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();
            updateProxyStatus(null);
            updateRows();
        } else if (id == NotificationCenter.proxySettingsChanged) {
            useProxySettings = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && !SharedConfig.proxyList.isEmpty();
            currentConnectionState = ConnectionsManager.getInstance(currentAccount).getConnectionState();
            updateRows();
        } else if (id == NotificationCenter.didUpdateConnectionState) {
            int state = ConnectionsManager.getInstance(account).getConnectionState();
            if (currentConnectionState != state) {
                currentConnectionState = state;
                if (listView != null) {
                    updateProxyStatus(SharedConfig.currentProxy);

                    if (currentConnectionState == ConnectionsManager.ConnectionStateConnected) {
                        updateRows();
                    }
                }
            }
        } else if (id == NotificationCenter.proxyCheckDone) {
            if (listView != null) {
                SharedConfig.ProxyInfo proxyInfo = (SharedConfig.ProxyInfo) args[0];
                updateProxyStatus(proxyInfo);

                boolean checking = false;
                if (!wasCheckedAllList) {
                    for (SharedConfig.ProxyInfo info : proxyList) {
                        if (info.checking || info.availableCheckTime == 0) {
                            checking = true;
                            break;
                        }
                    }
                    if (!checking) {
                        wasCheckedAllList = true;
                        updateRows();
                    }
                }
            }
        }
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final static int VIEW_TYPE_SHADOW = 0,
            VIEW_TYPE_TEXT_SETTING = 1,
            VIEW_TYPE_HEADER = 2,
            VIEW_TYPE_TEXT_CHECK = 3,
            VIEW_TYPE_INFO = 4,
            VIEW_TYPE_PROXY_DETAIL = 5,
            VIEW_TYPE_TIMEOUT = 6,
            VIEW_TYPE_ROUTE = 8,
            VIEW_TYPE_PRIMARY = 10,
            VIEW_TYPE_BOTTOM = 11,
            VIEW_TYPE_SUBSCRIPTION = 12;

        public static final int PAYLOAD_CHECKED_CHANGED = 0;
        public static final int PAYLOAD_SELECTION_CHANGED = 1;
        public static final int PAYLOAD_SELECTION_MODE_CHANGED = 2;
        public static final int PAYLOAD_REFRESH = 3;

        private Context mContext;

        public ListAdapter(Context context) {
            mContext = context;

            setHasStableIds(true);
        }

        private long[] snapshot() {
            long[] ids = new long[rowCount];
            for (int i = 0; i < ids.length; i++) ids[i] = getItemId(i);
            return ids;
        }

        private void applyChanges(long[] before) {
            long[] after = snapshot();
            DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override
                public int getOldListSize() {
                    return before.length;
                }

                @Override
                public int getNewListSize() {
                    return after.length;
                }

                @Override
                public boolean areItemsTheSame(int oldPosition, int newPosition) {
                    return before[oldPosition] == after[newPosition];
                }

                @Override
                public boolean areContentsTheSame(int oldPosition, int newPosition) {
                    return false;
                }

                @Override
                public Object getChangePayload(int oldPosition, int newPosition) {
                    return PAYLOAD_REFRESH;
                }
            }).dispatchUpdatesTo(this);
        }

        public void toggleSelected(int position) {
            if (position < proxyStartRow || position >= proxyEndRow) {
                return;
            }
            SharedConfig.ProxyInfo info = proxyList.get(position - proxyStartRow);
            if (selectedItems.contains(info)) {
                selectedItems.remove(info);
            } else {
                selectedItems.add(info);
            }
            notifyItemChanged(position, PAYLOAD_SELECTION_CHANGED);
            checkActionMode();
        }

        public void clearSelected() {
            selectedItems.clear();
            if (proxyStartRow >= 0) {
                notifyItemRangeChanged(proxyStartRow, proxyEndRow - proxyStartRow, PAYLOAD_SELECTION_CHANGED);
            }
            checkActionMode();
        }

        private void checkActionMode() {
            int selectedCount = selectedItems.size();
            boolean canShare = selectedCount > 0;
            for (SharedConfig.ProxyInfo info : selectedItems) {
                if (!com.exteragram.messenger.proxy.ProxyController.canShareProxy(info)) {
                    canShare = false;
                    break;
                }
            }
            shareMenuItem.setVisibility(canShare ? View.VISIBLE : View.GONE);
            boolean actionModeShowed = simpleActionBar.isActionModeShowed();
            if (selectedCount > 0) {
                simpleActionBar.setActionModeCount(selectedCount, actionModeShowed);
                if (!actionModeShowed) {
                    simpleActionBar.showActionMode();
                    notifyItemRangeChanged(proxyStartRow, proxyEndRow - proxyStartRow, PAYLOAD_SELECTION_MODE_CHANGED);
                }
            } else if (actionModeShowed) {
                simpleActionBar.hideActionMode();
                if (proxyStartRow >= 0) {
                    notifyItemRangeChanged(proxyStartRow, proxyEndRow - proxyStartRow, PAYLOAD_SELECTION_MODE_CHANGED);
                }
            }
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            switch (holder.getItemViewType()) {
                case VIEW_TYPE_SHADOW: {
                    break;
                }
                case VIEW_TYPE_ROUTE: {
                    bindRoute((ProxySettingsSheet25.RouteHeader) holder.itemView);
                    break;
                }
                case VIEW_TYPE_SUBSCRIPTION: {
                    bindSubscription((FGSubscriptionOrbitCell) holder.itemView, subscriptions.get(position - subscriptionStartRow));
                    break;
                }
                case VIEW_TYPE_TEXT_SETTING:
                case VIEW_TYPE_TIMEOUT: {
                    ProxySettingsSheet25.ActionCell cell = (ProxySettingsSheet25.ActionCell) holder.itemView;
                    if (position == proxyAddRow) {
                        cell.bind(getString(R.string.AddProxy), ProxySettingsSheet25.Glyph.ADD, false);
                    } else if (position == rotationTimeoutRow) {
                        int index = Math.max(0, Math.min(SharedConfig.proxyRotationTimeout, ProxyRotationController.ROTATION_TIMEOUTS.size() - 1));
                        cell.bind(LocaleController.formatString(R.string.ProxyRotationTimeoutSeconds, ProxyRotationController.ROTATION_TIMEOUTS.get(index)), ProxySettingsSheet25.Glyph.ROTATE, false);
                    } else if (position == deleteAllRow) {
                        cell.bind(subscriptions.isEmpty() ? getString(R.string.DeleteAllProxies) : FGSubscriptionUi.text("FG_Subscription_DeleteManual"), ProxySettingsSheet25.Glyph.DELETE, true);
                    }
                    break;
                }
                case VIEW_TYPE_HEADER: {
                    ProxySettingsSheet25.SectionHeader header = (ProxySettingsSheet25.SectionHeader) holder.itemView;
                    header.setText(position == subscriptionHeaderRow ? FGSubscriptionUi.text("FG_Subscription_Heading") : getString(R.string.FG_Proxy_ListHeader));
                    header.updateColors();
                    break;
                }
                case VIEW_TYPE_PRIMARY:
                    bindToggles((ProxySettingsSheet25.TogglePairCell) holder.itemView);
                    break;
                case VIEW_TYPE_TEXT_CHECK: {
                    ProxySettingsSheet25.ToggleCell cell = (ProxySettingsSheet25.ToggleCell) holder.itemView;
                    cell.bind(getString(R.string.UseProxyRotation), SharedConfig.proxyRotationEnabled);
                    break;
                }
                case VIEW_TYPE_INFO: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    cell.setText(getString(R.string.ProxyRotationTimeoutInfo));
                    break;
                }
                case VIEW_TYPE_PROXY_DETAIL: {
                    TextDetailProxyCell cell = (TextDetailProxyCell) holder.itemView;
                    SharedConfig.ProxyInfo info = proxyList.get(position - proxyStartRow);
                    cell.setProxy(info);
                    cell.setChecked(SharedConfig.currentProxy == info);
                    cell.setItemSelected(selectedItems.contains(info), false);
                    cell.setSelectionEnabled(!selectedItems.isEmpty(), false);
                    break;
                }
            }
        }

        @SuppressWarnings("unchecked")
        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List payloads) {
            if (holder.getItemViewType() == VIEW_TYPE_TEXT_CHECK && !payloads.isEmpty()) {
                ((ProxySettingsSheet25.ToggleCell) holder.itemView).setChecked(SharedConfig.proxyRotationEnabled, true);
            } else if (payloads.contains(PAYLOAD_REFRESH)) {
                onBindViewHolder(holder, position);
            } else if (holder.getItemViewType() == VIEW_TYPE_PROXY_DETAIL && !payloads.isEmpty()) {
                TextDetailProxyCell cell = (TextDetailProxyCell) holder.itemView;
                if (payloads.contains(PAYLOAD_SELECTION_CHANGED)) {
                    cell.setItemSelected(selectedItems.contains(proxyList.get(position - proxyStartRow)), true);
                }
                if (payloads.contains(PAYLOAD_SELECTION_MODE_CHANGED)) {
                    cell.setSelectionEnabled(!selectedItems.isEmpty(), true);
                }
            } else if (holder.getItemViewType() == VIEW_TYPE_PRIMARY && payloads.contains(PAYLOAD_CHECKED_CHANGED)) {
                bindToggles((ProxySettingsSheet25.TogglePairCell) holder.itemView);
            } else {
                super.onBindViewHolder(holder, position, payloads);
            }
        }

        @Override
        public void onViewAttachedToWindow(RecyclerView.ViewHolder holder) {
            if (holder.itemView instanceof ProxySettingsSheet25.Themed) {
                ((ProxySettingsSheet25.Themed) holder.itemView).updateColors();
            }
            if (holder.itemView instanceof ProxySettingsSheet25.RouteHeader) {
                bindRoute((ProxySettingsSheet25.RouteHeader) holder.itemView);
            } else if (holder.itemView instanceof TextDetailProxyCell) {
                updateProxyCell(holder.itemView, null);
            }
            int viewType = holder.getItemViewType();
            if (viewType == VIEW_TYPE_PRIMARY) {
                bindToggles((ProxySettingsSheet25.TogglePairCell) holder.itemView);
            } else if (viewType == VIEW_TYPE_TEXT_CHECK) {
                ((ProxySettingsSheet25.ToggleCell) holder.itemView).setChecked(SharedConfig.proxyRotationEnabled, false);
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int position = holder.getAdapterPosition();
            return position >= 0 && (position == rotationTimeoutRow || position == rotationRow || position == proxyAddRow || position == routeRow && SharedConfig.currentProxy != null || position == deleteAllRow || position >= proxyStartRow && position < proxyEndRow);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case VIEW_TYPE_ROUTE:
                    view = new ProxySettingsSheet25.RouteHeader(mContext);
                    break;
                case VIEW_TYPE_SUBSCRIPTION:
                    view = new FGSubscriptionOrbitCell(mContext);
                    break;
                case VIEW_TYPE_SHADOW:
                case VIEW_TYPE_BOTTOM:
                    view = new View(mContext);
                    view.setMinimumHeight(AndroidUtilities.dp(viewType == VIEW_TYPE_BOTTOM ? 24 : 16));
                    break;
                case VIEW_TYPE_TEXT_SETTING:
                case VIEW_TYPE_TIMEOUT:
                    view = new ProxySettingsSheet25.ActionCell(mContext);
                    break;
                case VIEW_TYPE_HEADER:
                    view = new ProxySettingsSheet25.SectionHeader(mContext);
                    break;
                case VIEW_TYPE_PRIMARY:
                    view = new ProxySettingsSheet25.TogglePairCell(mContext);
                    break;
                case VIEW_TYPE_TEXT_CHECK:
                    view = new ProxySettingsSheet25.ToggleCell(mContext, false);
                    break;
                case VIEW_TYPE_INFO:
                    TextInfoPrivacyCell info = new TextInfoPrivacyCell(mContext);
                    info.getTextView().setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    view = info;
                    break;
                case VIEW_TYPE_PROXY_DETAIL:
                default:
                    view = new TextDetailProxyCell(mContext);
                    break;
            }
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT);
            if (viewType == VIEW_TYPE_PRIMARY || viewType == VIEW_TYPE_TEXT_SETTING || viewType == VIEW_TYPE_TIMEOUT || viewType == VIEW_TYPE_SUBSCRIPTION) {
                params.leftMargin = params.rightMargin = AndroidUtilities.dp(14);
                params.topMargin = params.bottomMargin = AndroidUtilities.dp(viewType == VIEW_TYPE_PRIMARY ? 6 : 4);
            }
            view.setLayoutParams(params);
            return new RecyclerListView.Holder(view);
        }

        @Override
        public long getItemId(int position) {

            if (position == routeRow) {
                return -14;
            } else if (position == panelBottomRow) {
                return -16;
            } else if (position == proxyShadowRow) {
                return -2;
            } else if (position == proxyAddRow) {
                return -3;
            } else if (position == subscriptionHeaderRow) {
                return -19;
            } else if (position >= subscriptionStartRow && position < subscriptionEndRow) {
                return 0x100000000L + (subscriptions.get(position - subscriptionStartRow).id.hashCode() & 0xffffffffL);
            } else if (position == useProxyRow) {
                return -4;

            } else if (position == connectionsHeaderRow) {
                return -6;
            } else if (position == deleteAllRow) {
                return -8;
            } else if (position == rotationRow) {
                return -9;
            } else if (position == rotationTimeoutRow) {
                return -10;
            } else if (position == rotationTimeoutInfoRow) {
                return -11;
            } else if (position >= proxyStartRow && position < proxyEndRow) {
                return proxyList.get(position - proxyStartRow).hashCode();
            } else {
                return -7;
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == routeRow) {
                return VIEW_TYPE_ROUTE;
            } else if (position == panelBottomRow) {
                return VIEW_TYPE_BOTTOM;
            } else if (position == useProxyRow) {
                return VIEW_TYPE_PRIMARY;
            } else if (position == proxyShadowRow) {
                return VIEW_TYPE_SHADOW;
            } else if (position == proxyAddRow || position == deleteAllRow) {
                return VIEW_TYPE_TEXT_SETTING;
            } else if (position == rotationRow) {
                return VIEW_TYPE_TEXT_CHECK;
            } else if (position == connectionsHeaderRow || position == subscriptionHeaderRow) {
                return VIEW_TYPE_HEADER;
            } else if (position >= subscriptionStartRow && position < subscriptionEndRow) {
                return VIEW_TYPE_SUBSCRIPTION;
            } else if (position == rotationTimeoutRow) {
                return VIEW_TYPE_TIMEOUT;
            } else if (position >= proxyStartRow && position < proxyEndRow) {
                return VIEW_TYPE_PROXY_DETAIL;
            } else {
                return VIEW_TYPE_INFO;
            }
        }
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Nullable
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> themeDescriptions = new ArrayList<>();


        themeDescriptions.add(new ThemeDescription(listView, ThemeDescription.FLAG_TEXTCOLOR | ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_IMAGECOLOR, new Class[]{TextDetailProxyCell.class}, new String[]{"valueTextView"}, null, null, null, Theme.key_windowBackgroundWhiteBlueText6));
        themeDescriptions.add(new ThemeDescription(listView, ThemeDescription.FLAG_TEXTCOLOR | ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_IMAGECOLOR, new Class[]{TextDetailProxyCell.class}, new String[]{"valueTextView"}, null, null, null, Theme.key_windowBackgroundWhiteGrayText2));
        themeDescriptions.add(new ThemeDescription(listView, ThemeDescription.FLAG_TEXTCOLOR | ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_IMAGECOLOR, new Class[]{TextDetailProxyCell.class}, new String[]{"valueTextView"}, null, null, null, Theme.key_windowBackgroundWhiteGreenText));
        themeDescriptions.add(new ThemeDescription(listView, ThemeDescription.FLAG_TEXTCOLOR | ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_IMAGECOLOR, new Class[]{TextDetailProxyCell.class}, new String[]{"valueTextView"}, null, null, null, Theme.key_text_RedRegular));


        return themeDescriptions;
    }

    @Override
    public void addThemeColorKeys(HashSet<Integer> keys) {
        super.addThemeColorKeys(keys);
        keys.add(Theme.key_windowBackgroundWhiteGrayText4);
        keys.add(Theme.key_windowBackgroundGrayShadow);
        keys.add(Theme.key_windowBackgroundWhiteGrayText2);
        keys.add(Theme.key_windowBackgroundWhiteBlackText);
        keys.add(Theme.key_windowBackgroundWhiteBlueHeader);
        keys.add(Theme.key_windowBackgroundWhiteGrayText3);
        keys.add(Theme.key_windowBackgroundWhiteValueText);
        keys.add(Theme.key_divider);
        keys.add(Theme.key_listSelector);
        keys.add(Theme.key_actionBarDefaultSelector);
        keys.add(Theme.key_actionBarDefaultTitle);
        keys.add(Theme.key_actionBarDefaultIcon);
        keys.add(Theme.key_actionBarDefault);
        keys.add(Theme.key_windowBackgroundWhite);
    }
}
