package app.instavault.domain.iban

import app.instavault.model.IbanValidation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IbanValidatorTest {
    @Test
    fun officialVectorIsValid() {
        val result = IbanValidator.validate(OFFICIAL)
        assertTrue(result is IbanValidation.Valid)
        val valid = result as IbanValidation.Valid
        assertEquals(OFFICIAL, valid.normalized)
        assertEquals("0019", valid.bankCode)
    }

    @Test
    fun acceptsSpacingAndEasternDigits() {
        val spaced = "EG38 0019 0005 0000 0000 2631 8000 2"
        val eastern = "٣٨٠٠١٩٠٠٠٥٠٠٠٠٠٠٠٠٢٦٣١٨٠٠٠٢".let { "EG$it" }
        assertEquals(IbanValidation.Valid(OFFICIAL, "0019"), IbanValidator.validate(spaced))
        assertEquals(IbanValidation.Valid(OFFICIAL, "0019"), IbanValidator.validate("eg38-0019.0005.0000.0000.2631.8000.2"))
        assertEquals(IbanValidation.Valid(OFFICIAL, "0019"), IbanValidator.validate(eastern))
    }

    @Test
    fun rejectsLengthCountryAndChecksum() {
        assertEquals(
            IbanValidation.WrongLength(expected = 29, actual = 28),
            IbanValidator.validate(OFFICIAL.dropLast(1)),
        )
        assertEquals(
            IbanValidation.WrongLength(expected = 29, actual = 30),
            IbanValidator.validate(OFFICIAL + "1"),
        )
        assertEquals(
            IbanValidation.WrongCountry,
            IbanValidator.validate("FR380019000500000000263180002"),
        )
        val tampered = OFFICIAL.dropLast(1) + if (OFFICIAL.last() == '2') '3' else '2'
        assertEquals(IbanValidation.ChecksumFailed, IbanValidator.validate(tampered))
    }

    @Test
    fun rejectsInvalidCharacters() {
        assertEquals(IbanValidation.InvalidCharacters, IbanValidator.validate("EG38 0019 0005 0000 0000 2631 8000 X"))
    }

    @Test
    fun generatedCheckDigitsRoundTrip() {
        val iban = IbanValidator.withCheckDigits("0019", "000500000000263180002")
        assertEquals(OFFICIAL, iban)
        assertTrue(IbanValidator.validate(iban) is IbanValidation.Valid)
    }

    private companion object {
        const val OFFICIAL = "EG380019000500000000263180002"
    }
}
