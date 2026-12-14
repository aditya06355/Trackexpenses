package com.trackexpenses.app.ui.expense

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.trackexpenses.app.domain.model.ExpenseSource
import com.trackexpenses.app.domain.money.MoneyFormat
import com.trackexpenses.app.ui.components.AmountField
import com.trackexpenses.app.ui.components.CategoryMenu
import com.trackexpenses.app.ui.components.ConfirmDeleteDialog
import com.trackexpenses.app.ui.components.DateField
import com.trackexpenses.app.ui.format.sourceLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ExpenseFormState(
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val amountText: String = "",
    val currency: String = "INR",
    val categoryId: Long? = null,
    val categories: List<Category> = emptyList(),
    val date: LocalDate = LocalDate.now(),
    val note: String = "",
    val source: ExpenseSource = ExpenseSource.MANUAL,
    val recurringRuleId: Long? = null,
    val createdAt: Long = 0,
    val error: String? = null,
)

class ExpenseFormViewModel(
    private val repository: ExpenseRepository,
    private val expenseId: Long,
) : ViewModel() {
    private val _state = MutableStateFlow(ExpenseFormState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val categories = repository.getCategories()
            if (expenseId == 0L) {
                _state.value = ExpenseFormState(
                    loaded = true,
                    categories = categories,
                    categoryId = categories.firstOrNull()?.id,
                )
            } else {
                val expense = repository.getExpense(expenseId)
                if (expense == null) {
                    _state.value = ExpenseFormState(loaded = true, missing = true, categories = categories)
                } else {
                    _state.value = ExpenseFormState(
                        loaded = true,
                        amountText = MoneyFormat.toInput(expense.amountMinor),
                        currency = expense.currency,
                        categoryId = expense.categoryId,
                        categories = categories,
                        date = expense.date,
                        note = expense.note.orEmpty(),
                        source = expense.source,
                        recurringRuleId = expense.recurringRuleId,
                        createdAt = expense.createdAt,
                    )
                }
            }
        }
    }

    fun setAmount(value: String) = _state.update { it.copy(amountText = value, error = null) }
    fun setCategory(id: Long) = _state.update { it.copy(categoryId = id, error = null) }
    fun setDate(date: LocalDate) = _state.update { it.copy(date = date) }
    fun setNote(value: String) = _state.update { it.copy(note = value.take(200)) }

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
                repository.saveExpense(
                    Expense(
                        id = expenseId,
                        amountMinor = amount,
                        currency = current.currency,
                        categoryId = categoryId,
                        date = current.date,
                        note = current.note,
                        source = current.source,
                        recurringRuleId = current.recurringRuleId,
                        createdAt = current.createdAt,
                    ),
                )
                onSaved()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _state.update { it.copy(error = error.message ?: "Could not save.") }
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteExpense(expenseId)
            onDeleted()
        }
    }
}

@Composable
fun expenseFormViewModel(expenseId: Long): ExpenseFormViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(
        key = "expense-$expenseId",
        factory = AppViewModelFactory { ExpenseFormViewModel(repository, expenseId) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseFormScreen(
    expenseId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExpenseFormViewModel = expenseFormViewModel(expenseId),
) {
    val state by viewModel.state.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (expenseId == 0L) "Add expense" else "Edit expense") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                if (expenseId != 0L && !state.missing) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
                }
            },
        )
        if (!state.loaded) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else if (state.missing) {
            Text("That expense is no longer here.", modifier = Modifier.padding(16.dp))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(sourceLabel(state.source), style = MaterialTheme.typography.labelLarge)
                AmountField(value = state.amountText, onValueChange = viewModel::setAmount, currency = state.currency)
                Text("Category", style = MaterialTheme.typography.labelLarge)
                CategoryMenu(state.categories, state.categoryId, viewModel::setCategory)
                Text("Date", style = MaterialTheme.typography.labelLarge)
                DateField(state.date, viewModel::setDate)
                OutlinedTextField(
                    value = state.note,
                    onValueChange = viewModel::setNote,
                    label = { Text("Note") },
                    modifier = Modifier.fillMaxWidth(),
                )
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = { viewModel.save(onBack) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save")
                }
            }
        }
    }
    if (confirmDelete) {
        com.trackexpenses.app.ui.components.ConfirmDeleteDialog(
            title = "Delete expense?",
            body = "This removes it from your list and from the current budget.",
            onConfirm = {
                confirmDelete = false
                viewModel.delete(onBack)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
