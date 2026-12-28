/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.plugins

import android.net.Uri
import com.chaquo.python.PyObject
import com.chaquo.python.PyException
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.DispatchQueue
import org.telegram.messenger.Utilities
import com.th3nekit.finegram.core.FinegramLogger
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

object FGPluginsController {

    private val pluginMutationLocks = ConcurrentHashMap<String, Any>()

    private inline fun <T> withPluginMutation(pluginId: String, mutation: () -> T): T {
        val lock = pluginMutationLocks.computeIfAbsent(sanitize(pluginId)) { Any() }
        return synchronized(lock) { mutation() }
    }

    private const val PLUGINS_DIR = "plugins"
    private const val LIBS_DIR = "libs"
    private const val ELYX_DIR = "ElyxPlugins"

    private const val SETTINGS_FILE = "plugin-settings.json"

    @JvmStatic
    val queue: DispatchQueue by lazy {
        DispatchQueue("fgPluginsQueue").also { created ->

            created.postRunnable {
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                } catch (e: Throwable) {
                    FinegramLogger.d("FGPlugins") { "приоритет потока плагинов не понижен" }
                }
            }
        }
    }

    private const val START_DELAY = 2500L

    private var runtime: PyObject? = null

    @JvmStatic
    @Volatile
    var runtimeError: String = ""
        private set

    data class Plugin(
        val id: String,
        val name: String,
        val version: String,
        val author: String,
        val description: String,

        val icon: String,
        val file: File
    ) {
        val enabled: Boolean get() = isEnabled(id)
    }

    private fun pluginsRoot(): File {
        val root = File(ApplicationLoader.getFilesDirFixed(), PLUGINS_DIR)
        if (!root.exists()) root.mkdirs()
        return root
    }

    private fun bundlesRoot(): File {
        val root = File(pluginsRoot(), ELYX_DIR)
        if (!root.exists()) root.mkdirs()
        return root
    }

    private fun moveLegacyBundles() {
        val root = pluginsRoot()
        val bundles = bundlesRoot()
        root.listFiles()?.forEach { dir ->
            if (!dir.isDirectory || dir.name == ELYX_DIR || dir.name == LIBS_DIR) return@forEach
            if (!FGPluginBundle.isUnpacked(dir)) return@forEach
            val meta = FGPluginBundle.readMeta(dir) ?: return@forEach
            withPluginMutation(meta.id) {
                if (!FGPluginBundle.isUnpacked(dir) || FGPluginBundle.readMeta(dir)?.id != meta.id) return@withPluginMutation
                val target = File(bundles, dir.name)
                if (target.exists()) return@withPluginMutation
                if (!dir.renameTo(target)) {
                    FinegramLogger.e("FGPlugins", { "не удалось перенести сборку ${dir.name}" })
                }
            }
        }
    }

    private fun runtime(): PyObject? {
        runtime?.let { return it }
        return try {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(ApplicationLoader.applicationContext))
            }
            val module = Python.getInstance().getModule("finegram.runtime")
            module.callAttr(
                "configure",
                File(pluginsRoot(), SETTINGS_FILE).absolutePath,
                FGPluginLogSink,

                File(pluginsRoot(), LIBS_DIR).apply { mkdirs() }.absolutePath,
                FGLibraryProgress
            )

            module.callAttr("set_bridge", FGHookBridge)
            module.callAttr("set_security_enforced", FGPluginSecuritySettings.checkOnInstall())
            try {
                FGMvel.init()
            } catch (e: Throwable) {
                FinegramLogger.e("FGPlugins", { "MVEL не запустился" }, e)
            }
            runtime = module
            runtimeError = ""
            module
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "не удалось запустить Python" }, e)
            var cause: Throwable = e
            while (cause.cause != null && cause.cause !== cause) cause = cause.cause!!
            runtimeError = (cause.javaClass.simpleName + ": " + (cause.message ?: "")).trim().take(300)
            null
        }
    }

    @JvmStatic
    fun runtimeOrNull(): PyObject? = runtime

    @JvmStatic
    @JvmOverloads
    fun securityReport(file: File, check: Boolean = true): String = try {
        runtime()?.callAttr("security_report", file.absolutePath, check)?.toString()
            ?: "{\"status\":\"unavailable\",\"requires_review\":true,\"reviewable\":false}"
    } catch (e: Throwable) {
        "{\"status\":\"unavailable\",\"requires_review\":true,\"reviewable\":false}"
    }

    @JvmStatic
    fun approveSecurity(file: File, fingerprint: String): Boolean = try {
        runtime()?.callAttr("approve_security", file.absolutePath, fingerprint)?.toBoolean() ?: false
    } catch (e: Throwable) {
        false
    }

    @JvmStatic
    fun bootRuntime(): PyObject? = runtime()

    @JvmStatic
    fun note(message: String) {
        val module = runtimeOrNull() ?: return
        try {
            module.callAttr("log", message)
        } catch (e: Throwable) {
            FinegramLogger.d("FGPlugins") { "строка в журнал не записалась" }
        }
    }

    @JvmStatic
    fun recentLog(): String {
        val module = runtimeOrNull() ?: return ""
        return try {
            module.callAttr("recent_log").toString()
        } catch (e: Throwable) {
            ""
        }
    }

    @JvmStatic
    fun clearLog() {
        val module = runtimeOrNull() ?: return
        try {
            module.callAttr("clear_log")
        } catch (e: Throwable) {
            FinegramLogger.d("FGPlugins") { "журнал не очистился" }
        }
    }

    @JvmStatic
    fun setSetting(pluginId: String, key: String, value: Any?) {
        val module = runtimeOrNull() ?: return
        try {
            module.callAttr("set_setting", pluginId, key, value)
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "настройка $key у $pluginId не записалась" }, e)
        }
    }

    @JvmStatic
    fun pluginInstance(pluginId: String): PyObject? {
        val module = runtimeOrNull() ?: return null
        return try {
            module.callAttr("plugin_instance", pluginId)
        } catch (e: Throwable) {
            null
        }
    }

    private val BYPASS_CLASH_IDS = setOf("wsbypass", "ws_bypass", "greenpass")

    @JvmStatic
    fun clashesWithBypass(id: String): Boolean =
        BYPASS_CLASH_IDS.contains(id.lowercase())

    @JvmStatic
    fun blockedByBypass(id: String): Boolean =
        clashesWithBypass(id) && com.th3nekit.finegram.net.bypass.FGBypassConfig.enabled

    fun installed(): List<Plugin> {
        val root = pluginsRoot()
        val bundles = bundlesRoot()
        val stamp = maxOf(root.lastModified(), bundles.lastModified())
        val cached = installedCache
        if (cached != null && installedStamp == stamp) {
            return cached
        }
        val list = scanInstalled()
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
        installedCache = list
        installedStamp = stamp
        return list
    }

    private fun scanInstalled(): List<Plugin> {
        val root = pluginsRoot()
        val bundles = bundlesRoot()
        val files = (root.listFiles()?.toList() ?: emptyList()) + (bundles.listFiles()?.toList() ?: emptyList())
        return files.mapNotNull { file ->
            when {
                file.isFile && file.name.endsWith(".plugin") -> readHeader(file)
                file.isDirectory && file.name != ELYX_DIR && FGPluginBundle.isUnpacked(file) -> FGPluginBundle.readMeta(file)
                else -> null
            }
        }
    }

    @Volatile
    private var installedCache: List<Plugin>? = null

    @Volatile
    private var installedStamp: Long = -1

    internal fun forgetInstalled() {
        installedCache = null
        installedStamp = -1
        try {
            com.exteragram.messenger.plugins.PluginsController.getInstance().notifyPluginsChanged()
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "не удалось обновить список плагинов" }, e)
        }

        AndroidUtilities.runOnUIThread {
            NotificationCenter.getGlobalInstance()
                .postNotificationName(NotificationCenter.pluginsUpdated)
        }
    }

    private val HEADER = Regex("^\\uFEFF?__(\\w+)__\\s*=\\s*(\"{3}|'{3}|\"|')((?:\\\\[\\s\\S]|(?!\\2)[^\\\\])*)\\2", RegexOption.MULTILINE)

    private fun readHead(input: java.io.InputStream): ByteArray {
        val buffer = ByteArray(HEAD_SIZE)
        var size = 0
        while (size < buffer.size) {
            val read = input.read(buffer, size, buffer.size - size)
            if (read < 0) break
            size += read
        }
        return buffer.copyOf(size)
    }

    private const val HEAD_SIZE = 8192

    private fun unescape(raw: String): String {
        if (raw.indexOf(SLASH) < 0) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != SLASH || i == raw.length - 1) {
                out.append(c)
                i++
                continue
            }
            when (val next = raw[i + 1]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                SLASH, '"', '\'' -> out.append(next)
                else -> {

                    out.append(c)
                    out.append(next)
                }
            }
            i += 2
        }
        return out.toString()
    }

    private const val SLASH = '\\'

    private fun readHeader(file: File): Plugin? {
        val head = try {
            file.inputStream().use { input ->
                val head = readHead(input)
                if (head.isEmpty()) return null
                String(head, Charsets.UTF_8)
            }
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "не прочитать шапку ${file.name}" }, e)
            return null
        }

        val meta = HashMap<String, String>()
        for (match in HEADER.findAll(head)) {
            meta[match.groupValues[1]] = unescape(match.groupValues[3]).trim()
        }
        val id = meta["id"] ?: return null
        if (!FGPluginFiles.validId(id)) return null
        if (FGPluginFiles.isLegacyPlaceholder(file, id, meta["name"], meta["version"],
                meta["author"], meta["description"], meta["icon"])) return null
        return Plugin(
            id = id,
            name = meta["name"] ?: id,
            version = meta["version"] ?: "",
            author = meta["author"] ?: "",
            description = meta["description"] ?: "",
            icon = meta["icon"] ?: "",
            file = file
        )
    }

    fun readPreview(file: File): Plugin? =
        if (FGPluginBundle.looksLikeBundle(file)) FGPluginBundle.readMeta(file) else readHeader(file)

    fun readPreview(uri: Uri): Plugin? {
        val context = ApplicationLoader.applicationContext ?: return null
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                readHead(input).also { if (it.isEmpty()) return null }
            } ?: return null
            val temp = File.createTempFile("preview-", ".tmp", FGPluginFiles.staging(context.cacheDir))
            try {
                temp.writeBytes(bytes)
                readHeader(temp)
            } finally {
                temp.delete()
            }
        } catch (e: Throwable) {
            null
        }
    }

    fun install(uri: Uri, suggestedName: String?): Plugin? {
        val context = ApplicationLoader.applicationContext ?: return null
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            installBytes(bytes, suggestedName)
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "не удалось прочитать плагин" }, e)
            null
        }
    }

    fun install(file: File): Plugin? = try {
        installBytes(file.readBytes(), file.name)
    } catch (e: Throwable) {
        FinegramLogger.e("FGPlugins", { "не удалось прочитать плагин" }, e)
        null
    }

    @JvmOverloads
    fun installReviewed(file: File, fingerprint: String, acceptsRisk: Boolean, installDisabled: Boolean = false): Plugin? {
        return try {
            val bytes = FGPluginSecurity.reviewedBytes(file, fingerprint, acceptsRisk, installDisabled) ?: return null
            installBytes(bytes, file.name, installDisabled)
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "проверенный плагин не установился" }, e)
            null
        }
    }

    private fun installBytes(bytes: ByteArray, suggestedName: String?, installDisabled: Boolean = false): Plugin? {
        if (FGPluginBundle.looksLikeBundle(bytes)) {
            return installBundle(bytes, installDisabled)
        }
        val temp = File.createTempFile("source-", ".plugin", ApplicationLoader.getFilesDirFixed())
        try {
            temp.writeBytes(bytes)
            val meta = readHeader(temp) ?: return null
            val target = File(pluginsRoot(), sanitize(meta.id) + ".plugin")
            val installed = replaceInstalled(temp, target, meta, installDisabled)
            FinegramLogger.d("FGPlugins") { "установлен плагин ${installed.id}" }
            return installed
        } finally {
            temp.delete()
        }
    }

    private fun installBundle(bytes: ByteArray, installDisabled: Boolean): Plugin? {
        val cache = FGPluginFiles.staging(ApplicationLoader.applicationContext.cacheDir)
        val archive = File.createTempFile("bundle-", ".${FGPluginBundle.EXTENSION}", cache)
        var staging: File? = null
        return try {
            archive.writeBytes(bytes)
            val meta = FGPluginBundle.readMeta(archive) ?: return null
            val unpacked = File.createTempFile("unpack-", ".tmp", ApplicationLoader.getFilesDirFixed())
            staging = unpacked
            if (!unpacked.delete() || !FGPluginBundle.unpack(archive, unpacked)) return null
            val prepared = FGPluginBundle.readMeta(unpacked) ?: return null
            if (prepared.id != meta.id) return null
            val target = File(bundlesRoot(), sanitize(meta.id))
            val installed = replaceInstalled(unpacked, target, prepared, installDisabled)
            FinegramLogger.d("FGPlugins") { "установлена сборка ${installed.id}" }
            installed
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "сборка не установилась" }, e)
            null
        } finally {
            archive.delete()
            staging?.deleteRecursively()
        }
    }

    private fun replaceInstalled(prepared: File, target: File, meta: Plugin, installDisabled: Boolean): Plugin {
        return withPluginMutation(meta.id) {
            val previous = scanInstalled().filter { it.id == meta.id }
            val occupying = target.takeIf { it.exists() }?.let {
                if (it.isDirectory) FGPluginBundle.readMeta(it) else readHeader(it)
            }
            if (occupying != null && occupying.id != meta.id) throw IOException("путь занят другим плагином")
            val wasEnabled = isEnabled(meta.id)
            val wasRunning = isRunning(meta.id)
            val backupRoot = File.createTempFile("plugin-backup-", ".tmp", ApplicationLoader.getFilesDirFixed())
            if (!backupRoot.delete() || !backupRoot.mkdir()) throw IOException("не создать резервную папку плагина")
            val backups = ArrayList<Pair<File, File>>()
            var placed = false
            var committed = false
            try {
                if (wasRunning) disable(previous.firstOrNull() ?: meta)
                val files = (previous.map { it.file } + listOfNotNull(target.takeIf { it.exists() })).distinct()
                files.forEachIndexed { index, file ->
                    val backup = File(backupRoot, "previous-$index")
                    if (!file.renameTo(backup)) throw IOException("не сохранить предыдущую версию плагина")
                    backups.add(file to backup)
                }
                if (!prepared.renameTo(target)) throw IOException("не разместить новую версию плагина")
                placed = true
                val installed = (if (target.isDirectory) FGPluginBundle.readMeta(target) else readHeader(target))
                    ?.takeIf { it.id == meta.id } ?: throw IOException("не прочитать установленный плагин")
                forgetInstalled()
                if (!installDisabled && wasRunning && !enable(installed)) {
                    throw IOException("новая версия плагина не включилась")
                }
                setEnabled(meta.id, !installDisabled && wasEnabled)
                committed = true
                return installed
            } catch (e: Throwable) {
                var restored = true
                if (placed) {
                    try {
                        if (isRunning(meta.id)) disable(meta)
                        if (!target.deleteRecursively()) restored = false
                    } catch (rollbackError: Throwable) {
                        restored = false
                        if (rollbackError !== e) e.addSuppressed(rollbackError)
                    }
                }
                for ((file, backup) in backups.asReversed()) {
                    try {
                        if (!backup.renameTo(file)) restored = false
                    } catch (rollbackError: Throwable) {
                        restored = false
                        if (rollbackError !== e) e.addSuppressed(rollbackError)
                    }
                }
                setEnabled(meta.id, wasEnabled)
                if (restored && wasRunning) {
                    previous.firstOrNull()?.let { enable(it) }
                    setEnabled(meta.id, wasEnabled)
                }
                if (!restored) FinegramLogger.e("FGPlugins", { "не удалось откатить установку ${meta.id}" }, e)
                throw e
            } finally {
                if (committed || backups.none { it.second.exists() }) backupRoot.deleteRecursively()
            }
            }
    }

    fun delete(plugin: Plugin) {
        withPluginMutation(plugin.id) {
            val current = scanInstalled().filter { it.id == plugin.id }
            val selected = current.firstOrNull() ?: plugin
            disable(selected)
            if (FGBundledPlugins.isBundled(plugin.id)) {

                return
            }
            FGPluginPins.clearAfterUninstall(FGPluginPins.key(plugin.id, false), selected.file, {
                (current.ifEmpty { listOf(plugin) }).forEach { installed ->
                    if (installed.file.isDirectory) installed.file.deleteRecursively()
                    else installed.file.delete()
                }
                forgetInstalled()
            }, {
                scanInstalled().any { it.id == plugin.id }
            })
            }
    }

    private const val LOADING_KEY = "loading_plugin"

    fun slowPlugins(): Map<String, Int> {
        val module = runtimeOrNull() ?: return emptyMap()
        return try {
            val result = LinkedHashMap<String, Int>()
            module.callAttr("slow_plugins").asList().forEach { entry ->
                val parts = entry.toString().split(":")
                if (parts.size >= 3) {
                    parts[2].toIntOrNull()?.let { longest -> result[parts[0]] = longest }
                }
            }
            result
        } catch (e: Throwable) {
            emptyMap()
        }
    }

    @JvmStatic
    fun rememberCrashFromStack(stack: String) {
        if (stack.isEmpty()) return
        val marker = "finegram_plugin_"
        var from = stack.indexOf(marker)
        val blamed = LinkedHashSet<String>()
        while (from >= 0) {
            val start = from + marker.length
            var end = start
            while (end < stack.length && (stack[end].isLetterOrDigit() || stack[end] == '_')) {
                end++
            }
            if (end > start) {
                blamed.add(stack.substring(start, end))
            }
            from = stack.indexOf(marker, end)
        }
        val lowerStack = stack.lowercase()
        val guilty = installed().map { it.id }.filter { id ->
            val lowerId = id.lowercase()
            blamed.contains(_module_suffix(id))
                || lowerStack.contains("/$lowerId.plugin")
                || lowerStack.contains("/$lowerId.py")
                || lowerStack.contains("\"$lowerId\"")
                || (lowerId.length >= 6 && lowerStack.contains("plugin '$lowerId'"))
        }
        if (guilty.isEmpty()) return
        val editor = preferences().edit()
        val all = suspectedOfCrash().toMutableSet()
        guilty.forEach { id ->
            all.add(id)
            editor.putBoolean("enabled_$id", false)
        }
        editor.putStringSet("crashed_plugins", all)
        editor.commit()
    }

    private fun _module_suffix(pluginId: String): String =
        pluginId.replace(Regex("[^A-Za-z0-9_]"), "_")

    fun suspectedOfCrash(): Set<String> =
        preferences().getStringSet("crashed_plugins", emptySet()) ?: emptySet()

    fun forgetCrashSuspicion(pluginId: String) {
        setCrashStreak(pluginId, 0)
        val rest = suspectedOfCrash().toMutableSet()
        if (rest.remove(pluginId)) {
            preferences().edit().putStringSet("crashed_plugins", rest).apply()
        }
    }

    private fun rememberCrashSuspect(pluginId: String) {
        val all = suspectedOfCrash().toMutableSet()
        if (all.add(pluginId)) {
            preferences().edit().putStringSet("crashed_plugins", all).apply()
        }
    }

    private fun crashStreak(pluginId: String): Int =
        preferences().getInt("crash_streak_$pluginId", 0)

    private fun setCrashStreak(pluginId: String, value: Int) {
        val editor = preferences().edit()
        if (value <= 0) editor.remove("crash_streak_$pluginId") else editor.putInt("crash_streak_$pluginId", value)
        editor.apply()
    }

    private fun inspectPreviousRun() {
        val unfinished = preferences().getString(LOADING_KEY, null) ?: return
        preferences().edit().remove(LOADING_KEY).apply()
        val streak = crashStreak(unfinished) + 1
        setCrashStreak(unfinished, streak)
        if (streak < CRASH_STREAK_LIMIT) {
            FinegramLogger.d("FGPlugins") {
                "клиент оборвался на плагине $unfinished — даём ему ещё одну попытку"
            }
            return
        }
        rememberCrashSuspect(unfinished)
        setEnabled(unfinished, false)
        FinegramLogger.d("FGPlugins") {
            "плагин $unfinished уронил клиент $streak раза подряд — оставляем его выключенным"
        }
    }

    private const val CRASH_STREAK_LIMIT = 2

    fun enable(plugin: Plugin): Boolean {
        return withPluginMutation(plugin.id) {

            if (blockedByBypass(plugin.id)) {
                FinegramLogger.d("FGPlugins") { "плагин ${plugin.id} не включён: занят встроенный обход" }
                return false
            }

            if (isRunning(plugin.id)) {
                setEnabled(plugin.id, true)
                return true
            }
            val module = runtime() ?: return false
            preferences().edit().putString(LOADING_KEY, plugin.id).commit()
            return try {
                val id = module.callAttr("load", plugin.file.absolutePath).toString()
                val ok = id.isNotEmpty()
                if (!ok) {
                    val reason = try {
                        module.callAttr("last_error", plugin.id)?.toString().orEmpty()
                    } catch (e: Throwable) {
                        ""
                    }
                    note("плагин ${plugin.id} не запустился" + if (reason.isBlank()) "" else ": ${reason.trim().takeLast(1500)}")
                }
                if (ok) {
                    setEnabled(plugin.id, true)

                    setCrashStreak(plugin.id, 0)
                    FGPluginsMenu.invalidate()

                    FGPluginPanel.warmUp(plugin)
                } else if (JSONObject(securityReport(plugin.file)).optBoolean("requires_review")) {
                    setEnabled(plugin.id, false)
                }
                ok
            } catch (e: Throwable) {
                FinegramLogger.e("FGPlugins", { "плагин ${plugin.id} не включился" }, e)
                false
            } finally {

                preferences().edit().remove(LOADING_KEY).apply()
            }
            }
    }

    fun disable(plugin: Plugin) {
        withPluginMutation(plugin.id) {
            try {
                com.exteragram.messenger.plugins.PythonPluginsEngine.getInstance().unloadPlugin(plugin.id)
            } catch (e: Throwable) {
                FinegramLogger.e("FGPlugins", { "плагин ${plugin.id} не выключился" }, e)
            }
            setEnabled(plugin.id, false)
            FGPluginsMenu.invalidate()
            FGPluginPanel.forget()
            }
    }

    fun lastError(pluginId: String): String {
        val module = runtime() ?: return ""
        return try {
            module.callAttr("last_error", pluginId).toString()
        } catch (e: Throwable) {
            ""
        }
    }

    fun isRunning(pluginId: String): Boolean {
        val module = runtimeOrNull() ?: return false
        return try {
            module.callAttr("has_plugin", pluginId).toBoolean()
        } catch (e: Throwable) {
            false
        }
    }

    fun callForError(pluginId: String, method: String): String {
        val module = runtimeOrNull() ?: return "плагины ещё не запущены"
        return try {
            module.callAttr("plugin_error", pluginId, method).toString()
        } catch (e: Throwable) {
            e.message ?: "вызов не удался"
        }
    }

    fun callString(pluginId: String, method: String): String {
        val module = runtimeOrNull() ?: return ""
        return try {
            module.callAttr("call_plugin", pluginId, method)?.toString() ?: ""
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "плагин $pluginId не ответил на $method" }, e)
            ""
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun callMap(pluginId: String, method: String): Map<String, Any?> {
        val module = runtimeOrNull() ?: return emptyMap()
        return try {
            val result = module.callAttr("call_plugin", pluginId, method) ?: return emptyMap()
            result.toJava(Map::class.java) as? Map<String, Any?> ?: emptyMap()
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "плагин $pluginId не отдал таблицу из $method" }, e)
            emptyMap()
        }
    }

    data class MenuItem(
        val pluginId: String,
        val itemId: String,
        val menuType: String,
        val text: String,
        val subtext: String?,
        val icon: String?
    )

    private fun pyContext(context: Map<String, Any?>?): Any? {
        if (context == null) return null
        return try {
            val dict = Python.getInstance().builtins.callAttr("dict")
            for ((key, value) in context) dict.callAttr("__setitem__", key, value)
            dict
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "контекст пункта меню не перенёсся в Python" }, e)
            context
        }
    }

    @JvmOverloads
    fun menuItems(kind: String? = null, context: Map<String, Any?>? = null, includeHidden: Boolean = false): List<MenuItem> {
        val module = runtimeOrNull() ?: return emptyList()
        return try {
            val array = JSONArray(module.callAttr("menu_items_json", kind, pyContext(context), includeHidden).toString())
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                MenuItem(
                    pluginId = item.optString("plugin"),
                    itemId = item.optString("id"),
                    menuType = item.optString("menu_type"),
                    text = item.optString("text"),
                    subtext = if (item.isNull("subtext")) null else item.optString("subtext"),
                    icon = if (item.isNull("icon")) null else item.optString("icon")
                )
            }
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "пункты меню не прочитались" }, e)
            emptyList()
        }
    }

    @JvmOverloads
    fun menuClick(item: MenuItem, context: Map<String, Any?>? = null): String {
        val module = runtimeOrNull() ?: return "unavailable"
        return try {
            module.callAttr("menu_click", item.pluginId, item.itemId, pyContext(context), item.text)?.toString() ?: "ok"
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "пункт плагина ${item.pluginId} упал" }, e)
            "error"
        }
    }

    private data class SettingsKey(val pluginId: String, val screen: Int = 0, val index: Int = -1)
    private val settingsLock = Any()
    private val settingsModels = HashMap<SettingsKey, String>()
    private val settingsPending = HashSet<SettingsKey>()
    private val settingsRevisions = HashMap<String, Long>()

    @JvmStatic
    fun forgetSettings(pluginId: String) {
        synchronized(settingsLock) {
            settingsRevisions[pluginId] = (settingsRevisions[pluginId] ?: 0L) + 1L
            settingsModels.keys.removeAll { it.pluginId == pluginId }
        }
        val forget = Runnable {
            val module = runtimeOrNull() ?: return@Runnable
            try {
                module.callAttr("forget_settings", pluginId)
            } catch (e: PyException) {
                FinegramLogger.e("FGPlugins", { "не сбросить настройки $pluginId" }, e)
            }
        }
        if (Thread.currentThread() === queue) forget.run() else queue.postRunnable(forget)
    }

    private fun settingsModel(key: SettingsKey): String {
        if (Thread.currentThread() !== queue) {
            var requested = false
            val cached = synchronized(settingsLock) {
                settingsModels[key] ?: run {
                    requested = settingsPending.add(key)
                    "[]"
                }
            }
            if (requested) queue.postRunnable { settingsModel(key) }
            return cached
        }
        val revision = synchronized(settingsLock) { settingsRevisions[key.pluginId] ?: 0L }
        try {
            val module = runtime() ?: return "{\"error\":\"runtime_unavailable\"}"
            val model = try {
                if (key.index < 0) module.callAttr("settings_json", key.pluginId).toString()
                else module.callAttr("sub_settings_json", key.pluginId, key.screen, key.index).toString()
            } catch (e: PyException) {
                FinegramLogger.e("FGPlugins", { "настройки плагина ${key.pluginId} не собрались" })
                "{\"error\":\"settings_build_failed\"}"
            }
            val failed = runCatching { JSONObject(model).has("error") }.getOrDefault(false)
            synchronized(settingsLock) {
                if (revision == (settingsRevisions[key.pluginId] ?: 0L)
                    && !failed) settingsModels[key] = model
            }
            return model
        } finally {
            synchronized(settingsLock) { settingsPending.remove(key) }
        }
    }

    fun settingsJson(pluginId: String): String = settingsModel(SettingsKey(pluginId))

    fun subSettingsJson(pluginId: String, screen: Int, index: Int): String =
        settingsModel(SettingsKey(pluginId, screen, index))

    fun requestSettingsJson(pluginId: String, callback: Utilities.Callback<String>) {
        queue.postRunnable {
            val model = settingsJson(pluginId)
            AndroidUtilities.runOnUIThread { callback.run(model) }
        }
    }

    fun requestSubSettingsJson(pluginId: String, screen: Int, index: Int, callback: Utilities.Callback<String>) {
        queue.postRunnable {
            val model = subSettingsJson(pluginId, screen, index)
            AndroidUtilities.runOnUIThread { callback.run(model) }
        }
    }

    @JvmOverloads
    fun settingsClick(pluginId: String, index: Int, screen: Int = 0, view: Any? = null,
                      title: String? = null) {
        val module = runtime() ?: return
        try {
            module.callAttr("settings_click", pluginId, index, screen, view, title)
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "плагин $pluginId не принял нажатие" }, e)
        }
    }

    @JvmOverloads
    fun settingsLongClick(pluginId: String, index: Int, screen: Int = 0, view: Any? = null): Boolean {
        val module = runtime() ?: return false
        return try {
            module.callAttr("settings_long_click", pluginId, index, screen, view).toBoolean()
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "плагин $pluginId не принял долгое нажатие" }, e)
            false
        }
    }

    fun settingsView(pluginId: String, screen: Int, index: Int, context: android.content.Context): android.view.View? {
        val module = runtime() ?: return null
        return try {
            module.callAttr("settings_view", pluginId, screen, index, context)
                ?.toJava(android.view.View::class.java)
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "своя строка плагина $pluginId не нарисовалась" }, e)
            null
        }
    }

    @JvmOverloads
    fun settingsChanged(pluginId: String, index: Int, value: Any?, screen: Int = 0,
                        title: String? = null) {
        val module = runtime() ?: return
        try {
            module.callAttr("settings_changed", pluginId, index, value, screen, title)
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "плагин $pluginId не принял настройку" }, e)
        }
    }

    @JvmStatic
    fun restoreEnabled() {

        if (!restored.compareAndSet(false, true)) {
            return
        }
        inspectPreviousRun()

        FGSafeMode.checkPreviousExit()
        startEnabled()
    }

    @JvmStatic
    fun startAfterSafeMode() {
        startEnabled()
    }

    @JvmStatic
    fun hasEnabledPlugins(): Boolean {
        val python = try {
            preferences().all.any { (key, value) -> key.startsWith("enabled_") && value == true }
        } catch (e: Throwable) {
            false
        }
        return python || FGDexPlugins.hasEnabled()
    }

    @JvmStatic
    fun enabledPluginsForReport(): String {

        val suspended = try {
            FGSafeMode.suspendedPlugins()
        } catch (e: Throwable) {
            emptyList()
        }
        if (suspended.isNotEmpty()) {
            return suspended.joinToString(", ") + " (погашены безопасным режимом)"
        }
        val names = ArrayList<String>()
        try {
            preferences().all
                .filter { (key, value) -> key.startsWith("enabled_") && value == true }
                .keys.sorted()
                .forEach { names.add(it.removePrefix("enabled_")) }
        } catch (e: Throwable) {
            names.add("?")
        }
        try {
            FGDexPlugins.installed().filter { it.enabled }.forEach { names.add(it.id + " " + it.version + " (dex)") }
        } catch (e: Throwable) {
            names.add("dex ?")
        }
        return if (names.isEmpty()) "нет" else names.joinToString(", ")
    }

    private fun cleanupLegacyImports() {
        val root = pluginsRoot()
        FGPluginFiles.quarantineLegacy(root, File(ApplicationLoader.getFilesDirFixed(), "plugin-quarantine"),
            System.currentTimeMillis()) { file ->
            val id = file.nameWithoutExtension
            readHeader(file) == null && !isEnabled(id) && !isRunning(id)
        }
        forgetInstalled()
    }

    private fun startEnabled() {

        queue.postRunnable({ FGDexPlugins.restoreEnabled() }, START_DELAY)

        queue.postRunnable({

            cleanupLegacyImports()
            try {
                moveLegacyBundles()
            } catch (e: Throwable) {
                FinegramLogger.e("FGPlugins", { "не удалось перенести сборки" }, e)
            }
            forgetInstalled()
            FGBundledPlugins.unpack()

            val hasEnabled = try {
                preferences().all.any { (key, value) -> key.startsWith("enabled_") && value == true }
            } catch (e: Throwable) {
                FinegramLogger.e("FGPlugins", { "не удалось прочитать состояние плагинов" }, e)
                false
            }
            if (!hasEnabled) {
                return@postRunnable
            }
            try {

                val enabled = installed().filter { it.enabled }
                    .sortedByDescending { FGBundledPlugins.isBundled(it.id) }
                val byPath = enabled.associateBy { it.file.absolutePath }
                val order = try {
                    JSONArray(runtime()?.callAttr("startup_order", enabled.map { it.file.absolutePath }.toTypedArray()).toString())
                } catch (e: Throwable) {
                    FinegramLogger.e("FGPlugins", { "не удалось определить порядок загрузки" }, e)
                    JSONArray(enabled.map { it.file.absolutePath })
                }
                val started = HashSet<String>()
                for (index in 0 until order.length()) {
                    byPath[order.optString(index)]?.let {
                        if (started.add(it.id)) enable(it)
                    }
                }
                enabled.filter { started.add(it.id) }.forEach { enable(it) }

                FGPluginsDispatcher.onAppStart()
            } catch (e: Throwable) {
                FinegramLogger.e("FGPlugins", { "не удалось восстановить плагины" }, e)
            }
        }, START_DELAY)
    }

    private val restored = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun preferences() = ApplicationLoader.applicationContext
        .getSharedPreferences("finegram_plugins", android.content.Context.MODE_PRIVATE)

    private fun isEnabled(id: String): Boolean = preferences().getBoolean("enabled_$id", false)

    private fun setEnabled(id: String, value: Boolean) {
        preferences().edit().putBoolean("enabled_$id", value).apply()

        forgetInstalled()
    }

    private fun sanitize(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).trim('.', '_')
}
