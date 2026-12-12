package app.instavault.model

@JvmInline
value class AccountId(val value: String)

@JvmInline
value class DeviceId(val value: String)

@JvmInline
value class IdempotencyKey(val value: String)

enum class CurrencyCode { EGP }

enum class AccountKind { CURRENT, SAVINGS, WALLET }

enum class RecipientKind { IPA, IBAN, MOBILE, CARD }

enum class TransferPurpose { P2P, BILL }

enum class AuthMethod { BIO, PIN }

enum class DigitStyle { FOLLOW_LOCALE, WESTERN, EASTERN }
