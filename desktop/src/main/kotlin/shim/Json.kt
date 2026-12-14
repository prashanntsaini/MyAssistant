package org.json

/** Minimal JSON classes with the same names and calls as Android's org.json, for the desktop app. */
class JSONException(m: String) : RuntimeException(m)

class JSONObject() {
    private val m = LinkedHashMap<String, Any?>()

    constructor(s: String) : this() {
        val v = Parser(s).value() as? JSONObject ?: throw JSONException("not an object")
        m.putAll(v.m)
    }

    fun put(k: String, v: Any?): JSONObject { m[k] = v; return this }
    fun has(k: String) = m.containsKey(k)
    fun getString(k: String): String = (m[k] ?: throw JSONException("no $k")).toString()
    fun optString(k: String, d: String = ""): String = m[k]?.toString() ?: d
    fun getInt(k: String): Int = (m[k] as? Number)?.toInt() ?: throw JSONException("no int $k")
    fun optInt(k: String, d: Int = 0): Int = (m[k] as? Number)?.toInt() ?: d
    fun getDouble(k: String): Double = (m[k] as? Number)?.toDouble() ?: throw JSONException("no number $k")
    fun optDouble(k: String, d: Double = Double.NaN): Double = (m[k] as? Number)?.toDouble() ?: d
    fun getBoolean(k: String): Boolean = m[k] as? Boolean ?: throw JSONException("no boolean $k")
    fun optBoolean(k: String, d: Boolean = false): Boolean = m[k] as? Boolean ?: d
    fun getJSONArray(k: String): JSONArray = m[k] as? JSONArray ?: throw JSONException("no array $k")
    fun keys(): Iterator<String> = m.keys.toList().iterator()
    override fun toString(): String = "{" + m.entries.joinToString(",") { "\"${esc(it.key)}\":" + enc(it.value) } + "}"
    fun toString(indent: Int) = toString()
}

class JSONArray() {
    private val l = ArrayList<Any?>()
    constructor(s: String) : this() { l.addAll((Parser(s).value() as? JSONArray ?: throw JSONException("not an array")).l) }
    constructor(c: Collection<*>) : this() { l.addAll(c) }
    fun put(v: Any?): JSONArray { l.add(v); return this }
    fun length() = l.size
    fun getString(i: Int) = l[i].toString()
    fun getJSONObject(i: Int) = l[i] as? JSONObject ?: throw JSONException("not an object at $i")
    override fun toString(): String = "[" + l.joinToString(",") { enc(it) } + "]"
}

internal fun esc(s: String): String {
    val b = StringBuilder()
    for (c in s) when (c) {
        '\\' -> b.append("\\\\"); '"' -> b.append("\\\""); '\n' -> b.append("\\n"); '\r' -> b.append("\\r"); '\t' -> b.append("\\t")
        else -> if (c < ' ') b.append(String.format("\\u%04x", c.code)) else b.append(c)
    }
    return b.toString()
}

internal fun enc(v: Any?): String = when (v) {
    null -> "null"
    is String -> "\"" + esc(v) + "\""
    is Double -> if (v.isNaN() || v.isInfinite()) "null" else v.toString()
    is Float -> if (v.isNaN() || v.isInfinite()) "null" else v.toString()
    else -> v.toString()
}

internal class Parser(private val s: String) {
    private var i = 0
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

    fun value(): Any? {
        ws()
        if (i >= s.length) throw JSONException("unexpected end")
        return when (s[i]) {
            '{' -> {
                i++; val o = JSONObject(); ws()
                if (s[i] == '}') { i++; return o }
                while (true) { ws(); val k = str(); ws(); if (s[i++] != ':') throw JSONException("expected :"); o.put(k, value()); ws(); val c = s[i++]; if (c == '}') break; if (c != ',') throw JSONException("expected ,") }
                o
            }
            '[' -> {
                i++; val a = JSONArray(); ws()
                if (s[i] == ']') { i++; return a }
                while (true) { a.put(value()); ws(); val c = s[i++]; if (c == ']') break; if (c != ',') throw JSONException("expected ,") }
                a
            }
            '"' -> str()
            't' -> { i += 4; true }
            'f' -> { i += 5; false }
            'n' -> { i += 4; null }
            else -> {
                val st = i
                while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
                val t = s.substring(st, i)
                if (t.isEmpty()) throw JSONException("bad value at $st")
                if (t.any { it in ".eE" }) t.toDouble() else t.toLong().let { if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it }
            }
        }
    }

    private fun str(): String {
        if (s[i] != '"') throw JSONException("expected string")
        i++
        val b = StringBuilder()
        while (s[i] != '"') {
            if (s[i] == '\\') {
                i++
                when (s[i]) {
                    'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                    'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                    else -> b.append(s[i])
                }
            } else b.append(s[i])
            i++
        }
        i++
        return b.toString()
    }
}
