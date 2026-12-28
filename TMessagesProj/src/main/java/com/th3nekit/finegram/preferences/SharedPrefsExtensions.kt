/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences

import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import androidx.core.content.edit

sealed class CachedPreference<T>(
        protected val preferences: SharedPreferences,
        protected val key: String,
) {
    init {
        PreferenceCache.register(preferences, key, this)
    }

    protected abstract fun readFromPreferences(): T

    internal fun stored(): T = readFromPreferences()

    internal abstract fun forget()
}

internal fun SharedPreferences.effectiveValues(): Map<String, Any> = PreferenceCache.snapshot(this)

private object PreferenceCache {

    private val watched = HashMap<SharedPreferences, MutableMap<String, MutableList<CachedPreference<*>>>>()
    private val listeners = HashMap<SharedPreferences, SharedPreferences.OnSharedPreferenceChangeListener>()

    @Synchronized
    fun register(preferences: SharedPreferences, key: String, preference: CachedPreference<*>) {
        val keys = watched.getOrPut(preferences) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, changedKey ->
                onChanged(changed, changedKey)
            }
            listeners[preferences] = listener
            preferences.registerOnSharedPreferenceChangeListener(listener)
            HashMap()
        }
        keys.getOrPut(key) { ArrayList(1) }.add(preference)
    }

    fun snapshot(preferences: SharedPreferences): Map<String, Any> {
        val entries = synchronized(this) {
            watched[preferences]?.mapNotNull { (key, list) -> list.firstOrNull()?.let { key to it } }
        } ?: return emptyMap()
        val values = HashMap<String, Any>(entries.size)
        for ((key, preference) in entries) {
            runCatching { preference.stored() }.getOrNull()?.let { values[key] = it }
        }
        return values
    }

    @Synchronized
    private fun onChanged(preferences: SharedPreferences, key: String?) {
        val keys = watched[preferences] ?: return
        if (key == null) {
            keys.values.forEach { list -> list.forEach { it.forget() } }
            return
        }
        keys[key]?.forEach { it.forget() }
    }
}

class StringPreference(
        preferences: SharedPreferences,
        key: String,
        private val defaultValue: String,
) : CachedPreference<String>(preferences, key), ReadWriteProperty<Any, String> {
    @Volatile
    private var cachedValue: String? = null

    override fun readFromPreferences(): String = preferences.getString(key, defaultValue) ?: defaultValue

    override fun getValue(thisRef: Any, property: KProperty<*>): String {
        cachedValue?.let { return it }
        val fresh = readFromPreferences()
        cachedValue = fresh
        return fresh
    }

    override fun setValue(thisRef: Any, property: KProperty<*>, value: String) {
        preferences.edit { putString(key, value) }
        cachedValue = value
    }

    override fun forget() {
        cachedValue = null
    }
}

class IntPreference(
        preferences: SharedPreferences,
        key: String,
        private val defaultValue: Int,
) : CachedPreference<Int>(preferences, key), ReadWriteProperty<Any, Int> {
    @Volatile
    private var cachedValue: Int = 0
    @Volatile
    private var loaded: Boolean = false

    override fun readFromPreferences(): Int = preferences.getInt(key, defaultValue)

    override fun getValue(thisRef: Any, property: KProperty<*>): Int {
        if (loaded) return cachedValue
        val fresh = readFromPreferences()
        cachedValue = fresh
        loaded = true
        return fresh
    }

    override fun setValue(thisRef: Any, property: KProperty<*>, value: Int) {
        preferences.edit { putInt(key, value) }
        cachedValue = value
        loaded = true
    }

    override fun forget() {
        loaded = false
    }
}

class FloatPreference(
        preferences: SharedPreferences,
        key: String,
        private val defaultValue: Float,
) : CachedPreference<Float>(preferences, key), ReadWriteProperty<Any, Float> {
    @Volatile
    private var cachedValue: Float = 0f
    @Volatile
    private var loaded: Boolean = false

    override fun readFromPreferences(): Float = preferences.getFloat(key, defaultValue)

    override fun getValue(thisRef: Any, property: KProperty<*>): Float {
        if (loaded) return cachedValue
        val fresh = readFromPreferences()
        cachedValue = fresh
        loaded = true
        return fresh
    }

    override fun setValue(thisRef: Any, property: KProperty<*>, value: Float) {
        preferences.edit { putFloat(key, value) }
        cachedValue = value
        loaded = true
    }

    override fun forget() {
        loaded = false
    }
}

class BooleanPreference @JvmOverloads constructor(
        preferences: SharedPreferences,
        key: String,
        private val defaultValue: Boolean,
        private val enabled: (() -> Boolean)? = null,
) : CachedPreference<Boolean>(preferences, key), ReadWriteProperty<Any, Boolean> {
    @Volatile
    private var cached: Int = -1

    override fun readFromPreferences(): Boolean = preferences.getBoolean(key, defaultValue)

    override fun getValue(thisRef: Any, property: KProperty<*>): Boolean {
        if (enabled != null && !enabled.invoke()) return false
        val current = cached
        if (current != -1) return current == 1
        val fresh = readFromPreferences()
        cached = if (fresh) 1 else 0
        return fresh
    }

    override fun setValue(thisRef: Any, property: KProperty<*>, value: Boolean) {
        preferences.edit { putBoolean(key, value) }
        cached = if (value) 1 else 0
    }

    override fun forget() {
        cached = -1
    }
}

class LongPreference(
        preferences: SharedPreferences,
        key: String,
        private val defaultValue: Long,
) : CachedPreference<Long>(preferences, key), ReadWriteProperty<Any, Long> {
    @Volatile
    private var cachedValue: Long = 0L
    @Volatile
    private var loaded: Boolean = false

    override fun readFromPreferences(): Long = preferences.getLong(key, defaultValue)

    override fun getValue(thisRef: Any, property: KProperty<*>): Long {
        if (loaded) return cachedValue
        val fresh = readFromPreferences()
        cachedValue = fresh
        loaded = true
        return fresh
    }

    override fun setValue(thisRef: Any, property: KProperty<*>, value: Long) {
        preferences.edit { putLong(key, value) }
        cachedValue = value
        loaded = true
    }

    override fun forget() {
        loaded = false
    }
}

fun SharedPreferences.int(key: String, defaultValue: Int): ReadWriteProperty<Any, Int> = IntPreference(this, key, defaultValue)
fun SharedPreferences.float(key: String, defaultValue: Float): ReadWriteProperty<Any, Float> = FloatPreference(this, key, defaultValue)
fun SharedPreferences.boolean(key: String, defaultValue: Boolean): ReadWriteProperty<Any, Boolean> = BooleanPreference(this, key, defaultValue)
fun SharedPreferences.string(key: String, defaultValue: String): ReadWriteProperty<Any, String> = StringPreference(this, key, defaultValue)
fun SharedPreferences.boolean(key: String, defaultValue: Boolean, enabled: () -> Boolean): ReadWriteProperty<Any, Boolean> = BooleanPreference(this, key, defaultValue, enabled)
fun SharedPreferences.long(key: String, defaultValue: Long): ReadWriteProperty<Any, Long> = LongPreference(this, key, defaultValue)
