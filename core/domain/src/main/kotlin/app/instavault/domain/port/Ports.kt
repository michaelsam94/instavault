package app.instavault.domain.port

import app.instavault.model.AccountId
import app.instavault.model.AccountKind
import app.instavault.model.AppError
import app.instavault.model.AuthMethod
import app.instavault.model.DigitStyle
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.RecipientKind
import app.instavault.model.TransferPurpose
import app.instavault.domain.outbox.OutboxState
import app.instavault.domain.policy.AuthFactor
import kotlinx.coroutines.flow.Flow
import java.security.Signature

data class AccountRecord(
    val id: String,
    val displayName: String,
    val bankCode: String,
    val iban: String,
    val kind: AccountKind,
    val ledgerBalance: Piasters,
    val sortOrder: Int,
)

data class BalanceSummary(
    val ledger: Piasters,
    val pending: Piasters,
) {
    val available: Piasters get() = Piasters((ledger.value - pending.value).coerceAtLeast(0L))
}

data class BeneficiaryRecord(
    val id: String,
    val kind: RecipientKind,
    val value: String,
    val displayName: String,
    val bankCode: String?,
    val verifiedAt: Long?,
    val favourite: Boolean,
)

data class BillerRecord(
    val id: String,
    val category: String,
    val name: String,
    val logoAsset: String,
    val supportsDeferred: Boolean,
)

data class DraftRecord(
    val id: String,
    val kind: RecipientKind,
    val value: String,
    val displayName: String,
    val amount: Piasters,
    val sourceAccountId: String,
    val purpose: TransferPurpose,
    val billerId: String?,
)

data class OutboxRecord(
    val id: String,
    val idempotencyKey: String,
    val clientSeq: Long,
    val state: OutboxState,
    val canonical: ByteArray,
    val signature: ByteArray,
    val keyId: String,
    val authMethod: AuthMethod,
    val holdAmount: Piasters,
    val attempts: Int,
    val lastError: String?,
    val nextAttemptAt: Long,
    val createdAt: Long,
    val expiresAt: Long,
    val destLabel: String,
)

data class TransactionRecord(
    val id: String,
    val accountId: String,
    val direction: String,
    val amount: Piasters,
    val fee: Piasters,
    val counterpartyName: String,
    val counterpartyMasked: String,
    val category: String,
    val status: String,
    val postedAt: Long,
    val outboxId: String?,
    val referenceNo: String,
)

data class BankRecord(
    val code: String,
    val nameEn: String,
    val nameAr: String,
    val swiftBic: String?,
)

data class SessionSnapshot(
    val onboarded: Boolean,
    val locked: Boolean,
    val phone: String?,
    val localOnly: Boolean,
    val balanceMasked: Boolean,
    val digitStyle: DigitStyle,
    val dynamicColor: Boolean,
    val scramblePin: Boolean,
    val strongBiometric: Boolean,
    val syncPaused: Boolean,
    val forceOffline: Boolean,
)

interface Clock {
    fun nowMillis(): Long
    fun elapsedRealtime(): Long
}

interface NetworkMonitor {
    val online: Flow<Boolean>
    suspend fun isOnline(): Boolean
}

interface SessionRepository {
    fun observe(): Flow<SessionSnapshot>
    suspend fun current(): SessionSnapshot
    suspend fun setLocked(locked: Boolean)
    suspend fun setOnboarded(phone: String, localOnly: Boolean)
    suspend fun setBalanceMasked(masked: Boolean)
    suspend fun setDigitStyle(style: DigitStyle)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setScramblePin(enabled: Boolean)
    suspend fun setStrongBiometric(enabled: Boolean)
    suspend fun setSyncPaused(paused: Boolean)
    suspend fun setForceOffline(force: Boolean)
    suspend fun setInjectedFailure(code: String?)
    suspend fun injectedFailure(): String?
    suspend fun wipe()
}

