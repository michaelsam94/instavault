package app.instavault.domain.outbox

enum class OutboxState {
    DRAFT,
    AWAITING_AUTH,
    SIGNED,
    QUEUED,
    SYNCING,
    SETTLED,
    REJECTED,
    RETRY_SCHEDULED,
    CANCELLED,
    EXPIRED,
}

enum class OutboxEvent {
    BEGIN_AUTH,
    SIGNED,
    QUEUE,
    START_SYNC,
    SETTLE,
    REJECT,
    SCHEDULE_RETRY,
    READY_TO_RETRY,
    CANCEL,
    EXPIRE,
    INTERRUPT_SYNC,
}

object OutboxStateMachine {
    private val legal: Map<Pair<OutboxState, OutboxEvent>, OutboxState> = mapOf(
        (OutboxState.DRAFT to OutboxEvent.BEGIN_AUTH) to OutboxState.AWAITING_AUTH,
        (OutboxState.AWAITING_AUTH to OutboxEvent.SIGNED) to OutboxState.SIGNED,
        (OutboxState.SIGNED to OutboxEvent.QUEUE) to OutboxState.QUEUED,
        (OutboxState.QUEUED to OutboxEvent.START_SYNC) to OutboxState.SYNCING,
        (OutboxState.QUEUED to OutboxEvent.CANCEL) to OutboxState.CANCELLED,
        (OutboxState.QUEUED to OutboxEvent.EXPIRE) to OutboxState.EXPIRED,
        (OutboxState.SYNCING to OutboxEvent.SETTLE) to OutboxState.SETTLED,
        (OutboxState.SYNCING to OutboxEvent.REJECT) to OutboxState.REJECTED,
        (OutboxState.SYNCING to OutboxEvent.SCHEDULE_RETRY) to OutboxState.RETRY_SCHEDULED,
        (OutboxState.SYNCING to OutboxEvent.INTERRUPT_SYNC) to OutboxState.QUEUED,
        (OutboxState.RETRY_SCHEDULED to OutboxEvent.READY_TO_RETRY) to OutboxState.QUEUED,
        (OutboxState.RETRY_SCHEDULED to OutboxEvent.EXPIRE) to OutboxState.EXPIRED,
        (OutboxState.RETRY_SCHEDULED to OutboxEvent.CANCEL) to OutboxState.CANCELLED,
    )

    fun transition(
        current: OutboxState,
        event: OutboxEvent,
        strict: Boolean,
        onIllegal: (String) -> Unit = {},
    ): OutboxState {
        val next = legal[current to event]
        if (next != null) return next
        val message = "Illegal outbox transition $current + $event"
        if (strict) throw IllegalStateException(message)
        onIllegal(message)
        return current
    }

    fun isTerminal(state: OutboxState): Boolean = when (state) {
        OutboxState.SETTLED,
        OutboxState.REJECTED,
        OutboxState.CANCELLED,
        OutboxState.EXPIRED,
        -> true
        else -> false
    }
}
