package app.instavault.domain.json

sealed interface CanonicalValue {
    data class IntNum(val value: Long) : CanonicalValue

    data class Text(val value: String) : CanonicalValue

    data class Obj(val fields: Map<String, CanonicalValue>) : CanonicalValue
}

object CanonicalJson {
    fun encode(value: CanonicalValue): ByteArray = render(value).toByteArray(Charsets.UTF_8)

    fun render(value: CanonicalValue): String = when (value) {
        is CanonicalValue.IntNum -> value.value.toString()
        is CanonicalValue.Text -> quote(value.value)
        is CanonicalValue.Obj -> value.fields.keys.sorted().joinToString(
            prefix = "{",
            postfix = "}",
            separator = ",",
        ) { key ->
            quote(key) + ":" + render(value.fields.getValue(key))
        }
    }

    private fun quote(raw: String): String = buildString(raw.length + 2) {
        append('"')
        for (ch in raw) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < CONTROL_CEILING) {
                    append("\\u")
                    append(ch.code.toString(HEX).padStart(HEX_WIDTH, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    const val CONTROL_CEILING = 0x20
    const val HEX = 16
    const val HEX_WIDTH = 4
}
