package app.instavault.database

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.room.withTransaction
import app.instavault.domain.policy.CheckLimits
import app.instavault.domain.policy.LimitSnapshot
import app.instavault.domain.port.AccountRepository
import app.instavault.domain.port.BalanceSummary
import app.instavault.domain.port.BankRecord
import app.instavault.domain.port.BankRepository
import app.instavault.domain.port.BeneficiaryRecord
import app.instavault.domain.port.BeneficiaryRepository
import app.instavault.domain.port.BillerRecord
import app.instavault.domain.port.BillerRepository
import app.instavault.domain.port.DraftRecord
import app.instavault.domain.port.DraftRepository
import app.instavault.domain.port.IoDispatcher
import app.instavault.domain.port.OutboxRecord
import app.instavault.domain.port.OutboxRepository
import app.instavault.domain.port.TransactionRecord
import app.instavault.domain.port.TransactionRepository
import app.instavault.domain.outbox.OutboxEvent
import app.instavault.domain.outbox.OutboxState
import app.instavault.domain.outbox.OutboxStateMachine
import app.instavault.model.AccountId
import app.instavault.model.AccountKind
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.RecipientKind
import app.instavault.model.TransferPurpose
import app.instavault.model.appError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomAccountRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
) : AccountRepository {
    override fun observeAccounts(): Flow<List<app.instavault.domain.port.AccountRecord>> = flow {
        val db = factory.get()
        emitAll(db.accounts().observe().map { rows -> rows.map { it.toRecord() } })
    }

    override fun observeBalance(): Flow<BalanceSummary> = flow {
        val db = factory.get()
        db.accounts().observe().collect { rows ->
            val ledger = rows.sumOf { it.ledgerBalance }
            emit(BalanceSummary(Piasters(ledger), Piasters(db.outbox().exposure())))
        }
    }

    override suspend fun rename(id: AccountId, name: String) = withContext(io) {
        factory.get().accounts().rename(id.value, name, System.currentTimeMillis())
    }

    override suspend fun reorder(ids: List<String>) = withContext(io) {
        val db = factory.get()
        db.withTransaction {
            ids.forEachIndexed { index, id ->
                val row = db.accounts().get(id) ?: return@forEachIndexed
                db.accounts().upsert(listOf(row.copy(sortOrder = index)))
            }
        }
    }

    override suspend fun provision(accounts: List<app.instavault.domain.port.AccountRecord>) = withContext(io) {
        factory.get().accounts().upsert(accounts.map { it.toEntity() })
    }

    override suspend fun applyLedger(accountId: String, balance: Piasters) = withContext(io) {
        factory.get().accounts().setBalance(accountId, balance.value, System.currentTimeMillis())
    }
}

@Singleton
class RoomBeneficiaryRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
) : BeneficiaryRepository {
    override fun observe(): Flow<List<BeneficiaryRecord>> = flow {
        emitAll(factory.get().beneficiaries().observe().map { rows -> rows.map { it.toRecord() } })
    }

    override suspend fun upsert(record: BeneficiaryRecord) = withContext(io) {
        factory.get().beneficiaries().upsert(record.toEntity())
    }

    override suspend fun findVerified(kind: RecipientKind, value: String): BeneficiaryRecord? = withContext(io) {
        factory.get().beneficiaries().findVerified(kind.name, value)?.toRecord()
    }
}

@Singleton
class RoomBillerRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
) : BillerRepository {
    override fun observe(): Flow<List<BillerRecord>> = flow {
        emitAll(factory.get().billers().observe().map { rows -> rows.map { it.toRecord() } })
    }

    override suspend fun seed(billers: List<BillerRecord>) = withContext(io) {
        factory.get().billers().upsert(billers.map { it.toEntity() })
    }
}

@Singleton
class RoomDraftRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DraftRepository {
    override suspend fun save(draft: DraftRecord) = withContext(io) {
        factory.get().drafts().upsert(draft.toEntity())
    }

    override suspend fun get(id: String): DraftRecord? = withContext(io) {
        factory.get().drafts().get(id)?.toRecord()
    }

    override suspend fun delete(id: String) = withContext(io) {
        factory.get().drafts().delete(id)
    }
}

