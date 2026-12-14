package com.trackexpenses.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.trackexpenses.app.data.sms.CaptureNotifications
import com.trackexpenses.app.ui.budget.BudgetScreen
import com.trackexpenses.app.ui.capture.CaptureScreen
import com.trackexpenses.app.ui.capture.ConfirmScreen
import com.trackexpenses.app.ui.category.CategoriesScreen
import com.trackexpenses.app.ui.expense.ExpenseFormScreen
import com.trackexpenses.app.ui.home.HomeScreen
import com.trackexpenses.app.ui.recurring.RecurringScreen
import com.trackexpenses.app.ui.recurring.RuleFormScreen

private data class TopDestination(val route: String, val label: String)

private val topDestinations = listOf(
    TopDestination("home", "Home"),
    TopDestination("budget", "Budget"),
    TopDestination("recurring", "Recurring"),
    TopDestination("capture", "Capture"),
)

@Composable
fun TrackExpensesNav(initialPendingId: Long) {
    val nav = rememberNavController()
    val activity = LocalContext.current as ComponentActivity
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = route in topDestinations.map { it.route }
    var pendingId by remember { mutableLongStateOf(initialPendingId) }

    LaunchedEffect(pendingId) {
        if (pendingId > 0L) {
            nav.navigate("confirm/$pendingId")
            pendingId = -1L
        }
    }
    DisposableEffect(activity, nav) {
        val listener = { incoming: android.content.Intent ->
            val id = incoming.getLongExtra(CaptureNotifications.EXTRA_PENDING_ID, -1L)
            if (id > 0L) nav.navigate("confirm/$id")
        }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    topDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = route == destination.route,
                            onClick = {
                                nav.navigate(destination.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    when (destination.route) {
                                        "budget" -> Icons.Filled.AccountBalance
                                        "recurring" -> Icons.Filled.Repeat
                                        "capture" -> Icons.Filled.Inbox
                                        else -> Icons.Filled.Home
                                    },
                                    contentDescription = destination.label,
                                )
                            },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (route == "home") {
                FloatingActionButton(onClick = { nav.navigate("expense/0") }) {
                    Icon(Icons.Filled.Add, contentDescription = "Add expense")
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(padding),
        ) {
            composable("home") {
                HomeScreen(
                    onEdit = { id -> nav.navigate("expense/$id") },
                    onOpenCategories = { nav.navigate("categories") },
                    onOpenBudget = { nav.navigate("budget") },
                )
            }
            composable("budget") { BudgetScreen() }
            composable("recurring") {
                RecurringScreen(
                    onAdd = { nav.navigate("rule/0") },
                    onEdit = { id -> nav.navigate("rule/$id") },
                )
            }
            composable("capture") { CaptureScreen(onConfirm = { id -> nav.navigate("confirm/$id") }) }
            composable("categories") { CategoriesScreen(onBack = { nav.popBackStack() }) }
            composable(
                route = "expense/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                ExpenseFormScreen(
                    expenseId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                )
            }
            composable(
                route = "rule/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                RuleFormScreen(
                    ruleId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                )
            }
            composable(
                route = "confirm/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                ConfirmScreen(
                    pendingId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                )
            }
        }
    }
}
