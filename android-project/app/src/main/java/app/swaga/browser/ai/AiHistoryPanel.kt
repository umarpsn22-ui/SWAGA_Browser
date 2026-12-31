package app.swaga.browser.ai

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.ui.AppDialog

/** Chat history: search, open, rename and delete (with confirmation). */
@Composable
internal fun AiHistoryPanel(
    conversations: List<AiConversation>,
    activeId: String?,
    onOpen: (AiConversation) -> Unit,
    onRename: (AiConversation, String) -> Unit,
    onDelete: (AiConversation) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSwaga.current
    var query by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<AiConversation?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<AiConversation?>(null) }
    val hits = remember(conversations, query) { AiChatSearch.search(conversations, query) }

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth().widthIn(max = 720.dp).fillMaxHeight()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) Text("Поиск по чатам", color = colors.dim, fontSize = 15.sp)
                            inner()
                        }
                    },
                )
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (query.isBlank()) {
                    item(key = "new") {
                        Text(
                            "＋  Новый чат",
                            color = colors.accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onNew)
                                .padding(horizontal = 12.dp, vertical = 13.dp),
                        )
                    }
                }
                if (hits.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            if (query.isBlank()) "Сохранённых чатов пока нет." else "Ничего не найдено.",
                            color = colors.dim,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                items(hits, key = { it.conversation.id }) { hit ->
                    val chat = hit.conversation
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (chat.id == activeId) colors.surfaceHigh else Color.Transparent)
                            .clickable { onOpen(chat) }
                            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(chat.title, color = colors.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = hit.snippet
                                ?: chat.branchOf?.let { "Ветка от «$it»" }
                                ?: DateUtils.getRelativeTimeSpanString(chat.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                            Text(sub, color = colors.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box {
                            Text(
                                "⋯",
                                color = colors.dim,
                                fontSize = 20.sp,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { menu = true }.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Переименовать") }, onClick = {
                                    menu = false
                                    renameText = chat.title
                                    renaming = chat
                                })
                                DropdownMenuItem(text = { Text("Удалить") }, onClick = { menu = false; deleting = chat })
                            }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { chat ->
        AppDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Переименовать чат") },
            text = {
                TextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(60) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(enabled = renameText.isNotBlank(), onClick = { onRename(chat, renameText); renaming = null }) {
                    Text("Сохранить", color = colors.accent)
                }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Отмена", color = colors.dim) } },
        )
    }
    deleting?.let { chat ->
        AppDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить чат?") },
            text = { Text("«${chat.title}» будет удалён без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = { onDelete(chat); deleting = null }) { Text("Удалить", color = Color(0xFFE5766E)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена", color = colors.dim) } },
        )
    }
}