@Singleton
class RoomOutboxRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationContext private val context: Context,
) : OutboxRepository {
    private val mutex = Mutex()

    override fun observe(): Flow<List<OutboxRecord>> = flow {
        emitAll(factory.get().outbox().observe().map { rows -> rows.map { it.toRecord() } })
    }

    override suspend fun enqueue(record: OutboxRecord): Outcome<OutboxRecord> = mutex.withLock {
        withContext(io) {
            val db = factory.get()
            db.withTransaction {
                val account = db.accounts().get(recordCanonicalSource(record))
                val ledger = account?.ledgerBalance ?: 0L
                val exposure = db.outbox().exposure()
                val count = db.outbox().queuedCount()
                val error = CheckLimits.check(
                    amount = record.holdAmount,
                    limits = LimitSnapshot(
                        perTxMax = CheckLimits.DEFAULT_PER_TX,
                        dailySpent = Piasters.ZERO,
                        dailyMax = CheckLimits.DEFAULT_DAILY,
                        offlineExposure = Piasters(exposure),
                        offlineCap = CheckLimits.DEFAULT_OFFLINE_CAP,
                        offlineCount = count,
                        offlineMaxCount = CheckLimits.DEFAULT_OFFLINE_MAX_ITEMS,
                        available = Piasters((ledger - exposure).coerceAtLeast(0L)),
                        offline = true,
                        pinOnlyOffline = record.authMethod.name == "PIN",
                    ),
                )
                if (error != null) {
                    appError(error)
                } else {
                    db.outbox().insert(record.toEntity())
                    Outcome.Ok(record)
                }
            }
        }
    }

    override suspend fun transition(id: String, state: OutboxState, error: String?) = withContext(io) {
        val db = factory.get()
        val row = db.outbox().get(id) ?: return@withContext
        val current = OutboxState.valueOf(row.state)
        if (current == state) return@withContext
        val event = eventFor(current, state) ?: return@withContext
        val debug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val next = OutboxStateMachine.transition(current, event, debug) { Log.w(TAG, it) }
        db.outbox().setState(id, next.name, error)
    }

    override suspend fun releaseHold(id: String) {
        transition(id, OutboxState.CANCELLED, null)
    }

    override suspend fun due(now: Long): List<OutboxRecord> = withContext(io) {
        factory.get().outbox().due(now).map { it.toRecord() }
    }

    override suspend fun revertSyncingToQueued() = withContext(io) {
        factory.get().outbox().revertSyncing()
    }

    override suspend fun exposure(): Piasters = withContext(io) {
        Piasters(factory.get().outbox().exposure())
    }

    override suspend fun queuedCount(): Int = withContext(io) {
        factory.get().outbox().queuedCount()
    }

    override suspend fun available(accountId: String): Piasters = withContext(io) {
        val db = factory.get()
        val ledger = db.accounts().get(accountId)?.ledgerBalance ?: 0L
        Piasters((ledger - db.outbox().holds()).coerceAtLeast(0L))
    }

    private fun eventFor(current: OutboxState, target: OutboxState): OutboxEvent? = when (target) {
        OutboxState.AWAITING_AUTH -> OutboxEvent.BEGIN_AUTH
        OutboxState.SIGNED -> OutboxEvent.SIGNED
        OutboxState.QUEUED -> when (current) {
            OutboxState.SYNCING -> OutboxEvent.INTERRUPT_SYNC
            OutboxState.RETRY_SCHEDULED -> OutboxEvent.READY_TO_RETRY
            else -> OutboxEvent.QUEUE
        }
        OutboxState.SYNCING -> OutboxEvent.START_SYNC
        OutboxState.SETTLED -> OutboxEvent.SETTLE
        OutboxState.REJECTED -> OutboxEvent.REJECT
        OutboxState.RETRY_SCHEDULED -> OutboxEvent.SCHEDULE_RETRY
        OutboxState.CANCELLED -> OutboxEvent.CANCEL
        OutboxState.EXPIRED -> OutboxEvent.EXPIRE
        else -> null
    }

    private companion object {
        const val TAG = "Outbox"
    }
}

@Singleton
class RoomTransactionRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
) : TransactionRepository {
    override fun observeRecent(limit: Int): Flow<List<TransactionRecord>> = flow {
        emitAll(factory.get().transactions().observeRecent(limit).map { rows -> rows.map { it.toRecord() } })
    }

    override fun observeForAccount(accountId: String): Flow<List<TransactionRecord>> = flow {
        emitAll(factory.get().transactions().observeForAccount(accountId).map { rows -> rows.map { it.toRecord() } })
    }

    override suspend fun insert(record: TransactionRecord) = withContext(io) {
        factory.get().transactions().insert(record.toEntity())
    }

    override suspend fun get(id: String): TransactionRecord? = withContext(io) {
        factory.get().transactions().get(id)?.toRecord()
    }
}

