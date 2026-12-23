/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.configs

import android.app.Activity
import android.content.SharedPreferences
import org.telegram.messenger.ApplicationLoader
import com.th3nekit.finegram.preferences.boolean
import com.th3nekit.finegram.preferences.int

object FinegramNewYearConfig {

    const val EVENT_AUTO = 0
    const val EVENT_NEW_YEAR = 1
    const val EVENT_VALENTINE = 2
    const val EVENT_HALLOWEEN = 3
    const val EVENT_NONE = 4

    private val sharedPreferences: SharedPreferences = ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE)

    var enabled by sharedPreferences.boolean("FG_NY_Enabled", true)
    var seasonOnly by sharedPreferences.boolean("FG_NY_SeasonOnly", true)
    var eventType by sharedPreferences.int("FG_EventType_v2", EVENT_NONE)
    var garland by sharedPreferences.boolean("FG_NY_Garland", true)
    var frost by sharedPreferences.boolean("FG_NY_Frost", true)
    var tiltSnow by sharedPreferences.boolean("FG_NY_TiltSnow", true)
    var onlineStar by sharedPreferences.boolean("FG_NY_OnlineStar", true)
    var countdown by sharedPreferences.boolean("FG_NY_Countdown", true)
    var greeting by sharedPreferences.boolean("FG_NY_Greeting", true)
    var giftBox by sharedPreferences.boolean("FG_NY_GiftBox", true)
    var frostLetters by sharedPreferences.boolean("FG_NY_FrostLetters", true)
}
