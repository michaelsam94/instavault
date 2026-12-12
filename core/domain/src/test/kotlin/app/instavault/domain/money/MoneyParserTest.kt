package app.instavault.domain.money

import app.instavault.model.Outcome
import app.instavault.model.Piasters
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.instavault.domain.outbox.OfflineAdmissionGate

class MoneyParserTest {
    @Test
    fun parsesGroupedAndEasternAmountsWithoutFloatingPoint() {
        val parsed = MoneyParser.parse("1,234.5")
        assertEquals(Outcome.Ok(Piasters(123_450)), parsed)
        assertEquals(Outcome.Ok(Piasters(123_450)), MoneyParser.parse("١٬٢٣٤٫٥٠"))
        assertEquals(Outcome.Ok(Piasters.ofEgp(10)), MoneyParser.parse("10"))
        assertTrue(MoneyParser.parse("1.234") is Outcome.Err)
        assertTrue(MoneyParser.parse("1.2.3") is Outcome.Err)
    }

    @Test
    fun piastersArithmeticStaysIntegral() {
        val total = Piasters.ofEgp(1, 50) + Piasters.ofEgp(2, 50)
        assertEquals(Piasters.ofEgp(4), total)
        assertTrue(Piasters.ofEgp(1) < Piasters.ofEgp(1, 1))
    }

    @Test
    fun fiftyParallelHoldsNeverExceedBalanceOrCap() = runTest {
        val gate = OfflineAdmissionGate(initialAvailable = Piasters.ofEgp(1_000))
        val results = (1..PARALLEL).map {
            async { gate.tryHold(Piasters.ofEgp(100)) }
        }.awaitAll()
        val accepted = results.count { it == null }
        assertEquals(10, accepted)
        assertEquals(Piasters.ofEgp(1_000), gate.exposurePiasters())
        assertEquals(10, gate.heldCount())
    }

    private companion object {
        const val PARALLEL = 50
    }
}
