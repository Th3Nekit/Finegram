package org.telegram.utils.twidget;

import android.content.pm.ApplicationInfo;
import android.util.Log;

import androidx.annotation.RequiresApi;


@RequiresApi(29)
public final class WidgetEnginePreload implements android.app.ZygotePreload {
    @Override
    public void doPreload(ApplicationInfo appInfo) {
        try {
            WidgetEngineService.preload(appInfo.sourceDir);
        } catch (Throwable error) {
            Log.e("WidgetEngine", "app zygote preload failed", error);
        }
    }
}
