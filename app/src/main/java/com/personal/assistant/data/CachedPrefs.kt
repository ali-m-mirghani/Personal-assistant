package com.personal.assistant.data

import android.content.SharedPreferences

/**
 * Remembers what was read, so the screen does not decrypt the same setting on every redraw.
 * Every write must go through [edit], which forgets everything once it is applied.
 */
class CachedPrefs(private val base: SharedPreferences) : SharedPreferences by base {
    private val cache = HashMap<String, Any>()
    private object Absent

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> read(key: String?, default: T?, load: (String) -> T?): T? = synchronized(cache) {
        if (key == null) return default
        val value = cache.getOrPut(key) { (if (base.contains(key)) load(key) else null) ?: Absent }
        if (value === Absent) default else value as T
    }

    override fun getString(key: String?, defValue: String?): String? = read(key, defValue) { base.getString(it, null) }
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = read(key, defValue) { base.getBoolean(it, false) }!!
    override fun getInt(key: String?, defValue: Int): Int = read(key, defValue) { base.getInt(it, 0) }!!
    override fun getLong(key: String?, defValue: Long): Long = read(key, defValue) { base.getLong(it, 0L) }!!
    override fun getFloat(key: String?, defValue: Float): Float = read(key, defValue) { base.getFloat(it, 0f) }!!

    override fun edit(): SharedPreferences.Editor = Editor(base.edit())

    private inner class Editor(private val inner: SharedPreferences.Editor) : SharedPreferences.Editor {
        override fun putString(key: String?, value: String?) = apply { inner.putString(key, value) }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { inner.putStringSet(key, values) }
        override fun putInt(key: String?, value: Int) = apply { inner.putInt(key, value) }
        override fun putLong(key: String?, value: Long) = apply { inner.putLong(key, value) }
        override fun putFloat(key: String?, value: Float) = apply { inner.putFloat(key, value) }
        override fun putBoolean(key: String?, value: Boolean) = apply { inner.putBoolean(key, value) }
        override fun remove(key: String?) = apply { inner.remove(key) }
        override fun clear() = apply { inner.clear() }
        override fun commit(): Boolean = synchronized(cache) { inner.commit().also { cache.clear() } }
        override fun apply() {
            synchronized(cache) {
                inner.apply()
                cache.clear()
            }
        }

        private inline fun apply(change: () -> Unit): SharedPreferences.Editor {
            change()
            return this
        }
    }
}
