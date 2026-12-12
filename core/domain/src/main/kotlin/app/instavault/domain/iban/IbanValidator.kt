package app.instavault.domain.iban

import app.instavault.model.IbanValidation

object IbanValidator {
    const val EGYPT_LENGTH = 29
    private const val CHECK_OK = 1
    private const val MOD = 97

    fun normalize(raw: String): String = buildString(raw.length) {
        for (ch in raw.trim()) {
            when (ch) {
                ' ', '-', '.', '\u00A0' -> Unit
                else -> append(toAscii(ch).uppercaseChar())
            }
        }
    }

    fun validate(raw: String): IbanValidation {
        val normalized = normalize(raw)
        if (normalized.isEmpty() || normalized.any { it !in 'A'..'Z' && it !in '0'..'9' }) {
            return IbanValidation.InvalidCharacters
        }
        if (normalized.length != EGYPT_LENGTH) {
            return IbanValidation.WrongLength(expected = EGYPT_LENGTH, actual = normalized.length)
        }
        if (!normalized.startsWith("EG")) {
            return IbanValidation.WrongCountry
        }
        if (!normalized.drop(COUNTRY_AND_CHECK).all { it.isDigit() }) {
            return IbanValidation.InvalidCharacters
        }
        val rearranged = normalized.substring(COUNTRY_AND_CHECK) + normalized.substring(0, COUNTRY_AND_CHECK)
        if (mod97(rearranged) != CHECK_OK) {
            return IbanValidation.ChecksumFailed
        }
        return IbanValidation.Valid(
            normalized = normalized,
            bankCode = normalized.substring(BANK_CODE_START, BANK_CODE_END),
        )
    }

    fun withCheckDigits(bankCode: String, branchAndAccount: String): String {
        require(bankCode.length == BANK_CODE_LENGTH && bankCode.all { it.isDigit() })
        require(branchAndAccount.length == BBAN_AFTER_BANK && branchAndAccount.all { it.isDigit() })
        val bban = bankCode + branchAndAccount
        val remainder = mod97(bban + "EG00")
        val check = (MOD + 1 - remainder).toString().padStart(2, '0')
        return "EG$check$bban"
    }

    fun mod97(input: String): Int {
        var remainder = 0
        for (ch in input) {
            val expanded = if (ch.isDigit()) {
                ch.toString()
            } else {
                (ch.code - 'A'.code + LETTER_BASE).toString()
            }
            for (digit in expanded) {
                remainder = (remainder * DECIMAL + (digit - '0')) % MOD
            }
        }
        return remainder
    }

    private fun toAscii(ch: Char): Char {
        val eastern = "٠١٢٣٤٥٦٧٨٩"
        val index = eastern.indexOf(ch)
        return if (index >= 0) ('0' + index) else ch
    }

    const val COUNTRY_AND_CHECK = 4
    const val BANK_CODE_START = 4
    const val BANK_CODE_END = 8
    const val BANK_CODE_LENGTH = 4
    const val BBAN_AFTER_BANK = 21
    const val LETTER_BASE = 10
    const val DECIMAL = 10
}
