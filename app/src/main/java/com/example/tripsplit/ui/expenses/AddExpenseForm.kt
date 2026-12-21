package com.example.tripsplit.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.tripsplit.ui.theme.TripSplitTheme

/** User actions from the add-expense form. */
data class AddExpenseFormActions(
    val onDescriptionChange: (String) -> Unit,
    val onAmountChange: (String) -> Unit,
    val onCurrencySelect: (String) -> Unit,
    val onPaidBySelect: (String) -> Unit,
    val onParticipantToggle: (String) -> Unit,
    val onSave: () -> Unit,
    val onDismiss: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddExpenseForm(
    form: AddExpenseFormUi,
    members: List<MemberUi>,
    currencies: List<String>,
    actions: AddExpenseFormActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Text("New expense", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = form.description,
            onValueChange = actions.onDescriptionChange,
            label = { Text("Description") },
            placeholder = { Text("Dinner, taxi, tickets…") },
            singleLine = true,
            isError = form.descriptionError != null,
            supportingText = form.descriptionError?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            OutlinedTextField(
                value = form.amount,
                onValueChange = actions.onAmountChange,
                label = { Text("Amount") },
                placeholder = { Text("0.00") },
                singleLine = true,
                isError = form.amountError != null,
                supportingText = form.amountError?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            )
            CurrencyPicker(
                selected = form.currency,
                options = currencies,
                onSelect = actions.onCurrencySelect,
                modifier = Modifier.width(124.dp),
            )
        }

        if (form.conversionHint != null) {
            Text(
                text = form.conversionHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )
        }

        SectionLabel("Paid by")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            members.forEach { member ->
                FilterChip(
                    selected = member.id == form.paidById,
                    onClick = { actions.onPaidBySelect(member.id) },
                    label = { Text(member.name) },
                    colors = chipColors(),
                )
            }
        }

        SectionLabel("Split equally between")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            members.forEach { member ->
                FilterChip(
                    selected = member.id in form.participantIds,
                    onClick = { actions.onParticipantToggle(member.id) },
                    label = { Text(member.name) },
                    colors = chipColors(),
                )
            }
        }
        if (form.participantsError != null) {
            ErrorText(form.participantsError)
        }

        if (form.generalError != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            ) {
                Text(
                    text = form.generalError,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Button(
            onClick = actions.onSave,
            enabled = !form.isSaving,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
                .height(52.dp),
        ) {
            if (form.isSaving) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text("Save expense", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Read-only field that opens a simple menu of the currencies we have cached rates for. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyPicker(
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Currency") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        // Transparent overlay so a tap anywhere on the field opens the menu.
        Box(
            Modifier
                .matchParentSize()
                .padding(top = 8.dp) // OutlinedTextField reserves space above for its label
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.DropdownList, onClickLabel = "Choose currency") { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { code ->
                DropdownMenuItem(
                    text = { Text(code) },
                    onClick = {
                        onSelect(code)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Selected chips use the accent tint so the choice is obvious at a glance. */
@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
    )
}

@Preview(name = "Add expense", showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 400)
@Composable
private fun AddExpenseFormPreview() {
    TripSplitTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            AddExpenseForm(
                form = PreviewData.form,
                members = PreviewData.members,
                currencies = PreviewData.ready.currencies,
                actions = PreviewData.noopActions,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

@Preview(name = "Add expense – errors", showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 400)
@Composable
private fun AddExpenseFormErrorsPreview() {
    TripSplitTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            AddExpenseForm(
                form = PreviewData.form.copy(
                    description = "",
                    amount = "",
                    conversionHint = null,
                    participantIds = emptySet(),
                    descriptionError = "Add a description",
                    amountError = "Enter an amount",
                    participantsError = "Pick at least one person",
                ),
                members = PreviewData.members,
                currencies = PreviewData.ready.currencies,
                actions = PreviewData.noopActions,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}
