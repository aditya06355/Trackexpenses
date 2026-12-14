package com.trackexpenses.app.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.trackexpenses.app.data.local.AppDatabase
import com.trackexpenses.app.data.local.BudgetSettingsEntity
import com.trackexpenses.app.data.local.CategoryBudgetEntity
import com.trackexpenses.app.data.local.CategoryEntity
import com.trackexpenses.app.data.local.ExpenseEntity
import com.trackexpenses.app.data.local.PendingCaptureEntity
import com.trackexpenses.app.data.local.RecurringRuleEntity
import com.trackexpenses.app.domain.model.BudgetPeriodType
import com.trackexpenses.app.domain.model.BudgetState
import com.trackexpenses.app.domain.model.Category
import com.trackexpenses.app.domain.model.CategoryDeleteResult
import com.trackexpenses.app.domain.model.Expense
import com.trackexpenses.app.domain.model.ExpenseSource
import com.trackexpenses.app.domain.model.PendingCapture
import com.trackexpenses.app.domain.model.RecurrenceFrequency
import com.trackexpenses.app.domain.model.RecurringRule
import com.trackexpenses.app.domain.parser.ParsedExpenseDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

class ExpenseRepository(private val db: AppDatabase) {
    private val categories = db.categoryDao()
    private val expenses = db.expenseDao()
    private val rules = db.recurringDao()
    private val budgets = db.budgetDao()
    private val pending = db.pendingDao()
    private val seedMutex = Mutex()

    fun observeCategories(): Flow<List<Category>> = categories.observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeExpenses(): Flow<List<Expense>> = expenses.observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeRules(): Flow<List<RecurringRule>> = rules.observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observePending(): Flow<List<PendingCapture>> = pending.observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeBudget(): Flow<BudgetState> {
        return combine(budgets.observeSettings(), budgets.observeCategoryBudgets()) { settings, rows ->
            BudgetState(
                period = settings?.period?.let { runCatching { BudgetPeriodType.valueOf(it) }.getOrNull() }
                    ?: BudgetPeriodType.MONTHLY,
                overallMinor = settings?.overallAmountMinor ?: 0L,
                categoryMinor = rows.associate { it.categoryId to it.amountMinor },
            )
        }
    }

    suspend fun getCategories(): List<Category> = observeCategories().first()

    suspend fun getExpense(id: Long): Expense? = expenses.get(id)?.toDomain()

    suspend fun getRule(id: Long): RecurringRule? = rules.get(id)?.toDomain()

    suspend fun getBudget(): BudgetState = observeBudget().first()

    suspend fun getPending(id: Long): PendingCapture? = pending.get(id)?.toDomain()

    suspend fun ensureSeeded() {
        seedMutex.withLock {
            if (categories.count() == 0) {
                val now = System.currentTimeMillis()
                listOf("Food", "Transport", "Shopping", "Bills", "Entertainment", "Health", "Other").forEach { name ->
                    categories.insert(CategoryEntity(name = name, createdAt = now))
                }
            }
            if (budgets.getSettings() == null) {
                budgets.upsertSettings(
                    BudgetSettingsEntity(
                        period = BudgetPeriodType.MONTHLY.name,
                        overallAmountMinor = 0L,
                    ),
                )
            }
        }
    }

    suspend fun addCategory(name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter a category name." }
        require(trimmed.length <= 40) { "Use 40 characters or fewer." }
        require(categories.findByName(trimmed) == null) { "That category already exists." }
        categories.insert(CategoryEntity(name = trimmed, createdAt = System.currentTimeMillis()))
    }

    suspend fun renameCategory(id: Long, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter a category name." }
        require(trimmed.length <= 40) { "Use 40 characters or fewer." }
        val current = categories.get(id) ?: error("Category not found.")
        val clash = categories.findByName(trimmed)
        require(clash == null || clash.id == id) { "That category already exists." }
        categories.update(current.copy(name = trimmed))
    }

    suspend fun deleteCategory(id: Long): CategoryDeleteResult {
        if (categories.get(id) == null) return CategoryDeleteResult.NotFound
        val expenseCount = expenses.countForCategory(id)
        val ruleCount = rules.countForCategory(id)
        if (expenseCount > 0 || ruleCount > 0) {
            return CategoryDeleteResult.InUse("Move or delete expenses and recurring rules in this category first.")
        }
        budgets.deleteCategoryBudget(id)
        categories.delete(id)
        return CategoryDeleteResult.Deleted
    }

    suspend fun saveExpense(expense: Expense): Long {
        require(expense.amountMinor > 0) { "Enter an amount greater than zero." }
        require(categories.get(expense.categoryId) != null) { "Choose a category." }
        val note = expense.note?.trim()?.take(200)?.ifEmpty { null }
        val entity = ExpenseEntity(
            id = expense.id,
            amountMinor = expense.amountMinor,
            currency = expense.currency.ifBlank { "INR" },
            categoryId = expense.categoryId,
            dateEpochDay = expense.date.toEpochDay(),
            note = note,
            source = expense.source.name,
            recurringRuleId = expense.recurringRuleId,
            createdAt = if (expense.createdAt == 0L) System.currentTimeMillis() else expense.createdAt,
        )
        return if (expense.id == 0L) expenses.insert(entity) else {
            expenses.update(entity)
            expense.id
        }
    }

