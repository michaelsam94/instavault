package app.instavault.domain.policy

import app.instavault.model.AppError
import app.instavault.model.Piasters
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PolicyTest {
    @Test
    fun stepUpBoundaryAtOneThousandEgp() {
        val below = StepUpPolicy.evaluate(
            StepUpContext(
                purpose = StepUpPurpose.TRANSFER,
                amount = Piasters(99_999),
                knownBeneficiary = true,
                online = true,
                strongBiometricEnrolled = true,
            ),
        )
        val at = below.copy().let {
            StepUpPolicy.evaluate(
                StepUpContext(
                    purpose = StepUpPurpose.TRANSFER,
                    amount = Piasters(100_000),
                    knownBeneficiary = true,
                    online = true,
                    strongBiometricEnrolled = true,
                ),
            )
        }
        assertEquals(AuthFactor.PIN_OR_BIOMETRIC, below.factor)
        assertEquals(AuthFactor.BIOMETRIC, at.factor)
    }

    @Test
    fun offlineRequiresBiometricUnlessNoneIsEnrolled() {
        val withBio = StepUpPolicy.evaluate(
            StepUpContext(
                purpose = StepUpPurpose.TRANSFER,
                amount = Piasters.ofEgp(10),
                knownBeneficiary = true,
                online = false,
                strongBiometricEnrolled = true,
            ),
        )
        val pinOnly = StepUpPolicy.evaluate(
            StepUpContext(
                purpose = StepUpPurpose.TRANSFER,
                amount = Piasters.ofEgp(10),
                knownBeneficiary = true,
                online = false,
                strongBiometricEnrolled = false,
            ),
        )
        assertEquals(AuthFactor.BIOMETRIC, withBio.factor)
        assertEquals(false, withBio.offlineCapHalved)
        assertEquals(AuthFactor.PIN, pinOnly.factor)
        assertEquals(true, pinOnly.offlineCapHalved)
        val sensitive = StepUpPolicy.evaluate(StepUpContext(purpose = StepUpPurpose.VIEW_SENSITIVE))
        assertEquals(AuthFactor.BIOMETRIC_OR_DEVICE, sensitive.factor)
    }

    @Test
    fun exposureCapAllowsTheExactRemainingAmount() {
        val cap = Piasters.ofEgp(5_000)
        val exact = CheckLimits.check(
            amount = Piasters.ofEgp(100),
            limits = base().copy(offlineExposure = Piasters(cap.value - Piasters.ofEgp(100).value)),
        )
        val over = CheckLimits.check(
            amount = Piasters.ofEgp(100),
            limits = base().copy(offlineExposure = Piasters(cap.value - Piasters.ofEgp(100).value + 1)),
        )
        assertNull(exact)
        assertEquals(Piasters(99_99), (over as AppError.Limit.OfflineExposure).remaining)
    }

    @Test
    fun pinOnlyOfflineHalvesTheCap() {
        val error = CheckLimits.check(
            amount = Piasters.ofEgp(2_600),
            limits = base().copy(pinOnlyOffline = true, offlineExposure = Piasters.ZERO),
        )
        assertEquals(Piasters.ofEgp(2_500), (error as AppError.Limit.OfflineExposure).remaining)
    }

    private fun base() = LimitSnapshot(
        perTxMax = CheckLimits.DEFAULT_PER_TX,
        dailySpent = Piasters.ZERO,
        dailyMax = CheckLimits.DEFAULT_DAILY,
        offlineExposure = Piasters.ZERO,
        offlineCap = CheckLimits.DEFAULT_OFFLINE_CAP,
        offlineCount = 0,
        offlineMaxCount = CheckLimits.DEFAULT_OFFLINE_MAX_ITEMS,
        available = Piasters.ofEgp(50_000),
        offline = true,
        pinOnlyOffline = false,
    )
}
