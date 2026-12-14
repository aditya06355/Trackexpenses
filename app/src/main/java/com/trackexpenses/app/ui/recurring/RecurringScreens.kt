package com.trackexpenses.app.ui.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trackexpenses.app.data.repository.ExpenseRepository
import com.trackexpenses.app.di.AppViewModelFactory
import com.trackexpenses.app.di.LocalAppContainer
import com.trackexpenses.app.domain.model.Category
import com.trackexpenses.app.domain.model.Expense
import com.trackexpenses.app.domain.model.RecurrenceFrequency
import com.trackexpenses.app.domain.model.RecurringRule
import com.trackexpenses.app.domain.money.MoneyFormat
import com.trackexpenses.app.domain.recurring.RecurringSchedule
import com.trackexpenses.app.ui.components.AmountField
import com.trackexpenses.app.ui.components.CategoryMenu
import com.trackexpenses.app.ui.components.ConfirmDeleteDialog
import com.trackexpenses.app.ui.components.DateField
import com.trackexpenses.app.ui.format.formatDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class RuleRow(
    val rule: RecurringRule,
    val categoryName: String,
    val upcoming: List<LocalDate>,
)

data class RecurringUiState(
    val rules: List<RuleRow> = emptyList(),
    val message: String? = null,
)

class RecurringViewModel(private val repository: ExpenseRepository) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)
    val state = combine(
        repository.observeRules(),
        repository.observeExpenses(),
        repository.observeCategories(),
        message,
    ) { rules, expenses, categories, note ->
        RecurringUiState(
            rules = rules.map { rule -> ruleRow(rule, expenses, categories, LocalDate.now()) },
            message = note,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringUiState())

    init {
        viewModelScope.launch { repository.ensureSeeded() }
    }

    fun markPaid(ruleId: Long, date: LocalDate) {
        viewModelScope.launch {
            val saved = repository.markOccurrencePaid(ruleId, date)
            message.value = if (saved) "Marked paid." else "That occurrence is already recorded."
        }
    }

    fun delete(ruleId: Long) {
        viewModelScope.launch {
            repository.deleteRule(ruleId)
            message.value = "Rule deleted. Expenses already recorded stay in your list."
        }
    }
}

private fun ruleRow(
    rule: RecurringRule,
    expenses: List<Expense>,
    categories: List<Category>,
    today: LocalDate,
): RuleRow {
    val paid = expenses.filter { it.recurringRuleId == rule.id }.map { it.date }.toSet()
    return RuleRow(
        rule = rule,
        categoryName = categories.firstOrNull { it.id == rule.categoryId }?.name ?: "Category",
        upcoming = RecurringSchedule.unpaidOccurrences(
            start = rule.startDate,
            frequency = rule.frequency,
            paid = paid,
            today = today,
        ),
    )
}

