package app.instavault.outbox.domain

import app.instavault.domain.json.sha256Hex
import app.instavault.domain.outbox.OutboxState
import app.instavault.domain.port.AccountRepository
import app.instavault.domain.port.Clock
import app.instavault.domain.port.OutboxRepository
import app.instavault.domain.port.OutboxSync
import app.instavault.domain.port.SettlementGateway
import app.instavault.domain.port.SignedTransfer
import app.instavault.domain.port.TransactionRecord
import app.instavault.domain.port.TransactionRepository
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import java.util.Base64
import javax.inject.Inject

class SyncOutbox @Inject constructor(
    private val outbox: OutboxRepository,
    private val gateway: SettlementGateway,
    private val accounts: AccountRepository,
    private val transactions: TransactionRepository,
    private val clock: Clock,
) : OutboxSync {
    override suspend fun run(): Outcome<String> = invoke()

    suspend operator fun invoke(): Outcome<String> {
        val due = outbox.due(clock.nowMillis())
        if (due.isEmpty()) return Outcome.Ok("Nothing to send")
        due.forEach { outbox.transition(it.id, OutboxState.SYNCING) }
        val result = gateway.submit(
            due.map {
                SignedTransfer(
                    idempotencyKey = it.idempotencyKey,
                    canonical = it.canonical,
                    signatureBase64 = Base64.getEncoder().encodeToString(it.signature),
                    keyId = it.keyId,
                    payloadHash = sha256Hex(it.canonical),
                )
            },
        )
        if (result is Outcome.Err) {
            due.forEach { outbox.transition(it.id, OutboxState.QUEUED) }
            return result
        }
        var settled = 0
        var rejected = 0
        (result as Outcome.Ok).value.forEach { item ->
            val row = due.first { it.idempotencyKey == item.idempotencyKey }
            if (item.status == "SETTLED") {
                outbox.transition(row.id, OutboxState.SETTLED)
                item.ledgerBalance?.let { accounts.applyLedger(sourceOf(row.canonical), it) }
                transactions.insert(
                    TransactionRecord(
                        id = row.id,
                        accountId = sourceOf(row.canonical),
                        direction = "OUT",
                        amount = row.holdAmount,
                        fee = Piasters.ZERO,
                        counterpartyName = row.destLabel,
                        counterpartyMasked = row.destLabel.takeLast(4),
                        category = "Transfer",
                        status = "SETTLED",
                        postedAt = clock.nowMillis(),
                        outboxId = row.id,
                        referenceNo = item.reference ?: row.id.take(8),
                    ),
                )
                settled += 1
            } else {
                outbox.transition(row.id, OutboxState.REJECTED, item.errorCode)
                rejected += 1
            }
        }
        return Outcome.Ok("$settled transfers sent · $rejected needs attention")
    }

    private fun sourceOf(canonical: ByteArray): String {
        val text = canonical.toString(Charsets.UTF_8)
        val marker = "\"sourceAccountId\":\""
        val start = text.indexOf(marker)
        if (start < 0) return ""
        val from = start + marker.length
        return text.substring(from, text.indexOf('"', from))
    }
}
