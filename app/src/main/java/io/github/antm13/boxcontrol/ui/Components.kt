package io.github.antm13.boxcontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.antm13.boxcontrol.data.ConnectionStatus

@Composable
fun StatusPill(status: ConnectionStatus, onClick: (() -> Unit)? = null) {
    val (text, color) = when (status) {
        ConnectionStatus.DISCONNECTED -> "Не подключена" to MaterialTheme.colorScheme.outline
        ConnectionStatus.CONNECTING -> "Подключение…" to MaterialTheme.colorScheme.tertiary
        ConnectionStatus.AUTHORIZATION_REQUIRED -> "Подтвердите ключ" to MaterialTheme.colorScheme.tertiary
        ConnectionStatus.ONLINE -> "Онлайн" to MaterialTheme.colorScheme.primary
        ConnectionStatus.UNREACHABLE -> "Недоступна" to MaterialTheme.colorScheme.error
        ConnectionStatus.WRONG_PORT -> "Порт закрыт" to MaterialTheme.colorScheme.error
        ConnectionStatus.ADB_ERROR -> "Ошибка ADB" to MaterialTheme.colorScheme.error
        ConnectionStatus.BUSY -> "Команда выполняется" to MaterialTheme.colorScheme.secondary
    }
    val content: @Composable () -> Unit = {
        Text(
            text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
    if (onClick == null) {
        Card(
            Modifier.widthIn(max = 132.dp),
            colors = CardDefaults.cardColors(containerColor = color.copy(alpha = .13f)),
            shape = RoundedCornerShape(50),
        ) { content() }
    } else {
        Card(
            onClick = onClick,
            modifier = Modifier.widthIn(max = 132.dp),
            colors = CardDefaults.cardColors(containerColor = color.copy(alpha = .13f)),
            shape = RoundedCornerShape(50),
        ) { content() }
    }
}

@Composable
fun OperationStatus(viewModel: BoxControlViewModel) {
    val status by viewModel.status.collectAsState()
    val operation by viewModel.activeOperation.collectAsState()
    var showDetails by remember { mutableStateOf(false) }
    LaunchedEffect(operation?.id) {
        if (operation == null) showDetails = false
    }
    StatusPill(
        status = status,
        onClick = if (status == ConnectionStatus.BUSY && operation != null) ({ showDetails = true }) else null,
    )
    if (showDetails && operation != null) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Выполняется операция") },
            text = {
                Text("${operation!!.name}\n\nОперацию можно отменить. Текущая команда будет остановлена, а подключение к приставке останется активным.")
            },
            confirmButton = {
                Button(onClick = { viewModel.cancelActiveOperation(); showDetails = false }) {
                    Text("Отменить операцию")
                }
            },
            dismissButton = { TextButton(onClick = { showDetails = false }) { Text("Закрыть") } },
        )
    }
}

@Composable
fun InfoCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(onClick = { onConfirm(); onDismiss() }) {
                Text(if (destructive) "Подтвердить" else "Продолжить")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
