package app.instavault.transfer.domain

import app.instavault.domain.json.CanonicalJson
import app.instavault.domain.json.CanonicalValue
import app.instavault.domain.outbox.OutboxState
import app.instavault.domain.policy.AuthFactor
import app.instavault.domain.policy.CheckLimits
import app.instavault.domain.policy.LimitSnapshot
import app.instavault.domain.policy.StepUpContext
import app.instavault.domain.policy.StepUpPolicy
import app.instavault.domain.policy.StepUpPurpose
import app.instavault.domain.port.AccountRepository
import app.instavault.domain.port.BeneficiaryRepository
import app.instavault.domain.port.Clock
import app.instavault.domain.port.DefaultDispatcher
import app.instavault.domain.port.NetworkMonitor
import app.instavault.domain.port.OutboxRecord
import app.instavault.domain.port.OutboxRepository
import app.instavault.domain.port.SequenceStore
import app.instavault.domain.port.SessionRepository
import app.instavault.domain.port.SettlementGateway
import app.instavault.domain.port.SignedTransfer
import app.instavault.domain.port.TransactionRecord
import app.instavault.domain.port.TransactionRepository
import app.instavault.domain.port.TransactionSigner
import app.instavault.model.AppError
import app.instavault.model.AuthMethod
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.RecipientKind
import app.instavault.domain.json.sha256Hex
import app.instavault.model.appError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.security.Signature
import java.util.Base64
import java.util.UUID
import javax.inject.Inject

