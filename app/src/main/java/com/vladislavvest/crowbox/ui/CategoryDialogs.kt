package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Cat
import kotlinx.coroutines.launch

@Composable
fun NewCategoryDialog(onDismiss: () -> Unit) {
    val app = CrowApp.instance
    var emoji by remember { mutableStateOf("📁") }
    var title by remember { mutableStateOf("") }
    var action by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text("Новая категория", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                DialogField("Значок (эмодзи)", emoji) { emoji = it.take(4) }
                DialogField("Название, например «Игры»", title) { title = it.take(40) }
                DialogField("Слова-подсказки через запятую (можно пусто)", words) { words = it.take(300) }
                Text(
                    "Ворон будет класть сюда скрины, где есть название категории или слова-подсказки. " +
                        "Например, для «Игр»: steam, playstation, прохождение. Подходящие карточки из «Другого» я перенесу сразу.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                Sfx.pop()
                app.scope.launch {
                    val dao = app.db.cards()
                    val cat = Cat(
                        key = "C" + System.currentTimeMillis(),
                        title = title.trim(),
                        emoji = emoji.trim().ifBlank { "📁" },
                        action = action.trim(),
                        sort = dao.maxSort() + 1,
                        builtin = false,
                        words = words.trim(),
                    )
                    dao.saveCategory(cat)
                    // Подходящие карточки из «Другого» сразу переезжают в новую категорию
                    val cats = dao.categoriesOnce()
                    dao.allOnce().filter { it.category == com.vladislavvest.crowbox.data.Category.OTHER.name && it.source != "manual" }
                        .forEach { c ->
                            if (com.vladislavvest.crowbox.ai.RuleAnalyzer.analyze(c.ocrText, cats).category == cat.key) {
                                dao.update(c.copy(category = cat.key, fresh = 2))
                            }
                        }
                }
                onDismiss()
            }) { Text("Создать", color = if (title.isNotBlank()) Pal.Orange else Pal.Muted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Pal.Soft) } },
    )
}

@Composable
private fun DialogField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Orange, unfocusedBorderColor = Pal.PanelBorder,
            cursorColor = Pal.Orange, focusedLabelColor = Pal.Orange,
        ),
    )
    Spacer(Modifier.height(8.dp))
}


/** Удалить категорию: карточки из неё не пропадают, а переезжают в «Другое». */
@Composable
fun DeleteCategoryDialog(cat: Cat, cardsCount: Int, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val app = CrowApp.instance
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text("Убрать категорию «${cat.emoji} ${cat.title}»?", style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(
                (if (cardsCount == 0) "Карточек в ней нет." else "Карточки из неё ($cardsCount) не пропадут, а переедут в «Другое».") +
                    " Новые скрины сюда больше попадать не будут.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                Sfx.pop()
                app.scope.launch {
                    val dao = app.db.cards()
                    dao.moveCards(cat.key, com.vladislavvest.crowbox.data.Category.OTHER.name)
                    dao.deleteCategory(cat.key)
                }
                onDismiss()
                onDeleted()
            }) { Text("Убрать", color = Pal.Red) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Pal.Soft) } },
    )
}

/** Быстрая смена категории карточки: одно касание по нужной. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChangeCategoryDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val cats by CrowApp.instance.categories.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Deep,
        title = { Text("Куда положить?", style = MaterialTheme.typography.titleMedium) },
        text = {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                cats.forEach { cat ->
                    Chip("${cat.emoji} ${cat.title}", if (cat.key == current) Pal.Orange else Pal.Muted) { onPick(cat.key) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Pal.Soft) } },
    )
}