@Composable
fun recurringViewModel(): RecurringViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(factory = AppViewModelFactory { RecurringViewModel(repository) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringScreen(
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecurringViewModel = recurringViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var deleting by remember { mutableStateOf<RuleRow?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Recurring") },
            actions = { TextButton(onClick = onAdd) { Text("Add") } },
        )
        state.message?.let { Text(it, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        if (state.rules.isEmpty()) {
            Text(
                "No recurring rules yet. Add rent, a subscription, or anything you pay on a weekly or monthly date.",
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.rules, key = { it.rule.id }) { row ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        MoneyFormat.format(row.rule.amountMinor, row.rule.currency),
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        "${row.categoryName} · ${if (row.rule.frequency == RecurrenceFrequency.WEEKLY) "Weekly" else "Monthly"}",
                                    )
                                    Text(
                                        row.rule.note?.takeIf { it.isNotBlank() } ?: "No note",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        "Starts ${formatDate(row.rule.startDate)}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = { onEdit(row.rule.id) }) { Text("Edit") }
                                IconButton(onClick = { deleting = row }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete rule")
                                }
                            }
                            if (row.upcoming.isEmpty()) {
                                Text("Nothing due in this window.")
                            } else {
                                row.upcoming.forEach { date ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(formatDate(date), modifier = Modifier.weight(1f))
                                        TextButton(onClick = { viewModel.markPaid(row.rule.id, date) }) {
                                            Text("Mark paid")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { row ->
        ConfirmDeleteDialog(
            title = "Delete this rule?",
            body = "Expenses you already marked paid stay on the home list.",
            onConfirm = {
                viewModel.delete(row.rule.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

data class RuleFormState(
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val amountText: String = "",
    val currency: String = "INR",
    val categoryId: Long? = null,
    val categories: List<Category> = emptyList(),
    val note: String = "",
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val startDate: LocalDate = LocalDate.now(),
    val error: String? = null,
)

class RuleFormViewModel(
    private val repository: ExpenseRepository,
    private val ruleId: Long,
) : ViewModel() {
    private val _state = MutableStateFlow(RuleFormState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val categories = repository.getCategories()
            if (ruleId == 0L) {
                _state.value = RuleFormState(loaded = true, categories = categories, categoryId = categories.firstOrNull()?.id)
            } else {
                val rule = repository.getRule(ruleId)
                if (rule == null) {
                    _state.value = RuleFormState(loaded = true, missing = true, categories = categories)
                } else {
                    _state.value = RuleFormState(
                        loaded = true,
                        amountText = MoneyFormat.toInput(rule.amountMinor),
                        currency = rule.currency,
                        categoryId = rule.categoryId,
                        categories = categories,
                        note = rule.note.orEmpty(),
                        frequency = rule.frequency,
                        startDate = rule.startDate,
                    )
                }
            }
        }
    }

    fun setAmount(value: String) = _state.update { it.copy(amountText = value, error = null) }
    fun setCategory(id: Long) = _state.update { it.copy(categoryId = id, error = null) }
    fun setNote(value: String) = _state.update { it.copy(note = value.take(200)) }
    fun setFrequency(frequency: RecurrenceFrequency) = _state.update { it.copy(frequency = frequency) }
    fun setStart(date: LocalDate) = _state.update { it.copy(startDate = date) }

    fun save(onSaved: () -> Unit) {
        val current = _state.value
        val amount = MoneyFormat.parseUserAmount(current.amountText)
        val categoryId = current.categoryId
        if (amount == null || categoryId == null) {
            _state.update { it.copy(error = "Enter an amount and choose a category.") }
            return
        }
        viewModelScope.launch {
            try {
                repository.saveRule(
                    RecurringRule(
                        id = ruleId,
                        amountMinor = amount,
                        currency = current.currency,
                        categoryId = categoryId,
                        note = current.note,
                        frequency = current.frequency,
                        startDate = current.startDate,
                    ),
                )
                onSaved()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _state.update { it.copy(error = error.message ?: "Could not save.") }
            }
        }
    }
}

@Composable
fun ruleFormViewModel(ruleId: Long): RuleFormViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(
        key = "rule-$ruleId",
        factory = AppViewModelFactory { RuleFormViewModel(repository, ruleId) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleFormScreen(
    ruleId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RuleFormViewModel = ruleFormViewModel(ruleId),
) {
    val state by viewModel.state.collectAsState()
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (ruleId == 0L) "New recurring expense" else "Edit rule") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
        if (!state.loaded) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else if (state.missing) {
            Text("That rule is no longer here.", modifier = Modifier.padding(16.dp))
        } else {
            Column(
                modifier = Modifier
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AmountField(state.amountText, viewModel::setAmount, currency = state.currency)
                Text("Category")
                CategoryMenu(state.categories, state.categoryId, viewModel::setCategory)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    RecurrenceFrequency.entries.forEachIndexed { index, frequency ->
                        SegmentedButton(
                            selected = state.frequency == frequency,
                            onClick = { viewModel.setFrequency(frequency) },
                            shape = SegmentedButtonDefaults.itemShape(index, RecurrenceFrequency.entries.size),
                        ) {
                            Text(if (frequency == RecurrenceFrequency.WEEKLY) "Weekly" else "Monthly")
                        }
                    }
                }
                Text("Start date")
                DateField(state.startDate, viewModel::setStart)
                OutlinedTextField(
                    value = state.note,
                    onValueChange = viewModel::setNote,
                    label = { Text("Note") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Marking a date paid creates a real expense linked to this rule. Nothing is created until you do that.",
                    style = MaterialTheme.typography.bodySmall,
                )
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = { viewModel.save(onBack) }, modifier = Modifier.fillMaxWidth()) { Text("Save rule") }
            }
        }
    }
}
