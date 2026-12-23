/*
 * Licensed under GNU GPL v. 2 or later.
 */            
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */
                                              
  
                                                                                                                                                                     
                                                                                                                                                                    
                                                         
   

package com.th3nekit.finegram.cards.preferences;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.text.InputType;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import com.th3nekit.finegram.preferences.BaseCGPreferencesEntry;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;
import com.th3nekit.finegram.helpers.ui.PopupHelper;
import com.th3nekit.finegram.cards.FGCardsRegistry;
import com.th3nekit.finegram.cards.FGCardType;
import com.th3nekit.finegram.cards.FGCardsConfig;
import com.th3nekit.finegram.cards.FGWeatherCity;

public class FGCardsPreferencesEntry extends BaseCGPreferencesEntry implements FGCardRow.Listener {

    private static final int ID_ENABLED            = 100;
    private static final int ID_INFINITE_SCROLL    = 101;
    private static final int ID_AUTO_SCROLL        = 102;
    private static final int ID_APPEARANCE         = 103;

    private static final int ID_CARD_BASE          = 1000;

    private int activeReorderSectionId = -1;

    private static final String[] CURRENCIES = {
            "AUTO", "USD", "EUR", "RUB", "GBP", "UAH", "KZT", "PLN", "TRY", "CNY", "JPY", "BYN", "INR"
    };

    private final SparseArray<FGCardRow> rows = new SparseArray<>();
    private FGCardAppearanceCell appearanceCell;

    @Override
    public String getTitle() {
        return LocaleController.getString(R.string.FG_Cards_Title);
    }

    @Override
    public View createView(android.content.Context context) {
        View view = super.createView(context);
        listView.listenReorder(this::onReordered);
        listView.allowReorder(true);
        return view;
    }

    @Override
    public void onFragmentDestroy() {
        rows.clear();
        appearanceCell = null;
        super.onFragmentDestroy();
    }

    private FGCardRow getRow(FGCardsRegistry.CardInfo info, boolean active) {
        FGCardRow row = rows.get(info.id);
        if (row == null) {
            row = new FGCardRow(getParentActivity(), getResourceProvider());
            row.setListener(this);
            rows.put(info.id, row);
        }
        row.bind(info, details(info.id), active, active && hasOptions(info.id));
        return row;
    }

    private static boolean hasOptions(int id) {
        return id == FGCardType.TON.id || id == FGCardType.BTC.id || id == FGCardType.USD.id || id == FGCardType.WEATHER.id;
    }

    private static CharSequence details(int id) {
        if (id != FGCardType.WEATHER.id) return null;
        String city = FGCardsConfig.getCustomWeatherAddress();
        return TextUtils.isEmpty(city) ? LocaleController.getString(R.string.FG_Cards_WeatherHere) : city;
    }

    @Override
    public void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final boolean enabled = FGCardsConfig.isEnabled();

        items.add(UItem.asHeader(LocaleController.getString(R.string.FG_Cards_GeneralHeader)));
        items.add(UItem.asCheck(ID_ENABLED, LocaleController.getString(R.string.FG_Cards_Enable))
                .setChecked(enabled));

