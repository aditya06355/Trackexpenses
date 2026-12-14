package com.trackexpenses.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trackexpenses.app.data.repository.ExpenseRepository
import com.trackexpenses.app.di.AppViewModelFactory
import com.trackexpenses.app.di.LocalAppContainer
import com.trackexpenses.app.domain.budget.BudgetMath
import com.trackexpenses.app.domain.budget.ExpenseAmount
import com.trackexpenses.app.domain.model.BudgetState
import com.trackexpenses.app.domain.model.Category
import com.trackexpenses.app.domain.model.Expense
import com.trackexpenses.app.domain.money.MoneyFormat
import com.trackexpenses.app.ui.components.ConfirmDeleteDialog
import com.trackexpenses.app.ui.format.formatDate
import com.trackexpenses.app.ui.format.periodTitle
import com.trackexpenses.app.ui.format.rangeLabel
import com.trackexpenses.app.ui.format.remainingLabel
import com.trackexpenses.app.ui.format.sourceLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class HomeUiState(
    val items: List<ExpenseRow> = emptyList(),
    val categories: List<Category> = emptyList(),
    val selectedCategoryId: Long? = null,
    val budgetTitle: String = "",
    val budgetRange: String = "",
    val budgetMinor: Long = 0,
    val spentMinor: Long = 0,
    val hasOtherCurrency: Boolean = false,
)

data class ExpenseRow(
    val expense: Expense,
    val categoryName: String,
)

class HomeViewModel(private val repository: ExpenseRepository) : ViewModel() {
    private val selectedCategoryId = MutableStateFlow<Long?>(null)

    val state = combine(
        repository.observeExpenses(),
        repository.observeCategories(),
        repository.observeBudget(),
        selectedCategoryId,
    ) { expenses, categories, budget, selected ->
        homeState(expenses, categories, budget, selected, LocalDate.now())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        viewModelScope.launch { repository.ensureSeeded() }
    }

    fun selectCategory(id: Long?) {
        selectedCategoryId.value = id
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.deleteExpense(id) }
    }
}

private fun homeState(
    expenses: List<Expense>,
    categories: List<Category>,
    budget: BudgetState,
    selectedId: Long?,
    today: LocalDate,
): HomeUiState {
    val names = categories.associate { it.id to it.name }
    val selected = selectedId?.takeIf { id -> categories.any { it.id == id } }
    val visible = expenses.filter { selected == null || it.categoryId == selected }
    val range = BudgetMath.periodContaining(budget.period, today)
    val inPeriod = expenses.filter { it.currency == "INR" && range.contains(it.date) }
    val spent = BudgetMath.spentMinor(
        inPeriod.map { ExpenseAmount(it.amountMinor, it.categoryId, it.date) },
        range,
    )
    return HomeUiState(
        items = visible.map { ExpenseRow(it, names[it.categoryId] ?: "Category") },
        categories = categories,
        selectedCategoryId = selected,
        budgetTitle = periodTitle(budget.period),
        budgetRange = rangeLabel(budget.period, range),
        budgetMinor = budget.overallMinor,
        spentMinor = spent,
        hasOtherCurrency = expenses.any { it.currency != "INR" && range.contains(it.date) },
    )
}

@Composable
fun homeViewModel(): HomeViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(factory = AppViewModelFactory { HomeViewModel(repository) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onEdit: (Long) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenBudget: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = homeViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var pendingDelete by remember { mutableStateOf<ExpenseRow?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Expenses") },
            actions = { TextButton(onClick = onOpenCategories) { Text("Categories") } },
        )
        BudgetSummaryCard(state = state, onOpenBudget = onOpenBudget, modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = state.selectedCategoryId == null,
                    onClick = { viewModel.selectCategory(null) },
                    label = { Text("All") },
                )
            }
            items(state.categories, key = { it.id }) { category ->
                FilterChip(
                    selected = state.selectedCategoryId == category.id,
                    onClick = { viewModel.selectCategory(category.id) },
                    label = { Text(category.name) },
                )
            }
        }
        if (state.items.isEmpty()) {
            Text(
                text = if (state.selectedCategoryId == null) {
                    "No expenses yet. Add one, or capture it from an SMS or an email."
                } else {
                    "No expenses in this category."
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.items, key = { it.expense.id }) { row ->
                    ExpenseCard(
                        row = row,
                        onEdit = { onEdit(row.expense.id) },
                        onDelete = { pendingDelete = row },
                    )
                }
            }
        }
    }
    pendingDelete?.let { row ->
        ConfirmDeleteDialog(
            title = "Delete expense?",
            body = "Remove ${MoneyFormat.format(row.expense.amountMinor, row.expense.currency)} from ${row.categoryName}.",
            onConfirm = {
                viewModel.delete(row.expense.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun BudgetSummaryCard(
    state: HomeUiState,
    onOpenBudget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth(), onClick = onOpenBudget) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(state.budgetTitle, style = MaterialTheme.typography.titleMedium)
            Text(state.budgetRange, style = MaterialTheme.typography.bodySmall)
            Text(
                "Spent ${MoneyFormat.format(state.spentMinor, "INR")}",
                style = MaterialTheme.typography.headlineSmall,
            )
            if (state.budgetMinor > 0) {
                val progress = (state.spentMinor.toFloat() / state.budgetMinor.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (state.spentMinor > state.budgetMinor) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Text("Budget ${MoneyFormat.format(state.budgetMinor, "INR")}")
                Text(remainingLabel(state.budgetMinor - state.spentMinor))
            } else {
                Text("Set a weekly or monthly budget")
            }
            if (state.hasOtherCurrency) {
                Text(
                    "Amounts in other currencies stay on the list and are not added to this rupee budget.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ExpenseCard(
    row: ExpenseRow,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        MoneyFormat.format(row.expense.amountMinor, row.expense.currency),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(formatDate(row.expense.date), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit expense")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete expense")
                }
            }
            Text(
                row.expense.note?.takeIf { it.isNotBlank() } ?: "No note",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${row.categoryName} · ${sourceLabel(row.expense.source)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}
