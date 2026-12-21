package com.example.tripsplit.ui.expenses

import com.example.tripsplit.ui.components.ErrorState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tripsplit.R
import com.example.tripsplit.ui.components.BackTopBar
import com.example.tripsplit.ui.theme.TripSplitTheme

/** Stateful entry point: connects the ViewModel to the stateless screen. */
@Composable
fun TripExpensesRoute(
    tripId: String,
    onBack: () -> Unit,
    onOpenBalances: () -> Unit,
    onOpenSettleUp: () -> Unit,
) {
    val viewModel = hiltViewModel<TripExpensesViewModel, TripExpensesViewModel.Factory>(
        creationCallback = { factory -> factory.create(tripId) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TripExpensesScreen(
        state = state,
        onBack = onBack,
        onOpenBalances = onOpenBalances,
        onOpenSettleUp = onOpenSettleUp,
        onAddExpenseClick = viewModel::onAddExpenseClick,
        onRetry = viewModel::onRetry,
        formActions = AddExpenseFormActions(
            onDescriptionChange = viewModel::onDescriptionChange,
            onAmountChange = viewModel::onAmountChange,
            onCurrencySelect = viewModel::onCurrencySelect,
            onPaidBySelect = viewModel::onPaidBySelect,
            onParticipantToggle = viewModel::onParticipantToggle,
            onSave = viewModel::onSaveExpense,
            onDismiss = viewModel::onDismissForm,
        ),
    )
}

/** Stateless screen: renders [state], reports user actions upward. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripExpensesScreen(
    state: TripExpensesUiState,
    onBack: () -> Unit,
    onOpenBalances: () -> Unit,
    onOpenSettleUp: () -> Unit,
    onAddExpenseClick: () -> Unit,
    formActions: AddExpenseFormActions,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(onBack = onBack) },
        floatingActionButton = {
            if (state is TripExpensesUiState.Ready) {
                ExtendedFloatingActionButton(
                    onClick = onAddExpenseClick,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text("Add expense") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { innerPadding ->
        when (state) {
            TripExpensesUiState.Loading -> CenteredMessage(innerPadding) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }

            TripExpensesUiState.NoTrip -> CenteredMessage(innerPadding) {
                Text("This trip no longer exists", style = MaterialTheme.typography.titleMedium)
            }

            TripExpensesUiState.Error ->
                ErrorState(innerPadding, onRetry, title = "Couldn't load this trip")

            is TripExpensesUiState.Ready -> ExpenseList(state, innerPadding, onOpenBalances, onOpenSettleUp)
        }
    }

    val form = (state as? TripExpensesUiState.Ready)?.form
    if (state is TripExpensesUiState.Ready && form != null) {
        ModalBottomSheet(
            onDismissRequest = formActions.onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            AddExpenseForm(
                form = form,
                members = state.members,
                currencies = state.currencies,
                actions = formActions,
            )
        }
    }
}

@Composable
private fun ExpenseList(
    state: TripExpensesUiState.Ready,
    innerPadding: PaddingValues,
    onOpenBalances: () -> Unit,
    onOpenSettleUp: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = innerPadding.calculateTopPadding() + 4.dp,
            bottom = innerPadding.calculateBottomPadding() + 104.dp, // room for the FAB
        ),
    ) {
        item(key = "header") { TripHeader(state) }
        item(key = "summary") { SummaryCard(state, Modifier.padding(top = 20.dp)) }
        item(key = "links") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenBalances,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) { Text("Balances") }
                OutlinedButton(
                    onClick = onOpenSettleUp,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) { Text("Settle up") }
            }
        }
        item(key = "section") {
            Text(
                text = "Expenses",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 28.dp, bottom = 8.dp),
            )
        }
        if (state.expenses.isEmpty()) {
            item(key = "empty") { EmptyExpenses() }
        } else {
            itemsIndexed(state.expenses, key = { _, row -> row.id }) { index, row ->
                ExpenseRow(
                    row = row,
                    isFirst = index == 0,
                    isLast = index == state.expenses.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun TripHeader(state: TripExpensesUiState.Ready) {
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(state.tripName, style = MaterialTheme.typography.headlineMedium)
        Text(
            text = state.tripSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun SummaryCard(state: TripExpensesUiState.Ready, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("Total spent", style = MaterialTheme.typography.labelLarge)
            Text(
                text = state.totalSpent,
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = state.ratesStatus,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Rows render as one grouped card: only the first and last rows get rounded corners. */
@Composable
private fun ExpenseRow(row: ExpenseRowUi, isFirst: Boolean, isLast: Boolean) {
    val radius = 16.dp
    val shape = RoundedCornerShape(
        topStart = if (isFirst) radius else 0.dp,
        topEnd = if (isFirst) radius else 0.dp,
        bottomStart = if (isLast) radius else 0.dp,
        bottomEnd = if (isLast) radius else 0.dp,
    )
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = row.description,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = row.details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp)) {
                    Text(row.amount, style = MaterialTheme.typography.titleMedium)
                    if (row.convertedAmount != null) {
                        Text(
                            text = row.convertedAmount,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            if (!isLast) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyExpenses() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("No expenses yet", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Log what you spend in any currency. Everything works offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CenteredMessage(innerPadding: PaddingValues, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// region Previews

internal object PreviewData {
    val members = listOf(MemberUi("you", "You"), MemberUi("alex", "Alex"), MemberUi("sam", "Sam"))

    val ready = TripExpensesUiState.Ready(
        tripName = "Lisbon & Porto",
        tripSubtitle = "3 travelers · USD",
        totalSpent = "$412.37",
        ratesStatus = "Rates updated Dec 20, 14:05",
        expenses = listOf(
            ExpenseRowUi("1", "Dinner at Taberna", "Alex paid · Dec 20 · Split equally", "€86.40", "$93.91"),
            ExpenseRowUi("2", "Train to Porto", "You paid · Dec 19 · Split equally", "€73.50", "$79.89"),
            ExpenseRowUi("3", "Pastéis de nata", "Sam paid · Dec 19 · For You", "€6.20", "$6.74"),
            ExpenseRowUi("4", "Airbnb deposit", "You paid · Dec 18 · Split equally", "$231.83", null),
        ),
        members = members,
        currencies = listOf("USD", "EUR", "CAD", "GBP", "JPY", "MXN"),
        form = null,
    )

    val form = AddExpenseFormUi(
        description = "Tram 28 tickets",
        amount = "9.00",
        currency = "EUR",
        paidById = "you",
        participantIds = setOf("you", "alex", "sam"),
        conversionHint = "≈ $9.78 · 1 EUR = 1.087 USD",
        descriptionError = null,
        amountError = null,
        participantsError = null,
        generalError = null,
        isSaving = false,
    )

    val noopActions = AddExpenseFormActions({}, {}, {}, {}, {}, {}, {})
}

@Composable
private fun PreviewScreen(state: TripExpensesUiState) {
    TripExpensesScreen(
        state = state,
        onBack = {},
        onOpenBalances = {},
        onOpenSettleUp = {},
        onAddExpenseClick = {},
        formActions = PreviewData.noopActions,
    )
}

@Preview(name = "Expenses", showBackground = true, widthDp = 400, heightDp = 820)
@Composable
private fun TripExpensesScreenPreview() {
    TripSplitTheme(darkTheme = false) { PreviewScreen(PreviewData.ready) }
}

@Preview(name = "Expenses – empty", showBackground = true, widthDp = 400, heightDp = 820)
@Composable
private fun TripExpensesEmptyPreview() {
    TripSplitTheme(darkTheme = false) {
        PreviewScreen(PreviewData.ready.copy(expenses = emptyList(), totalSpent = "$0.00"))
    }
}

@Preview(name = "Expenses – dark", showBackground = true, widthDp = 400, heightDp = 820)
@Composable
private fun TripExpensesDarkPreview() {
    TripSplitTheme(darkTheme = true) { PreviewScreen(PreviewData.ready) }
}

// endregion
