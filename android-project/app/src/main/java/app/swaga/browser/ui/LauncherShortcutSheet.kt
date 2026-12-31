package app.swaga.browser.ui

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.swaga.browser.MainActivity
import app.swaga.browser.themes.LocalSwaga

@Composable
fun LauncherShortcutSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = LocalSwaga.current
    var title by remember { mutableStateOf("SwagaBrowser") }
    var iconUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> iconUri = uri }
    AppSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Свой ярлык приложения", color = c.text, style = MaterialTheme.typography.titleLarge)
            Text("Создаст отдельный ярлык на главном экране с выбранным названием и картинкой. Исходная иконка в списке приложений останется.", color = c.dim, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(value = title, onValueChange = { title = it.take(24) }, label = { Text("Название ярлыка") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text(if (iconUri == null) "Выбрать изображение иконки" else "Изображение выбрано") }
            status?.let { Text(it, color = c.dim) }
            Button(onClick = {
                runCatching {
                    val manager = context.getSystemService(ShortcutManager::class.java)
                    require(manager.isRequestPinShortcutSupported) { "Этот лаунчер не поддерживает закрепление ярлыков." }
                    val uri = requireNotNull(iconUri) { "Сначала выбери изображение." }
                    val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    requireNotNull(bitmap) { "Не удалось прочитать изображение." }
                    val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val shortcut = ShortcutInfo.Builder(context, "swaga-custom-${System.currentTimeMillis()}")
                        .setShortLabel(title.ifBlank { "SwagaBrowser" }.take(10))
                        .setLongLabel(title.ifBlank { "SwagaBrowser" }.take(25))
                        .setIcon(Icon.createWithBitmap(bitmap))
                        .setIntent(intent).build()
                    manager.requestPinShortcut(shortcut, null)
                }.onSuccess { status = "Запрос на добавление ярлыка отправлен лаунчеру." }
                    .onFailure { status = it.message ?: "Не удалось создать ярлык." }
            }, enabled = iconUri != null && title.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Создать ярлык") }
        }
    }
}