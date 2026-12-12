package app.instavault.domain.policy

import app.instavault.model.AppError
import app.instavault.model.Piasters

data class LimitSnapshot(
    val perTxMax: Piasters,
    val dailySpent: Piasters,
    val dailyMax: Piasters,
    val offlineExposure: Piasters,
    val offlineCap: Piasters,
    val offlineCount: Int,
    val offlineMaxCount: Int,
    val available: Piasters,
    val offline: Boolean,
    val pinOnlyOffline: Boolean,
)

object CheckLimits {
    val DEFAULT_PER_TX: Piasters = Piasters.ofEgp(DEFAULT_PER_TX_EGP)
    val DEFAULT_DAILY: Piasters = Piasters.ofEgp(DEFAULT_DAILY_EGP)
    val DEFAULT_OFFLINE_CAP: Piasters = Piasters.ofEgp(DEFAULT_OFFLINE_CAP_EGP)
    const val DEFAULT_OFFLINE_MAX_ITEMS = 10

    fun check(amount: Piasters, limits: LimitSnapshot): AppError? {
        if (amount.value <= 0L) return AppError.Validation.Recipient("AMOUNT")
        if (amount > limits.perTxMax) return AppError.Limit.PerTx(limits.perTxMax)
        if (limits.dailySpent + amount > limits.dailyMax) return AppError.Limit.Daily(limits.dailyMax)
        if (amount > limits.available) return AppError.Funds.Insufficient(limits.available)
        if (!limits.offline) return null
        if (limits.offlineCount >= limits.offlineMaxCount) {
            return AppError.Limit.OfflineCount(limits.offlineMaxCount)
        }
        val cap = if (limits.pinOnlyOffline) {
            Piasters(limits.offlineCap.value / 2L)
        } else {
            limits.offlineCap
        }
        val remaining = Piasters((cap.value - limits.offlineExposure.value).coerceAtLeast(0L))
        if (amount > remaining) return AppError.Limit.OfflineExposure(remaining)
        return null
    }

    const val DEFAULT_PER_TX_EGP = 100_000L
    const val DEFAULT_DAILY_EGP = 200_000L
    const val DEFAULT_OFFLINE_CAP_EGP = 5_000L
}
