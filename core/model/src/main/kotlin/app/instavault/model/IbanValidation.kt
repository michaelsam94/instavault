package app.instavault.model

sealed interface IbanValidation {
    data class Valid(val normalized: String, val bankCode: String) : IbanValidation

    data object WrongCountry : IbanValidation

    data class WrongLength(val expected: Int, val actual: Int) : IbanValidation

    data object InvalidCharacters : IbanValidation

    data object ChecksumFailed : IbanValidation

    val isValid: Boolean get() = this is Valid
}
