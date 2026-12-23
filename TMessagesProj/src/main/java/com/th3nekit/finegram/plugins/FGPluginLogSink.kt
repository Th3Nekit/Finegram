/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.plugins

import android.util.Log

object FGPluginLogSink {

    private const val TAG = "FGPlugins"

    @JvmStatic
    fun onPluginLog(text: String?) {
        if (text.isNullOrEmpty()) {
            return
        }
        Log.i(TAG, text)
    }
}
