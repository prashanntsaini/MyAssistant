package android.content

import java.io.File

/**
 * A tiny desktop stand-in for the Android classes the shared code uses, so the Android code can run unchanged on Windows.
 * Settings are kept as small JSON files in %APPDATA%\Mevora.
 */
interface SharedPreferences {
    fun getString(k: String, d: String?): String?
    fun getFloat(k: String, d: Float): Float
    fun getInt(k: String, d: Int): Int
    fun getLong(k: String, d: Long): Long
    fun getAll(): Map<String, *>
    fun edit(): Editor

    interface Editor {
        fun putString(k: String, v: String?): Editor
        fun putFloat(k: String, v: Float): Editor
        fun putInt(k: String, v: Int): Editor
        fun putLong(k: String, v: Long): Editor
        fun remove(k: String): Editor
        fun apply()
    }
}

class FilePrefs(private val file: File) : SharedPreferences {
    private val values = LinkedHashMap<String, Any?>()

    init {
        runCatching {
            if (file.exists()) {
                val o = org.json.JSONObject(file.readText(Charsets.UTF_8))
                for (k in o.keys()) {
                    val raw = o.getString(k)
                    values[k] = when (raw.take(2)) {
                        "f:" -> raw.drop(2).toFloat()
                        "i:" -> raw.drop(2).toInt()
                        "l:" -> raw.drop(2).toLong()
                        else -> raw.drop(2)
                    }
                }
            }
        }
    }

    @Synchronized private fun save() {
        val o = org.json.JSONObject()
        for ((k, v) in values) o.put(k, when (v) {
            is Float -> "f:$v"; is Int -> "i:$v"; is Long -> "l:$v"; else -> "s:$v"
        })
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(o.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) { file.writeText(o.toString(), Charsets.UTF_8); tmp.delete() }
    }

    @Synchronized override fun getString(k: String, d: String?) = (values[k] as? String) ?: d
    @Synchronized override fun getFloat(k: String, d: Float) = (values[k] as? Float) ?: d
    @Synchronized override fun getInt(k: String, d: Int) = (values[k] as? Int) ?: d
    @Synchronized override fun getLong(k: String, d: Long) = (values[k] as? Long) ?: d
    @Synchronized override fun getAll(): Map<String, *> = LinkedHashMap(values)

    override fun edit() = object : SharedPreferences.Editor {
        private val changes = ArrayList<() -> Unit>()
        override fun putString(k: String, v: String?) = apply { changes.add { if (v == null) values.remove(k) else values[k] = v } }
        override fun putFloat(k: String, v: Float) = apply { changes.add { values[k] = v } }
        override fun putInt(k: String, v: Int) = apply { changes.add { values[k] = v } }
        override fun putLong(k: String, v: Long) = apply { changes.add { values[k] = v } }
        override fun remove(k: String) = apply { changes.add { values.remove(k) } }
        override fun apply() = synchronized(this@FilePrefs) { changes.forEach { it() }; changes.clear(); save() }
    }
}

open class Context(private val dir: File = defaultDir()) {
    private val stores = HashMap<String, FilePrefs>()

    @Synchronized
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        stores.getOrPut(name) { FilePrefs(File(dir, "$name.json")) }

    val applicationContext: Context get() = this

    companion object {
        const val MODE_PRIVATE = 0

        fun defaultDir(): File {
            val appData = System.getenv("APPDATA")
            return if (!appData.isNullOrBlank()) File(appData, "Mevora") else File(System.getProperty("user.home"), ".mevora")
        }
    }
}
