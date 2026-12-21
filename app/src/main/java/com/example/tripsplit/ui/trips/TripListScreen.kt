package com.example.tripsplit.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tripsplit.R
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.example.tripsplit.ui.components.ErrorState
import com.example.tripsplit.ui.components.GroupedRow
import com.example.tripsplit.ui.theme.TripSplitTheme
import com.example.tripsplit.ui.components.LoadingBox
import com.example.tripsplit.ui.components.MessageCard
import com.example.tripsplit.ui.components.SectionHeader

/** Callbacks from the "New trip" sheet. */
data class NewTripFormActions(
    val onNameChange: (String) -> Unit,
    val onBaseCurrencySelect: (String) -> Unit,
    val onLocalCurrencyToggle: (String) -> Unit,
    val onTravelerInputChange: (String) -> Unit,
    val onAddTraveler: () -> Unit,
    val onRemoveTraveler: (String) -> Unit,
    val onCreate: () -> Unit,
    val onDismiss: () -> Unit,
)

@Composable
fun TripListRoute(onOpenTrip: (String) -> Unit, viewModel: TripListViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val openTrip by rememberUpdatedState(onOpenTrip)
    LaunchedEffect(viewModel) { viewModel.tripCreated.collect { openTrip(it) } }

    TripListScreen(
        state = state,
        onTripClick = onOpenTrip,
        onNewTripClick = viewModel::onNewTripClick,
        onRetryLoad = viewModel::onRetryLoad,
        onRetrySync = viewModel::onRetrySync,
        formActions = NewTripFormActions(
            onNameChange = viewModel::onNameChange,
            onBaseCurrencySelect = viewModel::onBaseCurrencySelect,
            onLocalCurrencyToggle = viewModel::onLocalCurrencyToggle,
            onTravelerInputChange = viewModel::onTravelerInputChange,
            onAddTraveler = viewModel::onAddTraveler,
            onRemoveTraveler = viewModel::onRemoveTraveler,
            onCreate = viewModel::onCreateTrip,
            onDismiss = viewModel::onDismissForm,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripListScreen(
    state: TripListUiState,
    onTripClick: (String) -> Unit,
    onNewTripClick: () -> Unit,
    formActions: NewTripFormActions,
    onRetryLoad: () -> Unit = {},
    onRetrySync: () -> Unit = {},
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (!state.isLoading && !state.loadFailed) {
                ExtendedFloatingActionButton(
                    onClick = onNewTripClick,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text("New trip") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { innerPadding ->
        if (state.isLoading) {
            LoadingBox(innerPadding)
        } else if (state.loadFailed) {
            ErrorState(innerPadding, onRetry = onRetryLoad, title = "Couldn't load your trips")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = innerPadding.calculateTopPadding() + 24.dp,
                    bottom = innerPadding.calculateBottomPadding() + 104.dp,
                ),
            ) {
                item(key = "title") {
                    Text(
                        "Trips",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                state.sync?.let { sync ->
                    item(key = "sync") { SyncStatusLine(sync, onRetrySync) }
                }
                if (state.trips.isEmpty()) {
                    item(key = "empty") {
                        MessageCard(
                            title = "No trips yet",
                            body = "Create a trip, add who's coming, and start logging expenses. Works offline.",
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                } else {
                    item(key = "section") { SectionHeader("Your trips") }
                    itemsIndexed(state.trips, key = { _, trip -> trip.id }) { index, trip ->
                        GroupedRow(isFirst = index == 0, isLast = index == state.trips.lastIndex) {
                            TripRow(trip, onClick = { onTripClick(trip.id) })
                        }
                    }
                }
            }
        }
    }

    val form = state.form
    if (form != null) {
        ModalBottomSheet(
            onDismissRequest = formActions.onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            NewTripForm(form, state.currencies, formActions)
        }
    }
}

/** One quiet line under the title: a status dot + text, and "Retry" when something's wrong. */
@Composable
private fun SyncStatusLine(sync: SyncStatusUi, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color = when (sync.tone) {
        SyncTone.SYNCED -> colors.primary
        SyncTone.WAITING -> colors.outline
        SyncTone.SYNCING -> colors.primary
        SyncTone.PROBLEM -> colors.error
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(start = 4.dp, top = 2.dp)
            .height(32.dp),
    ) {
        if (sync.tone == SyncTone.SYNCING) {
            CircularProgressIndicator(strokeWidth = 1.5.dp, color = color, modifier = Modifier.size(10.dp))
        } else {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        }
        Text(
            text = sync.text,
            style = MaterialTheme.typography.bodySmall,
            color = if (sync.tone == SyncTone.PROBLEM) colors.error else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = 8.dp)
                .weight(1f, fill = false),
        )
        if (sync.canRetry) {
            TextButton(onClick = onRetry) { Text("Retry", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun TripRow(trip: TripRowUi, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(trip.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = trip.details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            text = trip.currency,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewTripForm(form: NewTripFormUi, currencies: List<String>, actions: NewTripFormActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Text("New trip", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = form.name,
            onValueChange = actions.onNameChange,
            label = { Text("Trip name") },
            placeholder = { Text("Tokyo in spring") },
            singleLine = true,
            isError = form.nameError != null,
            supportingText = form.nameError?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        )

        Label("Home currency")
        Text(
            "Balances and totals are shown in this currency.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        CurrencyField(form.baseCurrency, currencies, actions.onBaseCurrencySelect)

        Label("Local currencies")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            currencies.filter { it != form.baseCurrency }.forEach { code ->
                FilterChip(
                    selected = code in form.localCurrencies,
                    onClick = { actions.onLocalCurrencyToggle(code) },
                    label = { Text(code) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }
        }

        Label("Travelers")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            form.travelers.forEach { name ->
                InputChip(
                    selected = false,
                    onClick = { actions.onRemoveTraveler(name) },
                    label = { Text(name) },
                    trailingIcon = { Text("×", style = MaterialTheme.typography.labelLarge) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            OutlinedTextField(
                value = form.travelerInput,
                onValueChange = actions.onTravelerInputChange,
                placeholder = { Text("Add a name") },
                singleLine = true,
                isError = form.travelersError != null,
                supportingText = form.travelersError?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { actions.onAddTraveler() }),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = actions.onAddTraveler, modifier = Modifier.padding(start = 8.dp)) { Text("Add") }
        }

        form.generalError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp, top = 16.dp),
            )
        }

        Button(
            onClick = actions.onCreate,
            enabled = !form.isSaving,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
                .height(52.dp),
        ) {
            if (form.isSaving) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
            } else {
                Text("Create trip")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyField(selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.DropdownList, onClickLabel = "Choose home currency") { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { code ->
                DropdownMenuItem(text = { Text(code) }, onClick = { onSelect(code); expanded = false })
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 4.dp),
    )
}

// region Previews

private val previewActions = NewTripFormActions({}, {}, {}, {}, {}, {}, {}, {})

private val previewState = TripListUiState(
    isLoading = false,
    sync = null, // sync is off until a server is deployed, so no status line
    trips = listOf(
        TripRowUi("1", "Lisbon & Porto", "3 travelers · 14 expenses", "EUR"),
        TripRowUi("2", "Tokyo in spring", "4 travelers · 27 expenses", "JPY"),
        TripRowUi("3", "Mexico City weekend", "2 travelers · 6 expenses", "USD"),
        TripRowUi("4", "Ski trip, Banff", "5 travelers · 11 expenses", "CAD"),
    ),
)

@Preview(name = "Trip list", widthDp = 390, heightDp = 760, showBackground = true)
@Composable
private fun TripListPreview() {
    TripSplitTheme { TripListScreen(previewState, {}, {}, previewActions) }
}

@Preview(name = "Trip list - offline", widthDp = 390, heightDp = 760, showBackground = true)
@Composable
private fun TripListOfflinePreview() {
    TripSplitTheme {
        TripListScreen(
            previewState.copy(sync = SyncStatusUi("2 changes not synced · can't reach server", SyncTone.PROBLEM, canRetry = true)),
            {}, {}, previewActions,
        )
    }
}

@Preview(name = "Trip list - error", widthDp = 390, heightDp = 760, showBackground = true)
@Composable
private fun TripListErrorPreview() {
    TripSplitTheme { TripListScreen(TripListUiState(isLoading = false, loadFailed = true), {}, {}, previewActions) }
}

// endregion
