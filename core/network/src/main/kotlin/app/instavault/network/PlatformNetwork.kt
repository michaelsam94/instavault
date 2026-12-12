package app.instavault.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import app.instavault.domain.iban.IbanValidator
import app.instavault.domain.json.CanonicalJson
import app.instavault.domain.json.CanonicalValue
import app.instavault.domain.port.AccountRecord
import app.instavault.domain.port.Clock
import app.instavault.domain.port.NetworkMonitor
import app.instavault.domain.port.OtpGateway
import app.instavault.domain.port.SessionRepository
import app.instavault.domain.port.SettlementGateway
import app.instavault.domain.port.SettlementItemResult
import app.instavault.domain.port.SignedTransfer
import app.instavault.model.AccountKind
import app.instavault.model.AppError
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.appError
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import app.instavault.domain.json.sha256Hex
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidClock @Inject constructor() : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtime(): Long = android.os.SystemClock.elapsedRealtime()
}

@Singleton
class ConnectivityNetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
    private val session: SessionRepository,
) : NetworkMonitor {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val connectivity: Flow<Boolean> = callbackFlow {
        fun current(): Boolean {
            val network = manager.activeNetwork ?: return false
            val caps = manager.getNetworkCapabilities(network) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        trySend(current())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(current()) }
            override fun onLost(network: Network) { trySend(current()) }
        }
        manager.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }
    override val online: Flow<Boolean> = combine(connectivity, session.observe()) { connected, snap ->
        connected && !snap.forceOffline
    }.distinctUntilChanged()

    override suspend fun isOnline(): Boolean {
        val snap = session.current()
        if (snap.forceOffline) return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

@Singleton
class FakeSettlementEngine @Inject constructor(
    private val session: SessionRepository,
) : SettlementGateway {
    private val balances = ConcurrentHashMap<String, Long>()
    private val seen = ConcurrentHashMap<String, String>()

    override suspend fun registerDevice(deviceId: String, bioPublic: String, pinPublic: String): Outcome<Unit> =
        Outcome.Ok(Unit)

    override suspend fun accounts(): Outcome<List<AccountRecord>> = Outcome.Ok(seedAccounts())

    override suspend fun deleteUser(): Outcome<Unit> {
        balances.clear()
        seen.clear()
        return Outcome.Ok(Unit)
    }

    override suspend fun submit(items: List<SignedTransfer>): Outcome<List<SettlementItemResult>> {
        val injected = session.injectedFailure()
        if (injected == "TIMEOUT") return appError(AppError.Network.Timeout)
        if (injected == "HTTP_500") return appError(AppError.Server("HTTP_500"))
        val results = items.map { item -> settleOne(item, injected) }
        return Outcome.Ok(results)
    }

    private fun settleOne(item: SignedTransfer, injected: String?): SettlementItemResult {
        val hash = item.payloadHash.ifBlank { sha256Hex(item.canonical) }
        val previous = seen.putIfAbsent(item.idempotencyKey, hash)
        if (previous != null) {
            return if (previous == hash) {
                SettlementItemResult(item.idempotencyKey, "SETTLED", null, null, "dup")
            } else {
                SettlementItemResult(item.idempotencyKey, "REJECTED", "DUPLICATE", null, null)
            }
        }
        if (injected == "SIGNATURE_INVALID") {
            return SettlementItemResult(item.idempotencyKey, "REJECTED", "SIGNATURE_INVALID", null, null)
        }
        val amount = readLong(item.canonical, "amount")
        val account = readString(item.canonical, "sourceAccountId")
        val balance = balances.getOrPut(account) { defaultBalance(account) }
        if (injected == "INSUFFICIENT_FUNDS" || balance < amount) {
            seen.remove(item.idempotencyKey)
            return SettlementItemResult(item.idempotencyKey, "REJECTED", "INSUFFICIENT_FUNDS", Piasters(balance), null)
        }
        if (injected == "LIMIT_EXCEEDED") {
            return SettlementItemResult(item.idempotencyKey, "REJECTED", "LIMIT_EXCEEDED", Piasters(balance), null)
        }
        val next = balance - amount
        balances[account] = next
        return SettlementItemResult(item.idempotencyKey, "SETTLED", null, Piasters(next), item.idempotencyKey.take(8))
    }

    fun seedAccounts(): List<AccountRecord> = listOf(
        account("acc_salary", "Salary", "0002", 25_000_00, AccountKind.CURRENT, 0),
        account("acc_savings", "Savings", "0004", 80_000_00, AccountKind.SAVINGS, 1),
        account("acc_everyday", "Everyday", "0010", 4_500_00, AccountKind.CURRENT, 2),
        account("acc_wallet", "Mobile Wallet", "0006", 1_200_00, AccountKind.WALLET, 3),
    ).onEach { balances.putIfAbsent(it.id, it.ledgerBalance.value) }

    private fun account(
        id: String,
        name: String,
        bank: String,
        piasters: Long,
        kind: AccountKind,
        order: Int,
    ): AccountRecord {
        val branchAndAccount = "0005" + order.toString().padStart(17, '0')
        val iban = IbanValidator.withCheckDigits(bank, branchAndAccount)
        return AccountRecord(id, name, bank, iban, kind, Piasters(piasters), order)
    }

    private fun readLong(canonical: ByteArray, key: String): Long {
        val text = canonical.toString(Charsets.UTF_8)
        val marker = "\"$key\":"
        val start = text.indexOf(marker)
        if (start < 0) return 0
        val from = start + marker.length
        val end = text.indexOfAny(charArrayOf(',', '}'), from)
        return text.substring(from, end).toLongOrNull() ?: 0
    }

    private fun readString(canonical: ByteArray, key: String): String {
        val text = canonical.toString(Charsets.UTF_8)
        val marker = "\"$key\":\""
        val start = text.indexOf(marker)
        if (start < 0) return ""
        val from = start + marker.length
        return text.substring(from, text.indexOf('"', from))
    }

    private fun defaultBalance(account: String): Long = when (account) {
        "acc_salary" -> 25_000_00
        "acc_savings" -> 80_000_00
        "acc_everyday" -> 4_500_00
        "acc_wallet" -> 1_200_00
        else -> 0
    }
}

@Singleton
class MockOtpGateway @Inject constructor() : OtpGateway {
    private val codes = ConcurrentHashMap<String, String>()

    override suspend fun request(phone: String): Outcome<String?> {
        val code = (100_000..999_999).random().toString()
        codes[phone] = code
        return Outcome.Ok(code)
    }

    override suspend fun verify(phone: String, code: String): Outcome<Unit> =
        if (codes[phone] == code) Outcome.Ok(Unit) else appError(AppError.Validation.Recipient("OTP"))
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkBindings {
    @Binds abstract fun clock(impl: AndroidClock): Clock
    @Binds abstract fun monitor(impl: ConnectivityNetworkMonitor): NetworkMonitor
}
