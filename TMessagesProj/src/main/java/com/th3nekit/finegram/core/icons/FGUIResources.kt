/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.icons

import android.annotation.SuppressLint
import android.content.res.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.util.LongSparseArray
import com.th3nekit.finegram.core.FinegramLogger
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig
import com.th3nekit.finegram.core.icons.icon_replaces.BaseIconReplace
import com.th3nekit.finegram.core.icons.icon_replaces.SolarIconReplace
import com.th3nekit.finegram.core.icons.pack.IconPackManager
import com.th3nekit.finegram.core.icons.pack.IconPackRaster

@Suppress("DEPRECATION")
@SuppressLint("UseCompatLoadingForDrawables")
class FGUIResources(private val wrapped: Resources) : Resources(wrapped.assets, wrapped.displayMetrics, wrapped.configuration) {

    @Volatile
    private var activeReplacement: BaseIconReplace = FinegramAppearanceConfig.getCurrentIconPack()
    @Volatile
    private var replacementGeneration = 0L
    private val cacheLock = Any()
    private val drawableConfiguration = Configuration(wrapped.configuration)
    private var drawableDensity = wrapped.displayMetrics.densityDpi

    fun getReplacementGeneration(): Long = replacementGeneration

    @Synchronized
    fun reloadReplacements() {
        activeReplacement = FinegramAppearanceConfig.getCurrentIconPack()
        IconPackManager.invalidate()
        clearCache()
        replacementGeneration++
    }

    private val noThemeCache = LongSparseArray<Drawable>(300)
    private val themedCache = object : LinkedHashMap<Pair<Long, Theme>, Drawable>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Long, Theme>, Drawable>?): Boolean {
            return size > 64
        }
    }

    private fun clearCache() {
        synchronized(cacheLock) {
            noThemeCache.clear()
            themedCache.clear()
        }
    }

    private fun loadFallback(id: Int, density: Int, theme: Theme?): Drawable {
        return if (density > 0) {
            wrapped.getDrawableForDensity(id, density, theme) ?: throw NotFoundException("Drawable $id")
        } else {
            wrapped.getDrawable(id, theme)
        }
    }

    private fun getCachedReplacedDrawable(
        originalId: Int,
        wrappedId: Int,
        density: Int,
        theme: Theme?
    ): Drawable {
        val noThemeKey = (originalId.toLong() shl 32) or (density.toLong() and 0xFFFFFFFFL)
        val drawable = synchronized(cacheLock) {
            if (drawableConfiguration != wrapped.configuration || drawableDensity != wrapped.displayMetrics.densityDpi) {
                noThemeCache.clear()
                themedCache.clear()
                drawableConfiguration.setTo(wrapped.configuration)
                drawableDensity = wrapped.displayMetrics.densityDpi
            }
            if (theme == null) {
                noThemeCache.get(noThemeKey)?.let { return@synchronized it }
            } else {
                themedCache[Pair(noThemeKey, theme)]?.let { return@synchronized it }
            }
            val loaded = try {
                val replacement = if (density > 0) {
                    wrapped.getDrawableForDensity(wrappedId, density, theme) ?: throw NotFoundException("Drawable $wrappedId")
                } else {
                    wrapped.getDrawable(wrappedId, theme)
                }
                val stock = loadFallback(originalId, density, theme)
                val width = stock.intrinsicWidth
                val height = stock.intrinsicHeight
                if (width <= 0 || height <= 0) replacement else {
                    val bitmap = Bitmap.createBitmap(
                        maxOf(1, replacement.intrinsicWidth),
                        maxOf(1, replacement.intrinsicHeight), Bitmap.Config.ARGB_8888)
                    bitmap.density = wrapped.displayMetrics.densityDpi
                    try {
                        replacement.setBounds(0, 0, bitmap.width, bitmap.height)
                        replacement.draw(Canvas(bitmap))
                        IconPackRaster.drawable(wrapped, bitmap, stock, width, height)
                    } finally {
                        bitmap.recycle()
                    }
                }
            } catch (e: NotFoundException) {
                FinegramLogger.e("FGUIResources", { "Resource $wrappedId unavailable; using $originalId" }, e)
                loadFallback(originalId, density, theme)
            }
            if (theme == null) {
                if (noThemeCache.size() >= 300) noThemeCache.clear()
                noThemeCache.put(noThemeKey, loaded)
            } else {
                themedCache[Pair(noThemeKey, theme)] = loaded
            }
            loaded
        }
        return (drawable.constantState?.newDrawable(wrapped, theme)?.mutate() ?: drawable).also {
            it.colorFilter = drawable.colorFilter
        }
    }

    fun getLargeDrawable(id: Int, sizePx: Int, color: Int): Drawable {
        IconPackManager.drawableFor(id, wrapped, sizePx = sizePx)?.let { return it }
        val replaced = activeReplacement.wrap(id)
        val vector = if (replaced != id) replaced else SolarIconReplace().wrap(id)
        return wrapped.getDrawable(vector, null).mutate().also {
            it.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        }
    }

    @Deprecated("Deprecated in Java")
    @Throws(NotFoundException::class)
    override fun getDrawable(id: Int): Drawable {
        IconPackManager.drawableFor(id, wrapped)?.let { return it }
        val wrappedId = activeReplacement.wrap(id)
        if (wrappedId == id) return wrapped.getDrawable(id, null)
        return getCachedReplacedDrawable(id, wrappedId, 0, null)
    }

    @Throws(NotFoundException::class)
    override fun getDrawable(id: Int, theme: Theme?): Drawable {
        IconPackManager.drawableFor(id, wrapped, theme)?.let { return it }
        val wrappedId = activeReplacement.wrap(id)
        if (wrappedId == id) return wrapped.getDrawable(id, theme)
        return getCachedReplacedDrawable(id, wrappedId, 0, theme)
    }

    @Deprecated("Deprecated in Java")
    @Throws(NotFoundException::class)
    override fun getDrawableForDensity(id: Int, density: Int): Drawable {
        IconPackManager.drawableFor(id, wrapped, null, density)?.let { return it }
        val wrappedId = activeReplacement.wrap(id)
        if (wrappedId == id) return wrapped.getDrawableForDensity(id, density, null) ?: throw NotFoundException("Drawable $id")
        return getCachedReplacedDrawable(id, wrappedId, density, null)
    }

    override fun getDrawableForDensity(id: Int, density: Int, theme: Theme?): Drawable {
        IconPackManager.drawableFor(id, wrapped, theme, density)?.let { return it }
        val wrappedId = activeReplacement.wrap(id)
        if (wrappedId == id) return wrapped.getDrawableForDensity(id, density, theme) ?: throw NotFoundException("Drawable $id")
        return getCachedReplacedDrawable(id, wrappedId, density, theme)
    }

}
