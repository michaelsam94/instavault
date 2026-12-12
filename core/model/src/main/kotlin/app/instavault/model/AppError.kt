package app.instavault.model

sealed interface AppError {
    sealed interface Network : AppError {
        data object Offline : Network

        data object Timeout : Network
    }

    data class Server(val code: String) : AppError

    sealed interface Auth : AppError {
        data class PinIncorrect(val remaining: Int) : Auth

        data class LockedOut(val untilEpochMs: Long) : Auth

        data object BiometricInvalidated : Auth

        data object BiometricUnavailable : Auth
    }

    sealed interface Validation : AppError {
        data class Iban(val reason: IbanValidation) : Validation

        data class Recipient(val code: String) : Validation
    }

    sealed interface Limit : AppError {
        data class PerTx(val max: Piasters) : Limit

        data class Daily(val max: Piasters) : Limit

        data class OfflineExposure(val remaining: Piasters) : Limit

        data class OfflineCount(val max: Int) : Limit
    }

    sealed interface Funds : AppError {
        data class Insufficient(val available: Piasters) : Funds
    }

    sealed interface Qr : AppError {
        data object Expired : Qr

        data object Corrupt : Qr
    }

    data object Unknown : AppError
}
