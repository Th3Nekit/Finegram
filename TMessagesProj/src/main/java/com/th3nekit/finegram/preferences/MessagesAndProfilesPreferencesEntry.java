/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.AndroidUtilities.distance;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.widget.TextView;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.ProfileChannelCell;
import org.telegram.ui.Cells.ShadowSectionCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailCell;
import org.telegram.ui.Components.AnimatedColor;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ProfileActionsView;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SimpleThemeDescription;
import org.telegram.ui.Stars.StarGiftPatterns;
import org.telegram.ui.Stories.StoriesUtilities;
import org.telegram.ui.UserInfoActivity;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.Extra;
import com.th3nekit.finegram.misc.Constants;
import com.th3nekit.finegram.profile.FGProfileLook;
import com.th3nekit.finegram.preferences.cells.MessageStylePreview;
import com.th3nekit.finegram.core.helpers.FGResourcesHelper;
import com.th3nekit.finegram.helpers.PhoneCountryHelper;

public class MessagesAndProfilesPreferencesEntry extends BaseFragment {

    private FrameLayout contentView;
    private ColoredActionBar colorBar;

    public Page profilePage;

    private int topInset = AndroidUtilities.isTablet() ? 0 : AndroidUtilities.statusBarHeight;
    private String pendingRowSlug;
    private Runnable pendingRowUnknown;

    public void scrollToRow(String slug, Runnable unknown) {
        pendingRowSlug = slug;
        pendingRowUnknown = unknown;
        if (profilePage != null) {
            AndroidUtilities.runOnUIThread(this::scrollToPendingRow, 300);
        }
    }

    private void scrollToPendingRow() {
        final String slug = pendingRowSlug;
        final Runnable unknown = pendingRowUnknown;
        pendingRowSlug = null;
        pendingRowUnknown = null;
        if (slug == null || profilePage == null) {
            return;
        }
        final Page page = profilePage;
        final int position = page.positionOf(slug);
        if (position >= 0) {
            page.listView.scrollToPosition(position);
            page.listView.highlightRow(() -> page.positionOf(slug));
            return;
        }
        if (unknown != null) {
            unknown.run();
        }
    }

    private class Page extends FrameLayout {

        private ProfilePreview profilePreview;

        private RecyclerListView listView;
        private RecyclerView.Adapter listAdapter;

        private int selectedColor;
        private long selectedEmoji;
        private TLRPC.TL_emojiStatusCollectible selectedEmojiCollectible;
        private TLRPC.TL_peerColorCollectible selectedPeerCollectible;

        int rowCount;

        int headerRow = -1;

        int infoHeaderRow;
        int idDcPreviewRow;
        int birthdayPreviewRow;
        int businessHoursPreviewRow;
        int businessLocationPreviewRow;
        int channelPreviewRow;

        int hidePhoneSwitchRow = -1;
        int phoneCountrySwitchRow = -1;
        int channelPreviewSwitchRow = -1;
        int showDcIdSwitchRow = -1;
        int birthdayPreviewSwitchRow = -1;
        int businessPreviewSwitchRow = -1;
        int profilePreviewDivisorRow = -1;
        int profileBackgroundSwitchRow = -1;
        int profileEmojiSwitchRow = -1;
        int profileColorFadeSwitchRow = -1;
        int profileAccentPageSwitchRow = -1;
        int profileTintCardsSwitchRow = -1;
        int profileModernSwitchRow = -1;
        int profileButtonLabelsSwitchRow = -1;

        private final int VIEW_TYPE_HEADER = 1;
        private final int VIEW_TYPE_SWITCH = 2;
        private final int VIEW_TYPE_TEXT_DETAIL = 4;
        private final int VIEW_TYPE_CHANNEL = 5;
        private final int VIEW_TYPE_SHADOW = 6;

