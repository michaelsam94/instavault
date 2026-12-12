package app.instavault.domain.money

import app.instavault.model.AppError
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.appError

object MoneyParser {
    private const val MAX_DECIMAL_DIGITS = 2

    fun parse(raw: String): Outcome<Piasters> {
        val cleaned = buildString(raw.length) {
            for (ch in raw.trim()) {
                when (ch) {
                    ' ', '\u00A0', '\u066C', ',' -> Unit
                    '٫' -> append('.')
                    else -> append(toAsciiDigit(ch))
                }
            }
        }.trim('.')
        if (cleaned.isEmpty() || cleaned == ".") {
            return appError(AppError.Validation.Recipient("AMOUNT"))
        }
        val dot = cleaned.indexOf('.')
        val wholePart: String
        val fracPart: String
        if (dot < 0) {
            wholePart = cleaned
            fracPart = ""
        } else if (cleaned.indexOf('.', dot + 1) >= 0) {
            return appError(AppError.Validation.Recipient("AMOUNT"))
        } else {
            wholePart = cleaned.substring(0, dot)
            fracPart = cleaned.substring(dot + 1)
        }
        if (fracPart.length > MAX_DECIMAL_DIGITS) {
            return appError(AppError.Validation.Recipient("AMOUNT_DECIMALS"))
        }
        if (wholePart.any { !it.isDigit() } || fracPart.any { !it.isDigit() }) {
            return appError(AppError.Validation.Recipient("AMOUNT"))
        }
        if (wholePart.length > MAX_WHOLE_DIGITS) {
            return appError(AppError.Validation.Recipient("AMOUNT"))
        }
        val whole = if (wholePart.isEmpty()) 0L else wholePart.toLong()
        val frac = when (fracPart.length) {
            0 -> 0L
            1 -> fracPart.toLong() * 10L
            else -> fracPart.toLong()
        }
        return Outcome.Ok(Piasters(whole * Piasters.PIASTERS_PER_EGP + frac))
    }

    private fun toAsciiDigit(ch: Char): Char {
        val eastern = "٠١٢٣٤٥٦٧٨٩"
        val index = eastern.indexOf(ch)
        return if (index >= 0) ('0' + index) else ch
    }

    const val MAX_WHOLE_DIGITS = 12
}
