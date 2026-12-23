/*
 * Licensed under GNU GPL v. 2 or later.
 */            
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */
                                              
  
                                                                                                                                                                     
                                                                                                                                                                    
                                                         
   

package com.th3nekit.finegram.cards;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.core.content.ContextCompat;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Stories.recorder.Weather;

import java.lang.ref.WeakReference;

public class FGWeatherCard extends FGCard {

    private static final String PLACEHOLDER = "—";
    private static final long CITY_FRESH_MS = 15 * 60 * 1000;

    private static Weather.State cityState;
    private static long cityStateTime;

    private boolean needsPermission;
    private int requestGeneration;
    private boolean lifecycleAttached;

    public FGWeatherCard(Context context, Theme.ResourcesProvider resourcesProvider, int iconRes) {
        super(context, resourcesProvider);
        setIconVisible(false);
        Weather.State cached = cachedState();
        if (cached != null) {
            setText(render(cached), false);
        } else {
            setText(PLACEHOLDER, false);
        }
    }

    @Override
    public int getCardId() {
        return FGCardType.WEATHER.id;
    }

    @Override
    public long getRefreshInterval() {
        return 1800000; 
    }

    @Override
    protected void onAttachedToWindow() {
        lifecycleAttached = true;
        requestGeneration++;
        super.onAttachedToWindow();
    }

    @Override
    public void onUpdateData(boolean force) {
        if (!lifecycleAttached || !isAttachedToWindow()) return;
        final int generation = ++requestGeneration;
        final WeakReference<FGWeatherCard> cardRef = new WeakReference<>(this);
        double[] custom = customLocation();
        if (custom != null) {
            showWeatherState();
            boolean fresh = cityState != null && System.currentTimeMillis() - cityStateTime < CITY_FRESH_MS;
            Weather.State cached = cachedState();
            showCached(cached);
            if (cached != null && fresh && !force) {
                stopLoading();
                markDataUpdated();
                return;
            }
            Weather.fetch(custom[0], custom[1], false, state -> {
                if (state != null) {
                    cityState = state;
                    cityStateTime = System.currentTimeMillis();
                }
                FGWeatherCard card = cardRef.get();
                if (card != null) card.onFetched(generation, state);
            });
            return;
        }

        if (!hasLocationPermission()) {
            showGrantState();
            return;
        }

        showWeatherState();
        showCached(cachedState());
        Weather.fetch(false, state -> {
            FGWeatherCard card = cardRef.get();
            if (card != null) card.onFetched(generation, state);
        });
    }

    private void onFetched(int generation, Weather.State state) {
        if (!lifecycleAttached || generation != requestGeneration || !isAttachedToWindow()) {
            return;
        }
        if (state != null) {
            showWeatherState();
            setText(render(state), true);
        } else if (cachedState() == null) {
            setText(PLACEHOLDER, true);
        }
        stopLoading();
        markDataUpdated();
    }

    private void showWeatherState() {
        needsPermission = false;
        setIconVisible(false);
    }

    private void showGrantState() {
        needsPermission = true;
        stopLoading();
        setIcon(R.drawable.msg_location_solar);   
        setText(LocaleController.getString(R.string.FG_Cards_NameWeather), true);
        setContentDescription(LocaleController.getString(R.string.FG_Cards_NameWeather) + ": "
                + LocaleController.getString(R.string.FG_Cards_GrantLocation));
    }

    private void showCached(Weather.State cached) {
        if (cached != null) {
            setText(render(cached), true);
        } else {
            setText(PLACEHOLDER, true);
            startLoading();
        }
    }

    private static Weather.State cachedState() {
        double[] custom = customLocation();
        if (custom == null) return Weather.getCached();
        return cityState != null && cityState.lat == custom[0] && cityState.lng == custom[1] ? cityState : null;
    }

    public static CharSequence liveValueText() {
        Weather.State cached = cachedState();
        return cached != null ? render(cached) : null;
    }

    private static String render(Weather.State state) {
        String emoji = state.getEmoji();
        String temp = state.getTemperature();
        if (temp == null || temp.isEmpty()) return PLACEHOLDER;
        if (emoji == null || emoji.isEmpty()) return temp;
        return emoji + " " + temp;
    }

    private static boolean hasLocationPermission() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return false;
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private static double[] customLocation() {
        String json = FGCardsConfig.getCustomWeatherLocation();
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (o.has("lat") && o.has("lng")) {
                return new double[]{o.getDouble("lat"), o.getDouble("lng")};
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    @Override
    protected boolean isBranded() {
        return true;
    }

    @Override
    public void onCardClicked() {
        if (!lifecycleAttached || !isAttachedToWindow()) return;
        if (needsPermission) {
            startLoading();
            final int generation = ++requestGeneration;
            final WeakReference<FGWeatherCard> cardRef = new WeakReference<>(this);
            Weather.fetch(true, state -> {
                FGWeatherCard card = cardRef.get();
                if (card == null || !card.lifecycleAttached
                        || generation != card.requestGeneration || !card.isAttachedToWindow()) {
                    return;
                }
                if (state != null) {
                    card.showWeatherState();
                    card.setText(render(state), true);
                    card.markDataUpdated();
                } else if (!hasLocationPermission()) {
                    card.showGrantState();   
                }
                card.stopLoading();
            });
            return;
        }
        onUpdateData(true); 
    }

    @Override
    protected void onDetachedFromWindow() {
        lifecycleAttached = false;
        requestGeneration++;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onCardLongClicked() {
        return false;
    }

    @Override
    public void updateColors() {
        setTextColor(0xffffffff);
    }
}
