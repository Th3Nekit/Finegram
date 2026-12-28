/*
 * Adapted from Kangel Plugins Manager (KangelPlugins).
 * Upstream: https://git.kangel.xyz/KangelPlugins/PluginManager
 * Licensed under GNU GPL v3; see LICENSE.PluginManager and NOTICE.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.store

import com.th3nekit.finegram.core.FinegramLogger
import com.th3nekit.finegram.core.configs.FinegramCoreConfig
import com.th3nekit.finegram.core.icons.pack.IconPackManager
import com.th3nekit.finegram.helpers.FGNetwork
import com.th3nekit.finegram.plugins.FGPluginBundle
import com.th3nekit.finegram.plugins.FGPluginsController
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.Utilities
import java.io.File

object FGStoreInstaller {

    fun interface Done {
        fun onDone(ok: Boolean)
    }

    fun interface Updates {
        fun onUpdates(items: List<FGStore.Item>)
    }

    private val running = java.util.Collections.synchronizedSet(HashSet<String>())

    @JvmStatic
    fun isRunning(id: String): Boolean = running.contains(id)

    @JvmStatic
    fun install(item: FGStore.Item, done: Done?) {
        if (!running.add(item.id)) {
            return
        }
        FGNetwork.execute {
            val file = downloadVerified(item)
            if (file == null) {
                running.remove(item.id)
                if (done != null) {
                    AndroidUtilities.runOnUIThread { done.onDone(false) }
                }
                return@execute
            }
            val installs = if (item.kind == FGStore.Kind.PLUGIN) FGPluginsController.queue else Utilities.globalQueue
            installs.postRunnable {
                var ok = false
                try {
                    ok = when (item.kind) {
                        FGStore.Kind.PLUGIN -> FGPluginsController.install(file) != null
                        FGStore.Kind.ICONS -> IconPackManager.install(file) != null
                    }
                } catch (e: Throwable) {
                    FinegramLogger.e("FGStore", { "установка ${item.id} не удалась" }, e)
                } finally {
                    file.delete()
                    running.remove(item.id)
                    val result = ok
                    if (done != null) {
                        AndroidUtilities.runOnUIThread { done.onDone(result) }
                    }
                }
            }
        }
    }

    private fun downloadVerified(item: FGStore.Item): File? {
        var temp: File? = null
        try {
            temp = tempFileFor(item)
            if (FGStore.download(item, temp)) {
                if (FGStoreVerify.verify(item, temp) != FGStoreVerify.Result.MISMATCH) {
                    return temp
                }
                FinegramLogger.e("FGStore", { "файл ${item.id} не совпал с описью" })
            }
        } catch (e: Throwable) {
            FinegramLogger.e("FGStore", { "файл ${item.id} не скачался" }, e)
        }
        temp?.delete()
        return null
    }

    fun interface Prepared {
        fun onPrepared(file: File?)
    }

    @JvmStatic
    fun prepare(item: FGStore.Item, done: Prepared) {
        if (!running.add(item.id)) {
            return
        }
        FGNetwork.execute {
            val ready = downloadVerified(item)
            running.remove(item.id)
            AndroidUtilities.runOnUIThread { done.onPrepared(ready) }
        }
    }

    fun interface BypassClash {
        fun onClash(pluginName: String)
    }

    @JvmField
    var onBypassClash: BypassClash? = null

    @JvmStatic
    fun installReady(item: FGStore.Item, file: File, done: Done?) {
        installPrepared(item, file, null, false, done)
    }

    @JvmStatic
    fun installReviewedReady(item: FGStore.Item, file: File, fingerprint: String, acceptsRisk: Boolean, done: Done?) {
        installPrepared(item, file, fingerprint, acceptsRisk, done)
    }

    private fun installPrepared(item: FGStore.Item, file: File, fingerprint: String?, acceptsRisk: Boolean, done: Done?) {
        if (!running.add(item.id)) {
            if (fingerprint != null) file.delete()
            return
        }
        val installs = if (item.kind == FGStore.Kind.PLUGIN) FGPluginsController.queue else Utilities.globalQueue
        installs.postRunnable {
            var ok = false
            var blocked: String? = null
            try {
                ok = when (item.kind) {
                    FGStore.Kind.PLUGIN -> {
                        val plugin = if (fingerprint == null) FGPluginsController.install(file)
                            else FGPluginsController.installReviewed(file, fingerprint, acceptsRisk)
                        if (plugin != null) {
                            if (FGPluginsController.blockedByBypass(plugin.id)) {
                                blocked = plugin.name
                            } else {
                                FGPluginsController.enable(plugin)
                            }
                        }
                        plugin != null
                    }
                    FGStore.Kind.ICONS -> IconPackManager.install(file) != null
                }
            } catch (e: Throwable) {
                FinegramLogger.e("FGStore", { "установка ${item.id} не удалась" }, e)
            } finally {
                try {
                    file.delete()
                } catch (ignored: Throwable) {
                }
                running.remove(item.id)
                val result = ok
                val blockedName = blocked
                if (blockedName != null) {
                    AndroidUtilities.runOnUIThread { onBypassClash?.onClash(blockedName) }
                }
                if (done != null) {
                    AndroidUtilities.runOnUIThread { done.onDone(result) }
                }
            }
        }
    }

    private fun tempFileFor(item: FGStore.Item): File {
        val suffix = when {
            item.kind == FGStore.Kind.ICONS -> ".icons"
            FGPluginBundle.EXTENSIONS.any { item.url.substringBefore('?').endsWith(".$it") } ->
                ".${FGPluginBundle.EXTENSION}"
            else -> ".plugin"
        }
        val dir = File(ApplicationLoader.applicationContext.cacheDir, "finegram-store")
        dir.mkdirs()
        return File.createTempFile("download-", suffix, dir)
    }

    fun installedVersion(item: FGStore.Item): String = when (item.kind) {
        FGStore.Kind.PLUGIN ->
            FGPluginsController.installed().firstOrNull { it.id == item.id }?.version ?: ""
        FGStore.Kind.ICONS ->
            IconPackManager.installed().firstOrNull { it.id == item.id }?.version ?: ""
    }

    @JvmStatic
    fun isInstalled(item: FGStore.Item): Boolean = installedVersion(item).isNotEmpty()

    @JvmStatic
    fun installedVersions(): Map<String, String> {
        val map = HashMap<String, String>()
        for (plugin in FGPluginsController.installed()) {
            map[plugin.id] = plugin.version
        }
        for (pack in IconPackManager.installed()) {
            map[pack.id] = pack.version
        }
        return map
    }

    @JvmStatic
    fun hasUpdate(item: FGStore.Item): Boolean {
        val current = installedVersion(item)
        return current.isNotEmpty() && item.version.isNotEmpty() && isNewer(item.version, current)
    }

    @JvmStatic
    fun compareVersions(left: String, right: String): Int {
        val a = left.split('.', '-', '_')
        val b = right.split('.', '-', '_')
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i)?.toIntOrNull() ?: 0
            val y = b.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) {
                return if (x < y) -1 else 1
            }
        }
        return 0
    }

    @JvmStatic
    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split('.', '-', '_')
        val b = current.split('.', '-', '_')
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrNull(i)?.toIntOrNull() ?: 0
            val right = b.getOrNull(i)?.toIntOrNull() ?: 0
            if (left != right) {
                return left > right
            }
        }
        return false
    }

    @JvmStatic
    fun checkUpdates(ready: Updates?) {
        FGStore.refresh(false) {
            val pending = FGStore.cached().filter { hasUpdate(it) }
            if (pending.isEmpty()) {
                ready?.onUpdates(pending)
                return@refresh
            }
            if (FinegramCoreConfig.pluginAutoUpdate == FinegramCoreConfig.PLUGIN_UPDATES_SILENT) {
                for (item in pending) {
                    install(item, null)
                }
            }
            ready?.onUpdates(pending)
        }
    }
}
