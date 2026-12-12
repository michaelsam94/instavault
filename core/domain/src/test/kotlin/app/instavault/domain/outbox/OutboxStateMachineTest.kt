package app.instavault.domain.outbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class OutboxStateMachineTest {
    @Test
    fun walksTheHappyPathAndTheTerminalBranches() {
        var state = OutboxState.DRAFT
        state = OutboxStateMachine.transition(state, OutboxEvent.BEGIN_AUTH, strict = true)
        state = OutboxStateMachine.transition(state, OutboxEvent.SIGNED, strict = true)
        state = OutboxStateMachine.transition(state, OutboxEvent.QUEUE, strict = true)
        assertEquals(OutboxState.QUEUED, state)
        assertEquals(
            OutboxState.CANCELLED,
            OutboxStateMachine.transition(state, OutboxEvent.CANCEL, strict = true),
        )
        assertEquals(
            OutboxState.EXPIRED,
            OutboxStateMachine.transition(state, OutboxEvent.EXPIRE, strict = true),
        )
        val syncing = OutboxStateMachine.transition(state, OutboxEvent.START_SYNC, strict = true)
        assertEquals(OutboxState.SETTLED, OutboxStateMachine.transition(syncing, OutboxEvent.SETTLE, strict = true))
        assertEquals(OutboxState.REJECTED, OutboxStateMachine.transition(syncing, OutboxEvent.REJECT, strict = true))
        val retry = OutboxStateMachine.transition(syncing, OutboxEvent.SCHEDULE_RETRY, strict = true)
        assertEquals(OutboxState.QUEUED, OutboxStateMachine.transition(retry, OutboxEvent.READY_TO_RETRY, strict = true))
        assertEquals(OutboxState.QUEUED, OutboxStateMachine.transition(syncing, OutboxEvent.INTERRUPT_SYNC, strict = true))
    }

    @Test
    fun illegalTransitionThrowsInStrictModeAndIsIgnoredOtherwise() {
        assertThrows<IllegalStateException> {
            OutboxStateMachine.transition(OutboxState.DRAFT, OutboxEvent.SETTLE, strict = true)
        }
        var logged: String? = null
        val kept = OutboxStateMachine.transition(
            OutboxState.SETTLED,
            OutboxEvent.CANCEL,
            strict = false,
        ) { logged = it }
        assertEquals(OutboxState.SETTLED, kept)
        assertTrue(logged?.contains("SETTLED") == true)
    }

    private fun assertTrue(value: Boolean) {
        org.junit.jupiter.api.Assertions.assertTrue(value)
    }
}
