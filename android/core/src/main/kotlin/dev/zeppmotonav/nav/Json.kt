package dev.zeppmotonav.nav

/** Đoạn JSON có sẵn, chèn nguyên văn. */
@JvmInline
value class Raw(val json: String)

/** Object JSON một dòng. Bỏ qua khóa có giá trị null để gói gửi sang đồng hồ ngắn hơn. */
fun jsonOf(vararg fields: Pair<String, Any?>): String =
    fields.filter { it.second != null }.joinToString(",", "{", "}") { (key, value) -> "${quote(key)}:${encode(value)}" }

private fun encode(value: Any?): String = when (value) {
    null -> "null"
    is Raw -> value.json
    is Boolean, is Int, is Long -> value.toString()
    is Number -> value.toDouble().let { if (it.isFinite()) it.toString() else "null" }
    is Iterable<*> -> value.joinToString(",", "[", "]") { encode(it) }
    else -> quote(value.toString())
}

private fun quote(text: String): String = buildString {
    append('"')
    for (c in text) when {
        c == '"' || c == '\\' -> append('\\').append(c)
        c == '\n' -> append("\\n")
        c < ' ' || c == '\u2028' || c == '\u2029' -> append("\\u%04x".format(c.code))
        else -> append(c)
    }
    append('"')
}
