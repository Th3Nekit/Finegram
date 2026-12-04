package org.telegram.utils.server.config;

import androidx.annotation.NonNull;


public interface Config {

    @NonNull
    String key();


    void addListener(@NonNull Runnable listener);

    void removeListener(@NonNull Runnable listener);
}
