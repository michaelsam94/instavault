package app.instavault.designsystem.format

import app.instavault.model.DigitStyle
import app.instavault.model.Piasters
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object MoneyFormat {
    fun format(amount: Piasters, locale: Locale, digits: DigitStyle): String {
        val negative = amount.value < 0
        val absolute = BigDecimal.valueOf(kotlin.math.abs(amount.value)).movePointLeft(2)
        val symbols = DecimalFormatSymbols.getInstance(if (locale.language == "ar") Locale.US else locale)
        val text = DecimalFormat("#,##0.00", symbols).format(absolute)
        val rendered = when (digits) {
            DigitStyle.WESTERN -> text
            DigitStyle.EASTERN -> toEastern(text)
            DigitStyle.FOLLOW_LOCALE -> if (locale.language == "ar") toEastern(text) else text
        }
        return if (negative) "\u2212$rendered" else rendered
    }

    fun words(amount: Piasters, locale: Locale): String {
        val pounds = kotlin.math.abs(amount.value) / Piasters.PIASTERS_PER_EGP
        val piasters = kotlin.math.abs(amount.value) % Piasters.PIASTERS_PER_EGP
        return if (locale.language == "ar") {
            "$pounds جنيه و $piasters قرش"
        } else {
            "$pounds Egyptian pounds and $piasters piasters"
        }
    }

    private fun toEastern(text: String): String {
        val eastern = "٠١٢٣٤٥٦٧٨٩"
        return buildString(text.length) {
            for (ch in text) {
                if (ch in '0'..'9') append(eastern[ch - '0']) else append(ch)
            }
        }
    }
}

fun groupIban(normalized: String): String =
    normalized.chunked(4).joinToString(" ")
