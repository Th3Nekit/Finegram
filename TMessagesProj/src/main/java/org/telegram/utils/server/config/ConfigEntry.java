package org.telegram.utils.server.config;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.telegram.tgnet.TLRPC;

import java.util.Collection;
import java.util.concurrent.CopyOnWriteArrayList;


abstract class ConfigEntry implements Config {
    private final String key;
    private String storageKey;
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    ConfigEntry(@NonNull String key) {
        this.key = key;
    }

    @NonNull
    @Override
    public final String key() {
        return key;
    }


    @NonNull
    final String storageKey() {
        return storageKey != null ? storageKey : key;
    }


    final void setStorageKey(@NonNull String storageKey) {
        this.storageKey = storageKey;
    }

    @Override
    public final void addListener(@NonNull Runnable listener) {
        listeners.addIfAbsent(listener);
    }

    @Override
    public final void removeListener(@NonNull Runnable listener) {
        listeners.remove(listener);
    }


    abstract boolean apply(@NonNull SharedPreferences.Editor editor, @NonNull TLRPC.JSONValue value);


    abstract boolean applyAbsent(@NonNull SharedPreferences.Editor editor);


    abstract void load(@NonNull SharedPreferences preferences);


    final void collectListeners(@NonNull Collection<Runnable> out) {
        out.addAll(listeners);
    }
}
