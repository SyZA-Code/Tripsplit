package com.example.tripsplit.ui.balances

import com.example.tripsplit.ui.components.ErrorState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tripsplit.ui.components.BackTopBar
import com.example.tripsplit.ui.components.GroupedRow
import com.example.tripsplit.ui.components.LoadingBox
import com.example.tripsplit.ui.components.MessageCard
import com.example.tripsplit.ui.components.SectionHeader

@Composable
fun BalancesRoute(tripId: String, onBack: () -> Unit, onOpenSettleUp: () -> Unit) {
    val viewModel = hiltViewModel<BalancesViewModel, BalancesViewModel.Factory>(
        creationCallback = { factory -> factory.create(tripId) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BalancesScreen(state, onBack, onOpenSettleUp, viewModel::onRetry)
}

@Composable
fun BalancesScreen(
    state: BalancesUiState,
    onBack: () -> Unit,
    onOpenSettleUp: () -> Unit,
    onRetry: () -> Unit = {},
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(onBack = onBack) },
    ) { innerPadding ->
        when (state) {
            BalancesUiState.Loading -> LoadingBox(innerPadding)
            BalancesUiState.NotFound -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) { Text("This trip no longer exists") }

            BalancesUiState.Error ->
                ErrorState(innerPadding, onRetry, title = "Couldn't load balances")

            is BalancesUiState.Ready -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = innerPadding.calculateTopPadding() + 4.dp,
                    bottom = innerPadding.calculateBottomPadding() + 32.dp,
                ),
            ) {
                item(key = "title") {
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Text("Balances", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            state.tripName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                item(key = "people") { SectionHeader("Everyone") }
                itemsIndexed(state.members, key = { _, m -> m.id }) { index, member ->
                    GroupedRow(isFirst = index == 0, isLast = index == state.members.lastIndex) {
                        MemberBalanceRow(member)
                    }
                }

                item(key = "who") { SectionHeader("Who owes whom") }
                if (state.allSettled) {
                    item(key = "settled") {
                        MessageCard(title = "All square", body = "Nobody owes anybody right now.")
                    }
                } else {
                    itemsIndexed(state.transfers, key = { i, _ -> "t$i" }) { index, transfer ->
                        GroupedRow(isFirst = index == 0, isLast = index == state.transfers.lastIndex) {
                            TransferRow(transfer)
                        }
                    }
                    item(key = "settle") {
                        Button(
                            onClick = onOpenSettleUp,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp)
                                .height(52.dp),
                        ) { Text("Settle up") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberBalanceRow(member: MemberBalanceUi) {
    val statusColor = when (member.tone) {
        BalanceTone.OWED -> MaterialTheme.colorScheme.primary
        BalanceTone.OWES -> MaterialTheme.colorScheme.onSurface
        BalanceTone.EVEN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(member.name, style = MaterialTheme.typography.titleMedium)
            Text(
                member.paidAndShare,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp)) {
            Text(member.status, style = MaterialTheme.typography.titleSmall, color = statusColor)
            if (member.homeCurrencyAmount != null) {
                Text(
                    member.homeCurrencyAmount,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun TransferRow(transfer: TransferUi) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${transfer.from} → ${transfer.to}",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(transfer.amount, style = MaterialTheme.typography.titleMedium)
    }
}
