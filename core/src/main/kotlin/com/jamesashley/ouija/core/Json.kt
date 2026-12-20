package com.jamesashley.ouija.core

/** A small JSON reader and writer (objects, arrays, strings, numbers, true, false, null), so the script needs no library. */
class Json private constructor(private val s: String) {
    private var i = 0

    private fun fail(why: String): Nothing =
        throw IllegalArgumentException("$why at line ${s.take(i).count { it == '\n' } + 1}")

    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun eat(c: Char) { ws(); if (i >= s.length || s[i] != c) fail("expected '$c'"); i++ }
    private fun peek(): Char { ws(); if (i >= s.length) fail("unexpected end"); return s[i] }

    private fun value(): Any? = when (peek()) {
        '{' -> obj()
        '[' -> arr()
        '"' -> str()
        else -> word()
    }

    private fun obj(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        eat('{')
        if (peek() == '}') { i++; return m }
        while (true) {
            if (peek() != '"') fail("expected a key")
            val k = str()
            eat(':')
            if (m.containsKey(k)) fail("key '$k' twice")
            m[k] = value()
            if (peek() == ',') { i++; continue }
            eat('}')
            return m
        }
    }

    private fun arr(): List<Any?> {
        val l = ArrayList<Any?>()
        eat('[')
        if (peek() == ']') { i++; return l }
        while (true) {
            l += value()
            if (peek() == ',') { i++; continue }
            eat(']')
            return l
        }
    }

    private fun str(): String {
        eat('"')
        val b = StringBuilder()
        while (true) {
            if (i >= s.length) fail("unclosed string")
            val c = s[i++]
            if (c == '"') return b.toString()
            if (c != '\\') { b.append(c); continue }
            if (i >= s.length) fail("unclosed string")
            when (val e = s[i++]) {
                'n' -> b.append('\n')
                't' -> b.append('\t')
                'r' -> b.append('\r')
                'u' -> {
                    val code = if (i + 4 <= s.length) s.substring(i, i + 4).toIntOrNull(16) else null
                    b.append((code ?: fail("bad escape")).toChar())
                    i += 4
                }
                '"', '\\', '/' -> b.append(e)
                else -> fail("bad escape")
            }
        }
    }

    private fun word(): Any? {
        val from = i
        while (i < s.length && s[i] !in ",]} \n\r\t") i++
        return when (val w = s.substring(from, i)) {
            "true" -> true
            "false" -> false
            "null" -> null
            else -> w.toDoubleOrNull() ?: fail("bad value '$w'")
        }
    }

    companion object {
        /** [v] as text: maps, lists, strings, numbers, true, false, null. */
        fun write(v: Any?): String = when (v) {
            is Map<*, *> -> v.entries.joinToString(",", "{", "}") { write(it.key.toString()) + ":" + write(it.value) }
            is List<*> -> v.joinToString(",", "[", "]") { write(it) }
            is String -> buildString {
                append('"')
                for (c in v) when { c == '"' || c == '\\' -> append('\\').append(c); c < ' ' -> append("\\u%04x".format(c.code)); else -> append(c) }
                append('"')
            }
            else -> v.toString()
        }

        fun parse(text: String): Any? {
            val j = Json(text)
            val v = j.value()
            j.ws()
            if (j.i != text.length) j.fail("trailing text")
            return v
        }
    }
}
