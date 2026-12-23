/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.plugins

import org.json.JSONObject

object FGYamlScalars {

    @JvmStatic
    fun parse(text: String): JSONObject {
        val out = JSONObject()
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var index = 0
        while (index < lines.size) {
            val line = lines[index++]
            if (line.isBlank() || line[0].isWhitespace() || line[0] == '#' || line[0] == '-') continue
            val colon = keyEnd(line)
            if (colon <= 0) continue
            val key = unquote(line.substring(0, colon).trim())
            val body = ArrayList<String>()
            while (index < lines.size && belongs(lines, index)) body.add(lines[index++])
            while (body.isNotEmpty() && body.last().isBlank()) body.removeAt(body.size - 1)
            val value = scalar(line.substring(colon + 1).trim(), body) ?: continue
            if (key.isNotEmpty()) out.put(key, value)
        }
        return out
    }

    private fun belongs(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        if (line.isBlank()) return true
        return line[0] == ' ' || line[0] == '\t' || line.startsWith("- ") || line == "-"
    }

    private fun keyEnd(line: String): Int {
        var at = 0
        if (line[0] == '"' || line[0] == '\'') {
            at = line.indexOf(line[0], 1)
            if (at < 0) return -1
        }
        while (at < line.length) {
            if (line[at] == ':' && (at + 1 == line.length || line[at + 1].isWhitespace())) return at
            at++
        }
        return -1
    }

    private fun scalar(head: String, body: List<String>): String? {
        if (head.startsWith("|") || head.startsWith(">")) return block(head, body)
        if (head.startsWith("\"") || head.startsWith("'")) return quoted(head, body)
        val first = uncomment(head)
        if (first.startsWith("[") || first.startsWith("{") || first.startsWith("&") || first.startsWith("*")) return null
        if (first.isEmpty()) {
            val next = body.firstOrNull { it.isNotBlank() && !it.trim().startsWith("#") }?.trim() ?: return ""
            if (next.startsWith("- ") || next == "-" || keyEnd(next) > 0) return null
        }
        return fold(listOf(first) + body.map { uncomment(it.trim()) })
    }

    private fun uncomment(line: String): String {
        if (line.startsWith("#")) return ""
        val hash = line.indexOf(" #")
        return (if (hash >= 0) line.substring(0, hash) else line).trim()
    }

    private fun fold(parts: List<String>): String {
        val out = StringBuilder()
        var blank = 0
        for (part in parts) {
            if (part.isEmpty()) {
                if (out.isNotEmpty()) blank++
                continue
            }
            if (out.isNotEmpty()) {
                if (blank > 0) repeat(blank) { out.append('\n') } else out.append(' ')
            }
            blank = 0
            out.append(part)
        }
        return out.toString()
    }

    private fun block(head: String, body: List<String>): String {
        val indent = body.filter { it.isNotBlank() }.minOfOrNull { it.length - it.trimStart().length } ?: 0
        val lines = body.map { if (it.isBlank()) "" else it.substring(indent).trimEnd() }
        val text = if (head.startsWith("|")) lines.joinToString("\n") else fold(lines)
        return text.trimEnd('\n')
    }

    private fun quoted(head: String, body: List<String>): String {
        val quote = head[0]
        val source = StringBuilder()
        var first = true
        var blank = 0
        var escaped = false
        for (raw in listOf(head.substring(1)) + body) {
            val line = raw.trim()
            if (!first) {
                if (line.isEmpty()) {
                    blank++
                    continue
                }
                if (blank > 0) {
                    repeat(blank) { source.append('\n') }
                } else if (!escaped) {
                    source.append(' ')
                }
            }
            first = false
            blank = 0
            escaped = false
            val end = closing(line, quote)
            if (end >= 0) {
                source.append(decode(line.substring(0, end), quote))
                return source.toString()
            }
            escaped = quote == '"' && trailingSlashes(line) % 2 == 1
            source.append(decode(if (escaped) line.dropLast(1) else line, quote))
        }
        throw IllegalArgumentException("unclosed quote")
    }

    private fun trailingSlashes(line: String): Int = line.length - line.trimEnd('\\').length

    private fun closing(line: String, quote: Char): Int {
        var at = 0
        while (at < line.length) {
            val symbol = line[at]
            if (quote == '"' && symbol == '\\') {
                at += 2
                continue
            }
            if (symbol == quote) {
                if (quote == '\'' && at + 1 < line.length && line[at + 1] == quote) {
                    at += 2
                    continue
                }
                return at
            }
            at++
        }
        return -1
    }

    private fun unquote(text: String): String {
        if (text.length < 2 || text[0] != text.last() || text[0] != '"' && text[0] != '\'') return text
        return decode(text.substring(1, text.length - 1), text[0])
    }

    private fun decode(text: String, quote: Char): String {
        if (quote == '\'') return text.replace("''", "'")
        val out = StringBuilder()
        var at = 0
        while (at < text.length) {
            val symbol = text[at++]
            if (symbol != '\\' || at >= text.length) {
                out.append(symbol)
                continue
            }
            when (val code = text[at++]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                '0' -> out.append('\u0000')
                'x', 'u', 'U' -> {
                    val size = if (code == 'x') 2 else if (code == 'u') 4 else 8
                    val value = text.substring(at, minOf(at + size, text.length)).toIntOrNull(16)
                    if (value != null && at + size <= text.length && Character.isValidCodePoint(value)) {
                        out.appendCodePoint(value)
                        at += size
                    } else {
                        out.append(code)
                    }
                }
                else -> out.append(code)
            }
        }
        return out.toString()
    }
}
