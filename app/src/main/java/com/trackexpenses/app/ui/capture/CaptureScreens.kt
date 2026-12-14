package com.trackexpenses.app.ui.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trackexpenses.app.data.repository.ExpenseRepository
import com.trackexpenses.app.data.sms.SmsInboxReader
import com.trackexpenses.app.di.AppViewModelFactory
import com.trackexpenses.app.di.LocalAppContainer
import com.trackexpenses.app.domain.model.Category
import com.trackexpenses.app.domain.model.ExpenseSource
import com.trackexpenses.app.domain.model.PendingCapture
import com.trackexpenses.app.domain.money.MoneyFormat
import com.trackexpenses.app.domain.parser.EmailExpenseParser
import com.trackexpenses.app.domain.parser.ParsedExpenseDraft
import com.trackexpenses.app.domain.parser.SmsExpenseParser
import com.trackexpenses.app.ui.components.AmountField
import com.trackexpenses.app.ui.components.CategoryMenu
import com.trackexpenses.app.ui.components.DateField
import com.trackexpenses.app.ui.format.formatDate
import com.trackexpenses.app.ui.format.sourceLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class SmsCandidate(val address: String, val draft: ParsedExpenseDraft)

data class CaptureUiState(
    val pending: List<PendingCapture> = emptyList(),
    val candidates: List<SmsCandidate> = emptyList(),
    val scanning: Boolean = false,
    val message: String? = null,
)

class CaptureViewModel(private val repository: ExpenseRepository) : ViewModel() {
    private val _state = MutableStateFlow(CaptureUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            repository.observePending().collect { pending ->
                _state.update { it.copy(pending = pending) }
            }
        }
    }

    fun setMessage(message: String?) = _state.update { it.copy(message = message) }

    fun scan(reader: SmsInboxReader) {
        viewModelScope.launch {
            _state.update { it.copy(scanning = true, message = null) }
            val result = withContext(Dispatchers.IO) { runCatching { reader.readRecent() } }
            val messages = result.getOrNull()
            if (messages == null) {
                _state.update {
                    it.copy(scanning = false, message = "Couldn't read SMS. You can still paste a message below.")
                }
                return@launch
            }
            val candidates = messages.mapNotNull { sms ->
                SmsExpenseParser.parse(sms.body, fallbackDate = sms.receivedAt)?.let { draft ->
                    SmsCandidate(sms.address, draft)
                }
            }
            _state.update {
                it.copy(
                    scanning = false,
                    candidates = candidates,
                    message = if (candidates.isEmpty()) "No debit messages in the latest 50 SMS." else null,
                )
            }
        }
    }

    fun stage(draft: ParsedExpenseDraft, onReady: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repository.savePending(draft)
            onReady(id)
        }
    }

    fun discard(id: Long) {
        viewModelScope.launch { repository.discardPending(id) }
    }
}