        String slugAt(int position) {
            if (position < 0) {
                return null;
            }
            for (java.lang.reflect.Field field : Page.class.getDeclaredFields()) {
                final String name = field.getName();
                if (field.getType() != int.class || !name.endsWith("Row") || name.contains("Divisor") || name.contains("Header")
                        || name.equals("headerRow") || name.equals("channelPreviewRow")) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    if (field.getInt(this) == position) {
                        return name.endsWith("SwitchRow") ? name.substring(0, name.length() - 9) : name.substring(0, name.length() - 3);
                    }
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        int positionOf(String slug) {
            if ("profileMirror".equals(slug)) {
                slug = "profileColorFade";
            }
            if (slug == null || !slug.matches("[A-Za-z0-9]{1,64}")) {
                return -1;
            }
            for (String name : new String[]{slug + "SwitchRow", slug + "Row"}) {
                try {
                    java.lang.reflect.Field field = Page.class.getDeclaredField(name);
                    if (field.getType() != int.class) {
                        continue;
                    }
                    field.setAccessible(true);
                    final int position = field.getInt(this);
                    if (position >= 0) {
                        return position;
                    }
                } catch (Throwable ignored) {
                }
            }
            return -1;
        }

        public Page(Context context) {
            super(context);

            TLGen_User user = getUserConfig().getCurrentUser();

            selectedEmojiCollectible = user.emoji_status instanceof TLRPC.TL_emojiStatusCollectible ? (TLRPC.TL_emojiStatusCollectible) user.emoji_status : null;
            selectedPeerCollectible = user.color instanceof TLRPC.TL_peerColorCollectible ? (TLRPC.TL_peerColorCollectible) user.color : null;
            if (user.premium && UserObject.getProfileColorId(user) != -1) {
                selectedColor = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor() ? UserObject.getProfileColorId(user) : -1;
            } else {
                selectedColor = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor() ? Constants.PROFILE_BACKGROUND_COLOR_ID_RED : -1;
            }

            if (user.premium && UserObject.getProfileEmojiId(user) != 0) {
                selectedEmoji = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji() ? UserObject.getProfileEmojiId(user) : 0;
            } else {
                selectedEmoji = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji() ? Constants.FG_EMOJI_ID : 0;
            }

            if (selectedEmojiCollectible != null || selectedPeerCollectible != null) {
                selectedColor = -1;
                selectedEmoji = 0;
            }

            listView = new RecyclerListView(getContext(), getResourceProvider()) {
                @Override
                protected void onMeasure(int widthSpec, int heightSpec) {
                    super.onMeasure(widthSpec, heightSpec);
                }

                @Override
                protected void onLayout(boolean changed, int l, int t, int r, int b) {
                    super.onLayout(changed, l, t, r, b);
                }
            };
            ((DefaultItemAnimator) listView.getItemAnimator()).setSupportsChangeAnimations(false);
            listView.setLayoutManager(new LinearLayoutManager(getContext()));
            listView.setAdapter(listAdapter = new RecyclerListView.SelectionAdapter() {
                @Override
                public boolean isEnabled(RecyclerView.ViewHolder holder) {
                    return holder.getItemViewType() == VIEW_TYPE_SWITCH
                            || holder.getItemViewType() == VIEW_TYPE_TEXT_DETAIL || holder.getItemViewType() == VIEW_TYPE_CHANNEL;
                }

                @NonNull
                @Override
                public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    View view;
                    switch (viewType) {
                        case VIEW_TYPE_HEADER:
                            HeaderCell header = new HeaderCell(getContext());
                            header.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                            view = header;
                            break;
                        case VIEW_TYPE_SWITCH:
                            TextCheckCell switchCell = new TextCheckCell(getContext());
                            switchCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                            view = switchCell;
                            break;
                        case VIEW_TYPE_TEXT_DETAIL:
                            TextDetailCell textDetailCell = new TextDetailCell(getContext(), getResourceProvider(), true, true);
                            textDetailCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                            textDetailCell.setContentDescriptionValueFirst(true);
                            view = textDetailCell;
                            break;
                        case VIEW_TYPE_CHANNEL:
                            view = new ProfileChannelCell(MessagesAndProfilesPreferencesEntry.this);
                            view.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                            break;
                        case VIEW_TYPE_SHADOW:
                        default: {
                            view = new ShadowSectionCell(getContext());
                            break;
                        }
                    }
                    return new RecyclerListView.Holder(view);
                }

                @Override
                public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                    switch (getItemViewType(position)) {
                        case VIEW_TYPE_HEADER: {
                            HeaderCell headerCell = (HeaderCell) holder.itemView;
                            if (position == infoHeaderRow) {
                                headerCell.setText(getString(R.string.AP_Header_Appearance));
                            } else if (position == headerRow) {
                                headerCell.setText(getString(R.string.CP_CustomizeProfile));
                            }
                            break;
                        }
                        case VIEW_TYPE_SWITCH: {
                            TextCheckCell switchCell = (TextCheckCell) holder.itemView;
                            switchCell.updateRTL();
                            switchCell.setEnabled(true, null);
                            if (position == hidePhoneSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.FG_ProfileHidePhoneNumber), FinegramAppearanceConfig.INSTANCE.getProfileHidePhoneNumber(), false);
                            } else if (position == phoneCountrySwitchRow) {
                                switchCell.setTextAndValueAndCheck(getString(R.string.FG_PhoneCountry), getString(R.string.FG_PhoneCountry_Desc), FinegramAppearanceConfig.INSTANCE.getPhoneCountry(), true, false);
                            } else if (position == channelPreviewSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.CP_ProfileChannelPreview), FinegramAppearanceConfig.INSTANCE.getProfileChannelPreview(), false);
                            } else if (position == showDcIdSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.AP_ShowID), FinegramAppearanceConfig.INSTANCE.getShowIDDC(), false);
                            } else if (position == birthdayPreviewSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.CP_ProfileBirthDatePreview), FinegramAppearanceConfig.INSTANCE.getProfileBirthDatePreview(), false);
                            } else if (position == businessPreviewSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.CP_ProfileBusinessPreview), FinegramAppearanceConfig.INSTANCE.getProfileBusinessPreview(), false);
                            } else if (position == profileBackgroundSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.CP_ProfileBackgroundColor), FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor(), false);
                            } else if (position == profileEmojiSwitchRow) {
                                switchCell.setTextAndCheck(getString(R.string.CP_ProfileBackgroundEmoji), FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji(), true);
                            } else if (position == profileColorFadeSwitchRow) {
                                switchCell.setTextAndValueAndCheck(getString(R.string.FG_ProfileColorFade), getString(R.string.FG_ProfileColorFadeDesc), FinegramAppearanceConfig.INSTANCE.getProfileColorFade(), true, true);
                            } else if (position == profileModernSwitchRow) {
                                switchCell.setTextAndValueAndCheck(getString(R.string.FG_ProfileModern), getString(R.string.FG_ProfileModernDesc), FinegramAppearanceConfig.INSTANCE.getProfileModern(), true, true);
                                switchCell.setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance(), null);
                            } else if (position == profileAccentPageSwitchRow) {
                                switchCell.setTextAndValueAndCheck(getString(R.string.FG_ProfileAccentPage), getString(R.string.FG_ProfileAccentPageDesc), FinegramAppearanceConfig.INSTANCE.getProfileAccentPage(), true, true);
                                switchCell.setEnabled(FinegramAppearanceConfig.INSTANCE.getProfileModern(), null);
                            } else if (position == profileTintCardsSwitchRow) {
                                switchCell.setTextAndValueAndCheck(getString(R.string.FG_ProfileTintCards), getString(R.string.FG_ProfileTintCards_Desc), FinegramAppearanceConfig.INSTANCE.getProfileTintCards(), true, true);
                                switchCell.setEnabled(FinegramAppearanceConfig.INSTANCE.getProfileModern(), null);
                            } else if (position == profileButtonLabelsSwitchRow) {
                                switchCell.setTextAndValueAndCheck(getString(R.string.FG_ProfileButtonLabels), getString(R.string.FG_ProfileButtonLabelsDesc), FinegramAppearanceConfig.INSTANCE.getProfileButtonLabels(), true, false);
                                switchCell.setEnabled(FinegramAppearanceConfig.INSTANCE.getProfileModern(), null);
                            }
                            break;
                        }
                        case VIEW_TYPE_TEXT_DETAIL: {
                            TextDetailCell detailCell = (TextDetailCell) holder.itemView;
                            final TLGen_User me = getUserConfig().getCurrentUser();

                            if (position == idDcPreviewRow) {
                                StringBuilder sb = new StringBuilder();
                                if (me.photo != null && me.photo.dc_id > 0) {
                                    sb = new StringBuilder();
                                    sb.append("DC: ");
                                    sb.append(me.photo.dc_id);
                                    sb.append(", ");
                                    sb.append(FGResourcesHelper.INSTANCE.getDCName(me.photo.dc_id));
                                    sb.append(", ");
                                    sb.append(FGResourcesHelper.INSTANCE.getDCGeo(me.photo.dc_id));
                                } else {
                                    sb.append("DC: ");
                                    sb.append(getString(R.string.NumberUnknown));
                                }
                                DecimalFormat df = new DecimalFormat("#,###", new DecimalFormatSymbols(Locale.US) {{ setGroupingSeparator(' '); }});
                                detailCell.setTextAndValue("ID: " + df.format(me.id), sb, false);

                                Drawable drawable = ContextCompat.getDrawable(detailCell.getContext(), R.drawable.msg_calendar2);
                                detailCell.setImage(drawable);
                                if (drawable != null && colorBar != null && colorBar.getActionBarButtonColor() != 0) {
                                    final int buttonColor = processColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, getResourceProvider()));
                                    drawable.setColorFilter(new PorterDuffColorFilter(buttonColor, PorterDuff.Mode.MULTIPLY));
                                }
                                detailCell.setImageClickListener(v -> Extra.INSTANCE.getRegistrationDate(MessagesAndProfilesPreferencesEntry.this, getUserConfig().getClientUserId(), 0));
                            } else if (position == birthdayPreviewRow) {
                                TLGen_UserFull meFull = getMessagesController().getUserFull(me.id);
                                if (meFull != null && meFull.birthday != null) {
                                    String date = UserInfoActivity.birthdayString(meFull.birthday);
                                    detailCell.setTextAndValue(date, getString(R.string.ProfileBirthday), false);
                                } else {
                                    final int age = Period.between(LocalDate.of(2022, 1, 15), LocalDate.now()).getYears();
                                    String date = LocaleController.formatPluralString("ProfileBirthdayValueYear", age, birthdayString());
                                    detailCell.setTextAndValue(date, getString(R.string.ProfileBirthday), false);
                                }
                                detailCell.textView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));

                                Drawable drawable = ContextCompat.getDrawable(detailCell.getContext(), R.drawable.input_calendar_add_solar);
                                detailCell.setImage(drawable);
                                if (drawable != null && colorBar != null && colorBar.getActionBarButtonColor() != 0) {
                                    final int buttonColor = processColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, getResourceProvider()));
                                    drawable.setColorFilter(new PorterDuffColorFilter(buttonColor, PorterDuff.Mode.MULTIPLY));
                                }
                                detailCell.setImageClickListener(v -> Extra.INSTANCE.addBirthdayToCalendar(getParentActivity(), getUserConfig().getCurrentUser().id));
                            } else if (position == businessHoursPreviewRow) {
                                detailCell.textView.setTextColor(Theme.getColor(Theme.key_avatar_nameInMessageGreen, getResourceProvider()));
                                detailCell.setTextAndValue(getString(R.string.BusinessHoursProfileNowOpen), getString(R.string.BusinessHoursProfile), false);
                            } else if (position == businessLocationPreviewRow) {
                                detailCell.textView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
                                detailCell.setTextAndValue("Finegram, Abu-Dhabi", getString(R.string.BusinessProfileLocation), false);
                            }
                            break;
                        }
                        case VIEW_TYPE_CHANNEL:
                            if (position == channelPreviewRow) {
                                ((ProfileChannelCell) holder.itemView).setFinegramStyle();
                            }
                            break;
                    }
                }

                @Override
                public int getItemCount() {
                    return rowCount;
                }

                @Override
                public int getItemViewType(int position) {
                    if (position == infoHeaderRow || position == headerRow) {
                        return VIEW_TYPE_HEADER;
                    }
                    if (position == hidePhoneSwitchRow || position == phoneCountrySwitchRow || position == channelPreviewSwitchRow || position == showDcIdSwitchRow || position == birthdayPreviewSwitchRow || position == businessPreviewSwitchRow || position == profileBackgroundSwitchRow || position == profileEmojiSwitchRow || position == profileColorFadeSwitchRow || position == profileAccentPageSwitchRow || position == profileTintCardsSwitchRow || position == profileModernSwitchRow || position == profileButtonLabelsSwitchRow) {
                        return VIEW_TYPE_SWITCH;
                    }
                    if (position == idDcPreviewRow || position == birthdayPreviewRow
                            || position == businessHoursPreviewRow || position == businessLocationPreviewRow) {
                        return VIEW_TYPE_TEXT_DETAIL;
                    }
                    if (position == channelPreviewRow) {
                        return VIEW_TYPE_CHANNEL;
                    }
                    return VIEW_TYPE_SHADOW;
                }
            });
            listView.setOnItemLongClickListener((view, position) -> {
                final String slug = slugAt(position);
                if (slug == null) {
                    return false;
                }
                final String link = "https://t.me/fgSettings/messages_profiles?r=" + slug;
                org.telegram.ui.Components.ItemOptions.makeOptions(MessagesAndProfilesPreferencesEntry.this, view)
                        .add(R.drawable.msg_copy, getString(R.string.CopyLink), () -> {
                            AndroidUtilities.addToClipboard(link);
                            org.telegram.ui.Components.BulletinFactory.of(MessagesAndProfilesPreferencesEntry.this).createCopyLinkBulletin().show();
                        }).setMinWidth(190).show();
                return true;
            });
            listView.setOnItemClickListener((view, position) -> {
                final TLGen_User me = getUserConfig().getCurrentUser();

                if (position == channelPreviewRow) {
                    Browser.openUrl(getParentActivity(), Constants.FG_CHANNEL_URL);
                } else if (position == hidePhoneSwitchRow) {
                    FinegramAppearanceConfig.INSTANCE.setProfileHidePhoneNumber(!FinegramAppearanceConfig.INSTANCE.getProfileHidePhoneNumber());
                    listAdapter.notifyItemChanged(hidePhoneSwitchRow);
                    profilePreview.invalidate();
                } else if (position == phoneCountrySwitchRow) {
                    FinegramAppearanceConfig.INSTANCE.setPhoneCountry(!FinegramAppearanceConfig.INSTANCE.getPhoneCountry());
                    listAdapter.notifyItemChanged(phoneCountrySwitchRow);
                    profilePreview.invalidate();
                } else if (position == channelPreviewSwitchRow) {
                    final boolean shown = !FinegramAppearanceConfig.INSTANCE.getProfileChannelPreview();
                    FinegramAppearanceConfig.INSTANCE.setProfileChannelPreview(shown);
                    toggleSample(view, channelPreviewSwitchRow, 1, shown);
                } else if (position == showDcIdSwitchRow) {
                    final boolean shown = !FinegramAppearanceConfig.INSTANCE.getShowIDDC();
                    FinegramAppearanceConfig.INSTANCE.setShowIDDC(shown);
                    toggleSample(view, showDcIdSwitchRow, 1, shown);
                } else if (position == birthdayPreviewSwitchRow) {
                    final boolean shown = !FinegramAppearanceConfig.INSTANCE.getProfileBirthDatePreview();
                    FinegramAppearanceConfig.INSTANCE.setProfileBirthDatePreview(shown);
                    toggleSample(view, birthdayPreviewSwitchRow, 1, shown);
                } else if (position == businessPreviewSwitchRow) {
                    final boolean shown = !FinegramAppearanceConfig.INSTANCE.getProfileBusinessPreview();
                    FinegramAppearanceConfig.INSTANCE.setProfileBusinessPreview(shown);
                    toggleSample(view, businessPreviewSwitchRow, 2, shown);
                } else if (position == profileBackgroundSwitchRow) {
                    FinegramAppearanceConfig.INSTANCE.setProfileBackgroundColor(!FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor());
                    }

                    if (me.premium && UserObject.getProfileColorId(me) != -1) {
                        selectedColor = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor() ? UserObject.getProfileColorId(me) : -1;
                    } else {
                        selectedColor = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor() ? Constants.PROFILE_BACKGROUND_COLOR_ID_RED : -1;
                    }

                    if (colorBar != null) {
                        colorBar.setColor(getSelectedProfilePeerColor(), true);
                    }
                    if (profilePreview != null) {
                        updateProfilePreviewColor(true);
                    }
                    if (profilePreview != null) {
                        profilePreview.overrideAvatarColor(MessageStylePreview.nameColor(me));
                    }
                } else if (position == profileColorFadeSwitchRow) {
                    FinegramAppearanceConfig.INSTANCE.setProfileColorFade(!FinegramAppearanceConfig.INSTANCE.getProfileColorFade());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileColorFade());
                    }
                    parentLayout.rebuildAllFragmentViews(false, false);
                } else if (position == profileModernSwitchRow) {
                    if (FinegramAppearanceConfig.INSTANCE.getClassicAppearance()) {
                        BaseCGPreferencesEntry.showClassicHint(MessagesAndProfilesPreferencesEntry.this);
                        return;
                    }
                    FinegramAppearanceConfig.INSTANCE.setProfileModern(!FinegramAppearanceConfig.INSTANCE.getProfileModern());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileModern());
                    }
                    if (listAdapter != null) {
                        listAdapter.notifyItemChanged(profileAccentPageSwitchRow);
                        listAdapter.notifyItemChanged(profileTintCardsSwitchRow);
                        listAdapter.notifyItemChanged(profileButtonLabelsSwitchRow);
                    }
                    parentLayout.rebuildAllFragmentViews(false, false);
                } else if (position == profileTintCardsSwitchRow) {
                    if (!FinegramAppearanceConfig.INSTANCE.getProfileModern()) {
                        if (FinegramAppearanceConfig.INSTANCE.getClassicAppearance()) {
                            BaseCGPreferencesEntry.showClassicHint(MessagesAndProfilesPreferencesEntry.this);
                        }
                        return;
                    }
                    FinegramAppearanceConfig.INSTANCE.setProfileTintCards(!FinegramAppearanceConfig.INSTANCE.getProfileTintCards());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileTintCards());
                    }
                    parentLayout.rebuildAllFragmentViews(false, false);
                } else if (position == profileButtonLabelsSwitchRow) {
                    if (!FinegramAppearanceConfig.INSTANCE.getProfileModern()) {
                        if (FinegramAppearanceConfig.INSTANCE.getClassicAppearance()) {
                            BaseCGPreferencesEntry.showClassicHint(MessagesAndProfilesPreferencesEntry.this);
                        }
                        return;
                    }
                    FinegramAppearanceConfig.INSTANCE.setProfileButtonLabels(!FinegramAppearanceConfig.INSTANCE.getProfileButtonLabels());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileButtonLabels());
                    }
                    parentLayout.rebuildAllFragmentViews(false, false);
                } else if (position == profileAccentPageSwitchRow) {
                    if (!FinegramAppearanceConfig.INSTANCE.getProfileModern()) {
                        if (FinegramAppearanceConfig.INSTANCE.getClassicAppearance()) {
                            BaseCGPreferencesEntry.showClassicHint(MessagesAndProfilesPreferencesEntry.this);
                        }
                        return;
                    }
                    FinegramAppearanceConfig.INSTANCE.setProfileAccentPage(!FinegramAppearanceConfig.INSTANCE.getProfileAccentPage());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileAccentPage());
                    }
                    parentLayout.rebuildAllFragmentViews(false, false);
                } else if (position == profileEmojiSwitchRow) {
                    FinegramAppearanceConfig.INSTANCE.setProfileBackgroundEmoji(!FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji());
                    if (view instanceof TextCheckCell) {
                        ((TextCheckCell) view).setChecked(FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji());
                    }

                    if (me.premium && UserObject.getProfileEmojiId(me) != 0) {
                        selectedEmoji = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji() ? UserObject.getProfileEmojiId(me) : 0;
                    } else {
                        selectedEmoji = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji() ? Constants.FG_EMOJI_ID : 0;
                    }

                    if (profilePreview != null) {
                        profilePreview.setEmoji(selectedEmojiCollectible != null ? (FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji() ? selectedEmojiCollectible.pattern_document_id : 0) : selectedEmoji, true);
                    }
                }
                if (profilePreview != null && (position == profileModernSwitchRow || position == profileAccentPageSwitchRow
                        || position == profileTintCardsSwitchRow || position == profileButtonLabelsSwitchRow || position == profileColorFadeSwitchRow)) {
                    profilePreview.updateStyle(position == profileModernSwitchRow);
                    Page.this.invalidate();
                }
            });
            addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
            itemAnimator.setDurations(350);
            itemAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            itemAnimator.setDelayAnimations(false);
            itemAnimator.setSupportsChangeAnimations(false);
            listView.setItemAnimator(itemAnimator);

            profilePreview = new ProfilePreview(getContext(), currentAccount, resourceProvider);
            updateProfilePreviewColor(false);
            profilePreview.setEmoji(selectedEmojiCollectible != null ? (FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji() ? selectedEmojiCollectible.pattern_document_id : 0) : selectedEmoji, false);
            final Long statusId = UserObject.getEmojiStatusDocumentId(user);
            profilePreview.setStatusEmoji(selectedEmojiCollectible != null ? selectedEmojiCollectible.document_id : statusId == null ? 0 : statusId, selectedEmojiCollectible != null, false);
            addView(profilePreview, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.FILL_HORIZONTAL));

            updateColors();
            updateRows();

            setWillNotDraw(false);
        }

        private int actionBarHeight;

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            super.dispatchDraw(canvas);
            if (drawFade(canvas) || profilePreview.modern) return;
            if (getParentLayout() != null) {
                getParentLayout().drawHeaderShadow(canvas, actionBarHeight);
            }
        }

        private final Paint fadePaint = new Paint();
        private final Matrix fadeMatrix = new Matrix();
        private LinearGradient fadeGradient;
        private int fadeColor;
        private boolean fadeLighten;

        private boolean drawFade(Canvas canvas) {
            final MessagesController.PeerColor peerColor = profilePreview.peerColor;
            if (profilePreview.modern || peerColor == null || !FinegramAppearanceConfig.INSTANCE.getProfileColorFade()) return false;
            final boolean lighten = Theme.isCurrentThemeDark();
            final int rgb = peerColor.getBgColor1(lighten) & 0xFFFFFF;
            if (fadeGradient == null || fadeColor != rgb || fadeLighten != lighten) {
                fadeColor = rgb;
                fadeLighten = lighten;
                fadeGradient = new LinearGradient(0, 0, 0, 1,
                        new int[]{rgb | 0xFF000000, rgb | 0xD1000000, rgb | 0x8C000000, rgb | 0x47000000, rgb | 0x1A000000, rgb},
                        new float[]{0f, .15f, .35f, .6f, .82f, 1f}, Shader.TileMode.CLAMP);
                fadePaint.setShader(fadeGradient);
                if (Build.VERSION.SDK_INT >= 28) {
                    fadePaint.setXfermode(new PorterDuffXfermode(lighten ? PorterDuff.Mode.LIGHTEN : PorterDuff.Mode.DARKEN));
                } else {
                    fadePaint.setAlpha(102);
                }
            }
            fadeMatrix.setScale(1f, dp(120));
            fadeMatrix.postTranslate(0, actionBarHeight);
            fadeGradient.setLocalMatrix(fadeMatrix);
            canvas.drawRect(0, actionBarHeight, getWidth(), actionBarHeight + dp(120), fadePaint);
            return true;
        }

        void measurePreview(int height, int inset) {
            final boolean compact = height > 0 && height < dp(620);
            if (profilePreview.compact != compact || topInset != inset) {
                profilePreview.compact = compact;
                topInset = inset;
                profilePreview.updateStyle(false);
            }
            actionBarHeight = profilePreview.contentHeight() + topInset;
            if (colorBar != null) colorBar.barHeight = actionBarHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            ((MarginLayoutParams) listView.getLayoutParams()).topMargin = actionBarHeight;
            profilePreview.getLayoutParams().height = actionBarHeight;
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        private void updateRows() {
            final FinegramAppearanceConfig config = FinegramAppearanceConfig.INSTANCE;
            rowCount = 0;
            headerRow = rowCount++;
            hidePhoneSwitchRow = rowCount++;
            phoneCountrySwitchRow = rowCount++;
            channelPreviewSwitchRow = rowCount++;
            channelPreviewRow = config.getProfileChannelPreview() ? rowCount++ : -1;
            showDcIdSwitchRow = rowCount++;
            idDcPreviewRow = config.getShowIDDC() ? rowCount++ : -1;
            birthdayPreviewSwitchRow = rowCount++;
            birthdayPreviewRow = config.getProfileBirthDatePreview() ? rowCount++ : -1;
            businessPreviewSwitchRow = rowCount++;
            businessHoursPreviewRow = config.getProfileBusinessPreview() ? rowCount++ : -1;
            businessLocationPreviewRow = config.getProfileBusinessPreview() ? rowCount++ : -1;
            profilePreviewDivisorRow = rowCount++;
            infoHeaderRow = rowCount++;
            profileBackgroundSwitchRow = rowCount++;
            profileEmojiSwitchRow = rowCount++;
            profileColorFadeSwitchRow = rowCount++;
            profileModernSwitchRow = rowCount++;
            profileAccentPageSwitchRow = rowCount++;
            profileTintCardsSwitchRow = rowCount++;
            profileButtonLabelsSwitchRow = rowCount++;
        }

        private void toggleSample(View view, int switchRow, int samples, boolean shown) {
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(shown);
            }
            updateRows();
            if (shown) {
                listAdapter.notifyItemRangeInserted(switchRow + 1, samples);
                listView.smoothScrollToPosition(switchRow + samples);
            } else {
                listAdapter.notifyItemRangeRemoved(switchRow + 1, samples);
            }
            parentLayout.rebuildAllFragmentViews(false, false);
        }

        private MessagesController.PeerColor getSelectedProfilePeerColor() {
            if (!FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor()) {
                return null;
            }
            if (selectedPeerCollectible != null) {
                return MessagesController.PeerColor.fromPeerCollectible(selectedPeerCollectible);
            }
            if (selectedEmojiCollectible != null) {
                return MessagesController.PeerColor.fromCollectible(selectedEmojiCollectible);
            }
            if (selectedColor >= 0) {
                MessagesController.PeerColors peerColors = MessagesController.getInstance(currentAccount).profilePeerColors;
                return peerColors == null ? null : peerColors.getColor(selectedColor);
            }
            return null;
        }

        private void updateProfilePreviewColor(boolean animated) {
            if (profilePreview == null) {
                return;
            }
            MessagesController.PeerColor peerColor = getSelectedProfilePeerColor();
            profilePreview.setColor(peerColor, animated);
        }

        public void updateColors() {
            listView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
            if (colorBar != null) {
                colorBar.setColor(getSelectedProfilePeerColor(), true);
            }
            if (profilePreview != null) {
                updateProfilePreviewColor(false);
                AndroidUtilities.forEachViews(listView, view -> {
                    if (view instanceof ProfileChannelCell) {
                        ((ProfileChannelCell) view).updateColors();
                    }
                });
            }
        }

    }

    private Theme.ResourcesProvider parentResourcesProvider;
    private final SparseIntArray currentColors = new SparseIntArray();
    private final MessageDrawable msgInDrawable, msgInDrawableSelected;

    public MessagesAndProfilesPreferencesEntry() {
        super();

        resourceProvider = new Theme.ResourcesProvider() {
            @Override
            public int getColor(int key) {
                int index = currentColors.indexOfKey(key);
                if (index >= 0) {
                    return currentColors.valueAt(index);
                }
                if (parentResourcesProvider != null) {
                    return parentResourcesProvider.getColor(key);
                }
                return Theme.getColor(key);
            }

            @Override
            public Drawable getDrawable(String drawableKey) {
                if (drawableKey.equals(Theme.key_drawable_msgIn)) {
                    return msgInDrawable;
                }
                if (drawableKey.equals(Theme.key_drawable_msgInSelected)) {
                    return msgInDrawableSelected;
                }
                if (parentResourcesProvider != null) {
                    return parentResourcesProvider.getDrawable(drawableKey);
                }
                return Theme.getThemeDrawable(drawableKey);
            }

            @Override
            public Paint getPaint(String paintKey) {
                return Theme.ResourcesProvider.super.getPaint(paintKey);
            }
        };
        msgInDrawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, false, false, resourceProvider);
        msgInDrawableSelected = new MessageDrawable(MessageDrawable.TYPE_TEXT, false, true, resourceProvider);
    }

    @Override
    public void setResourceProvider(Theme.ResourcesProvider resourceProvider) {
        parentResourcesProvider = resourceProvider;
    }

    @Override
    public boolean onFragmentCreate() {
        Bulletin.addDelegate(this, new Bulletin.Delegate() {
            @Override
            public int getBottomOffset(int tag) {
                return dp(62);
            }

            @Override
            public boolean clipWithGradient(int tag) {
                return true;
            }
        });
        getMediaDataController().loadReplyIcons();
        if (getMessagesController().peerColors == null && BuildVars.DEBUG_PRIVATE_VERSION) {
            getMessagesController().loadAppConfig(true);
        }
        return super.onFragmentCreate();
    }

    private ImageView backButton;
    private FrameLayout actionBarContainer;
    private TextView titleView;

    @Override
    public View createView(Context context) {
        backButton = null;
        profilePage = new Page(context);

        actionBar.setCastShadows(false);
        actionBar.setVisibility(View.GONE);
        actionBar.setAllowOverlayTitle(false);

        FrameLayout frameLayout = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                final int inset = AndroidUtilities.isTablet() || getPaddingTop() > 0 ? 0 : AndroidUtilities.statusBarHeight;
                if (actionBarContainer != null) {
                    actionBarContainer.getLayoutParams().height = ActionBar.getCurrentActionBarHeight();
                    ((MarginLayoutParams) actionBarContainer.getLayoutParams()).topMargin = inset;
                }
                if (profilePage != null) {
                    profilePage.measurePreview(MeasureSpec.getSize(heightMeasureSpec), inset);
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        frameLayout.setFitsSystemWindows(true);

        colorBar = new ColoredActionBar(context, resourceProvider) {
            @Override
            protected void onUpdateColor() {
                updateLightStatusBar();
                updateActionBarButtonsColor();
            }

            private int lastBtnColor = 0;
            public void updateActionBarButtonsColor() {
                final int btnColor = getActionBarButtonColor();
                if (lastBtnColor != btnColor) {
                    if (backButton != null) {
                        lastBtnColor = btnColor;
                        backButton.setColorFilter(new PorterDuffColorFilter(btnColor, PorterDuff.Mode.SRC_IN));
                        titleView.setTextColor(btnColor);
                    }
                }
            }
        };
        if (profilePage != null) {
            colorBar.setColor(profilePage.getSelectedProfilePeerColor(), false);
            profilePage.profilePreview.updateLook();
        }
        frameLayout.addView(colorBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.FILL_HORIZONTAL));

        frameLayout.addView(profilePage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        actionBarContainer = new FrameLayout(context);
        frameLayout.addView(actionBarContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.FILL_HORIZONTAL));

        titleView = new TextView(context);
        titleView.setText(getString(R.string.FG_Menu_Profiles));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(Color.WHITE);
        actionBarContainer.addView(titleView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        colorBar.setProgressToGradient(1f);
        updateLightStatusBar();

        backButton = new ImageView(context);
        backButton.setScaleType(ImageView.ScaleType.CENTER);
        backButton.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_actionBarWhiteSelector), Theme.RIPPLE_MASK_CIRCLE_20DP));
        backButton.setImageResource(R.drawable.ic_ab_back);
        backButton.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        backButton.setOnClickListener(v -> {
            if (onBackPressed(true)) {
                finishFragment();
            }
        });
        actionBarContainer.addView(backButton, LayoutHelper.createFrame(54, 54, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        colorBar.updateColors();

        fragmentView = contentView = frameLayout;

        if (pendingRowSlug != null) {
            AndroidUtilities.runOnUIThread(this::scrollToPendingRow, 300);
        }
        return contentView;
    }

    @Override
    public void onFragmentClosed() {
        super.onFragmentClosed();
        Bulletin.removeDelegate(this);
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> descriptions = super.getThemeDescriptions();
        descriptions.addAll(SimpleThemeDescription.createThemeDescriptions(this::updateColors,
                Theme.key_windowBackgroundWhite,
                Theme.key_windowBackgroundWhiteBlackText,
                Theme.key_windowBackgroundWhiteGrayText2,
                Theme.key_listSelector,
                Theme.key_windowBackgroundGray,
                Theme.key_windowBackgroundWhiteGrayText4,
                Theme.key_text_RedRegular,
                Theme.key_windowBackgroundChecked,
                Theme.key_windowBackgroundCheckText,
                Theme.key_switchTrackBlue,
                Theme.key_switchTrackBlueChecked,
                Theme.key_switchTrackBlueThumb,
                Theme.key_switchTrackBlueThumbChecked
        ));
        return descriptions;
    }

    @SuppressLint("NotifyDataSetChanged")
    private void updateColors() {
        contentView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        profilePage.updateColors();
        if (colorBar != null) {
            colorBar.updateColors();
        }
        setNavigationBarColor(getNavigationBarColor());
    }

    private static class ColoredActionBar extends View {

        private int defaultColor;
        private final Theme.ResourcesProvider resourcesProvider;

        public ColoredActionBar(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            defaultColor = Theme.getColor(Theme.key_actionBarDefault, resourcesProvider);
            setColor(-1, -1, false);
        }

        public void setColor(int currentAccount, int colorId, boolean animated) {
            MessagesController.PeerColor peerColor = null;
            if (colorId >= 0 && currentAccount >= 0) {
                MessagesController.PeerColors peerColors = MessagesController.getInstance(currentAccount).profilePeerColors;
                peerColor = peerColors == null ? null : peerColors.getColor(colorId);
            }
            setColor(peerColor, animated);
        }

        public void setColor(MessagesController.PeerColor peerColor, boolean animated) {
            isDefault = false;
            if (peerColor == null) {
                isDefault = true;
                color1 = color2 = Theme.getColor(Theme.key_actionBarDefault, resourcesProvider);
            } else {
                final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                color1 = peerColor.getBgColor1(isDark);
                color2 = peerColor.getBgColor2(isDark);
            }
            if (!animated) {
                color1Animated.set(color1, true);
                color2Animated.set(color2, true);
            }
            invalidate();
        }

        private float progressToGradient = 0;
        public void setProgressToGradient(float progress) {
            if (Math.abs(progressToGradient - progress) > 0.001f) {
                progressToGradient = progress;
                onUpdateColor();
                invalidate();
            }
        }

        public boolean isDefault;
        public int color1, color2;
        private final AnimatedColor color1Animated = new AnimatedColor(this, 350, CubicBezierInterpolator.EASE_OUT_QUINT);
        private final AnimatedColor color2Animated = new AnimatedColor(this, 350, CubicBezierInterpolator.EASE_OUT_QUINT);

        private int backgroundGradientColor1, backgroundGradientColor2, backgroundGradientWidth, backgroundGradientHeight;
        private RadialGradient backgroundGradient;
        private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        protected void onUpdateColor() {

        }

        private int barHeight;
        private int[] page;
        private LinearGradient pageGradient;
        private int pageHeight;
        private final Paint pagePaint = new Paint();

        public void setPage(int[] colors) {
            if (java.util.Arrays.equals(page, colors)) return;
            page = colors;
            pageGradient = null;
            onUpdateColor();
            invalidate();
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            if (page != null) {
                if (pageGradient == null || pageHeight != getHeight()) {
                    pageHeight = getHeight();
                    pageGradient = new LinearGradient(0, 0, 0, Math.max(1, pageHeight), page, new float[]{0f, .7f, 1f}, Shader.TileMode.CLAMP);
                    pagePaint.setShader(pageGradient);
                }
                canvas.drawRect(0, 0, getWidth(), getHeight(), pagePaint);
                return;
            }
            final int color1 = color1Animated.set(this.color1);
            final int color2 = color2Animated.set(this.color2);
            if (backgroundGradient == null || backgroundGradientColor1 != color1 || backgroundGradientColor2 != color2 || backgroundGradientWidth != getWidth() || backgroundGradientHeight != getHeight()) {
                backgroundGradientWidth = getWidth();
                backgroundGradientHeight = getHeight();
                backgroundGradient = new RadialGradient(
                    backgroundGradientWidth / 2f, backgroundGradientHeight * 0.40f,
                    distance(0, 0, backgroundGradientWidth, backgroundGradientHeight) * 0.75f,
                    new int[] { backgroundGradientColor2 = color2, backgroundGradientColor1 = color1 },
                    new float[] { 0, 1 },
                    Shader.TileMode.CLAMP
                );
                backgroundPaint.setShader(backgroundGradient);
                onUpdateColor();
            }
            if (progressToGradient < 1) {
                canvas.drawColor(defaultColor);
            }
            if (progressToGradient > 0) {
                backgroundPaint.setAlpha((int) (0xFF * progressToGradient));
                canvas.drawRect(0, 0, getWidth(), getHeight(), backgroundPaint);
            }
        }

        protected boolean ignoreMeasure;

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, ignoreMeasure ? heightMeasureSpec : MeasureSpec.makeMeasureSpec(barHeight > 0 ? barHeight : AndroidUtilities.statusBarHeight + dp(230), MeasureSpec.EXACTLY));
        }

        public void updateColors() {
            defaultColor = Theme.getColor(Theme.key_actionBarDefault, resourcesProvider);
            onUpdateColor();
            invalidate();
        }

        public int getColor() {
            if (page != null) return page[0];
            return ColorUtils.blendARGB(Theme.getColor(Theme.key_actionBarDefault, resourcesProvider), ColorUtils.blendARGB(color1Animated.get(), color2Animated.get(), .75f), progressToGradient);
        }

        public int getActionBarButtonColor() {
            if (page != null) return AndroidUtilities.computePerceivedBrightness(page[0]) > .7f ? Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider) : Color.WHITE;
            return ColorUtils.blendARGB(Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider), isDefault ? Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider) : Color.WHITE, progressToGradient);
        }
    }

    private class ProfilePreview extends FrameLayout {

        private final Theme.ResourcesProvider resourcesProvider;

        protected final ImageReceiver imageReceiver = new ImageReceiver(this);
        protected final AvatarDrawable avatarDrawable = new AvatarDrawable();
        protected final SimpleTextView titleView, subtitleView;

        private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable statusEmoji;
        private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable emoji = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(this, false, dp(20), AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC);
        private final StoriesUtilities.StoryGradientTools storyGradient = new StoriesUtilities.StoryGradientTools(this, false);

        public ProfilePreview(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider) {
            super(context);

            this.resourcesProvider = resourcesProvider;

            titleView = new SimpleTextView(context) {
                @Override
                protected void onAttachedToWindow() {
                    super.onAttachedToWindow();
                    statusEmoji.attach();
                }

                @Override
                protected void onDetachedFromWindow() {
                    super.onDetachedFromWindow();
                    statusEmoji.detach();
                }
            };
            statusEmoji = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(titleView, dp(24));
            titleView.setLeftDrawableOutside(true);
            titleView.setRightDrawableOutside(true);
            titleView.setRightDrawableOnClick(v -> statusEmoji.play());
            titleView.setTextColor(0xFFFFFFFF);
            titleView.setTextSize(20);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setWidthWrapContent(true);
            addView(titleView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM, 16, 0, 16, 40.33f));

            subtitleView = new SimpleTextView(context);
            subtitleView.setTextSize(14);
            subtitleView.setTextColor(0x80FFFFFF);
            subtitleView.setGravity(Gravity.CENTER_HORIZONTAL);
            addView(subtitleView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM, 16, 0, 16, 20.66f));

            imageReceiver.setRoundRadius(dp(96));
            CharSequence title;
            TLGen_User user = getUserConfig().getCurrentUser();
            title = UserObject.getUserName(user);

            avatarDrawable.setInfo(currentAccount, user);
            imageReceiver.setForUserOrChat(user, avatarDrawable);
            try {
                title = Emoji.replaceEmoji(title, null, false);
            } catch (Exception ignore) {
            }

            titleView.setText(title);
            String tgPremium = FinegramAppearanceConfig.INSTANCE.getDisablePremiumStatuses() ? " | TG Premium" : "";
            subtitleView.setText(getString(R.string.Online) + tgPremium);

            final String username = UserObject.getPublicUsername(user);
            cardValue = "@" + (TextUtils.isEmpty(username) ? "username" : username);
            imageReceiver.setDelegate((receiver, set, thumb, memCache) -> updateLook());

            setWillNotDraw(false);
            updateStyle(false);
        }

        private static final int BUTTONS_TOP = 199;
        private static final int CLASSIC_BUTTONS = 74;
        private static final String SAMPLE_PHONE = "79000000000";

        private final RectF cardRect = new RectF();
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint cardLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint cardValuePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final String cardValue;
        private ProfileActionsView actionsView;
        private boolean modern, compact;

        int contentHeight() {
            if (!modern) return dp(230 + classicButtons());
            final int buttonsBottom = dp(BUTTONS_TOP + (FinegramAppearanceConfig.INSTANCE.getProfileButtonLabels() ? 68 : 49));
            return buttonsBottom + dp(compact ? 12 : 12 + 54 + 12);
        }

        private int classicButtons() {
            return modern || compact ? 0 : CLASSIC_BUTTONS;
        }

        private Boolean buttonsModern;

        private void updateButtons() {
            final boolean shown = modern || !compact;
            if (actionsView != null && (!shown || buttonsModern == null || buttonsModern != modern)) {
                removeView(actionsView);
                actionsView = null;
            }
            if (!shown || actionsView != null) return;
            buttonsModern = modern;
            final int height = dp(modern ? 80 : CLASSIC_BUTTONS);
            final float scale = modern ? .9f : 1f;
            actionsView = new ProfileActionsView(getContext(), height) {
                @Override
                public boolean onTouchEvent(MotionEvent event) {
                    return false;
                }

                @Override
                protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                    super.onSizeChanged(w, h, oldw, oldh);
                    setPivotX(w / 2f);
                    setPivotY(0);
                }
            };
            actionsView.mode = ProfileActionsView.MODE_USER;
            actionsView.beginApplyingActions();
            actionsView.set(ProfileActionsView.KEY_MESSAGE, true);
            actionsView.set(ProfileActionsView.KEY_CALL, true);
            actionsView.set(ProfileActionsView.KEY_VIDEO, true);
            actionsView.setNotifications(true);
            actionsView.commitActions();
            actionsView.updatePosition(0, height);
            actionsView.setScaleX(scale);
            actionsView.setScaleY(scale);
            actionsView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(actionsView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, modern ? Gravity.TOP : Gravity.BOTTOM));
        }

        void updateStyle(boolean animated) {
            modern = FinegramAppearanceConfig.INSTANCE.getProfileModern();
            updateButtons();
            place(titleView, 142, 40.33f + classicButtons());
            place(subtitleView, 171, 20.66f + classicButtons());
            if (actionsView != null) {
                ((MarginLayoutParams) actionsView.getLayoutParams()).topMargin = modern ? topInset + dp(BUTTONS_TOP) : 0;
                actionsView.invalidate();
            }
            setColor(peerColor, false);
            requestLayout();
            if (animated) {
                animate().cancel();
                setAlpha(0f);
                animate().alpha(1f).setDuration(220).start();
            }
        }

        private void place(View view, float top, float bottom) {
            final LayoutParams params = (LayoutParams) view.getLayoutParams();
            params.gravity = Gravity.CENTER_HORIZONTAL | (modern ? Gravity.TOP : Gravity.BOTTOM);
            params.topMargin = modern ? topInset + dp(top) : 0;
            params.bottomMargin = modern ? 0 : dp(bottom);
            view.setLayoutParams(params);
        }

        void updateLook() {
            if (!modern) {
                if (colorBar != null) colorBar.setPage(null);
                if (actionsView != null) {
                    final boolean lightBar = peerColor == null && AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_actionBarDefault)) > .72f;
                    actionsView.setActionsColor(lightBar ? ColorUtils.blendARGB(getThemedColor(Theme.key_actionBarDefault) | 0xFF000000, Color.BLACK, .05f) : 0x33000000, false);
                }
                return;
            }
            final boolean dark = Theme.isCurrentThemeDark();
            final int gray = getThemedColor(Theme.key_windowBackgroundGray) | 0xFF000000;
            final int black = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
            FGProfileLook look = null;
            int page = gray;
            if (peerColor != null) {
                look = new FGProfileLook(peerColor.getBgColor2(dark) | 0xFF000000, peerColor.getBgColor1(dark) | 0xFF000000);
                page = look.bottom;
            } else if (FinegramAppearanceConfig.INSTANCE.getProfileAccentPage()) {
                int source = FGProfileLook.average(imageReceiver.getBitmap());
                if (source == 0) source = avatarDrawable.getColor();
                page = FGProfileLook.accentPage(source == 0 ? getThemedColor(Theme.key_featuredStickers_addButton) : source, gray);
            }
            if (look == null) {
                titleView.setTextColor(black);
                subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
            }
            cardPaint.setColor(page != gray && FinegramAppearanceConfig.INSTANCE.getProfileTintCards() ? FGProfileLook.cardTint(page) : getThemedColor(Theme.key_windowBackgroundWhite));
            cardLabelPaint.setColor(look == null ? getThemedColor(Theme.key_windowBackgroundWhiteGrayText2) : dark ? look.label : ColorUtils.blendARGB(look.bottom, Color.BLACK, .3f));
            cardValuePaint.setColor(look != null && dark ? look.value : black);
            if (actionsView != null) {
                final boolean light = look == null && !dark;
                actionsView.setActionsColor(light ? 0xB3FFFFFF : 0x3A000000, false);
                actionsView.setModernDarkIcons(light);
            }
            if (colorBar != null) colorBar.setPage(look == null ? new int[]{page, page, page} : new int[]{look.top, look.mid, look.bottom});
            invalidate();
        }

        private void drawCard(Canvas canvas) {
            if (!modern || compact) return;
            cardRect.set(dp(16), getHeight() - dp(12 + 54), getWidth() - dp(16), getHeight() - dp(12));
            canvas.drawRoundRect(cardRect, dp(18), dp(18), cardPaint);
            cardLabelPaint.setTextSize(dp(13));
            final float width = (cardRect.width() - dp(16 * 2 + 12)) / 2f;
            final boolean hidden = FinegramAppearanceConfig.INSTANCE.getProfileHidePhoneNumber();
            final String phone = PhoneFormat.getInstance().format("+" + SAMPLE_PHONE);
            final String country = hidden ? null : PhoneCountryHelper.describe(SAMPLE_PHONE);
            final String phoneLabel = getString(R.string.PhoneMobile) + (TextUtils.isEmpty(country) ? "" : " · " + country);
            drawField(canvas, phoneLabel, hidden ? getChatsPasswordHelper().replaceStringToSpoilers(phone, true) : phone, cardRect.left + dp(16), width);
            drawField(canvas, getString(R.string.Username), cardValue, cardRect.left + dp(16 + 12) + width, width);
        }

        private void drawField(Canvas canvas, String label, String value, float x, float width) {
            canvas.drawText(TextUtils.ellipsize(label, cardLabelPaint, width, TextUtils.TruncateAt.END).toString(), x, cardRect.top + dp(21), cardLabelPaint);
            cardValuePaint.setTextSize(dp(16));
            final float full = cardValuePaint.measureText(value);
            if (full > width) cardValuePaint.setTextSize(Math.max(dp(13), dp(16) * width / full));
            canvas.drawText(TextUtils.ellipsize(value, cardValuePaint, width, TextUtils.TruncateAt.END).toString(), x, cardRect.top + dp(42), cardValuePaint);
        }

        public void overrideAvatarColor(int colorId) {
            final int color1, color2;
            if (colorId >= 14) {
                MessagesController.PeerColors peerColors = getMessagesController().peerColors;
                MessagesController.PeerColor peerColor = peerColors != null ? peerColors.getColor(colorId) : null;
                if (peerColor != null) {
                    final int peerColorValue = peerColor.getColor1();
                    color1 = getThemedColor(Theme.keys_avatar_background[AvatarDrawable.getPeerColorIndex(peerColorValue)]);
                    color2 = getThemedColor(Theme.keys_avatar_background2[AvatarDrawable.getPeerColorIndex(peerColorValue)]);
                } else {
                    color1 = getThemedColor(Theme.keys_avatar_background[AvatarDrawable.getColorIndex(colorId)]);
                    color2 = getThemedColor(Theme.keys_avatar_background2[AvatarDrawable.getColorIndex(colorId)]);
                }
            } else {
                color1 = getThemedColor(Theme.keys_avatar_background[AvatarDrawable.getColorIndex(colorId)]);
                color2 = getThemedColor(Theme.keys_avatar_background2[AvatarDrawable.getColorIndex(colorId)]);
            }
            avatarDrawable.setColor(color1, color2);
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            emoji.attach();
            imageReceiver.onAttachedToWindow();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            emoji.detach();
            imageReceiver.onDetachedFromWindow();
        }

        private int getThemedColor(int key) {
            return Theme.getColor(key, resourcesProvider);
        }

        private MessagesController.PeerColor peerColor;
        public void setColor(int colorId, boolean animated) {
            MessagesController.PeerColors peerColors = getMessagesController().profilePeerColors;
            MessagesController.PeerColor peerColor = peerColors == null ? null : peerColors.getColor(colorId);
            setColor(peerColor, animated);
        }

        public void setColor(MessagesController.PeerColor peerColor, boolean animated) {
            this.peerColor = peerColor;
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            if (peerColor != null) {
                if (peerColor.patternColor != 0) {
                    emoji.setColor(peerColor.patternColor);
                } else {
                    emoji.setColor(adaptProfileEmojiColor(peerColor.getBgColor1(isDark)));
                }
                statusEmoji.setColor(ColorUtils.blendARGB(peerColor.getStoryColor1(Theme.isCurrentThemeDark()), 0xFFFFFFFF, 0.25f));
                final int accentColor = ColorUtils.blendARGB(peerColor.getStoryColor1(isDark), peerColor.getStoryColor2(isDark), .5f);
                if (!Theme.hasHue(getThemedColor(Theme.key_actionBarDefault))) {
                    subtitleView.setTextColor(accentColor);
                } else {
                    subtitleView.setTextColor(Theme.changeColorAccent(getThemedColor(Theme.key_actionBarDefault), accentColor, getThemedColor(Theme.key_avatar_subtitleInProfileBlue), isDark, accentColor));
                }
                titleView.setTextColor(Color.WHITE);
            } else {
                if (AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_actionBarDefault)) > .8f) {
                    emoji.setColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));
                } else if (AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_actionBarDefault)) < .2f) {
                    emoji.setColor(Theme.multAlpha(getThemedColor(Theme.key_actionBarDefaultTitle), .5f));
                } else {
                    emoji.setColor(adaptProfileEmojiColor(getThemedColor(Theme.key_actionBarDefault)));
                }
                statusEmoji.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
                subtitleView.setTextColor(getThemedColor(Theme.key_actionBarDefaultSubtitle));
                titleView.setTextColor(getThemedColor(Theme.key_actionBarDefaultTitle));
            }

            storyGradient.setColor(peerColor, animated);
            updateLook();
            invalidate();
        }

        public void setEmoji(long docId, boolean animated) {
            if (docId == 0) {
                emoji.set((Drawable) null, animated);
            } else {
                emoji.set(docId, animated);
            }
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            if (peerColor != null) {
                if (peerColor.patternColor != 0) {
                    emoji.setColor(peerColor.patternColor);
                } else {
                    emoji.setColor(adaptProfileEmojiColor(peerColor.getBgColor1(isDark)));
                }
            } else if (AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_actionBarDefault)) > .8f) {
                emoji.setColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));
            } else if (AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_actionBarDefault)) < .2f) {
                emoji.setColor(Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultTitle), .5f));
            } else {
                emoji.setColor(adaptProfileEmojiColor(Theme.getColor(Theme.key_actionBarDefault)));
            }
            if (peerColor != null) {
                statusEmoji.setColor(ColorUtils.blendARGB(peerColor.getColor(1, resourcesProvider), peerColor.hasColor6(isDark) ? peerColor.getColor(4, resourcesProvider) : peerColor.getColor(2, resourcesProvider), .5f));
            } else {
                statusEmoji.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
            }
            invalidate();
        }

        private boolean hasStatusEmoji;

        void updateStatusDrawable() {
            titleView.setRightDrawable(hasStatusEmoji && !FinegramAppearanceConfig.INSTANCE.getDisablePremiumStatuses() ? statusEmoji : null);
        }

        public void setStatusEmoji(long docId, boolean isCollectible, boolean animated) {
            hasStatusEmoji = docId != 0;
            updateStatusDrawable();
            if (docId == 0) return;
            statusEmoji.set(docId, animated);
            statusEmoji.setParticles(isCollectible, animated);
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            if (peerColor != null) {
                statusEmoji.setColor(ColorUtils.blendARGB(peerColor.getColor2(isDark), peerColor.hasColor6(isDark) ? peerColor.getColor5(isDark) : peerColor.getColor3(isDark), .5f));
            } else {
                statusEmoji.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
            }
        }

        private final RectF rectF = new RectF();
        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            final int size = dp(modern ? 78 : 86);
            final int top = modern ? topInset + dp(56) : getHeight() - dp(82 + classicButtons()) - size;
            rectF.set((getWidth() - size) / 2f, top, (getWidth() + size) / 2f, top + size);
            StarGiftPatterns.drawProfileAnimatedPattern(
                canvas,
                emoji,
                getWidth(),
                modern ? topInset + dp(192) : getHeight() - dp(classicButtons()),
                1.0f,
                rectF,
                1.0f
            );

            imageReceiver.setRoundRadius(dp(54));
            imageReceiver.setImageCoords(rectF);
            imageReceiver.draw(canvas);

            final float r = rectF.width() / 2f + dp(4);
            final float rr = dp(58);
            canvas.drawRoundRect(
                rectF.centerX() - r,
                rectF.centerY() - r,
                rectF.centerX() + r,
                rectF.centerY() + r,
                rr, rr,
                storyGradient.getPaint(rectF)
            );
            drawCard(canvas);

            super.dispatchDraw(canvas);
        }
    }

    public int adaptProfileEmojiColor(int color) {
        final boolean isDark = AndroidUtilities.computePerceivedBrightness(color) < .2f;
        return Theme.adaptHSV(color, +.5f, isDark ? +.28f : -.28f);
    }

    private String birthdayString() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.YEAR, 2022);
        calendar.set(Calendar.MONTH, 0);
        calendar.set(Calendar.DAY_OF_MONTH, 15);
        return LocaleController.getInstance().getFormatterBoostExpired().format(calendar.getTimeInMillis());
    }

    public int processColor(int color) {
        return color;
    }

    @Override
    public boolean isLightStatusBar() {
        if (colorBar == null) {
            return super.isLightStatusBar();
        }
        return ColorUtils.calculateLuminance(colorBar.getColor()) > 0.7f;
    }

    public void updateLightStatusBar() {
        if (getParentActivity() == null) return;
        AndroidUtilities.setLightStatusBar(getParentActivity().getWindow(), isLightStatusBar());
    }

    @Override
    public boolean isActionBarCrossfadeEnabled() {
        return false;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return false;
    }

}