@Singleton
class RoomBankRepository @Inject constructor(
    private val factory: VaultDatabaseFactory,
    @IoDispatcher private val io: CoroutineDispatcher,
) : BankRepository {
    override suspend fun seedIfEmpty(banks: List<BankRecord>, version: Int) = withContext(io) {
        val db = factory.get()
        if (db.banks().count() == 0) {
            db.banks().upsert(banks.map { it.toEntity() })
            db.meta().upsertCursor(SyncCursorEntity("bank_codes", version.toString(), System.currentTimeMillis()))
        }
    }

    override suspend fun find(code: String): BankRecord? = withContext(io) {
        factory.get().banks().find(code)?.toRecord()
    }

    override suspend fun version(): Int = withContext(io) {
        factory.get().meta().version("bank_codes")?.toIntOrNull() ?: 0
    }
}

private fun recordCanonicalSource(record: OutboxRecord): String {
    val text = record.canonical.toString(Charsets.UTF_8)
    val marker = "\"sourceAccountId\":\""
    val start = text.indexOf(marker)
    if (start < 0) return ""
    val from = start + marker.length
    val end = text.indexOf('"', from)
    return if (end < 0) "" else text.substring(from, end)
}

private fun AccountEntity.toRecord() = app.instavault.domain.port.AccountRecord(
    id, displayName, bankCode, iban, AccountKind.valueOf(kind), Piasters(ledgerBalance), sortOrder,
)

private fun app.instavault.domain.port.AccountRecord.toEntity() = AccountEntity(
    id, displayName, bankCode, iban, kind.name, ledgerBalance.value, "EGP", sortOrder, System.currentTimeMillis(),
)

private fun BeneficiaryEntity.toRecord() = BeneficiaryRecord(
    id, RecipientKind.valueOf(type), value, displayName, bankCode, verifiedAt, isFavourite,
)

private fun BeneficiaryRecord.toEntity() = BeneficiaryEntity(
    id, kind.name, value, displayName, bankCode, verifiedAt, favourite,
)

private fun BillerEntity.toRecord() = BillerRecord(id, category, name, logoAsset, supportsDeferred)

private fun BillerRecord.toEntity() = BillerEntity(id, category, name, logoAsset, supportsDeferred)

private fun DraftEntity.toRecord() = DraftRecord(
    id,
    RecipientKind.valueOf(recipientType),
    recipientValue,
    displayName,
    Piasters(amountPiasters),
    sourceAccountId,
    TransferPurpose.valueOf(purpose),
    billerId,
)

private fun DraftRecord.toEntity() = DraftEntity(
    id, kind.name, value, displayName, amount.value, sourceAccountId, purpose.name, billerId, System.currentTimeMillis(),
)

private fun OutboxEntity.toRecord() = OutboxRecord(
    id, idempotencyKey, clientSeq, OutboxState.valueOf(state), payloadCanonical, signature, keyId,
    app.instavault.model.AuthMethod.valueOf(authMethod), Piasters(holdAmount), attempts, lastError,
    nextAttemptAt, createdAt, expiresAt, destLabel,
)

private fun OutboxRecord.toEntity() = OutboxEntity(
    id, idempotencyKey, clientSeq, state.name, canonical, signature, keyId, authMethod.name,
    holdAmount.value, attempts, lastError, nextAttemptAt, createdAt, expiresAt, destLabel,
)

private fun TransactionEntity.toRecord() = TransactionRecord(
    id, accountId, direction, Piasters(amount), Piasters(fee), counterpartyName, counterpartyMasked,
    category, status, postedAt, outboxId, referenceNo,
)

private fun TransactionRecord.toEntity() = TransactionEntity(
    id, accountId, direction, amount.value, fee.value, counterpartyName, counterpartyMasked,
    category, status, postedAt, outboxId, referenceNo,
)

private fun BankCodeEntity.toRecord() = BankRecord(code, nameEn, nameAr, swiftBic)

private fun BankRecord.toEntity() = BankCodeEntity(code, nameEn, nameAr, swiftBic, "ic_bank_generic")
