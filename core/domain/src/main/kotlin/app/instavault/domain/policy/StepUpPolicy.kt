package app.instavault.domain.policy

import app.instavault.model.Piasters

enum class AuthFactor {
    PIN,
    BIOMETRIC,
    PIN_OR_BIOMETRIC,
    BIOMETRIC_OR_DEVICE,
}

enum class StepUpPurpose {
    TRANSFER,
    CHANGE_PIN,
    VIEW_SENSITIVE,
    EXPORT_RECEIPTS,
}

data class StepUpContext(
    val purpose: StepUpPurpose,
    val amount: Piasters = Piasters.ZERO,
    val knownBeneficiary: Boolean = false,
    val online: Boolean = true,
    val strongBiometricEnrolled: Boolean = false,
)

data class StepUpDecision(
    val factor: AuthFactor,
    val offlineCapHalved: Boolean,
)

object StepUpPolicy {
    val BIOMETRIC_THRESHOLD: Piasters = Piasters.ofEgp(BIOMETRIC_THRESHOLD_EGP)

    fun evaluate(context: StepUpContext): StepUpDecision {
        if (context.purpose != StepUpPurpose.TRANSFER) {
            return StepUpDecision(AuthFactor.BIOMETRIC_OR_DEVICE, offlineCapHalved = false)
        }
        if (!context.online) {
            return if (context.strongBiometricEnrolled) {
                StepUpDecision(AuthFactor.BIOMETRIC, offlineCapHalved = false)
            } else {
                StepUpDecision(AuthFactor.PIN, offlineCapHalved = true)
            }
        }
        val needsBiometric = context.amount >= BIOMETRIC_THRESHOLD || !context.knownBeneficiary
        return if (needsBiometric) {
            StepUpDecision(AuthFactor.BIOMETRIC, offlineCapHalved = false)
        } else {
            StepUpDecision(AuthFactor.PIN_OR_BIOMETRIC, offlineCapHalved = false)
        }
    }

    const val BIOMETRIC_THRESHOLD_EGP = 1_000L
}
