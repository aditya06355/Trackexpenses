package com.trackexpenses.app.ui.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import com.trackexpenses.app.domain.model.CategoryDeleteResult
import com.trackexpenses.app.ui.components.ConfirmDeleteDialog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoriesUiState(
    val categories: List<Category> = emptyList(),
    val error: String? = null,
)

class CategoriesViewModel(private val repository: ExpenseRepository) : ViewModel() {
    private val _state = MutableStateFlow(CategoriesUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            repository.observeCategories().collect { categories ->
                _state.update { it.copy(categories = categories) }
            }
        }
    }

    fun add(name: String) = edit { repository.addCategory(name) }

    fun rename(id: Long, name: String) = edit { repository.renameCategory(id, name) }

    fun delete(id: Long) {
        viewModelScope.launch {
            when (val result = repository.deleteCategory(id)) {
                CategoryDeleteResult.Deleted -> _state.update { it.copy(error = null) }
                is CategoryDeleteResult.InUse -> _state.update { it.copy(error = result.reason) }
                CategoryDeleteResult.NotFound -> _state.update { it.copy(error = "Category not found.") }
            }
        }
    }

    private fun edit(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(error = null) }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _state.update { it.copy(error = error.message ?: "Could not update the category.") }
            }
        }
    }
}

@Composable
fun categoriesViewModel(): CategoriesViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(factory = AppViewModelFactory { CategoriesViewModel(repository) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CategoriesViewModel = categoriesViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Category?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Categories") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
        Column(modifier = Modifier.padding(16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it.take(40) },
                label = { Text("New category") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(
                onClick = {
                    viewModel.add(newName)
                    newName = ""
                },
                enabled = newName.isNotBlank(),
            ) { Text("Add category") }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.categories, key = { it.id }) { category ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(category.name, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            renaming = category
                            renameText = category.name
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Rename ${category.name}")
                        }
                        IconButton(onClick = { deleting = category }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete ${category.name}")
                        }
                    }
                }
            }
        }
    }
    renaming?.let { category ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename category") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(40) },
                    singleLine = true,
                    label = { Text("Name") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.rename(category.id, renameText)
                        renaming = null
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { category ->
        ConfirmDeleteDialog(
            title = "Delete ${category.name}?",
            body = "You can delete a category only when no expenses or recurring rules use it.",
            onConfirm = {
                viewModel.delete(category.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}