@Composable
fun captureViewModel(): CaptureViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(factory = AppViewModelFactory { CaptureViewModel(repository) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    onConfirm: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CaptureViewModel = captureViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var watching by remember { mutableStateOf(container.smsWatch.isEnabled()) }
    var smsPaste by remember { mutableStateOf("") }
    var emailPaste by remember { mutableStateOf("") }
    val readSms = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.scan(container.smsReader) else {
            viewModel.setMessage("SMS permission was denied. Paste a message instead.")
        }
    }
    val watchPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val smsGranted = result[Manifest.permission.RECEIVE_SMS] == true
        if (smsGranted) {
            container.smsWatch.setEnabled(true)
            watching = true
            val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                result[Manifest.permission.POST_NOTIFICATIONS] == true
            viewModel.setMessage(
                if (notificationsGranted) {
                    "Incoming debit SMS will wait here until you confirm."
                } else {
                    "Alerts are on. Enable notifications if you also want a confirm prompt."
                },
            )
        } else {
            container.smsWatch.setEnabled(false)
            watching = false
            viewModel.setMessage("Incoming SMS stays off without permission. Paste still works.")
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.viewModelScopeLaunchImport(context, uri, onConfirm)
    }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && container.smsWatch.isEnabled()) container.smsWatch.setEnabled(false)
        watching = container.smsWatch.isEnabled()
    }
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Capture") })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Nothing is saved as an expense until you confirm it.", style = MaterialTheme.typography.bodyMedium)
            if (state.pending.isNotEmpty()) {
                Text("Waiting for confirmation", style = MaterialTheme.typography.titleMedium)
                state.pending.forEach { item ->
                    PendingCard(
                        item = item,
                        onOpen = { onConfirm(item.id) },
                        onDiscard = { viewModel.discard(item.id) },
                    )
                }
            }
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("SMS") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Email") })
            }
            if (tab == 0) {
                SmsPane(
                    watching = watching,
                    scanning = state.scanning,
                    candidates = state.candidates,
                    paste = smsPaste,
                    onPaste = { smsPaste = it },
                    onToggleWatch = { enable ->
                        if (enable) {
                            val permissions = buildList {
                                add(Manifest.permission.RECEIVE_SMS)
                                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            watchPermissions.launch(permissions.toTypedArray())
                        } else {
                            container.smsWatch.setEnabled(false)
                            watching = false
                        }
                    },
                    onScan = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) viewModel.scan(container.smsReader) else readSms.launch(Manifest.permission.READ_SMS)
                    },
                    onUseDraft = { draft -> viewModel.stage(draft, onConfirm) },
                    onParsePaste = {
                        val draft = SmsExpenseParser.parse(smsPaste, fallbackDate = LocalDate.now())
                        if (draft == null) {
                            viewModel.setMessage("That message doesn't look like a debit.")
                        } else {
                            viewModel.stage(draft, onConfirm)
                        }
                    },
                )
            } else {
                EmailPane(
                    paste = emailPaste,
                    onPaste = { emailPaste = it },
                    onParse = {
                        val draft = EmailExpenseParser.parsePlainText(emailPaste, fallbackDate = LocalDate.now())
                        if (draft == null) {
                            viewModel.setMessage("No expense found in that text.")
                        } else {
                            viewModel.stage(draft, onConfirm)
                        }
                    },
                    onImport = {
                        importFile.launch(arrayOf("message/rfc822", "text/plain", "application/octet-stream", "*/*"))
                    },
                )
            }
            state.message?.let { Text(it) }
        }
    }
}

private fun CaptureViewModel.viewModelScopeLaunchImport(
    context: Context,
    uri: Uri,
    onConfirm: (Long) -> Unit,
) {
    viewModelScope.launch {
        val name = displayName(context, uri)
        val text = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }
        if (text.isNullOrBlank()) {
            setMessage("That file was empty.")
            return@launch
        }
        val draft = withContext(Dispatchers.Default) {
            EmailExpenseParser.parseImported(name, text.take(1_000_000))
        }
        if (draft == null) setMessage("No expense found in that file.") else stage(draft, onConfirm)
    }
}

private fun displayName(context: Context, uri: Uri): String? {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?: return null
    cursor.use {
        if (!it.moveToFirst()) return null
        return it.getString(0)
    }
}

@Composable
private fun PendingCard(item: PendingCapture, onOpen: () -> Unit, onDiscard: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(MoneyFormat.format(item.amountMinor, item.currency), style = MaterialTheme.typography.titleMedium)
            Text(item.merchant ?: "No merchant")
            Text(
                "${sourceLabel(item.source)} · ${item.date?.let { formatDate(it) } ?: "Date not found"}",
                style = MaterialTheme.typography.bodySmall,
            )
            Row {
                TextButton(onClick = onOpen) { Text("Review") }
                TextButton(onClick = onDiscard) { Text("Discard") }
            }
        }
    }
}

@Composable
private fun SmsPane(
    watching: Boolean,
    scanning: Boolean,
    candidates: List<SmsCandidate>,
    paste: String,
    onPaste: (String) -> Unit,
    onToggleWatch: (Boolean) -> Unit,
    onScan: () -> Unit,
    onUseDraft: (ParsedExpenseDraft) -> Unit,
    onParsePaste: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Scan and incoming alerts ask for SMS access only when you turn them on. A parsed message is not an expense until you confirm it. If the phone won't grant SMS access, paste the text instead.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Watch incoming SMS")
                Text("Saves a draft only. You still confirm.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = watching, onCheckedChange = onToggleWatch)
        }
        Button(onClick = onScan, enabled = !scanning) {
            Text(if (scanning) "Scanning…" else "Scan recent SMS")
        }
        candidates.forEach { candidate ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(MoneyFormat.format(candidate.draft.amountMinor, candidate.draft.currency))
                    Text(candidate.draft.merchant ?: candidate.address.ifBlank { "Unknown sender" })
                    Text(
                        candidate.draft.date?.let { formatDate(it) } ?: "No date in the message",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { onUseDraft(candidate.draft) }) { Text("Review") }
                }
            }
        }
        OutlinedTextField(
            value = paste,
            onValueChange = onPaste,
            label = { Text("Paste an SMS") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )
        OutlinedButton(onClick = onParsePaste, enabled = paste.isNotBlank()) { Text("Parse pasted SMS") }
    }
}

