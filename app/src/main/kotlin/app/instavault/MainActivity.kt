package app.instavault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.instavault.designsystem.component.HeroBalanceCard
import app.instavault.designsystem.component.OfflineBanner
import app.instavault.designsystem.component.PrimaryButton
import app.instavault.designsystem.component.SecondaryButton
import app.instavault.designsystem.component.SimulatorBadge
import app.instavault.designsystem.component.StatusChip
import app.instavault.designsystem.component.TransferStatus
import app.instavault.designsystem.component.VaultTopBar
import app.instavault.designsystem.format.MoneyFormat
import app.instavault.designsystem.theme.InstaVaultTheme
import app.instavault.designsystem.theme.Spacing
import app.instavault.domain.outbox.OutboxState
import app.instavault.model.Piasters
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model: WalletViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            InstaVaultTheme(dynamicColor = state.dynamicColor) {
                WalletScreen(state, model)
            }
        }
    }
}

@Composable
private fun WalletScreen(state: WalletUiState, model: WalletViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        VaultTopBar("InstaVault")
        Text("Instant transfers. Even offline.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(Spacing.md))
        if (!state.online) {
            OfflineBanner(onOpenOutbox = {})
            Spacer(Modifier.height(Spacing.md))
        }
        when {
            !state.onboarded -> Onboarding(state, model)
            state.locked -> Lock(state, model)
            else -> Home(state, model)
        }
    }
}

@Composable
private fun Onboarding(state: WalletUiState, model: WalletViewModel) {
    Text("Open a simulated wallet", style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(Spacing.md))
    TextField(state.phone, model::onPhone, label = { Text("Mobile number") }, modifier = Modifier)
    Spacer(Modifier.height(Spacing.sm))
    PrimaryButton("Send simulated code", { model.requestOtp() }, loading = state.busy)
    if (state.debugOtp != null) {
        Text("Simulator code ${state.debugOtp}")
        TextField(state.otp, model::onOtp, label = { Text("Code") })
        PrimaryButton("Verify", { model.verifyOtp() }, loading = state.busy)
    }
    if (state.otpVerified) {
        TextField(state.pin, model::onPin, label = { Text("6-digit PIN") })
        TextField(state.pinConfirm, model::onPinConfirm, label = { Text("Confirm PIN") })
        PrimaryButton("Create PIN and open accounts", { model.finishOnboarding() }, loading = state.busy)
    }
    state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Lock(state: WalletUiState, model: WalletViewModel) {
    Text("InstaVault is locked", style = MaterialTheme.typography.headlineMedium)
    TextField(state.pin, model::onPin, label = { Text("PIN") })
    PrimaryButton("Unlock", { model.unlock() }, loading = state.busy)
    state.message?.let { Text(it) }
}

@Composable
private fun Home(state: WalletUiState, model: WalletViewModel) {
    val locale = Locale.getDefault()
    HeroBalanceCard(
        totalLabel = "EGP ${MoneyFormat.format(state.ledger, locale, state.digits)}",
        availableLabel = MoneyFormat.format(state.available, locale, state.digits),
        pendingLabel = MoneyFormat.format(state.pending, locale, state.digits),
        masked = state.masked,
        onToggleMask = model::toggleMask,
        amountDescription = MoneyFormat.words(state.ledger, locale),
    )
    Spacer(Modifier.height(Spacing.lg))
    state.accounts.forEach { account ->
        Text("${account.displayName}  ${MoneyFormat.format(account.ledgerBalance, locale, state.digits)}")
    }
    Spacer(Modifier.height(Spacing.lg))
    Text("Send to a saved beneficiary", style = MaterialTheme.typography.titleLarge)
    TextField(state.dest, model::onDest, label = { Text("sara@instavault") })
    TextField(state.amountText, model::onAmount, label = { Text("Amount EGP") })
    PrimaryButton("Send", { model.send() }, loading = state.busy)
    SecondaryButton(if (state.online) "Go offline" else "Go online", model::toggleOffline)
    SecondaryButton("Sync now", model::sync)
    state.message?.let { Text(it) }
    Spacer(Modifier.height(Spacing.lg))
    Text("Outbox", style = MaterialTheme.typography.titleLarge)
    if (state.outbox.isEmpty()) Text("No queued transfers")
    state.outbox.forEach { item ->
        val status = when (item.state) {
            OutboxState.SETTLED -> TransferStatus.SETTLED
            OutboxState.SYNCING -> TransferStatus.SYNCING
            OutboxState.REJECTED -> TransferStatus.REJECTED
            OutboxState.EXPIRED -> TransferStatus.EXPIRED
            else -> TransferStatus.QUEUED
        }
        Text("${item.destLabel}  ${MoneyFormat.format(item.holdAmount, locale, state.digits)}")
        StatusChip(status)
        if (item.state == OutboxState.QUEUED) {
            SecondaryButton("Cancel", { model.cancel(item.id) })
        }
    }
    Spacer(Modifier.height(Spacing.xl))
    SimulatorBadge()
}

@Suppress("UnusedPrivateMember")
private val previewBalance = Piasters.ZERO
