/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats

import android.text.SpannableStringBuilder
import android.text.Spanned
import com.th3nekit.finegram.core.configs.FinegramChatsConfig
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.iv.MathSpan

object FGFormulas {

    private const val MAX_PER_MESSAGE = 6
    private const val MAX_SOURCE_LENGTH = 220
    private const val CACHE_SIZE = 64

    private val cache = object : LinkedHashMap<String, MathSpan>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MathSpan>?): Boolean =
            size > CACHE_SIZE
    }

    @JvmStatic
    fun apply(text: CharSequence?): CharSequence? {
        if (text.isNullOrEmpty() || !FinegramChatsConfig.renderFormulas) {
            return text
        }
        if (text.indexOf('$') < 0) {
            return text
        }

        val paint = Theme.chat_msgTextPaint ?: return text
        val color = paint.color
        val size = paint.textSize

        var builder: SpannableStringBuilder? = null
        var applied = 0
        var index = 0

        while (applied < MAX_PER_MESSAGE) {
            val start = indexOfOpening(text, index) ?: break
            val marker = if (start + 1 < text.length && text[start + 1] == '$') 2 else 1
            val end = indexOfClosing(text, start + marker, marker)
            if (end < 0) {
                index = start + marker
                continue
            }
            val source = text.subSequence(start + marker, end).toString().trim()
            if (source.isEmpty() || source.length > MAX_SOURCE_LENGTH || !looksLikeFormula(source)) {
                index = start + marker
                continue
            }
            index = end + marker

            val span = render(source, color, size) ?: continue
            if (builder == null) {
                builder = SpannableStringBuilder(text)
            }
            builder.setSpan(span, start, end + marker, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            applied++
        }

        return builder ?: text
    }

    private fun indexOfOpening(text: CharSequence, from: Int): Int? {
        var i = from
        while (i < text.length) {
            if (text[i] == '$' && (i == 0 || text[i - 1] != '\\')) {
                return i
            }
            i++
        }
        return null
    }

    private fun indexOfClosing(text: CharSequence, from: Int, marker: Int): Int {
        if (from >= text.length || marker == 1 && text[from].isWhitespace()) {
            return -1
        }
        val limit = minOf(text.length, from + MAX_SOURCE_LENGTH + marker)
        var i = from
        while (i < limit) {
            val c = text[i]
            if (c == '\n') {
                return -1
            }
            if (c == '$' && text[i - 1] != '\\') {
                if (marker == 2) {
                    return if (i + 1 < text.length && text[i + 1] == '$') i else -1
                }
                val opensPrice = i + 1 < text.length && text[i + 1].isDigit()
                return if (i == from || text[i - 1].isWhitespace() || opensPrice) -1 else i
            }
            i++
        }
        return -1
    }

    private fun looksLikeFormula(source: String): Boolean {
        if (source.any { it == '\n' }) {
            return false
        }
        return source.any { it == '\\' || it == '^' || it == '_' || it == '{' || it == '=' || it == '/' }
    }

    private fun render(source: String, color: Int, size: Float): MathSpan? {
        val key = source + "|" + color + "|" + size
        synchronized(cache) {
            cache[key]?.let { return it }
        }
        val span = try {
            MathSpan.create(source, color, size)
        } catch (e: Throwable) {
            null
        } ?: return null
        synchronized(cache) {
            cache[key] = span
        }
        return span
    }
}