        if (enabled) {
            items.add(UItem.asCheck(ID_INFINITE_SCROLL,
                            LocaleController.getString(R.string.FG_Cards_InfiniteScroll))
                    .setChecked(FGCardsConfig.isInfiniteScrolling()));

            items.add(UItem.asCheck(ID_AUTO_SCROLL,
                            LocaleController.getString(R.string.FG_Cards_AutoScroll))
                    .setChecked(FGCardsConfig.isAutoScroll()));

            final List<Integer> active = FGCardsConfig.getActiveCards();
            final List<Integer> hidden = FGCardsConfig.getHiddenCards();

            items.add(UItem.asShadow(null));
            items.add(UItem.asHeader(LocaleController.getString(R.string.FG_Cards_Appearance)));
            if (appearanceCell == null) {
                appearanceCell = new FGCardAppearanceCell(getContext(), getResourceProvider());
            }
            appearanceCell.refresh();
            items.add(SettingsHelper.asCustomWithBackground(ID_APPEARANCE, appearanceCell,
                    LayoutHelper.WRAP_CONTENT));
            items.add(UItem.asShadow(LocaleController.getString(R.string.FG_Cards_AppearanceHint)));
            items.add(UItem.asHeader(LocaleController.getString(R.string.FG_Cards_ActiveHeader)));

            activeReorderSectionId = adapter.reorderSectionStart();
            for (int pillId : active) {
                FGCardsRegistry.CardInfo info = FGCardsRegistry.get(pillId);
                if (info == null) continue;
                items.add(UItem.asCustom(ID_CARD_BASE + pillId, getRow(info, true)));
            }
            adapter.reorderSectionEnd();

            if (!hidden.isEmpty()) {
                items.add(UItem.asShadow(null));
                items.add(UItem.asHeader(LocaleController.getString(R.string.FG_Cards_HiddenHeader)));
                for (int pillId : hidden) {
                    FGCardsRegistry.CardInfo info = FGCardsRegistry.get(pillId);
                    if (info == null) continue;
                    items.add(UItem.asCustom(ID_CARD_BASE + pillId, getRow(info, false)));
                }
            }
        }

