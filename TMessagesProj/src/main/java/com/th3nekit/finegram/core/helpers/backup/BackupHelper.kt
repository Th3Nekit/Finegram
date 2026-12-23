/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.helpers.backup

import com.th3nekit.finegram.core.ui.FGTitles
import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.edit
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.ui.ActionBar.AlertDialog
import com.th3nekit.finegram.helpers.FGFileSender
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import com.th3nekit.finegram.core.PermissionsUtils
import com.th3nekit.finegram.core.helpers.AppRestartHelper
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupHelper {

    const val FILE_TYPE_FG_BACKUP = 1390

    fun backupSettings(fragment: BaseFragment?) {
        if (fragment == null || fragment.parentActivity == null || fragment.context == null) return

        val context = fragment.context ?: return

        try {
            val formattedDate = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val fileName = "$formattedDate-settings.finegram"
            val dir = File(context.cacheDir, "settings-exports")
            val file = File(dir, fileName)
            writeUtf8String(backupSettingsJson(context), file)
            shareFile(fragment, file)
        } catch (e: Exception) {
            handleError(context, e)
        }
    }

    fun importSettings(fragment: BaseFragment?) {
        if (fragment == null || fragment.parentActivity == null || fragment.context == null) return

        if (!PermissionsUtils.isStoragePermissionGranted()) {
            PermissionsUtils.requestStoragePermission(fragment.parentActivity)
            return
        }

        val context = fragment.context ?: return

        val importActivity = BackupFileImportActivity().apply {
            setMaxSelectedFiles(1)
            setDelegate(object : BackupFileImportActivity.DocumentSelectActivityDelegate {
                override fun didSelectFiles(
                    activity: BackupFileImportActivity,
                    files: ArrayList<String>,
                    caption: String,
                    notify: Boolean,
                    scheduleDate: Int
                ) {
                    activity.finishFragment()
                    if (files.isEmpty()) return
                    importSettings(File(files.first()), context)
                }

                override fun didSelectPhotos(
                    photos: ArrayList<SendMessagesHelper.SendingMediaInfo>,
                    notify: Boolean,
                    scheduleDate: Int
                ) {}

                override fun startDocumentSelectActivity() {}
            })
        }

        fragment.presentFragment(importActivity)
    }

    fun importSettings(file: File, context: Context) {
        if (!file.exists() || !file.canRead()) {
            handleError(context, Exception("File not accessible"))
            return
        }

        AlertDialog.Builder(context).apply {
            setTitle(getString(R.string.FG_ImportSettings))
            setMessage(getString(R.string.FG_ImportSettingsAlert))
            setNegativeButton(getString(R.string.Cancel), null)
            setPositiveButton(getString(R.string.OK)) { _, _ ->
                importSettingsConfirmed(file, context)
            }
            val dialog = show()
            val button = dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView
            button?.setTextColor(Theme.getColor(Theme.key_text_RedBold))
        }
    }

    fun resetSettings(fragment: BaseFragment?) {
        val context = fragment?.context ?: return
        resetSettings(context)
    }

    fun resetSettings(context: Context) {
        AlertDialog.Builder(context).apply {
            setTitle(getString(R.string.FG_ResetSettings))
            setMessage(getString(R.string.FG_ResetSettingsAlert))
            setNegativeButton(getString(R.string.Cancel), null)
            setPositiveButton(getString(R.string.Reset)) { _, _ ->
                resetSettingsConfirmed(context)
            }
            val dialog = show()
            val button = dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView
            button?.setTextColor(Theme.getColor(Theme.key_text_RedBold))
        }
    }

    private fun resetSettingsConfirmed(context: Context) {
        try {
            val mainPrefs = context.getSharedPreferences(MAIN_PREFS, Activity.MODE_PRIVATE)
            val mainKeys = mainPrefs.all.keys.toList()
            mainPrefs.edit(commit = true) {
                for (key in mainKeys) {
                    if (isOwnKey(key)) {
                        remove(key)
                    }
                }
            }
            for (name in DEDICATED_PREFS) {
                context.getSharedPreferences(name, Activity.MODE_PRIVATE).edit(commit = true) {
                    clear()
                }
            }

            val dialog = AlertDialog(context, 0)
            dialog.setTitle(FGTitles.appName())
            dialog.setMessage(getString(R.string.FG_RestartToApply))
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
            dialog.setPositiveButton(getString(R.string.BotUnblock)) { _, _ ->
                AppRestartHelper.restartApp(context)
            }
            dialog.show()
        } catch (e: Exception) {
            handleError(context, e)
        }
    }

    private fun importSettingsConfirmed(file: File, context: Context) {
        try {
            val json = readJsonObjectWithGson(file)
            restoreSharedPreferences(json, context)

            val dialog = AlertDialog(context, 0)
            dialog.setTitle(FGTitles.appName())
            dialog.setMessage(getString(R.string.FG_RestartToApply))
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
            dialog.setPositiveButton(getString(R.string.BotUnblock)) { _, _ ->
                AppRestartHelper.restartApp(context)
            }
            dialog.show()
        } catch (e: Exception) {
            handleError(context, e)
        }
    }

    private fun shareFile(fragment: BaseFragment?, fileToShare: File, caption: String = "") {
        if (fragment == null || !fileToShare.exists()) return
        try {
            FGFileSender.pickChatAndSend(fragment, fileToShare, caption)
        } catch (e: Exception) {
            fragment.context?.let { handleError(it, e) }
        }
    }

    private fun writeUtf8String(text: String, file: File) {
        try {
            file.parentFile?.let { initDir(it) }
            file.writeText(text, Charsets.UTF_8)
        } catch (e: Exception) {
            throw e
        }
    }

    private fun readJsonObjectWithGson(file: File): JsonObject {
        file.inputStream().buffered().use { inputStream ->
            InputStreamReader(inputStream, Charsets.UTF_8).use { reader ->
                return JsonParser.parseReader(reader).asJsonObject
            }
        }
    }

    private fun restoreSharedPreferences(json: JsonObject, context: Context) {
        val spEntries = json.entrySet()
        for ((spName, data) in spEntries) {
            if (!data.isJsonObject) continue
            val isMain = spName == MAIN_PREFS
            val isDedicated = spName in DEDICATED_PREFS
            if (!isMain && !isDedicated) continue

            val prefs = context.getSharedPreferences(spName, Activity.MODE_PRIVATE)
            val existingKeys = prefs.all.keys.toList()
            prefs.edit(commit = true) {
                if (isMain) {
                    for (existing in existingKeys) {
                        if (isOwnKey(existing)) {
                            remove(existing)
                        }
                    }
                } else {
                    clear()
                }
                for ((keyRaw, valueElement) in data.asJsonObject.entrySet()) {
                    val plain = keyRaw.removeSuffix("_long").removeSuffix("_float")
                    if (isMain && !isOwnKey(plain)) continue
                    if (spName == PREFS_OWED_REPLIES && plain.startsWith("dismissed_")) continue
                    writeJsonValue(this, keyRaw, plain, valueElement)
                }
            }
        }
    }

    private fun writeJsonValue(
        editor: android.content.SharedPreferences.Editor,
        keyRaw: String,
        plain: String,
        element: JsonElement
    ) {
        if (element.isJsonNull) return
        runCatching {
            when {
                element.isJsonArray -> {
                    val set = LinkedHashSet<String>()
                    for (item in element.asJsonArray) {
                        if (!item.isJsonNull && item.isJsonPrimitive) {
                            set.add(item.asString)
                        }
                    }
                    editor.putStringSet(plain, set)
                }
                element.isJsonPrimitive -> {
                    val value = element.asJsonPrimitive
                    when {
                        value.isBoolean -> editor.putBoolean(plain, value.asBoolean)
                        value.isNumber -> {
                            val rawText = value.asString
                            when {
                                keyRaw.endsWith("_long") -> editor.putLong(plain, value.asLong)
                                keyRaw.endsWith("_float") -> editor.putFloat(plain, value.asFloat)
                                rawText.contains('.') || rawText.contains('e') || rawText.contains('E') ->
                                    editor.putFloat(plain, value.asFloat)
                                else -> {
                                    val asLong = value.asLong
                                    if (asLong in Int.MIN_VALUE..Int.MAX_VALUE) {
                                        editor.putInt(plain, asLong.toInt())
                                    } else {
                                        editor.putLong(plain, asLong)
                                    }
                                }
                            }
                        }
                        else -> editor.putString(plain, value.asString)
                    }
                }
            }
        }
    }

    private fun initDir(dir: File) {
        try {
            if (dir.exists() && dir.isFile) {
                dir.delete()
            }
            if (!dir.exists()) {
                dir.mkdirs()
            }
        } catch (_: Exception) {}
    }

    private fun handleError(context: Context, e: Exception) {
        try {
            AndroidUtilities.addToClipboard(e.toString())
            Toast.makeText(context, e.toString(), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {}
    }

    private const val MAIN_PREFS = "mainconfig"
    private const val PREFS_OWED_REPLIES = "fg_owed_replies"

    private val DEDICATED_PREFS = listOf(
        "finegram_cards",
        "finegram_drawer",
        "finegram_profile_pills",
        "fg_ghost_exceptions",
        PREFS_OWED_REPLIES
    )

    private val OWN_PREFIXES = listOf("FG_", "CP_", "AP_", "SP_", "EP_")

    private val EXTRA_MAIN_KEYS = setOf(
        "replacePunctuationMarks",
        "editTextSuggestionsFix",
        "audioSource",
        "sendVideosMaxQuality",
        "translationKeyboardTarget",
        "translationTarget",
        "translationTargetGemini"
    )

    private val SECRET_KEYS = setOf("CP_GeminiApiKey")

    private fun isOwnKey(key: String): Boolean =
        key !in SECRET_KEYS && (key in EXTRA_MAIN_KEYS || OWN_PREFIXES.any { key.startsWith(it) })

    private fun backupSettingsJson(context: Context): String {
        val json = JSONObject()
        spToJSON(MAIN_PREFS, json, context, filterOwn = true)
        for (name in DEDICATED_PREFS) {
            spToJSON(name, json, context, filterOwn = false)
        }
        return json.toString(4)
    }

    private fun spToJSON(name: String, target: JSONObject, context: Context, filterOwn: Boolean) {
        val prefs = context.getSharedPreferences(name, Activity.MODE_PRIVATE)
        val jsonPrefs = JSONObject()

        for ((keyRaw, value) in prefs.all) {
            if (value == null) continue
            if (filterOwn && !isOwnKey(keyRaw)) continue
            if (name == PREFS_OWED_REPLIES && keyRaw.startsWith("dismissed_")) continue
            when (value) {
                is Long -> jsonPrefs.put("${keyRaw}_long", value)
                is Float -> jsonPrefs.put("${keyRaw}_float", value.toDouble())
                is Set<*> -> {
                    val arr = JSONArray()
                    for (item in value) {
                        if (item is String) arr.put(item)
                    }
                    jsonPrefs.put(keyRaw, arr)
                }
                else -> jsonPrefs.put(keyRaw, value)
            }
        }

        if (filterOwn || jsonPrefs.length() > 0) {
            target.put(name, jsonPrefs)
        }
    }

}