    suspend fun deleteExpense(id: Long) {
        expenses.delete(id)
    }

    suspend fun saveRule(rule: RecurringRule): Long {
        require(rule.amountMinor > 0) { "Enter an amount greater than zero." }
        require(categories.get(rule.categoryId) != null) { "Choose a category." }
        val entity = RecurringRuleEntity(
            id = rule.id,
            amountMinor = rule.amountMinor,
            currency = rule.currency.ifBlank { "INR" },
            categoryId = rule.categoryId,
            note = rule.note?.trim()?.take(200)?.ifEmpty { null },
            frequency = rule.frequency.name,
            startEpochDay = rule.startDate.toEpochDay(),
        )
        return if (rule.id == 0L) rules.insert(entity) else {
            rules.update(entity)
            rule.id
        }
    }

    suspend fun deleteRule(id: Long) {
        rules.delete(id)
    }

    suspend fun markOccurrencePaid(ruleId: Long, date: LocalDate): Boolean {
        val rule = rules.get(ruleId) ?: return false
        val entity = ExpenseEntity(
            amountMinor = rule.amountMinor,
            currency = rule.currency,
            categoryId = rule.categoryId,
            dateEpochDay = date.toEpochDay(),
            note = rule.note,
            source = ExpenseSource.RECURRING.name,
            recurringRuleId = rule.id,
            createdAt = System.currentTimeMillis(),
        )
        return try {
            expenses.insert(entity)
            true
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            val constraint = error is SQLiteConstraintException || error.cause is SQLiteConstraintException
            if (constraint) false else throw error
        }
    }

    suspend fun saveBudget(period: BudgetPeriodType, overallMinor: Long, categoryMinor: Map<Long, Long>) {
        require(overallMinor >= 0) { "Budget cannot be negative." }
        db.withTransaction {
            budgets.upsertSettings(
                BudgetSettingsEntity(
                    period = period.name,
                    overallAmountMinor = overallMinor,
                ),
            )
            val existing = budgets.getCategoryBudgets().map { it.categoryId }.toSet()
            val next = categoryMinor.filterValues { it > 0 }
            existing.filter { it !in next }.forEach { budgets.deleteCategoryBudget(it) }
            next.forEach { (categoryId, amount) ->
                budgets.upsertCategoryBudget(CategoryBudgetEntity(categoryId = categoryId, amountMinor = amount))
            }
        }
    }

    suspend fun savePending(draft: ParsedExpenseDraft): Long {
        val raw = draft.rawText.take(8000)
        pending.findByRaw(raw)?.let { return it.id }
        return pending.insert(
            PendingCaptureEntity(
                amountMinor = draft.amountMinor,
                currency = draft.currency,
                merchant = draft.merchant?.take(80),
                dateEpochDay = draft.date?.toEpochDay(),
                source = draft.source.name,
                rawText = raw,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun discardPending(id: Long) {
        pending.delete(id)
    }

    suspend fun confirmPending(
        pendingId: Long,
        amountMinor: Long,
        currency: String,
        categoryId: Long,
        date: LocalDate,
        note: String?,
    ): Long {
        require(amountMinor > 0) { "Enter an amount greater than zero." }
        require(categories.get(categoryId) != null) { "Choose a category." }
        return db.withTransaction {
            val draft = pending.get(pendingId) ?: error("That draft is no longer here.")
            val id = expenses.insert(
                ExpenseEntity(
                    amountMinor = amountMinor,
                    currency = currency.ifBlank { draft.currency },
                    categoryId = categoryId,
                    dateEpochDay = date.toEpochDay(),
                    note = note?.trim()?.take(200)?.ifEmpty { null },
                    source = draft.source,
                    recurringRuleId = null,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            pending.delete(pendingId)
            id
        }
    }
}

private fun CategoryEntity.toDomain() = Category(id = id, name = name)

private fun ExpenseEntity.toDomain() = Expense(
    id = id,
    amountMinor = amountMinor,
    currency = currency,
    categoryId = categoryId,
    date = LocalDate.ofEpochDay(dateEpochDay),
    note = note,
    source = ExpenseSource.valueOf(source),
    recurringRuleId = recurringRuleId,
    createdAt = createdAt,
)

private fun RecurringRuleEntity.toDomain() = RecurringRule(
    id = id,
    amountMinor = amountMinor,
    currency = currency,
    categoryId = categoryId,
    note = note,
    frequency = RecurrenceFrequency.valueOf(frequency),
    startDate = LocalDate.ofEpochDay(startEpochDay),
)

private fun PendingCaptureEntity.toDomain() = PendingCapture(
    id = id,
    amountMinor = amountMinor,
    currency = currency,
    merchant = merchant,
    date = dateEpochDay?.let { LocalDate.ofEpochDay(it) },
    source = ExpenseSource.valueOf(source),
    rawText = rawText,
    createdAt = createdAt,
)