        items.add(UItem.asShadow(LocaleController.getString(R.string.FG_Cards_Footer)));
    }

    @Override
    public void onClick(UItem item, View view, int position, float x, float y) {
        if (item == null) return;
        final int id = item.id;

        if (id == ID_ENABLED) {
            FGCardsConfig.setEnabled(!FGCardsConfig.isEnabled());
            SettingsHelper.updateCheckState(view, FGCardsConfig.isEnabled());
            reload();
        } else if (id == ID_INFINITE_SCROLL) {
            boolean v = !FGCardsConfig.isInfiniteScrolling();
            FGCardsConfig.setInfiniteScrolling(v);
            SettingsHelper.updateCheckState(view, v);
        } else if (id == ID_AUTO_SCROLL) {
            boolean v = !FGCardsConfig.isAutoScroll();
            FGCardsConfig.setAutoScroll(v);
            SettingsHelper.updateCheckState(view, v);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.infoCardsSettingsChanged);
        }
    }


    @Override
    public void onToggle(int pillId, boolean active) {
        if (active) {
            moveToActive(pillId);
        } else {
            moveToHidden(pillId);
        }
        reload();
    }

    @Override
    public void onBodyTap(int pillId) {
        if (!FGCardsConfig.isCardActive(pillId) || !hasOptions(pillId)) return;
        if (pillId == FGCardType.WEATHER.id) {
            showWeatherPlaces();
        } else {
            showCurrencyPicker(pillId);
        }
    }

    private void showWeatherPlaces() {
        if (getParentActivity() == null) return;
        String city = FGCardsConfig.getCustomWeatherAddress();
        boolean custom = !TextUtils.isEmpty(city);
        ArrayList<String> labels = new ArrayList<>();
        labels.add(LocaleController.getString(R.string.FG_Cards_WeatherHere));
        if (custom) labels.add(city);
        labels.add(LocaleController.getString(R.string.FG_Cards_WeatherOther));
        PopupHelper.show(labels, LocaleController.getString(R.string.FG_Cards_NameWeather), custom ? 1 : 0, getParentActivity(), i -> {
            if (i == labels.size() - 1) {
                showCityInput();
            } else if (i == 0) {
                FGCardsConfig.setCustomWeather(null, null);
                reload();
            }
        }, getResourceProvider());
    }

    private void showCityInput() {
        if (getParentActivity() == null) return;
        EditTextBoldCursor input = new EditTextBoldCursor(getParentActivity());
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHintText(LocaleController.getString(R.string.FG_Cards_WeatherCityHint));
        input.setHintColor(getThemedColor(Theme.key_dialogTextHint));
        input.setCursorColor(getThemedColor(Theme.key_chats_actionBackground));
        input.setCursorSize(dp(20));
        input.setCursorWidth(1.5f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setPadding(0, 0, 0, 0);
        input.setBackground(null);

        FrameLayout field = new FrameLayout(getParentActivity());
        field.setBackground(Theme.createRoundRectDrawable(dp(10), getThemedColor(Theme.key_dialogSearchBackground)));
        field.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 16, 12, 16, 12));
        FrameLayout wrapper = new FrameLayout(getParentActivity());
        wrapper.addView(field, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 22, 4, 22, 4));

        AlertDialog dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(LocaleController.getString(R.string.FG_Cards_WeatherOther))
                .setView(wrapper)
                .setPositiveButton(LocaleController.getString(R.string.Search), (d, which) -> searchCity(input.getText().toString()))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .create();
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            dialog.dismiss();
            searchCity(input.getText().toString());
            return true;
        });
        dialog.setOnShowListener(d -> {
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        });
        showDialog(dialog);
    }

    private void searchCity(String query) {
        if (TextUtils.isEmpty(query.trim()) || getParentActivity() == null) return;
        AlertDialog progress = new AlertDialog(getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER, getResourceProvider());
        progress.showDelayed(250);
        FGWeatherCity.search(query, cities -> {
            progress.dismiss();
            if (isFinished || getParentActivity() == null) return;
            if (cities == null || cities.isEmpty()) {
                BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(
                        cities == null ? R.string.FG_Cards_WeatherFailed : R.string.FG_Cards_WeatherNotFound)).show();
                return;
            }
            ArrayList<String> names = new ArrayList<>();
            ArrayList<String> regions = new ArrayList<>();
            for (FGWeatherCity city : cities) {
                names.add(city.name);
                regions.add(city.region);
            }
            PopupHelper.show(LocaleController.getString(R.string.FG_Cards_WeatherOther), names, regions, -1, getParentActivity(), i -> {
                cities.get(i).select();
                reload();
            }, getResourceProvider());
        });
    }


    private void showCurrencyPicker(int pillId) {
        ArrayList<String> labels = new ArrayList<>(Arrays.asList(CURRENCIES));
        labels.set(0, LocaleController.getString(R.string.Default));
        int selected = Math.max(0, Arrays.asList(CURRENCIES).indexOf(FGCardsConfig.getTargetCurrency(pillId)));
        PopupHelper.show(labels, LocaleController.getString(R.string.FG_Cards_Title), selected, getParentActivity(), i -> {
            FGCardsConfig.setTargetCurrency(pillId, CURRENCIES[i]);
            reload();
        });
    }


    private void moveToHidden(int pillId) {
        List<Integer> active = FGCardsConfig.getActiveCards();
        List<Integer> hidden = FGCardsConfig.getHiddenCards();
        if (active.size() <= 1) return;
        if (!active.remove((Integer) pillId)) return;
        if (!hidden.contains(pillId)) hidden.add(pillId);
        FGCardsConfig.setLayout(active, hidden);
    }

    private void moveToActive(int pillId) {
        List<Integer> active = FGCardsConfig.getActiveCards();
        List<Integer> hidden = FGCardsConfig.getHiddenCards();
        if (!hidden.remove((Integer) pillId)) return;
        if (!active.contains(pillId)) active.add(pillId);
        FGCardsConfig.setLayout(active, hidden);
    }

    private void onReordered(int sectionId, ArrayList<UItem> reordered) {
        if (sectionId != activeReorderSectionId) return;
        ArrayList<Integer> newActive = new ArrayList<>();
        for (UItem it : reordered) {
            if (it.id >= ID_CARD_BASE && it.id < ID_CARD_BASE + 1000) {
                newActive.add(it.id - ID_CARD_BASE);
            }
        }
        if (newActive.isEmpty()) return;
        FGCardsConfig.setLayout(newActive, FGCardsConfig.getHiddenCards());
    }

    private void reload() {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

}
