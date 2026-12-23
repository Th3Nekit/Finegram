/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui

import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig

object FGTitles {

    @JvmStatic
    fun dialogsTitle(): CharSequence {
        if (FinegramAppearanceConfig.folderNameInHeader) {
            return LocaleController.getString(R.string.FilterAllChats)
        }
        val custom = FinegramAppearanceConfig.customTitleText.trim()
        if (FinegramAppearanceConfig.customTitleEnabled && custom.isNotEmpty()) {
            return custom
        }
        return appName()
    }

    @Volatile
    private var cachedAppName: String? = null

    @JvmStatic
    fun appName(): String {
        cachedAppName?.let { return it }
        val name = try {
            LocaleController.getString(R.string.FG_AppName).takeIf {
                it.isNotBlank() && !it.startsWith("LOC_ERR")
            } ?: "Finegram"
        } catch (e: Throwable) {
            "Finegram"
        }
        cachedAppName = name
        return name
    }
}
