/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.icons.icon_replaces

import com.th3nekit.finegram.core.icons.newHashMap

class NoIconReplace : BaseIconReplace() {
    override val replaces: HashMap<Int, Int> = newHashMap()

    override fun wrap(id: Int): Int = id
}