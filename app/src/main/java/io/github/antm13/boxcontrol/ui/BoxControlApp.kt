package io.github.antm13.boxcontrol.ui

import android.content.ClipData

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

private object Route {
    const val DEVICES = "devices"
    const val DASHBOARD = "dashboard"
    const val APPS = "apps"
    const val FILES = "files"
    const val REMOTE = "remote"
    const val DIAGNOSTICS = "diagnostics"
    const val HISTORY = "history"
    const val SECURITY = "security"
    const val CONSOLE = "console"
}

@Composable
fun BoxControlApp(viewModel: BoxControlViewModel) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var technicalDetails by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val result = snackbar.showSnackbar(
                message = event.message,
                actionLabel = if (event.technicalDetails != null) "Подробнее" else null,
                withDismissAction = true,
            )
            if (result == SnackbarResult.ActionPerformed) {
                technicalDetails = event.technicalDetails?.let { details ->
                    "${event.message}\n\n$details"
                }
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            NavHost(navController = nav, startDestination = Route.DEVICES) {
                composable(Route.DEVICES) {
                    DeviceListScreen(
                        viewModel = viewModel,
                        onDashboard = { nav.navigate(Route.DASHBOARD) },
                        onHistory = { nav.navigate(Route.HISTORY) },
                        onSecurity = { nav.navigate(Route.SECURITY) },
                        onConsole = { nav.navigate(Route.CONSOLE) },
                    )
                }
                composable(Route.DASHBOARD) {
                    DashboardScreen(
                        viewModel,
                        onBack = { nav.popBackStack(Route.DEVICES, false) },
                        onApps = { nav.navigate(Route.APPS) },
                        onFiles = { nav.navigate(Route.FILES) },
                        onRemote = { nav.navigate(Route.REMOTE) },
                        onDiagnostics = { nav.navigate(Route.DIAGNOSTICS) },
                    )
                }
                composable(Route.APPS) { ScreenFrame("Приложения", nav, viewModel) { AppsScreen(viewModel) } }
                composable(Route.FILES) { ScreenFrame("Файлы", nav, viewModel) { FilesScreen(viewModel) } }
                composable(Route.REMOTE) { ScreenFrame("Пульт", nav, viewModel) { RemoteScreen(viewModel) } }
                composable(Route.DIAGNOSTICS) { ScreenFrame("Диагностика", nav, viewModel) { DiagnosticsScreen(viewModel) } }
                composable(Route.HISTORY) { ScreenFrame("История", nav, viewModel) { HistoryScreen(viewModel) } }
                composable(Route.SECURITY) { ScreenFrame("ADB-ключ", nav, viewModel) { SecurityScreen(viewModel) } }
                composable(Route.CONSOLE) { ScreenFrame("Консоль ADB", nav, viewModel) { DeveloperConsoleScreen(viewModel) } }
            }
        }
    }
    technicalDetails?.let { details ->
        AlertDialog(
            onDismissRequest = { technicalDetails = null },
            title = { Text("Ошибка") },
            text = {
                SelectionContainer {
                    Text(
                        details,
                        modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { technicalDetails = null }) { Text("Закрыть") } },
            dismissButton = {
                TextButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Ошибка Box Control", details)))
                    }
                }) {
                    Text("Копировать ошибку")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenFrame(title: String, nav: NavHostController, viewModel: BoxControlViewModel, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                    }
                },
                actions = { OperationStatus(viewModel) },
            )
        }
    ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
}
