package io.github.antm13.boxcontrol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlin.math.abs

private object KeyCode {
    const val UP = 19; const val DOWN = 20; const val LEFT = 21; const val RIGHT = 22; const val ENTER = 23
    const val BACK = 4; const val HOME = 3; const val MENU = 82; const val POWER = 26
    const val VOLUME_UP = 24; const val VOLUME_DOWN = 25; const val MUTE = 164
    const val PLAY_PAUSE = 85; const val PREVIOUS = 88; const val NEXT = 87
}

@Composable
fun RemoteScreen(viewModel: BoxControlViewModel) {
    var text by remember { mutableStateOf("") }
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragEnd by remember { mutableStateOf(Offset.Zero) }
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RemoteButton(Icons.Default.PowerSettingsNew, "Питание", KeyCode.POWER, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.Default.Home, "Домой", KeyCode.HOME, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.AutoMirrored.Filled.ArrowBack, "Назад", KeyCode.BACK, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.Default.Menu, "Меню", KeyCode.MENU, viewModel, Modifier.weight(1f))
        }

        Box(Modifier.size(248.dp), contentAlignment = Alignment.Center) {
            FilledIconButton(onClick = { viewModel.keyEvent(KeyCode.UP) }, Modifier.align(Alignment.TopCenter).size(64.dp)) { Icon(Icons.Default.ArrowUpward, "Вверх") }
            FilledIconButton(onClick = { viewModel.keyEvent(KeyCode.DOWN) }, Modifier.align(Alignment.BottomCenter).size(64.dp)) { Icon(Icons.Default.ArrowDownward, "Вниз") }
            FilledIconButton(onClick = { viewModel.keyEvent(KeyCode.LEFT) }, Modifier.align(Alignment.CenterStart).size(64.dp)) { Icon(Icons.Default.ChevronLeft, "Влево") }
            FilledIconButton(onClick = { viewModel.keyEvent(KeyCode.RIGHT) }, Modifier.align(Alignment.CenterEnd).size(64.dp)) { Icon(Icons.Default.ChevronRight, "Вправо") }
            FilledIconButton(onClick = { viewModel.keyEvent(KeyCode.ENTER) }, Modifier.size(88.dp)) { Icon(Icons.Default.Check, "OK") }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteButton(Icons.AutoMirrored.Filled.VolumeDown, "Тише", KeyCode.VOLUME_DOWN, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.AutoMirrored.Filled.VolumeMute, "Без звука", KeyCode.MUTE, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.AutoMirrored.Filled.VolumeUp, "Громче", KeyCode.VOLUME_UP, viewModel, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteButton(Icons.Default.SkipPrevious, "Назад", KeyCode.PREVIOUS, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.Default.PlayArrow, "Пауза", KeyCode.PLAY_PAUSE, viewModel, Modifier.weight(1f))
            RemoteButton(Icons.Default.SkipNext, "Далее", KeyCode.NEXT, viewModel, Modifier.weight(1f))
        }

        Column(Modifier.fillMaxWidth()) {
            Text("Ввод текста", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.weight(1f), leadingIcon = { Icon(Icons.Default.Keyboard, null) })
                Button(onClick = { if (text.isNotEmpty()) viewModel.inputText(text) }, modifier = Modifier.padding(start = 8.dp)) { Text("Ввести") }
            }
            Button(onClick = {
                scope.launch {
                    clipboard.getClipEntry()
                        ?.clipData
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        ?.let(viewModel::inputText)
                }
            }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Отправить буфер обмена")
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Цифровая клавиатура", style = MaterialTheme.typography.titleMedium)
            listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(0)).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { digit ->
                        Button(onClick = { viewModel.keyEvent(7 + digit) }, modifier = Modifier.size(64.dp)) { Text(digit.toString()) }
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth()) {
            Text("Сенсорная панель", style = MaterialTheme.typography.titleMedium)
            Text("Касание — OK, проведите пальцем для свайпа", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.7f)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { viewModel.touchTap(500, 350) },
                            onLongPress = { viewModel.keyEvent(KeyCode.ENTER, true) },
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { dragStart = it; dragEnd = it },
                            onDrag = { change, _ -> dragEnd = change.position },
                            onDragEnd = {
                                val dx = dragEnd.x - dragStart.x
                                val dy = dragEnd.y - dragStart.y
                                if (abs(dx) + abs(dy) > 50f) {
                                    val endX = (500 + dx).toInt().coerceIn(100, 900)
                                    val endY = (350 + dy).toInt().coerceIn(100, 600)
                                    viewModel.touchSwipe(500, 350, endX, endY, 250)
                                }
                            },
                        )
                    },
            ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Сенсор") } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RemoteButton(icon: ImageVector, label: String, code: Int, viewModel: BoxControlViewModel, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(52.dp).combinedClickable(
                onClick = { viewModel.keyEvent(code) },
                onLongClick = { viewModel.keyEvent(code, true) },
            ),
        ) { Box(contentAlignment = Alignment.Center) { Icon(icon, label) } }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
