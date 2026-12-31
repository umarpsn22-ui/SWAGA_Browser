package app.swaga.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.tabs.Tab
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.themes.appButton
import app.swaga.browser.themes.panel

@Composable
fun TabSwitcher(vm: BrowserViewModel, onClose: () -> Unit) {
    val c = LocalSwaga.current
    val groups = vm.tabGroups()
    var filter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val activeFilter = filter?.takeIf { it in groups }
    var groupTarget by remember { mutableStateOf<Tab?>(null) }
    var newGroupName by remember { mutableStateOf("") }
    val needle = query.trim().lowercase()
    val visible = vm.tabs.filter { tab ->
        (activeFilter == null || tab.groupName == activeFilter) &&
            (needle.isEmpty() || tab.title.lowercase().contains(needle) || tab.url.orEmpty().lowercase().contains(needle))
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .panel(RoundedCornerShape(22.dp), elevated = true)
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Вкладки · ${vm.tabs.size}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (vm.closedTabs.isNotEmpty() && !vm.ghostModeEnabled) {
                    TextButton(onClick = { vm.restoreClosedTab(); onClose() }) {
                        Text("Вернуть закрытую", color = c.accent)
                    }
                }
                IconButton(onClick = { vm.newTab(); onClose() }) {
                    Icon(Icons.Filled.Add, contentDescription = "Новая вкладка")
                }
                TextButton(onClick = onClose) { Text("Готово", color = c.accent) }
            }
            if (vm.tabs.size > 3) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.surface)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = c.text, fontSize = 14.sp),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) Text("Поиск по вкладкам: заголовок или адрес", color = c.dim, fontSize = 14.sp)
                                inner()
                            }
                        },
                    )
                }
            }
            if (groups.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GroupChip("Все", activeFilter == null) { filter = null }
                    groups.forEach { g -> GroupChip(g, activeFilter == g) { filter = g } }
                    if (activeFilter != null) {
                        TextButton(onClick = { vm.closeGroup(activeFilter); filter = null }) {
                            Text("Закрыть группу", color = c.accent, fontSize = 13.sp)
                        }
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(visible, key = { it.id }) { tab ->
                    TabCard(
                        tab = tab,
                        groups = groups,
                        selected = tab.id == vm.activeTabId,
                        onSelect = { vm.selectTab(tab); onClose() },
                        onClose = { vm.closeTab(tab) },
                        onGroup = { vm.setTabGroup(tab, it) },
                        onNewGroup = { newGroupName = ""; groupTarget = tab },
                    )
                }
            }
        }
    }

    groupTarget?.let { target ->
        AppDialog(
            onDismissRequest = { groupTarget = null },
            title = { Text("Новая группа") },
            text = {
                TextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it.take(24) },
                    singleLine = true,
                    placeholder = { Text("Название группы") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newGroupName.isNotBlank(),
                    onClick = { vm.setTabGroup(target, newGroupName); groupTarget = null },
                ) { Text("Создать", color = c.accent) }
            },
            dismissButton = { TextButton(onClick = { groupTarget = null }) { Text("Отмена", color = c.dim) } },
        )
    }
}

@Composable
private fun GroupChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalSwaga.current
    val shape = RoundedCornerShape(16.dp)
    Text(
        label,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .appButton(shape, elevated = selected, onClick = onClick)
            .then(if (selected) Modifier.border(1.dp, c.accent.copy(alpha = 0.9f), shape) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun TabCard(
    tab: Tab,
    groups: List<String>,
    selected: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onGroup: (String?) -> Unit,
    onNewGroup: () -> Unit,
) {
    val c = LocalSwaga.current
    val shape = RoundedCornerShape(16.dp)
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .height(140.dp)
            .appButton(shape, elevated = selected, onClick = onSelect)
            .then(if (selected) Modifier.border(1.5.dp, c.accent.copy(alpha = 0.9f), shape) else Modifier)
            .padding(start = 14.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                tab.title.ifBlank { if (tab.url == null) "Новая вкладка" else hostOf(tab.url) },
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(top = 6.dp),
            )
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Закрыть вкладку", modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            if (tab.url == null) "Стартовая страница" else hostOf(tab.url),
            color = c.dim,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box {
            TextButton(onClick = { menu = true }, contentPadding = PaddingValues(0.dp)) {
                Text(tab.groupName ?: "Без группы", color = c.accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                groups.forEach { g ->
                    DropdownMenuItem(text = { Text(g) }, onClick = { onGroup(g); menu = false })
                }
                DropdownMenuItem(text = { Text("Новая группа…") }, onClick = { menu = false; onNewGroup() })
                if (tab.groupName != null) {
                    DropdownMenuItem(text = { Text("Убрать из группы") }, onClick = { onGroup(null); menu = false })
                }
            }
        }
    }
}
