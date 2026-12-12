package app.instavault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.instavault.domain.money.MoneyParser
import app.instavault.domain.port.AccountRecord
import app.instavault.domain.port.AccountRepository
import app.instavault.domain.port.NetworkMonitor
import app.instavault.domain.port.OutboxRecord
import app.instavault.domain.port.OutboxRepository
import app.instavault.domain.port.PinVault
import app.instavault.domain.port.SessionRepository
import app.instavault.domain.outbox.OutboxState
import app.instavault.model.AuthMethod
import app.instavault.model.DigitStyle
import app.instavault.model.Outcome
import app.instavault.model.Piasters
import app.instavault.model.RecipientKind
import app.instavault.onboarding.domain.CompleteOnboarding
import app.instavault.sync.OutboxSyncScheduler
import app.instavault.transfer.domain.SubmitTransfer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WalletUiState(
    val onboarded: Boolean = false,
    val locked: Boolean = true,
    val online: Boolean = true,
    val phone: String = "",
    val otp: String = "",
    val debugOtp: String? = null,
    val otpVerified: Boolean = false,
    val pin: String = "",
    val pinConfirm: String = "",
    val dest: String = "sara@instavault",
    val amountText: String = "100",
    val accounts: List<AccountRecord> = emptyList(),
    val outbox: List<OutboxRecord> = emptyList(),
    val ledger: Piasters = Piasters.ZERO,
    val pending: Piasters = Piasters.ZERO,
    val masked: Boolean = true,
    val digits: DigitStyle = DigitStyle.FOLLOW_LOCALE,
    val dynamicColor: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
) {
    val available: Piasters get() = Piasters((ledger.value - pending.value).coerceAtLeast(0L))
}

@HiltViewModel
class WalletViewModel @Inject constructor(
    private val session: SessionRepository,
    private val accounts: AccountRepository,
    private val outbox: OutboxRepository,
    private val network: NetworkMonitor,
    private val onboarding: CompleteOnboarding,
    private val submit: SubmitTransfer,
    private val scheduler: OutboxSyncScheduler,
    private val pinVault: PinVault,
) : ViewModel() {
    private val form = MutableStateFlow(WalletUiState())
    val state: StateFlow<WalletUiState> = form

    init {
        viewModelScope.launch {
            network.online.collect { online ->
                if (online) scheduler.enqueue(expedited = false)
            }
        }
        viewModelScope.launch {
            combine(
                session.observe(),
                accounts.observeAccounts(),
                accounts.observeBalance(),
                outbox.observe(),
                network.online,
            ) { snap, accountRows, balance, queue, online ->
                form.value.copy(
                    onboarded = snap.onboarded,
                    locked = snap.locked && snap.onboarded,
                    masked = snap.balanceMasked,
                    digits = snap.digitStyle,
                    dynamicColor = snap.dynamicColor,
                    accounts = accountRows,
                    ledger = balance.ledger,
                    pending = balance.pending,
                    outbox = queue,
                    online = online,
                )
            }.collect { merged ->
                form.value = merged.copy(
                    phone = form.value.phone,
                    otp = form.value.otp,
                    debugOtp = form.value.debugOtp,
                    otpVerified = form.value.otpVerified,
                    pin = form.value.pin,
                    pinConfirm = form.value.pinConfirm,
                    dest = form.value.dest,
                    amountText = form.value.amountText,
                    busy = form.value.busy,
                    message = form.value.message,
                )
            }
        }
    }

    fun onPhone(value: String) = form.update { it.copy(phone = value) }
    fun onOtp(value: String) = form.update { it.copy(otp = value) }
    fun onPin(value: String) = form.update { it.copy(pin = value.filter(Char::isDigit).take(6)) }
    fun onPinConfirm(value: String) = form.update { it.copy(pinConfirm = value.filter(Char::isDigit).take(6)) }
    fun onDest(value: String) = form.update { it.copy(dest = value) }
    fun onAmount(value: String) = form.update { it.copy(amountText = value) }

    fun requestOtp() = launch {
        when (val result = onboarding.requestOtp(form.value.phone)) {
            is Outcome.Ok -> form.update { it.copy(debugOtp = result.value, message = null) }
            is Outcome.Err -> form.update { it.copy(message = result.error.toString()) }
        }
    }

    fun verifyOtp() = launch {
        when (val result = onboarding.verify(form.value.phone, form.value.otp)) {
            is Outcome.Ok -> form.update { it.copy(otpVerified = true, message = null) }
            is Outcome.Err -> form.update { it.copy(message = result.error.toString()) }
        }
    }

    fun finishOnboarding() = launch {
        when (val pin = onboarding.createPin(form.value.pin, form.value.pinConfirm)) {
            is Outcome.Err -> form.update { it.copy(message = pin.error.toString()) }
            is Outcome.Ok -> {
                when (val done = onboarding.finish(form.value.phone, localOnly = false, enableBiometric = false)) {
                    is Outcome.Ok -> form.update { it.copy(message = "Accounts are ready", pin = "", pinConfirm = "") }
                    is Outcome.Err -> form.update { it.copy(message = done.error.toString()) }
                }
            }
        }
    }

    fun unlock() = launch {
        when (val result = pinVault.verify(form.value.pin)) {
            is Outcome.Ok -> form.update { it.copy(pin = "", message = null) }
            is Outcome.Err -> form.update { it.copy(message = result.error.toString()) }
        }
    }

    fun toggleMask() {
        viewModelScope.launch { session.setBalanceMasked(!form.value.masked) }
    }

    fun toggleOffline() {
        viewModelScope.launch { session.setForceOffline(form.value.online) }
    }

    fun send() = launch {
        val parsed = MoneyParser.parse(form.value.amountText)
        if (parsed is Outcome.Err) {
            form.update { it.copy(message = "Enter an amount with at most 2 decimals") }
            return@launch
        }
        val amount = (parsed as Outcome.Ok).value
        val account = form.value.accounts.firstOrNull()?.id ?: return@launch
        when (
            val result = submit.submit(
                amount = amount,
                sourceAccountId = account,
                kind = RecipientKind.IPA,
                destValue = form.value.dest,
                destLabel = form.value.dest,
                authMethod = AuthMethod.PIN,
                biometricSignature = null,
            )
        ) {
            is Outcome.Ok -> {
                if (!form.value.online) scheduler.enqueue(expedited = false)
                form.update { it.copy(message = "Transfer ${result.value} accepted") }
            }
            is Outcome.Err -> form.update { it.copy(message = result.error.toString()) }
        }
    }

    fun sync() {
        scheduler.enqueue(expedited = true)
        form.update { it.copy(message = "Sync started") }
    }

    fun cancel(id: String) {
        viewModelScope.launch {
            outbox.transition(id, OutboxState.CANCELLED)
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch {
            form.update { it.copy(busy = true, message = null) }
            try {
                block()
            } catch (_: Exception) {
                form.update { it.copy(message = "Could not finish that step. Try again.") }
            } finally {
                form.update { it.copy(busy = false) }
            }
        }
    }
}
