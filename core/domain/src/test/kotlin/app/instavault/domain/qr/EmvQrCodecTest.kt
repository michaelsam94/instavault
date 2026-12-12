package app.instavault.domain.qr

import app.instavault.model.AppError
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EmvQrCodecTest {
    @Test
    fun crc16MatchesKnownVector() {
        assertEquals("29B1", EmvQrCodec.crc16CcittFalse("123456789"))
    }

    @Test
    fun roundTripDynamicAndStatic() {
        val dynamic = EmvQrPayload(
            dynamic = true,
            ipaHandle = "sara@instavault",
            merchantName = "Sara Hassan",
            amount = Piasters.ofEgp(150, 0),
            reference = "REF1",
            expiresAtEpochSec = 1_800_000_000L,
            signatureBase64 = "c2ln",
        )
        val encoded = EmvQrCodec.encode(dynamic)
        val decoded = EmvQrCodec.decode(encoded, nowEpochSec = 1_700_000_000L)
        assertEquals(Outcome.Ok(dynamic), decoded)

        val staticQr = dynamic.copy(dynamic = false, amount = null, expiresAtEpochSec = null, signatureBase64 = null)
        val staticDecoded = EmvQrCodec.decode(EmvQrCodec.encode(staticQr), nowEpochSec = 0L)
        assertEquals(Outcome.Ok(staticQr), staticDecoded)
    }

    @Test
    fun rejectsTamperedCrcAndExpiredQr() {
        val payload = EmvQrPayload(
            dynamic = true,
            ipaHandle = "sara@instavault",
            merchantName = "Sara",
            amount = Piasters.ofEgp(10),
            reference = null,
            expiresAtEpochSec = 100L,
            signatureBase64 = null,
        )
        val encoded = EmvQrCodec.encode(payload)
        val tampered = encoded.dropLast(1) + if (encoded.last() == 'A') 'B' else 'A'
        assertTrue(EmvQrCodec.decode(tampered, nowEpochSec = 0L) is Outcome.Err)
        val expired = EmvQrCodec.decode(encoded, nowEpochSec = 101L)
        assertEquals(Outcome.Err(AppError.Qr.Expired), expired)
    }
}
