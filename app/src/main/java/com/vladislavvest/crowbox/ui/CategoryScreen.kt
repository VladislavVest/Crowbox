package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.data.Card
import com.vladislavvest.crowbox.data.Category
import kotlinx.coroutines.launch

@Composable
fun CategoryScreen(key: String, onBack: () -> Unit, openCard: (Long) -> Unit) {
    val cat = Category.of(key)
    val dao = CrowApp.instance.db.cards()
    val cards by remember(key) { dao.byCategory(cat.name) }.collectAsState(initial = emptyList())
    var showDone by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val list = cards.filter { it.done == showDone }

    ForestBackground(dim = 0.7f) {
        Column(Modifier.fillMaxSize()) {
            TopBar("${cat.emoji} ${cat.title}", onBack)
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tab("Хочу (${cards.count { !it.done }})", !showDone) { showDone = false }
                Tab("Сделано (${cards.count { it.done }})", showDone) { showDone = true }
            }
            Spacer(Modifier.height(8.dp))
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (showDone) "Пока ничего не отмечено как сделанное" else "Здесь пока пусто. Нажми «Проверить новые скрины» на главном экране.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.id }) { card ->
                        CardRow(card, onClick = { openCard(card.id) }, onToggle = {
                            scope.launch { dao.update(card.copy(done = !card.done)) }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun Tab(text: String, selected: Boolean, onClick: () -> Unit) {
    Chip(text, color = if (selected) Pal.Orange else Pal.Muted, onClick = onClick)
}

@Composable
fun CardRow(card: Card, onClick: () -> Unit, onToggle: (() -> Unit)? = null) {
    Panel(Modifier.fillMaxWidth(), onClick = onClick, padding = PaddingValues(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = card.imageUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Pal.Dusk),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(card.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(card.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (card.action.isNotBlank()) Chip("👉 ${card.action}")
                }
            }
            if (onToggle != null) {
                IconButton(onClick = onToggle) {
                    Icon(
                        if (card.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                        contentDescription = if (card.done) "Вернуть в «хочу»" else "Отметить сделанным",
                        tint = if (card.done) Pal.Green else Pal.Muted,
                    )
                }
            }
        }
    }
}

