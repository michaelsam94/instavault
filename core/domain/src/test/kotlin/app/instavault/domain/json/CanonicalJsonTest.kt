package app.instavault.domain.json

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CanonicalJsonTest {
    @Test
    fun keyOrderDoesNotChangeBytes() {
        val first = CanonicalValue.Obj(
            linkedMapOf(
                "amount" to CanonicalValue.IntNum(150_000),
                "authMethod" to CanonicalValue.Text("BIO"),
                "clientSeq" to CanonicalValue.IntNum(42),
                "currency" to CanonicalValue.Text("EGP"),
                "v" to CanonicalValue.IntNum(1),
            ),
        )
        val reversed = CanonicalValue.Obj(
            linkedMapOf(
                "v" to CanonicalValue.IntNum(1),
                "currency" to CanonicalValue.Text("EGP"),
                "clientSeq" to CanonicalValue.IntNum(42),
                "authMethod" to CanonicalValue.Text("BIO"),
                "amount" to CanonicalValue.IntNum(150_000),
            ),
        )
        val expected =
            """{"amount":150000,"authMethod":"BIO","clientSeq":42,"currency":"EGP","v":1}"""
        assertEquals(expected, CanonicalJson.render(first))
        assertEquals(CanonicalJson.encode(first).toList(), CanonicalJson.encode(reversed).toList())
    }

    @Test
    fun escapesStringsAndKeepsIntegers() {
        val rendered = CanonicalJson.render(
            CanonicalValue.Obj(mapOf("note" to CanonicalValue.Text("a\"b\\c"))),
        )
        assertEquals("""{"note":"a\"b\\c"}""", rendered)
    }
}
