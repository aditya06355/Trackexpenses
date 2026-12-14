package com.trackexpenses.app.ui.budget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trackexpenses.app.data.repository.ExpenseRepository
import com.trackexpenses.app.di.AppViewModelFactory
import com.trackexpenses.app.di.LocalAppContainer
import com.trackexpenses.app.domain.budget.BudgetMath
import com.trackexpenses.app.domain.budget.ExpenseAmount
import com.trackexpenses.app.domain.model.BudgetPeriodType
import com.trackexpenses.app.domain.model.Category
import com.trackexpenses.app.domain.model.Expense
import com.trackexpenses.app.domain.money.MoneyFormat
import com.trackexpenses.app.ui.components.AmountField
import com.trackexpenses.app.ui.format.periodTitle
import com.trackexpenses.app.ui.format.rangeLabel
import com.trackexpenses.app.ui.format.remainingLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class BudgetUiState(
    val loaded: Boolean = false,
    val period: BudgetPeriodType = BudgetPeriodType.MONTHLY,
    val overallText: String = "",
    val categories: List<Category> = emptyList(),
    val categoryText: Map<Long, String> = emptyMap(),
    val expenses: List<Expense> = emptyList(),
    val message: String? = null,
)

class BudgetViewModel(private val repository: ExpenseRepository) : ViewModel() {
    private val _state = MutableStateFlow(BudgetUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val budget = repository.getBudget()
            val categories = repository.getCategories()
            _state.value = BudgetUiState(
                loaded = true,
                period = budget.period,
                overallText = if (budget.overallMinor == 0L) "" else MoneyFormat.toInput(budget.overallMinor),
                categories = categories,
                categoryText = categories.associate { category ->
                    category.id to (budget.categoryMinor[category.id]?.let { MoneyFormat.toInput(it) } ?: "")
                },
            )
            launch {
                repository.observeExpenses().collect { expenses ->
                    _state.update { it.copy(expenses = expenses) }
                }
            }
            launch {
                repository.observeCategories().collect { latest ->
                    _state.update { current ->
                        val texts = current.categoryText.toMutableMap()
                        latest.forEach { category -> if (category.id !in texts) texts[category.id] = "" }
                        val ids = latest.map { it.id }.toSet()
                        current.copy(categories = latest, categoryText = texts.filterKeys { it in ids })
                    }
                }
            }
        }
    }

    fun setPeriod(period: BudgetPeriodType) = _state.update { it.copy(period = period, message = null) }
    fun setOverall(value: String) = _state.update { it.copy(overallText = value, message = null) }
    fun setCategoryAmount(id: Long, value: String) {
        _state.update { current ->
            current.copy(categoryText = current.categoryText + (id to value), message = null)
        }
    }

    fun save() {
        val current = _state.value
        val overall = if (current.overallText.isBlank()) 0L else MoneyFormat.parseUserAmount(current.overallText)
        if (current.overallText.isNotBlank() && overall == null) {
            _state.update { it.copy(message = "Enter a valid overall budget.") }
            return
        }
        val categoryAmounts = mutableMapOf<Long, Long>()
        for ((id, text) in current.categoryText) {
            if (text.isBlank()) continue
            val amount = MoneyFormat.parseUserAmount(text)
            if (amount == null) {
                _state.update { it.copy(message = "Check the category amounts.") }
                return
            }
            categoryAmounts[id] = amount
        }
        viewModelScope.launch {
            try {
                repository.saveBudget(current.period, overall ?: 0L, categoryAmounts)
                _state.update { it.copy(message = "Budget saved.") }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _state.update { it.copy(message = error.message ?: "Could not save.") }
            }
        }
    }
}

@Composable
fun budgetViewModel(): BudgetViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(factory = AppViewModelFactory { BudgetViewModel(repository) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(
    modifier: Modifier = Modifier,
    viewModel: BudgetViewModel = budgetViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val today = LocalDate.now()
    val range = BudgetMath.periodContaining(state.period, today)
    val inr = state.expenses.filter { it.currency == "INR" && range.contains(it.date) }
    val amounts = inr.map { ExpenseAmount(it.amountMinor, it.categoryId, it.date) }
    val spent = BudgetMath.spentMinor(amounts, range)
    val overall = if (state.overallText.isBlank()) 0L else MoneyFormat.parseUserAmount(state.overallText) ?: 0L
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Budget") })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Weeks run Monday to Sunday. Category budgets use the same period as the overall budget.")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                BudgetPeriodType.entries.forEachIndexed { index, period ->
                    SegmentedButton(
                        selected = state.period == period,
                        onClick = { viewModel.setPeriod(period) },
                        shape = SegmentedButtonDefaults.itemShape(index, BudgetPeriodType.entries.size),
                    ) {
                        Text(if (period == BudgetPeriodType.WEEKLY) "Weekly" else "Monthly")
                    }
                }
            }
            Text(periodTitle(state.period), style = MaterialTheme.typography.titleMedium)
            Text(rangeLabel(state.period, range), style = MaterialTheme.typography.bodySmall)
            SummaryCard(spent = spent, budget = overall)
            AmountField(
                value = state.overallText,
                onValueChange = viewModel::setOverall,
                label = "Overall budget",
            )
            Text("Category budgets", style = MaterialTheme.typography.titleMedium)
            Text(
                "Leave a category blank if you only want the overall budget.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.categories.forEach { category ->
                val categorySpent = BudgetMath.spentMinor(amounts, range, category.id)
                val text = state.categoryText[category.id].orEmpty()
                val categoryBudget = if (text.isBlank()) null else MoneyFormat.parseUserAmount(text)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(category.name, style = MaterialTheme.typography.titleSmall)
                        Text("Spent ${MoneyFormat.format(categorySpent, "INR")}")
                        if (categoryBudget != null) {
                            Text(remainingLabel(categoryBudget - categorySpent))
                        }
                        AmountField(
                            value = text,
                            onValueChange = { viewModel.setCategoryAmount(category.id, it) },
                            label = "${category.name} budget",
                        )
                    }
                }
            }
            state.message?.let { Text(it) }
            Button(onClick = viewModel::save, enabled = state.loaded, modifier = Modifier.fillMaxWidth()) {
                Text("Save budget")
            }
        }
    }
}

@Composable
private fun SummaryCard(spent: Long, budget: Long) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Spent ${MoneyFormat.format(spent, "INR")}", style = MaterialTheme.typography.headlineSmall)
            if (budget > 0) {
                LinearProgressIndicator(
                    progress = { (spent.toFloat() / budget.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (spent > budget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Text("Budget ${MoneyFormat.format(budget, "INR")}")
                Text(remainingLabel(budget - spent))
            } else {
                Text("No overall budget yet")
            }
        }
    }
}