@Composable
private fun EmailPane(
    paste: String,
    onPaste: (String) -> Unit,
    onParse: () -> Unit,
    onImport: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Paste a receipt or bank alert, or import a .eml or text file. This version does not connect to Gmail or any other mailbox.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = paste,
            onValueChange = onPaste,
            label = { Text("Paste an email") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
        )
        Button(onClick = onParse, enabled = paste.isNotBlank()) { Text("Parse pasted email") }
        OutlinedButton(onClick = onImport) { Text("Import .eml or text file") }
    }
}

data class ConfirmUiState(
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val amountText: String = "",
    val currency: String = "INR",
    val note: String = "",
    val date: LocalDate = LocalDate.now(),
    val parsedDate: Boolean = false,
    val categoryId: Long? = null,
    val categories: List<Category> = emptyList(),
    val source: ExpenseSource = ExpenseSource.SMS,
    val rawText: String = "",
    val error: String? = null,
)

class ConfirmViewModel(
    private val repository: ExpenseRepository,
    private val pendingId: Long,
) : ViewModel() {
    private val _state = MutableStateFlow(ConfirmUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val categories = repository.getCategories()
            val pending = repository.getPending(pendingId)
            if (pending == null) {
                _state.value = ConfirmUiState(loaded = true, missing = true, categories = categories)
            } else {
                _state.value = ConfirmUiState(
                    loaded = true,
                    amountText = MoneyFormat.toInput(pending.amountMinor),
                    currency = pending.currency,
                    note = pending.merchant.orEmpty(),
                    date = pending.date ?: LocalDate.now(),
                    parsedDate = pending.date != null,
                    categories = categories,
                    source = pending.source,
                    rawText = pending.rawText,
                )
            }
        }
    }

    fun setAmount(value: String) = _state.update { it.copy(amountText = value, error = null) }
    fun setNote(value: String) = _state.update { it.copy(note = value.take(200)) }
    fun setDate(date: LocalDate) = _state.update { it.copy(date = date, parsedDate = true) }
    fun setCategory(id: Long) = _state.update { it.copy(categoryId = id, error = null) }

    fun save(onDone: () -> Unit) {
        val current = _state.value
        val amount = MoneyFormat.parseUserAmount(current.amountText)
        val categoryId = current.categoryId
        if (amount == null || categoryId == null) {
            _state.update { it.copy(error = "Enter an amount and choose a category.") }
            return
        }
        viewModelScope.launch {
            try {
                repository.confirmPending(
                    pendingId = pendingId,
                    amountMinor = amount,
                    currency = current.currency,
                    categoryId = categoryId,
                    date = current.date,
                    note = current.note,
                )
                onDone()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                _state.update { it.copy(error = error.message ?: "Could not save.") }
            }
        }
    }

    fun discard(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.discardPending(pendingId)
            onDone()
        }
    }
}

@Composable
fun confirmViewModel(pendingId: Long): ConfirmViewModel {
    val repository = LocalAppContainer.current.repository
    return viewModel(
        key = "confirm-$pendingId",
        factory = AppViewModelFactory { ConfirmViewModel(repository, pendingId) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmScreen(
    pendingId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConfirmViewModel = confirmViewModel(pendingId),
) {
    val state by viewModel.state.collectAsState()
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Confirm expense") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
        if (!state.loaded) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else if (state.missing) {
            Text("That draft is no longer here.", modifier = Modifier.padding(16.dp))
        } else {
            Column(
                modifier = Modifier
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Not saved yet. Check the details, then save or discard.")
                Text(sourceLabel(state.source), style = MaterialTheme.typography.labelLarge)
                if (!state.parsedDate) Text("No date was found, so today is selected.")
                AmountField(state.amountText, viewModel::setAmount, currency = state.currency)
                Text("Category")
                CategoryMenu(state.categories, state.categoryId, viewModel::setCategory)
                Text("Date")
                DateField(state.date, viewModel::setDate)
                OutlinedTextField(
                    value = state.note,
                    onValueChange = viewModel::setNote,
                    label = { Text("Note") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.rawText.isNotBlank()) {
                    Text("Original message", style = MaterialTheme.typography.titleSmall)
                    Text(state.rawText.take(1500), style = MaterialTheme.typography.bodySmall)
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = { viewModel.save(onBack) },
                    enabled = state.categoryId != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save expense") }
                OutlinedButton(onClick = { viewModel.discard(onBack) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Discard")
                }
            }
        }
    }
}
