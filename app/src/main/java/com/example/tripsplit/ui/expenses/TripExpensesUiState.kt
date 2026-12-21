package com.example.tripsplit.ui.expenses

/**
 * Everything the expense screen needs, already formatted. The screen renders this and
 * nothing else; all decisions (defaults, validation, conversion) are made in the ViewModel.
 */
sealed interface TripExpensesUiState {
    data object Loading : TripExpensesUiState

    data object NoTrip : TripExpensesUiState

    /** Reading the trip failed; the screen offers a retry. */
    data object Error : TripExpensesUiState

    data class Ready(
        val tripName: String,
        /** e.g. "3 travelers · USD" */
        val tripSubtitle: String,
        /** Sum of all expenses in the base currency, e.g. "$1,284.50". */
        val totalSpent: String,
        /** e.g. "Rates updated Dec 20, 14:05" or "No rates downloaded". */
        val ratesStatus: String,
        val expenses: List<ExpenseRowUi>,
        val members: List<MemberUi>,
        val currencies: List<String>,
        /** Non-null while the add-expense sheet is open. */
        val form: AddExpenseFormUi?,
    ) : TripExpensesUiState
}

data class ExpenseRowUi(
    val id: String,
    val description: String,
    /** e.g. "Alex paid · Dec 20 · 3 people" */
    val details: String,
    /** In the currency it was paid in, e.g. "€45.00". */
    val amount: String,
    /** Base-currency equivalent at the locked rate, e.g. "$48.91"; null when paid in base currency. */
    val convertedAmount: String?,
)

data class MemberUi(val id: String, val name: String)

data class AddExpenseFormUi(
    val description: String,
    val amount: String,
    val currency: String,
    val paidById: String,
    val participantIds: Set<String>,
    /** e.g. "≈ $48.91 at 1 EUR = 1.0870 USD"; null when nothing to show. */
    val conversionHint: String?,
    val descriptionError: String?,
    val amountError: String?,
    val participantsError: String?,
    /** Errors not tied to a field, e.g. a missing exchange rate. */
    val generalError: String?,
    val isSaving: Boolean,
)
