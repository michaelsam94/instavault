package app.instavault.model

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>

    data class Err(val error: AppError) : Outcome<Nothing>

    fun getOrNull(): T? = when (this) {
        is Ok -> value
        is Err -> null
    }

    fun <R> map(transform: (T) -> R): Outcome<R> = when (this) {
        is Ok -> Ok(transform(value))
        is Err -> this
    }
}

fun <T> T.asOk(): Outcome<T> = Outcome.Ok(this)

fun appError(error: AppError): Outcome<Nothing> = Outcome.Err(error)
