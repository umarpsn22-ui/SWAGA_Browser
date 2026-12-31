package app.swaga.browser.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserPluginSettings
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.themes.LocalSwaga

@Composable
fun PluginSettingsSheet(vm: BrowserViewModel, onDismiss: () -> Unit) {
    val c = LocalSwaga.current
    var tab by remember { mutableIntStateOf(0) }
    val p = vm.pluginSettings
    fun update(change: BrowserPluginSettings.() -> BrowserPluginSettings) = vm.updatePluginSettings(p.change())
    AppSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).padding(horizontal = 18.dp).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Настройки плагинов", color = c.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Модули", "Text Animation", "MD3 Loader", "Медиа сайта").forEachIndexed { index, title ->
                    FilterChip(selected = tab == index, onClick = { tab = index }, label = { Text(title, fontSize = 10.sp) })
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                when (tab) {
                    0 -> {
                        PluginGroup("Установленные плагины") {
                            PluginSwitch("Text Animation", p.textMotion) { update { copy(textMotion = it) } }
                            Text("Буквы появляются с размытием, сдвигом, масштабом и поворотом при наборе в строке поиска и в поле Swaga AI.", color = c.dim, fontSize = 10.sp, lineHeight = 14.sp)
                            PluginSwitch("MD3 Loader", p.md3Enabled) { update { copy(md3Enabled = it) } }
                            Text("Анимированный индикатор загрузки Material 3.", color = c.dim, fontSize = 10.sp, lineHeight = 14.sp)
                            PluginSwitch("Управление медиа сайта", p.mediaControls) { update { copy(mediaControls = it) } }
                            Text("Показывает управление аудио и видео на открытой странице.", color = c.dim, fontSize = 10.sp, lineHeight = 14.sp)
                            PluginSwitch("Живые обои", p.liveWallpapers) { update { copy(liveWallpapers = it) } }
                        }
                        Text("Переключатели сохраняются на устройстве. Отключённый модуль не запускает свои эффекты.", color = c.dim, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                    1 -> {
                        Text("ПРЕДПРОСМОТР", color = c.dim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        val duration = listOf(180, 300, 450, 650)[p.textSpeed.coerceIn(0, 3)]
                        val previewScale by animateFloatAsState(if (p.textMotion) 1f else .96f, tween(duration), label = "text-plugin-preview")
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surfaceHigh).padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("SwagaBrowser", color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.graphicsLayer { scaleX = previewScale; scaleY = previewScale; alpha = previewScale })
                            Text("Пример эффекта фокуса и курсора", color = c.dim, fontSize = 11.sp)
                        }
                        PluginGroup("Появление текста и переходов") {
                            PluginSwitch("Включить Text Animation", p.textMotion) { update { copy(textMotion = it) } }
                            PluginSelector("Скорость", listOf("Быстро", "Обычно", "Плавно", "Медленно"), p.textSpeed) { update { copy(textSpeed = it) } }
                            PluginSelector("Характер движения", listOf("Мягкий", "Ровный", "Плавный", "Перелёт", "Пружина", "Отскок"), p.easingCurve) { update { copy(easingCurve = it) } }
                            PluginSwitch("Из размытия", p.blur) { update { copy(blur = it) } }
                            PluginSwitch("Въезд сверху", p.slide) { update { copy(slide = it) } }
                            PluginSwitch("Рост из точки", p.scale) { update { copy(scale = it) } }
                            PluginSwitch("Поворот при появлении", p.rotate) { update { copy(rotate = it) } }
                        }
                        PluginGroup("Исчезновение") {
                            PluginSwitch("Плавное исчезновение", p.deleteFade) { update { copy(deleteFade = it) } }
                            PluginSwitch("Эффект рассыпания", p.deleteScatter) { update { copy(deleteScatter = it) } }
                            PluginSelector("Стиль частиц", listOf("Пыль", "Снежинки", "Лепестки", "Буквы", "Падающие буквы"), p.scatterStyle) { update { copy(scatterStyle = it) } }
                            PluginSelector("Количество частиц", listOf("Мало", "Средне", "Много", "Максимум"), p.scatterAmount) { update { copy(scatterAmount = it) } }
                            PluginSwitch("Эффект перехода к кнопке поиска", p.sendBurst) { update { copy(sendBurst = it) } }
                        }
                        PluginGroup("Курсор и выделение") {
                            PluginSwitch("Плавный курсор", p.cursorEnabled) { update { copy(cursorEnabled = it) } }
                            PluginSelector("Скорость курсора", listOf("Плавно", "Обычно", "Быстро", "Очень быстро"), p.cursorSpeed) { update { copy(cursorSpeed = it) } }
                            PluginSwitch("Мягкое мигание", p.cursorBlink) { update { copy(cursorBlink = it) } }
                            PluginSwitch("Жидкий курсор", p.liquidCursor) { update { copy(liquidCursor = it) } }
                            PluginSwitch("Жидкое выделение", p.liquidSelection) { update { copy(liquidSelection = it) } }
                            PluginSelector("Форма курсора", listOf("Обычный", "Тонкий", "Жирный", "Блок", "Подчёркивание"), p.cursorShape) { update { copy(cursorShape = it) } }
                            PluginSelector("Цвет курсора", listOf("Цвет темы", "Акцентный", "Перелив"), p.cursorColor) { update { copy(cursorColor = it) } }
                            PluginSwitch("Шлейф курсора", p.cursorTrail) { update { copy(cursorTrail = it) } }
                        }
                        PluginGroup("Отклик") { PluginSwitch("Вибро-отклик", p.haptic) { update { copy(haptic = it) } } }
                        Text("Анимации применяются к строке поиска, адресной строке и полю ввода Swaga AI; ответы ИИ показываются потоком по мере генерации. Курсор, его форма, шлейф и выделение рисует сам движок анимации; если текст не помещается в строку, он временно отключается и работает обычный ввод.", color = c.dim, fontSize = 10.sp, lineHeight = 15.sp)
                    }
                    2 -> {
                        PluginGroup("MD3 Loader") {
                            PluginSwitch("Включить", p.md3Enabled) { update { copy(md3Enabled = it) } }
                            PluginSwitch("MD3 значок загрузки", p.md3DownloadIcon, p.md3Enabled) { update { copy(md3DownloadIcon = it) } }
                        }
                        PluginGroup("Кольцо Material 3 Expressive") {
                            PluginSwitch("Волна", p.md3Wave, p.md3Enabled) { update { copy(md3Wave = it) } }
                            PluginSelector("Высота волны", listOf("Низкая", "Средняя", "Высокая"), p.md3Amplitude, p.md3Enabled) { update { copy(md3Amplitude = it) } }
                            PluginSelector("Скорость волны", listOf("Медленно", "Обычно", "Быстро"), p.md3Speed, p.md3Enabled) { update { copy(md3Speed = it) } }
                            PluginSelector("Толщина", listOf("Тонкая", "Обычная", "Толстая"), p.md3Thickness, p.md3Enabled) { update { copy(md3Thickness = it) } }
                            PluginSwitch("Показывать трек", p.md3Track, p.md3Enabled) { update { copy(md3Track = it) } }
                            Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                                Md3DownloadIndicator(.68f, false, p.md3Wave, p.md3Track, c.accent, c.outline, Modifier.fillMaxSize(), listOf(.6f, 1f, 1.5f)[p.md3Amplitude.coerceIn(0,2)], listOf(2200,1450,850)[p.md3Speed.coerceIn(0,2)], listOf(2.5f,3f,4f)[p.md3Thickness.coerceIn(0,2)])
                            }
                        }
                    }
                    else -> {
                        PluginGroup("Управление медиа сайта") {
                            PluginSwitch("Управление аудио и видео на странице", p.mediaControls) { update { copy(mediaControls = it) } }
                            Text("Управляй аудио и видео, которые воспроизводятся на открытой странице.", color = c.dim, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalSwaga.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surfaceHigh).padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        content()
    }
}

@Composable
private fun PluginSwitch(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val c = LocalSwaga.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = if (enabled) c.text else c.dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun PluginSelector(title: String, items: List<String>, selected: Int, enabled: Boolean = true, onSelect: (Int) -> Unit) {
    val c = LocalSwaga.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = if (enabled) c.text else c.dim, fontSize = 11.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            items.forEachIndexed { i, value ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (selected == i) c.selected else c.surface).clickable(enabled = enabled) { onSelect(i) }.padding(vertical = 7.dp, horizontal = 2.dp), contentAlignment = Alignment.Center) {
                    Text(value, color = if (!enabled) c.dim else if (selected == i) c.accent else c.dim, fontSize = 9.sp, maxLines = 2)
                }
            }
        }
    }
}