interface AccountRepository {
    fun observeAccounts(): Flow<List<AccountRecord>>
    fun observeBalance(): Flow<BalanceSummary>
    suspend fun rename(id: AccountId, name: String)
    suspend fun reorder(ids: List<String>)
    suspend fun provision(accounts: List<AccountRecord>)
    suspend fun applyLedger(accountId: String, balance: Piasters)
}

interface BeneficiaryRepository {
    fun observe(): Flow<List<BeneficiaryRecord>>
    suspend fun upsert(record: BeneficiaryRecord)
    suspend fun findVerified(kind: RecipientKind, value: String): BeneficiaryRecord?
}

interface BillerRepository {
    fun observe(): Flow<List<BillerRecord>>
    suspend fun seed(billers: List<BillerRecord>)
}

interface DraftRepository {
    suspend fun save(draft: DraftRecord)
    suspend fun get(id: String): DraftRecord?
    suspend fun delete(id: String)
}

interface OutboxSync {
    suspend fun run(): Outcome<String>
}

interface OutboxRepository {
    fun observe(): Flow<List<OutboxRecord>>
    suspend fun enqueue(record: OutboxRecord): Outcome<OutboxRecord>
    suspend fun transition(id: String, state: OutboxState, error: String? = null)
    suspend fun releaseHold(id: String)
    suspend fun due(now: Long): List<OutboxRecord>
    suspend fun revertSyncingToQueued()
    suspend fun exposure(): Piasters
    suspend fun queuedCount(): Int
    suspend fun available(accountId: String): Piasters
}

interface TransactionRepository {
    fun observeRecent(limit: Int): Flow<List<TransactionRecord>>
    fun observeForAccount(accountId: String): Flow<List<TransactionRecord>>
    suspend fun insert(record: TransactionRecord)
    suspend fun get(id: String): TransactionRecord?
}

interface BankRepository {
    suspend fun seedIfEmpty(banks: List<BankRecord>, version: Int)
    suspend fun find(code: String): BankRecord?
    suspend fun version(): Int
}

interface OtpGateway {
    suspend fun request(phone: String): Outcome<String?>
    suspend fun verify(phone: String, code: String): Outcome<Unit>
}

interface SettlementGateway {
    suspend fun registerDevice(deviceId: String, bioPublic: String, pinPublic: String): Outcome<Unit>
    suspend fun submit(items: List<SignedTransfer>): Outcome<List<SettlementItemResult>>
    suspend fun accounts(): Outcome<List<AccountRecord>>
    suspend fun deleteUser(): Outcome<Unit>
}

data class SignedTransfer(
    val idempotencyKey: String,
    val canonical: ByteArray,
    val signatureBase64: String,
    val keyId: String,
    val payloadHash: String,
)

data class SettlementItemResult(
    val idempotencyKey: String,
    val status: String,
    val errorCode: String?,
    val ledgerBalance: Piasters?,
    val reference: String?,
)

interface TransactionSigner {
    suspend fun signWithPinKey(canonical: ByteArray): Outcome<SignedBytes>
    suspend fun signWith(signature: Signature, canonical: ByteArray): Outcome<SignedBytes>
    suspend fun prepareBiometricSignature(): Outcome<Signature>
    suspend fun ensureKeys(attestationChallenge: ByteArray): Outcome<DeviceKeys>
    fun fingerprint(signature: ByteArray): String
}

data class SignedBytes(val der: ByteArray, val keyId: String, val method: AuthMethod)

data class DeviceKeys(val bioPublic: String, val pinPublic: String, val bioInvalidated: Boolean)

interface PinVault {
    suspend fun create(pin: String): Outcome<Unit>
    suspend fun verify(pin: String): Outcome<Unit>
    suspend fun change(current: String, next: String): Outcome<Unit>
}

interface SequenceStore {
    suspend fun next(): Long
}

interface SqlCipherKey {
    suspend fun passphrase(): ByteArray
}

interface ReceiptRenderer {
    suspend fun render(transaction: TransactionRecord, pending: Boolean): Outcome<ByteArray>
}

data class StepUpRequest(
    val factor: AuthFactor,
    val reason: AppError? = null,
)
