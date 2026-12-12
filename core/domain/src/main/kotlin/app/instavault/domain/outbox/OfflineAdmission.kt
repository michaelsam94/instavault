package app.instavault.domain.outbox

import app.instavault.domain.policy.CheckLimits
import app.instavault.domain.policy.LimitSnapshot
import app.instavault.model.AppError
import app.instavault.model.Piasters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serializes offline holds so concurrent sends cannot overspend the local balance
 * or the exposure cap. Room repositories call [decide] inside the same critical section
 * as the database transaction.
 */
class OfflineAdmissionGate(
    initialAvailable: Piasters,
    private val cap: Piasters = CheckLimits.DEFAULT_OFFLINE_CAP,
    private val maxItems: Int = CheckLimits.DEFAULT_OFFLINE_MAX_ITEMS,
    private val pinOnly: Boolean = false,
) {
    private val mutex = Mutex()
    private var exposure: Long = 0L
    private var count: Int = 0
    private val ledgerAvailable: Long = initialAvailable.value

    suspend fun tryHold(amount: Piasters): AppError? = mutex.withLock {
        val error = CheckLimits.check(
            amount = amount,
            limits = LimitSnapshot(
                perTxMax = CheckLimits.DEFAULT_PER_TX,
                dailySpent = Piasters.ZERO,
                dailyMax = CheckLimits.DEFAULT_DAILY,
                offlineExposure = Piasters(exposure),
                offlineCap = cap,
                offlineCount = count,
                offlineMaxCount = maxItems,
                available = Piasters(ledgerAvailable - exposure),
                offline = true,
                pinOnlyOffline = pinOnly,
            ),
        )
        if (error == null) {
            exposure += amount.value
            count += 1
        }
        error
    }

    fun exposurePiasters(): Piasters = Piasters(exposure)

    fun heldCount(): Int = count
}
