package app.instavault.domain.qr

import app.instavault.model.AppError
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.appError

data class EmvQrPayload(
    val dynamic: Boolean,
    val ipaHandle: String,
    val merchantName: String,
    val amount: Piasters?,
    val reference: String?,
    val expiresAtEpochSec: Long?,
    val signatureBase64: String?,
)

object EmvQrCodec {
    const val GUID = "app.instavault"
    private const val CRC_POLY = 0x1021
    private const val CRC_INIT = 0xFFFF
    private const val CRC_HIGH_BIT = 0x8000
    private const val BYTE_MASK = 0xFF
    private const val CRC_MASK = 0xFFFF
    private const val BITS = 8

    fun crc16CcittFalse(data: String): String {
        var crc = CRC_INIT
        for (byte in data.toByteArray(Charsets.UTF_8)) {
            crc = crc xor ((byte.toInt() and BYTE_MASK) shl BITS)
            repeat(BITS) {
                crc = if (crc and CRC_HIGH_BIT != 0) {
                    (crc shl 1) xor CRC_POLY
                } else {
                    crc shl 1
                }
                crc = crc and CRC_MASK
            }
        }
        return crc.toString(HEX).uppercase().padStart(CRC_HEX_WIDTH, '0')
    }

    fun encode(payload: EmvQrPayload): String {
        val merchantAccount = tlv("00", GUID) + tlv("01", payload.ipaHandle)
        val additional = buildString {
            payload.reference?.let { append(tlv("01", it)) }
            payload.expiresAtEpochSec?.let { append(tlv("05", it.toString())) }
            payload.signatureBase64?.let { append(tlv("07", it)) }
        }
        val body = buildString {
            append(tlv("00", "01"))
            append(tlv("01", if (payload.dynamic) "12" else "11"))
            append(tlv("26", merchantAccount))
            append(tlv("53", "818"))
            if (payload.dynamic && payload.amount != null) {
                append(tlv("54", formatAmount(payload.amount)))
            }
            append(tlv("58", "EG"))
            append(tlv("59", payload.merchantName))
            if (additional.isNotEmpty()) {
                append(tlv("62", additional))
            }
            append("6304")
        }
        return body + crc16CcittFalse(body)
    }

    fun decode(raw: String, nowEpochSec: Long): Outcome<EmvQrPayload> {
        if (raw.length < MIN_PAYLOAD) {
            return appError(AppError.Qr.Corrupt)
        }
        val withoutCrc = raw.dropLast(CRC_HEX_WIDTH)
        val stated = raw.takeLast(CRC_HEX_WIDTH)
        if (crc16CcittFalse(withoutCrc) != stated.uppercase()) {
            return appError(AppError.Qr.Corrupt)
        }
        val fields = parseTlv(withoutCrc.removeSuffix("6304")) ?: return appError(AppError.Qr.Corrupt)
        val poi = fields["01"]
        val dynamic = when (poi) {
            "12" -> true
            "11" -> false
            else -> return appError(AppError.Qr.Corrupt)
        }
        val merchant = fields["26"]?.let { parseTlv(it) } ?: return appError(AppError.Qr.Corrupt)
        if (merchant["00"] != GUID) return appError(AppError.Qr.Corrupt)
        val handle = merchant["01"] ?: return appError(AppError.Qr.Corrupt)
        val name = fields["59"] ?: return appError(AppError.Qr.Corrupt)
        val amount = fields["54"]?.let { parseAmount(it) } ?: if (dynamic) {
            return appError(AppError.Qr.Corrupt)
        } else {
            null
        }
        if (amount == null && dynamic) return appError(AppError.Qr.Corrupt)
        val additional = fields["62"]?.let { parseTlv(it) }.orEmpty()
        val expiry = additional["05"]?.toLongOrNull()
        if (expiry != null && nowEpochSec > expiry) {
            return appError(AppError.Qr.Expired)
        }
        return Outcome.Ok(
            EmvQrPayload(
                dynamic = dynamic,
                ipaHandle = handle,
                merchantName = name,
                amount = amount,
                reference = additional["01"],
                expiresAtEpochSec = expiry,
                signatureBase64 = additional["07"],
            ),
        )
    }

    fun formatAmount(amount: Piasters): String {
        val abs = kotlin.math.abs(amount.value)
        val whole = abs / Piasters.PIASTERS_PER_EGP
        val frac = (abs % Piasters.PIASTERS_PER_EGP).toString().padStart(2, '0')
        return "$whole.$frac"
    }

    fun parseAmount(text: String): Piasters? {
        val parts = text.split('.')
        if (parts.size > 2 || parts.any { it.any { ch -> !ch.isDigit() } }) return null
        if ((parts.getOrNull(1)?.length ?: 0) > 2) return null
        val whole = parts[0].toLongOrNull() ?: return null
        val fracText = parts.getOrNull(1).orEmpty()
        val frac = when (fracText.length) {
            0 -> 0L
            1 -> fracText.toLong() * 10L
            else -> fracText.toLong()
        }
        return Piasters(whole * Piasters.PIASTERS_PER_EGP + frac)
    }

    private fun tlv(tag: String, value: String): String {
        require(value.length <= MAX_TLV)
        return tag + value.length.toString().padStart(2, '0') + value
    }

    private fun parseTlv(body: String): Map<String, String>? {
        val out = linkedMapOf<String, String>()
        var index = 0
        while (index < body.length) {
            if (index + TAG_AND_LENGTH > body.length) return null
            val tag = body.substring(index, index + TAG_LEN)
            val length = body.substring(index + TAG_LEN, index + TAG_AND_LENGTH).toIntOrNull() ?: return null
            val start = index + TAG_AND_LENGTH
            val end = start + length
            if (end > body.length) return null
            out[tag] = body.substring(start, end)
            index = end
        }
        return out
    }

    const val HEX = 16
    const val CRC_HEX_WIDTH = 4
    const val MIN_PAYLOAD = 20
    const val MAX_TLV = 99
    const val TAG_LEN = 2
    const val TAG_AND_LENGTH = 4
}
