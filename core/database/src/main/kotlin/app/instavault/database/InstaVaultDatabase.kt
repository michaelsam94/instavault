package app.instavault.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: String,
    val phone: String,
    val createdAt: Long,
)

@Entity(tableName = "accounts", indices = [Index("sortOrder")])
data class AccountEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val bankCode: String,
    val iban: String,
    val kind: String,
    val ledgerBalance: Long,
    val currency: String,
    val sortOrder: Int,
    val updatedAt: Long,
)

@Entity(tableName = "beneficiaries")
data class BeneficiaryEntity(
    @PrimaryKey val id: String,
    val type: String,
    val value: String,
    val displayName: String,
    val bankCode: String?,
    val verifiedAt: Long?,
    val isFavourite: Boolean,
)

@Entity(tableName = "billers")
data class BillerEntity(
    @PrimaryKey val id: String,
    val category: String,
    val name: String,
    val logoAsset: String,
    val supportsDeferred: Boolean,
)

@Entity(tableName = "drafts")
data class DraftEntity(
    @PrimaryKey val id: String,
    val recipientType: String,
    val recipientValue: String,
    val displayName: String,
    val amountPiasters: Long,
    val sourceAccountId: String,
    val purpose: String,
    val billerId: String?,
    val updatedAt: Long,
)

@Entity(
    tableName = "outbox",
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["clientSeq"], unique = true),
        Index("state"),
        Index("nextAttemptAt"),
    ],
)
data class OutboxEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val clientSeq: Long,
    val state: String,
    val payloadCanonical: ByteArray,
    val signature: ByteArray,
    val keyId: String,
    val authMethod: String,
    val holdAmount: Long,
    val attempts: Int,
    val lastError: String?,
    val nextAttemptAt: Long,
    val createdAt: Long,
    val expiresAt: Long,
    val destLabel: String,
)

@Entity(
    tableName = "outbox_attempts",
    indices = [Index("outboxId")],
)
data class OutboxAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val outboxId: String,
    val attemptAt: Long,
    val httpCode: Int?,
    val errorCode: String?,
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["accountId", "postedAt"]),
        Index(value = ["category", "postedAt"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val direction: String,
    val amount: Long,
    val fee: Long,
    val counterpartyName: String,
    val counterpartyMasked: String,
    val category: String,
    val status: String,
    val postedAt: Long,
    val outboxId: String?,
    val referenceNo: String,
)

@Entity(tableName = "sync_cursors")
data class SyncCursorEntity(
    @PrimaryKey val accountId: String,
    val cursor: String,
    val lastSyncedAt: Long,
)

@Entity(tableName = "bank_codes")
data class BankCodeEntity(
    @PrimaryKey val code: String,
    val nameEn: String,
    val nameAr: String,
    val swiftBic: String?,
    val logoAsset: String,
)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY sortOrder")
    fun observe(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun get(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<AccountEntity>)

    @Query("UPDATE accounts SET displayName = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, name: String, now: Long)

    @Query("UPDATE accounts SET ledgerBalance = :balance, updatedAt = :now WHERE id = :id")
    suspend fun setBalance(id: String, balance: Long, now: Long)

    @Query("SELECT COALESCE(SUM(ledgerBalance), 0) FROM accounts")
    fun observeLedger(): Flow<Long>
}

@Dao
interface BeneficiaryDao {
    @Query("SELECT * FROM beneficiaries ORDER BY isFavourite DESC, displayName")
    fun observe(): Flow<List<BeneficiaryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BeneficiaryEntity)

    @Query("SELECT * FROM beneficiaries WHERE type = :type AND value = :value AND verifiedAt IS NOT NULL LIMIT 1")
    suspend fun findVerified(type: String, value: String): BeneficiaryEntity?
}

@Dao
interface BillerDao {
    @Query("SELECT * FROM billers")
    fun observe(): Flow<List<BillerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<BillerEntity>)
}

@Dao
interface DraftDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DraftEntity)

    @Query("SELECT * FROM drafts WHERE id = :id")
    suspend fun get(id: String): DraftEntity?

    @Query("DELETE FROM drafts WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox ORDER BY clientSeq")
    fun observe(): Flow<List<OutboxEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: OutboxEntity)

    @Query("SELECT * FROM outbox WHERE id = :id")
    suspend fun get(id: String): OutboxEntity?

    @Query("UPDATE outbox SET state = :state, lastError = :error WHERE id = :id")
    suspend fun setState(id: String, state: String, error: String?)

    @Query("UPDATE outbox SET state = 'QUEUED', lastError = NULL WHERE state = 'SYNCING'")
    suspend fun revertSyncing()

    @Query(
        """
        SELECT * FROM outbox
        WHERE state IN ('QUEUED','RETRY_SCHEDULED') AND nextAttemptAt <= :now
        ORDER BY clientSeq
        """,
    )
    suspend fun due(now: Long): List<OutboxEntity>

    @Query(
        """
        SELECT COALESCE(SUM(holdAmount), 0) FROM outbox
        WHERE state IN ('QUEUED','SYNCING','RETRY_SCHEDULED','SIGNED','AWAITING_AUTH')
        """,
    )
    suspend fun exposure(): Long

    @Query(
        """
        SELECT COUNT(*) FROM outbox
        WHERE state IN ('QUEUED','SYNCING','RETRY_SCHEDULED','SIGNED','AWAITING_AUTH')
        """,
    )
    suspend fun queuedCount(): Int

    @Query(
        """
        SELECT COALESCE(SUM(holdAmount), 0) FROM outbox
        WHERE state IN ('QUEUED','SYNCING','RETRY_SCHEDULED','SIGNED','AWAITING_AUTH')
        """,
    )
    suspend fun holds(): Long

    @Insert
    suspend fun insertAttempt(attempt: OutboxAttemptEntity)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY postedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE accountId = :accountId ORDER BY postedAt DESC")
    fun observeForAccount(accountId: String): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: String): TransactionEntity?
}

@Dao
interface BankDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<BankCodeEntity>)

    @Query("SELECT * FROM bank_codes WHERE code = :code")
    suspend fun find(code: String): BankCodeEntity?

    @Query("SELECT COUNT(*) FROM bank_codes")
    suspend fun count(): Int
}

@Dao
interface MetaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCursor(item: SyncCursorEntity)

    @Query("SELECT cursor FROM sync_cursors WHERE accountId = :id")
    suspend fun version(id: String): String?
}

@Database(
    entities = [
        UserProfileEntity::class,
        AccountEntity::class,
        BeneficiaryEntity::class,
        BillerEntity::class,
        DraftEntity::class,
        OutboxEntity::class,
        OutboxAttemptEntity::class,
        TransactionEntity::class,
        SyncCursorEntity::class,
        BankCodeEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class InstaVaultDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun beneficiaries(): BeneficiaryDao
    abstract fun billers(): BillerDao
    abstract fun drafts(): DraftDao
    abstract fun outbox(): OutboxDao
    abstract fun transactions(): TransactionDao
    abstract fun banks(): BankDao
    abstract fun meta(): MetaDao
}