class SubmitTransfer @Inject constructor(
    private val signer: TransactionSigner,
    private val sequence: SequenceStore,
    private val clock: Clock,
    private val network: NetworkMonitor,
    private val session: SessionRepository,
    private val beneficiaries: BeneficiaryRepository,
    private val outbox: OutboxRepository,
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val gateway: SettlementGateway,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    suspend fun requiredFactor(amount: Piasters, kind: RecipientKind, value: String): AuthFactor {
        val known = beneficiaries.findVerified(kind, value) != null
        val online = network.isOnline()
        val snap = session.current()
        return StepUpPolicy.evaluate(
            StepUpContext(
                purpose = StepUpPurpose.TRANSFER,
                amount = amount,
                knownBeneficiary = known,
                online = online,
                strongBiometricEnrolled = snap.strongBiometric,
            ),
        ).factor
    }

    suspend fun submit(
        amount: Piasters,
        sourceAccountId: String,
        kind: RecipientKind,
        destValue: String,
        destLabel: String,
        authMethod: AuthMethod,
        biometricSignature: Signature?,
    ): Outcome<String> {
        val online = network.isOnline()
        val known = beneficiaries.findVerified(kind, destValue)
        if (!online && known == null) return appError(AppError.Validation.Recipient("OFFLINE_UNKNOWN"))
        val snap = session.current()
        val available = outbox.available(sourceAccountId)
        val error = CheckLimits.check(
            amount,
            LimitSnapshot(
                perTxMax = CheckLimits.DEFAULT_PER_TX,
                dailySpent = Piasters.ZERO,
                dailyMax = CheckLimits.DEFAULT_DAILY,
                offlineExposure = outbox.exposure(),
                offlineCap = CheckLimits.DEFAULT_OFFLINE_CAP,
                offlineCount = outbox.queuedCount(),
                offlineMaxCount = CheckLimits.DEFAULT_OFFLINE_MAX_ITEMS,
                available = available,
                offline = !online,
                pinOnlyOffline = !online && !snap.strongBiometric,
            ),
        )
        if (error != null) return appError(error)
        val seq = sequence.next()
        val idempotency = uuidV7(clock.nowMillis())
        val canonical = withContext(defaultDispatcher) {
            CanonicalJson.encode(
                CanonicalValue.Obj(
                    mapOf(
                        "amount" to CanonicalValue.IntNum(amount.value),
                        "authMethod" to CanonicalValue.Text(authMethod.name),
                        "clientSeq" to CanonicalValue.IntNum(seq),
                        "createdAtMs" to CanonicalValue.IntNum(clock.nowMillis()),
                        "currency" to CanonicalValue.Text("EGP"),
                        "destType" to CanonicalValue.Text(kind.name),
                        "destValue" to CanonicalValue.Text(destValue),
                        "deviceId" to CanonicalValue.Text(snap.phone ?: "device"),
                        "elapsedRealtimeMs" to CanonicalValue.IntNum(clock.elapsedRealtime()),
                        "idempotencyKey" to CanonicalValue.Text(idempotency),
                        "nonce" to CanonicalValue.Text(Base64.getEncoder().encodeToString(ByteArray(NONCE_BYTES).also { java.security.SecureRandom().nextBytes(it) })),
                        "purpose" to CanonicalValue.Text("P2P"),
                        "sourceAccountId" to CanonicalValue.Text(sourceAccountId),
                        "v" to CanonicalValue.IntNum(1),
                    ),
                ),
            )
        }
        val signed = if (authMethod == AuthMethod.BIO) {
            val signature = biometricSignature ?: return appError(AppError.Auth.BiometricUnavailable)
            signer.signWith(signature, canonical)
        } else {
            signer.signWithPinKey(canonical)
        }
        if (signed is Outcome.Err) return signed
        val bytes = (signed as Outcome.Ok).value
        if (!online) {
            val queued = outbox.enqueue(
                OutboxRecord(
                    id = idempotency,
                    idempotencyKey = idempotency,
                    clientSeq = seq,
                    state = OutboxState.QUEUED,
                    canonical = canonical,
                    signature = bytes.der,
                    keyId = bytes.keyId,
                    authMethod = authMethod,
                    holdAmount = amount,
                    attempts = 0,
                    lastError = null,
                    nextAttemptAt = clock.nowMillis(),
                    createdAt = clock.nowMillis(),
                    expiresAt = clock.nowMillis() + TTL_MS,
                    destLabel = destLabel,
                ),
            )
            return queued.map { it.id }
        }
        val result = gateway.submit(
            listOf(
                SignedTransfer(
                    idempotencyKey = idempotency,
                    canonical = canonical,
                    signatureBase64 = Base64.getEncoder().encodeToString(bytes.der),
                    keyId = bytes.keyId,
                    payloadHash = sha256Hex(canonical),
                ),
            ),
        )
        if (result is Outcome.Err) return result
        val item = (result as Outcome.Ok).value.first()
        if (item.status != "SETTLED") return appError(AppError.Server(item.errorCode ?: "REJECTED"))
        item.ledgerBalance?.let { accounts.applyLedger(sourceAccountId, it) }
        transactions.insert(
            TransactionRecord(
                id = idempotency,
                accountId = sourceAccountId,
                direction = "OUT",
                amount = amount,
                fee = Piasters.ZERO,
                counterpartyName = destLabel,
                counterpartyMasked = destValue.takeLast(4),
                category = "Transfer",
                status = "SETTLED",
                postedAt = clock.nowMillis(),
                outboxId = null,
                referenceNo = item.reference ?: idempotency.take(8),
            ),
        )
        return Outcome.Ok(idempotency)
    }

    private fun uuidV7(nowMs: Long): String {
        val bytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(bytes)
        bytes[0] = ((nowMs shr 40) and 0xFF).toByte()
        bytes[1] = ((nowMs shr 32) and 0xFF).toByte()
        bytes[2] = ((nowMs shr 24) and 0xFF).toByte()
        bytes[3] = ((nowMs shr 16) and 0xFF).toByte()
        bytes[4] = ((nowMs shr 8) and 0xFF).toByte()
        bytes[5] = (nowMs and 0xFF).toByte()
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        return UUID.nameUUIDFromBytes(bytes).toString()
    }

    private companion object {
        const val NONCE_BYTES = 16
        const val TTL_MS = 72L * 60L * 60L * 1000L
    }
}
