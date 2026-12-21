package com.example.tripsplit.ui.settleup

import com.example.tripsplit.ui.components.ErrorState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.example.tripsplit.ui.components.SectionHeader

@Composable
fun SettleUpRoute(tripId: String, onBack: () -> Unit) {
    val viewModel = hiltViewModel<SettleUpViewModel, SettleUpViewModel.Factory>(
        creationCallback = { factory -> factory.create(tripId) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbarHostState.showSnackbar(it) } }
    SettleUpScreen(state, onBack, viewModel::onMarkPaid, viewModel::onUndo, viewModel::onRetry, snackbarHostState)
}

@Composable
fun SettleUpScreen(
    state: SettleUpUiState,
    onBack: () -> Unit,
    onMarkPaid: (SuggestionUi) -> Unit,
    onUndo: (String) -> Unit,
    onRetry: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        when (state) {
            SettleUpUiState.Loading -> LoadingBox(innerPadding)
            SettleUpUiState.NotFound -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) { Text("This trip no longer exists") }

            SettleUpUiState.Error ->
                ErrorState(innerPadding, onRetry, title = "Couldn't load payments")

            is SettleUpUiState.Ready -> LazyColumn(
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
                        Text("Settle up", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Fewest payments to square everyone up.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                item(key = "todo") { SectionHeader("To pay") }
                if (state.allSettled) {
                    item(key = "done") {
                        MessageCard(title = "Everyone is even", body = "All debts on ${state.tripName} are settled.")
                    }
                } else {
                    itemsIndexed(state.suggestions, key = { _, s -> s.key }) { index, suggestion ->
                        GroupedRow(isFirst = index == 0, isLast = index == state.suggestions.lastIndex) {
                            SuggestionRow(suggestion, onMarkPaid = { onMarkPaid(suggestion) })
                        }
                    }
                }

                if (state.history.isNotEmpty()) {
                    item(key = "history") { SectionHeader("Recorded payments") }
                    itemsIndexed(state.history, key = { _, s -> s.id }) { index, row ->
                        GroupedRow(isFirst = index == 0, isLast = index == state.history.lastIndex) {
                            HistoryRow(row, onUndo = { onUndo(row.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionRow(suggestion: SuggestionUi, onMarkPaid: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(suggestion.title, style = MaterialTheme.typography.titleMedium)
            Text(
                suggestion.amount,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        FilledTonalButton(
            onClick = onMarkPaid,
            enabled = !suggestion.isSaving,
            shape = RoundedCornerShape(12.dp),
        ) {
            if (suggestion.isSaving) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            } else {
                Text("Mark paid")
            }
        }
    }
}

@Composable
private fun HistoryRow(row: SettlementRowUi, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${row.date} · ${row.amount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        TextButton(onClick = onUndo) { Text("Undo") }
    }
}
