package app.instavault.onboarding.domain

import app.instavault.domain.port.AccountRepository
import app.instavault.domain.port.BeneficiaryRecord
import app.instavault.domain.port.BeneficiaryRepository
import app.instavault.domain.port.BillerRecord
import app.instavault.domain.port.BillerRepository
import app.instavault.domain.port.OtpGateway
import app.instavault.domain.port.PinVault
import app.instavault.domain.port.SessionRepository
import app.instavault.domain.port.SettlementGateway
import app.instavault.domain.port.TransactionSigner
import app.instavault.model.AppError
import app.instavault.model.Outcome
import app.instavault.model.RecipientKind
import app.instavault.model.appError
import java.security.SecureRandom
import javax.inject.Inject

class CompleteOnboarding @Inject constructor(
    private val otp: OtpGateway,
    private val pinVault: PinVault,
    private val signer: TransactionSigner,
    private val session: SessionRepository,
    private val accounts: AccountRepository,
    private val beneficiaries: BeneficiaryRepository,
    private val billers: BillerRepository,
    private val gateway: SettlementGateway,
) {
    suspend fun requestOtp(phone: String): Outcome<String?> {
        if (!PHONE.matches(phone)) return appError(AppError.Validation.Recipient("PHONE"))
        return otp.request(phone)
    }

    suspend fun verify(phone: String, code: String): Outcome<Unit> = otp.verify(phone, code)

    suspend fun createPin(pin: String, confirm: String): Outcome<Unit> {
        if (pin != confirm) return appError(AppError.Validation.Recipient("PIN_MISMATCH"))
        return pinVault.create(pin)
    }

    suspend fun finish(phone: String, localOnly: Boolean, enableBiometric: Boolean): Outcome<Unit> {
        val challenge = ByteArray(CHALLENGE_BYTES).also { SecureRandom().nextBytes(it) }
        val keys = signer.ensureKeys(challenge)
        if (keys is Outcome.Err) return keys
        if (!localOnly) {
            val device = keys as Outcome.Ok
            gateway.registerDevice(phone, device.value.bioPublic, device.value.pinPublic)
        }
        val provisioned = gateway.accounts()
        if (provisioned is Outcome.Ok) accounts.provision(provisioned.value)
        beneficiaries.upsert(
            BeneficiaryRecord(
                id = "ben_sara",
                kind = RecipientKind.IPA,
                value = "sara@instavault",
                displayName = "Sara Hassan",
                bankCode = null,
                verifiedAt = System.currentTimeMillis(),
                favourite = true,
            ),
        )
        billers.seed(
            listOf(
                BillerRecord("elec", "Electricity", "City power", "ic_biller", false),
                BillerRecord("mobile", "Mobile", "Mobile top-up", "ic_biller", true),
                BillerRecord("water", "Water", "City water", "ic_biller", false),
                BillerRecord("net", "Internet", "Home internet", "ic_biller", false),
                BillerRecord("gas", "Gas", "City gas", "ic_biller", false),
                BillerRecord("edu", "Education", "School fees", "ic_biller", false),
            ),
        )
        session.setStrongBiometric(enableBiometric)
        session.setOnboarded(phone, localOnly)
        return Outcome.Ok(Unit)
    }

    private companion object {
        val PHONE = Regex("^01[0125]\\d{8}$")
        const val CHALLENGE_BYTES = 16
    }
}
