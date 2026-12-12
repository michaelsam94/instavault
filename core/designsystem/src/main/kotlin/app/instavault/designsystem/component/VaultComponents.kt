package app.instavault.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.instavault.designsystem.theme.Accent400
import app.instavault.designsystem.theme.Brand400
import app.instavault.designsystem.theme.Brand50
import app.instavault.designsystem.theme.Brand900
import app.instavault.designsystem.theme.ComponentSize
import app.instavault.designsystem.theme.Motion
import app.instavault.designsystem.theme.Neutral100
import app.instavault.designsystem.theme.SemanticError
import app.instavault.designsystem.theme.SemanticInfo
import app.instavault.designsystem.theme.SemanticSuccess
import app.instavault.designsystem.theme.SemanticWarning
import app.instavault.designsystem.theme.Spacing

enum class TransferStatus { SETTLED, QUEUED, SYNCING, REJECTED, EXPIRED }

@Composable
fun SimulatorBadge(modifier: Modifier = Modifier) {
    Text(
        text = "SIMULATOR",
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(SemanticWarning.copy(alpha = 0.16f))
            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        style = MaterialTheme.typography.labelSmall,
        color = SemanticWarning,
    )
}

@Composable
fun VaultTopBar(
    title: String,
    modifier: Modifier = Modifier,
    navigation: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (navigation != null) navigation()
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        SimulatorBadge()
    }
}

@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val pressedScale by animateFloatAsState(targetValue = 1f, label = "press")
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(ComponentSize.buttonHeight)
            .graphicsLayer {
                scaleX = pressedScale
                scaleY = pressedScale
            }
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(enabled = enabled && !loading, onClick = onClick),
        color = if (enabled) Brand400 else Brand400.copy(alpha = 0.4f),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(ComponentSize.inlineProgress),
                    strokeWidth = 2.dp,
                    color = Neutral100,
                )
            } else {
                Text(label, color = Neutral100, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(ComponentSize.buttonHeight)
            .clip(MaterialTheme.shapes.extraLarge)
            .border(1.dp, Brand400, MaterialTheme.shapes.extraLarge)
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Brand400, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun TertiaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = label,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(Spacing.sm),
        color = Brand400,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
fun DestructiveButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(ComponentSize.buttonHeight)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(enabled = !loading, onClick = onClick),
        color = SemanticError,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Neutral100, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun StatusChip(status: TransferStatus, modifier: Modifier = Modifier) {
    val (label, color, icon) = when (status) {
        TransferStatus.SETTLED -> Triple("Settled", SemanticSuccess, "✓")
        TransferStatus.QUEUED -> Triple("Queued offline", SemanticWarning, "⏱")
        TransferStatus.SYNCING -> Triple("Syncing", SemanticInfo, "⟳")
        TransferStatus.REJECTED -> Triple("Rejected", SemanticError, "✕")
        TransferStatus.EXPIRED -> Triple("Expired", SemanticError, "✕")
    }
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(icon, color = color, style = MaterialTheme.typography.labelSmall)
        Text(label, color = color, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun OfflineBanner(onOpenOutbox: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(SemanticWarning.copy(alpha = 0.12f))
            .clickable(onClick = onOpenOutbox)
            .padding(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⏱", color = SemanticWarning)
        Spacer(Modifier.width(Spacing.sm))
        Text(
            "You're offline — transfers will be signed and queued.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(ComponentSize.iconEmpty)
                .clip(CircleShape)
                .background(Brand50),
            contentAlignment = Alignment.Center,
        ) {
            Text("◇", color = Brand400, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.sm))
        Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(actionLabel, onAction)
    }
}

@Composable
fun HeroBalanceCard(
    totalLabel: String,
    availableLabel: String,
    pendingLabel: String,
    masked: Boolean,
    onToggleMask: () -> Unit,
    amountDescription: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brand900)
            .padding(Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Total balance", color = Neutral100.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            Text(
                if (masked) "Show" else "Hide",
                color = Accent400,
                modifier = Modifier
                    .semantics { contentDescription = if (masked) "Show balance" else "Hide balance" }
                    .clickable(onClick = onToggleMask)
                    .padding(Spacing.sm),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(
            text = if (masked) "EGP ••••" else totalLabel,
            color = Accent400,
            style = MaterialTheme.typography.displayMedium,
            modifier = Modifier.semantics {
                contentDescription = if (masked) "Balance hidden" else amountDescription
            },
        )
        Spacer(Modifier.height(Spacing.sm))
        Text("Available $availableLabel", color = Neutral100, style = MaterialTheme.typography.bodyMedium)
        Text("Pending (offline) $pendingLabel", color = Neutral100.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun InfoBanner(message: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SemanticInfo.copy(alpha = 0.1f))
            .padding(Spacing.lg),
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        TertiaryButton(action, onAction)
    }
}

internal const val PressScaleButton = Motion.PRESS_BUTTON
