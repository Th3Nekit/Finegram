/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.plugins

import com.th3nekit.finegram.core.FinegramLogger
import org.telegram.messenger.ApplicationLoader
import java.util.concurrent.ConcurrentHashMap

object FGTlNames {

    private const val PACKAGE = "org.telegram.tlgen."
    private const val OLD_PACKAGE = "org.telegram.tgnet."
    private val LAYER = Regex("_layer\\d+(_\\d+)?$")

    private class Tables(val current: Map<String, String>, val bySimple: Map<String, String>, val legacy: Map<String, String>)

    private val tables: Tables by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { load() }
    private val simpleNames = ConcurrentHashMap<Class<*>, String>()

    private fun load(): Tables {
        val current = HashMap<String, String>(3500)
        val bySimple = HashMap<String, String>(3500)
        val legacy = HashMap<String, String>(3500)
        try {
            ApplicationLoader.applicationContext.assets.open("fg_tl_names.txt").bufferedReader().useLines { lines ->
                for (line in lines) {
                    val space = line.indexOf(' ')
                    if (space <= 0) continue
                    val old = line.substring(0, space)
                    val new = line.substring(space + 1).trim()
                    val simple = old.substringAfter('.')
                    current[old] = new
                    if (!bySimple.containsKey(simple)) bySimple[simple] = new
                    val known = legacy[new]
                    if (known == null || rank(simple) < rank(known)) legacy[new] = simple
                }
            }
        } catch (e: Throwable) {
            FinegramLogger.e("FGPlugins", { "таблица имён протокола не прочитана" }, e)
        }
        return Tables(current, bySimple, legacy)
    }

    private fun rank(simple: String): Int = when {
        LAYER.containsMatchIn(simple) -> 2
        simple.startsWith("TL_") -> 0
        else -> 1
    }

    @JvmStatic
    fun current(outer: String, name: String): String? =
        tables.current["$outer.$name"] ?: tables.bySimple[name]

    @JvmStatic
    fun simpleName(type: Class<*>): String {
        val name = type.simpleName
        if (!name.startsWith("TLMethod_") && !name.startsWith("TLGen_")) return name
        return simpleNames.getOrPut(type) {
            tables.legacy[name] ?: "TL_" + if (name.startsWith("TLMethod_")) name.substring(9) else name.substringAfterLast('_')
        }
    }

    @JvmStatic
    fun resolve(name: String, loader: ClassLoader?): Class<*> {
        if (!name.startsWith(OLD_PACKAGE)) return Class.forName(name, false, loader)
        try {
            return Class.forName(name, false, loader)
        } catch (missing: ClassNotFoundException) {
            val path = name.substring(OLD_PACKAGE.length).removePrefix("tl.").replace('$', '.')
            val renamed = current(path.substringBefore('.'), path.substringAfter('.', "")) ?: throw missing
            return Class.forName(PACKAGE + renamed.substringBefore('.'), false, loader)
        }
    }
}
